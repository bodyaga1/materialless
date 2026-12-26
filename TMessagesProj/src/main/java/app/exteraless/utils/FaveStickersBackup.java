package app.exteraless.utils;

import android.util.Base64;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import org.json.JSONException;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MediaDataController;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.SerializedData;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import tw.nekomimi.nekogram.NekoConfig;

public final class FaveStickersBackup {

    public static final String KEY = "exteralessFaveStickers";

    private FaveStickersBackup() {
    }

    public static JSONObject export() throws JSONException {
        if (!NekoConfig.unlimitedFavedStickers.Bool()) {
            return null;
        }
        JSONObject result = new JSONObject();
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            UserConfig config = UserConfig.getInstance(a);
            if (!config.isClientActivated()) {
                continue;
            }
            String encoded = encode(new ArrayList<>(MediaDataController.getInstance(a).getRecentStickersNoCopy(MediaDataController.TYPE_FAVE)));
            if (encoded != null) {
                result.put(String.valueOf(config.getClientUserId()), encoded);
            }
        }
        return result.length() == 0 ? null : result;
    }

    public static void restore(JsonElement element) {
        restore(element, null);
    }

    /**
     * Return the number of admitted, nonempty favorite-sticker account batches.
     * This is not a count of new stickers or completed writes: already-present
     * favorites are valid restore data. If zero is returned, no completion
     * is needed or delivered. Otherwise completion (when provided) is posted
     * once to the UI thread after all admitted batches have settled; true
     * means the unlimited-favorites preference was saved and all batches
     * reported success. Invalid data and other accounts are ignored.
     */
    public static int restore(JsonElement element, Consumer<Boolean> completion) {
        if (element == null || !element.isJsonObject()) {
            return 0;
        }
        JsonObject json = element.getAsJsonObject();
        ArrayList<RestoreBatch> batches = new ArrayList<>();
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            // Snapshot the account's UID once; never transfer favorites by slot alone.
            long userId = UserConfig.getInstance(a).getClientUserId();
            if (userId <= 0) {
                continue;
            }
            JsonElement value = json.get(String.valueOf(userId));
            if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
                continue;
            }
            MediaDataController controller = MediaDataController.getInstance(a);
            long generation = controller.getFaveStickerImportGeneration();
            if (!controller.isFaveStickerImportCurrent(userId, generation)) {
                continue;
            }
            ArrayList<TLRPC.Document> documents = decode(value.getAsString());
            if (!documents.isEmpty()) {
                batches.add(new RestoreBatch(controller, userId, generation, documents));
            }
        }
        if (batches.isEmpty()) {
            return 0;
        }

        // Enable before enqueueing any DB writes so a concurrently queued server
        // refresh continues to merge local extras. Commit even if the cached
        // setting is already true: the imported preferences may have changed it.
        if (!saveUnlimitedFavorites()) {
            if (completion != null) {
                AndroidUtilities.runOnUIThread(() -> completion.accept(false));
            }
            return batches.size();
        }

        RestoreCompletion results = new RestoreCompletion(batches, completion);
        for (RestoreBatch batch : batches) {
            AtomicBoolean settled = new AtomicBoolean();
            Consumer<Boolean> onResult = success -> {
                if (settled.compareAndSet(false, true)) {
                    // Also marshal synchronous errors to the UI; the caller can
                    // use the returned admission count before handling results.
                    AndroidUtilities.runOnUIThread(() -> results.settle(Boolean.TRUE.equals(success)
                            && batch.isCurrent()));
                }
            };
            try {
                if (!batch.isCurrent()) {
                    onResult.accept(false);
                } else {
                    batch.controller.importFaveStickers(batch.documents, batch.userId, batch.generation, onResult);
                }
            } catch (Exception e) {
                FileLog.e("FaveStickersBackup: cannot enqueue", e);
                onResult.accept(false);
            }
        }
        return batches.size();
    }

    private static boolean saveUnlimitedFavorites() {
        synchronized (NekoConfig.sync) {
            try {
                if (!NekoConfig.getPreferences().edit()
                        .putBoolean(NekoConfig.unlimitedFavedStickers.getKey(), true).commit()) {
                    FileLog.e("FaveStickersBackup: cannot save unlimited favorites");
                    return false;
                }
                NekoConfig.unlimitedFavedStickers.changed(true);
                return true;
            } catch (Exception e) {
                FileLog.e("FaveStickersBackup: cannot enable unlimited favorites", e);
                return false;
            }
        }
    }

    private static final class RestoreBatch {
        final MediaDataController controller;
        final long userId;
        final long generation;
        final ArrayList<TLRPC.Document> documents;

        RestoreBatch(MediaDataController controller, long userId, long generation, ArrayList<TLRPC.Document> documents) {
            this.controller = controller;
            this.userId = userId;
            this.generation = generation;
            this.documents = documents;
        }

        boolean isCurrent() {
            return controller.isFaveStickerImportCurrent(userId, generation);
        }
    }

    // Mutated exclusively on the UI thread. The per-batch settled guard
    // prevents a duplicate notification from prematurely completing the import.
    private static final class RestoreCompletion {
        private int pending;
        private boolean success = true;
        private final ArrayList<RestoreBatch> batches;
        private final Consumer<Boolean> completion;

        RestoreCompletion(ArrayList<RestoreBatch> batches, Consumer<Boolean> completion) {
            this.batches = batches;
            this.pending = batches.size();
            this.completion = completion;
        }

        void settle(boolean success) {
            this.success &= success;
            if (--pending == 0 && completion != null) {
                // Earlier batches may have completed before an account was
                // replaced. Check every admitted identity again at completion.
                for (RestoreBatch batch : batches) {
                    if (!batch.isCurrent()) {
                        this.success = false;
                    }
                }
                completion.accept(this.success);
            }
        }
    }

    private static String encode(ArrayList<TLRPC.Document> documents) {
        ArrayList<TLRPC.Document> valid = new ArrayList<>();
        int size = 4;
        for (TLRPC.Document document : documents) {
            if (document instanceof TLRPC.TL_document) {
                valid.add(document);
                size += document.getObjectSize();
            }
        }
        if (valid.isEmpty()) {
            return null;
        }
        SerializedData data = new SerializedData(size);
        try {
            data.writeInt32(valid.size());
            for (TLRPC.Document document : valid) {
                document.serializeToStream(data);
            }
            return Base64.encodeToString(data.toByteArray(), Base64.NO_WRAP);
        } finally {
            data.cleanup();
        }
    }

    private static ArrayList<TLRPC.Document> decode(String value) {
        ArrayList<TLRPC.Document> documents = new ArrayList<>();
        SerializedData data = null;
        try {
            data = new SerializedData(Base64.decode(value, Base64.NO_WRAP));
            if (data.remaining() < Integer.BYTES) return documents;
            int count = data.readInt32(true);
            // Every saved document contains at least a constructor and a 64-bit id.
            // Bound the loop by the actual payload, including for unlimited favorites.
            if (count <= 0 || count > data.remaining() / (Integer.BYTES + Long.BYTES)) return documents;
            for (int i = 0; i < count; i++) {
                int before = data.remaining();
                TLRPC.Document document = TLRPC.Document.TLdeserialize(data, data.readInt32(true), true);
                if (!(document instanceof TLRPC.TL_document) || before - data.remaining() < Integer.BYTES + Long.BYTES) {
                    throw new IllegalArgumentException("Incomplete sticker document");
                }
                documents.add(document);
            }
            if (data.remaining() != 0) documents.clear();
        } catch (Exception e) {
            documents.clear();
            FileLog.e("FaveStickersBackup: cannot decode", e);
        } finally {
            if (data != null) {
                data.cleanup();
            }
        }
        return documents;
    }
}
