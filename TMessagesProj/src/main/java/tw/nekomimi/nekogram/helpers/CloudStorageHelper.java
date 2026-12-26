package tw.nekomimi.nekogram.helpers;

import com.google.gson.Gson;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import org.telegram.messenger.AccountInstance;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_bots;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BooleanSupplier;

public class CloudStorageHelper extends AccountInstance {

    private static final CloudStorageHelper[] Instance = new CloudStorageHelper[UserConfig.MAX_ACCOUNT_COUNT];
    private static final long WEBVIEW_BOT_ID = 8856509355L;
    private static final String WEBVIEW_BOT = "exteralesscloudbot";

    private final Gson gson = new Gson();

    public CloudStorageHelper(int num) {
        super(num);
    }

    public static CloudStorageHelper getInstance(int num) {
        CloudStorageHelper localInstance = Instance[num];
        if (localInstance == null) {
            synchronized (CloudStorageHelper.class) {
                localInstance = Instance[num];
                if (localInstance == null) {
                    Instance[num] = localInstance = new CloudStorageHelper(num);
                }
            }
        }
        return localInstance;
    }

    @FunctionalInterface
    interface GuardedCallback<T> {
        void run(T value, String error, boolean positiveAck);
        default void definitelyUnsent(String error) { run(null, error, false); }
        default boolean stillAllowed() { return true; }
    }

    private static final class GuardedRequest {
        final BooleanSupplier dispatch;
        final GuardedCallback<String> result;
        boolean consumed;
        boolean delivered;

        GuardedRequest(BooleanSupplier dispatch, GuardedCallback<String> result) {
            this.dispatch = dispatch;
            this.result = result;
        }

        void run(String value, String error, boolean positiveAck) {
            if (delivered) return;
            delivered = true;
            if (result != null) result.run(value, error, positiveAck);
        }

        boolean stillAllowed() { return result == null || result.stillAllowed(); }

        void definitelyUnsent(String error) {
            if (delivered) return;
            delivered = true;
            if (result != null) result.definitelyUnsent(error);
        }
    }

    private void invokeWebViewCustomMethod(String method, String data, UserConfig.AccountSession expectedSession,
            BooleanSupplier dispatch, GuardedCallback<String> result) {
        invokeWebViewCustomMethod(method, data, true, expectedSession, new GuardedRequest(dispatch, result));
    }

    private boolean matchesCloudSession(UserConfig.AccountSession expectedSession) {
        return expectedSession != null && expectedSession.userId > 0
                && getUserConfig().matchesAccountSession(expectedSession);
    }

    private void invokeWebViewCustomMethod(String method, String data, boolean searchUser, UserConfig.AccountSession expectedSession, GuardedRequest callback) {
        if (callback.consumed) return;
        if (!matchesCloudSession(expectedSession)) {
            callback.consumed = true;
            callback.run(null, "ACCOUNT_CHANGED", false);
            return;
        }
        TLRPC.User user = getMessagesController().getUser(WEBVIEW_BOT_ID);
        if (user == null) {
            if (searchUser) {
                getUserHelper().resolveUser(WEBVIEW_BOT, WEBVIEW_BOT_ID, expectedSession,
                        arg -> invokeWebViewCustomMethod(method, data, false, expectedSession, callback));
            } else {
                callback.consumed = true;
                callback.run(null, "USER_NOT_FOUND", false);
            }
            return;
        }
        TL_bots.invokeWebViewCustomMethod req = new TL_bots.invokeWebViewCustomMethod();
        req.bot = getMessagesController().getInputUser(user);
        req.custom_method = method;
        req.params = new TLRPC.TL_dataJSON();
        req.params.data = data;

        // A bot lookup may finish after the operation's watchdog or account change.
        // Consume this dispatch attempt once, even if a resolver invokes its callback twice.
        callback.consumed = true;
        if (!matchesCloudSession(expectedSession)) {
            callback.run(null, "ACCOUNT_CHANGED", false);
            return;
        }
        if (!callback.dispatch.getAsBoolean()) {
            callback.run(null, "REQUEST_EXPIRED", false);
            return;
        }
        try {
            getConnectionsManager().sendRequestForAccountSession(req, expectedSession, callback::stillAllowed, (res, error) -> {
                // Capture data before the network delegate returns and releases the TL object.
                final String dataResult = error == null && res instanceof TLRPC.TL_dataJSON
                        ? ((TLRPC.TL_dataJSON) res).data : null;
                final boolean positiveAck = dataResult != null;
                final String errorText = error == null ? null
                        : error.text != null && !error.text.isEmpty() ? error.text : "EMPTY_ERROR";
                AndroidUtilities.runOnUIThread(() -> {
                    if (!matchesCloudSession(expectedSession)) {
                        // The old operation cannot consume this value, but its
                        // physical ACK must still retire any admitted mutation.
                        callback.run(null, "ACCOUNT_CHANGED", positiveAck);
                    } else if (errorText != null) {
                        callback.run(null, errorText, false);
                    } else if (positiveAck) {
                        callback.run(dataResult, null, true);
                    } else {
                        callback.run(null, "EMPTY_RESPONSE", false);
                    }
                });
            }, () -> AndroidUtilities.runOnUIThread(() -> callback.definitelyUnsent(
                    matchesCloudSession(expectedSession) ? "REQUEST_NOT_SENT" : "ACCOUNT_CHANGED")));
        } catch (RuntimeException dispatchError) {
            // Dispatch was admitted, so the caller must treat this mutation as uncertain.
            callback.run(null, "DISPATCH_ERROR", false);
        }
    }

    void setItem(String key, String value, UserConfig.AccountSession expectedSession, BooleanSupplier dispatch, GuardedCallback<String> callback) {
        HashMap<String, String> map = new HashMap<>();
        map.put("key", key);
        map.put("value", value);
        invokeWebViewCustomMethod("saveStorageValue", gson.toJson(map), expectedSession, dispatch, callback);
    }

    void getItem(String key, UserConfig.AccountSession expectedSession, BooleanSupplier dispatch, GuardedCallback<String> callback) {
        getItems(new String[]{key}, expectedSession, dispatch, mapResult(callback, values -> values.get(key)));
    }

    void getItems(String[] keys, UserConfig.AccountSession expectedSession, BooleanSupplier dispatch, GuardedCallback<HashMap<String, String>> callback) {
        String[] requested = keys.clone();
        HashMap<String, String[]> map = new HashMap<>();
        map.put("keys", requested);
        invokeWebViewCustomMethod("getStorageValues", gson.toJson(map), expectedSession, dispatch,
                mapResult(callback, response -> readValues(response, requested)));
    }

    void removeItems(String[] keys, UserConfig.AccountSession expectedSession, BooleanSupplier dispatch, GuardedCallback<String> callback) {
        HashMap<String, String[]> map = new HashMap<>();
        map.put("keys", keys);
        invokeWebViewCustomMethod("deleteStorageValues", gson.toJson(map), expectedSession, dispatch, callback);
    }

    void getKeys(UserConfig.AccountSession expectedSession, BooleanSupplier dispatch, GuardedCallback<String[]> callback) {
        invokeWebViewCustomMethod("getStorageKeys", "{}", expectedSession, dispatch,
                mapResult(callback, CloudStorageHelper::readKeys));
    }

    @FunctionalInterface
    private interface ResultMapper<S, T> {
        T map(S value) throws IOException;
    }

    private static <S, T> GuardedCallback<S> mapResult(GuardedCallback<T> callback, ResultMapper<S, T> mapper) {
        return new GuardedCallback<S>() {
            @Override
            public void run(S value, String error, boolean ack) {
                if (error != null) {
                    callback.run(null, error, ack);
                    return;
                }
                final T mapped;
                try {
                    mapped = mapper.map(value);
                } catch (IOException | RuntimeException invalid) {
                    callback.run(null, "INVALID_RESPONSE", ack);
                    return;
                }
                callback.run(mapped, null, ack);
            }

            @Override
            public void definitelyUnsent(String error) { callback.definitelyUnsent(error); }

            @Override
            public boolean stillAllowed() { return callback.stillAllowed(); }
        };
    }

    private static JsonReader readResponse(String response) throws IOException {
        if (response == null || response.length() > 1_000_000) throw new IOException("Invalid response size");
        JsonReader reader = new JsonReader(new StringReader(response));
        reader.setStrictness(Strictness.STRICT);
        return reader;
    }

    private static HashMap<String, String> readValues(String response, String[] keys) throws IOException {
        Set<String> missing = new HashSet<>(Arrays.asList(keys));
        HashMap<String, String> values = new HashMap<>();
        try (JsonReader reader = readResponse(response)) {
            reader.beginObject();
            while (reader.hasNext()) {
                String name = reader.nextName();
                if (!missing.remove(name) || reader.peek() != JsonToken.STRING) throw new IOException("Unexpected key or value");
                values.put(name, reader.nextString());
            }
            reader.endObject();
            if (reader.peek() != JsonToken.END_DOCUMENT) throw new IOException("Expected end of response");
        }
        return values;
    }

    private static String[] readKeys(String response) throws IOException {
        ArrayList<String> values = new ArrayList<>();
        try (JsonReader reader = readResponse(response)) {
            reader.beginArray();
            while (reader.hasNext()) {
                if (values.size() >= 16_384 || reader.peek() != JsonToken.STRING) throw new IOException("Invalid storage keys");
                values.add(reader.nextString());
            }
            reader.endArray();
            if (reader.peek() != JsonToken.END_DOCUMENT) throw new IOException("Expected end of response");
        }
        return values.toArray(new String[0]);
    }

}
