package app.exteraless.ai.network;

import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.Utilities;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import app.exteraless.ai.data.ModelInfo;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import tw.nekomimi.nekogram.utils.HttpClient;

public final class ModelsCatalog {

    private static final String CATALOG_URL = "https://models.dev/api.json";

    private static final String CACHE_FILE = "models_catalog.json";
    private static final long CACHE_TTL = 24L * 60 * 60 * 1000;

    private static volatile Map<String, ModelInfo> catalog;
    private static ArrayList<Utilities.Callback<Boolean>> waiting;
    private static volatile OkHttpClient httpClient;

    private ModelsCatalog() {
    }

    public static ModelInfo get(String modelId) {
        Map<String, ModelInfo> loaded = catalog;
        if (loaded == null || TextUtils.isEmpty(modelId)) {
            return null;
        }
        String key = normalize(modelId);
        ModelInfo info = loaded.get(key);
        if (info != null) {
            return info;
        }
        int slash = key.lastIndexOf('/');
        return slash < 0 ? null : loaded.get(key.substring(slash + 1));
    }

    public static boolean supportsReasoning(String modelId) {
        ModelInfo info = get(modelId);
        return info != null && info.isReasoning();
    }

    public static void load(Utilities.Callback<Boolean> callback) {
        synchronized (ModelsCatalog.class) {
            if (catalog != null) {
                if (callback != null) AndroidUtilities.runOnUIThread(() -> callback.run(true));
                return;
            }
            boolean start = waiting == null;
            if (start) waiting = new ArrayList<>();
            if (callback != null) waiting.add(callback);
            if (!start) return;
        }
        Utilities.globalQueue.postRunnable(ModelsCatalog::loadInternal);
    }

    private static void loadInternal() {
        Map<String, ModelInfo> cached = readCache(false);
        if (cached != null) {
            finish(cached);
            return;
        }
        try {
            client().newCall(new Request.Builder().url(CATALOG_URL).get().build()).enqueue(new Callback() {
                @Override public void onFailure(Call call, IOException e) {
                    finish(readCache(true));
                }

                @Override public void onResponse(Call call, Response response) {
                    Map<String, ModelInfo> result = null;
                    try (Response closeable = response) {
                        ResponseBody body = closeable.body();
                        if (closeable.isSuccessful() && body != null) {
                            result = parse(new JSONObject(body.string()));
                            if (!result.isEmpty()) writeCache(result);
                        }
                    } catch (Exception e) {
                        FileLog.e("ModelsCatalog", e);
                    }
                    finish(result == null || result.isEmpty() ? readCache(true) : result);
                }
            });
        } catch (RuntimeException e) {
            FileLog.e("ModelsCatalog", e);
            finish(readCache(true));
        }
    }

    private static void finish(Map<String, ModelInfo> result) {
        AndroidUtilities.runOnUIThread(() -> {
            boolean ok = result != null && !result.isEmpty();
            ArrayList<Utilities.Callback<Boolean>> callbacks;
            synchronized (ModelsCatalog.class) {
                if (ok) catalog = result;
                callbacks = waiting;
                waiting = null;
            }
            if (callbacks != null) for (Utilities.Callback<Boolean> callback : callbacks) {
                callback.run(ok);
            }
        });
    }

    private static File cacheFile() {
        return new File(ApplicationLoader.applicationContext.getCacheDir(), CACHE_FILE);
    }

    private static Map<String, ModelInfo> readCache(boolean allowStale) {
        try {
            File file = cacheFile();
            if (!file.isFile() || file.length() <= 0 || file.length() > 16L * 1024 * 1024) {
                return null;
            }
            if (!allowStale && System.currentTimeMillis() - file.lastModified() > CACHE_TTL) {
                return null;
            }
            byte[] data = new byte[(int) file.length()];
            try (FileInputStream input = new FileInputStream(file)) {
                int offset = 0;
                while (offset < data.length) {
                    int read = input.read(data, offset, data.length - offset);
                    if (read < 0) {
                        break;
                    }
                    offset += read;
                }
            }
            JSONArray items = new JSONArray(new String(data, StandardCharsets.UTF_8));
            HashMap<String, ModelInfo> parsed = new HashMap<>(items.length() * 2);
            for (int a = 0; a < items.length(); a++) {
                JSONArray item = items.optJSONArray(a);
                if (item == null || item.length() < 4) {
                    continue;
                }
                String id = item.optString(0, null);
                if (TextUtils.isEmpty(id)) {
                    continue;
                }
                parsed.put(normalize(item.optString(4, id)), new ModelInfo(id, item.optString(1, id), item.optBoolean(2, false), item.optLong(3, 0)));
            }
            return parsed.isEmpty() ? null : parsed;
        } catch (Exception e) {
            FileLog.e("ModelsCatalog", e);
            return null;
        }
    }

    private static void writeCache(Map<String, ModelInfo> parsed) {
        File file = cacheFile();
        File tmp = new File(file.getParentFile(), CACHE_FILE + ".tmp");
        try {
            JSONArray items = new JSONArray();
            for (Map.Entry<String, ModelInfo> entry : parsed.entrySet()) {
                ModelInfo info = entry.getValue();
                items.put(new JSONArray()
                        .put(info.getId())
                        .put(info.getName())
                        .put(info.isReasoning())
                        .put(info.getContext())
                        .put(entry.getKey()));
            }
            try (FileOutputStream output = new FileOutputStream(tmp)) {
                output.write(items.toString().getBytes(StandardCharsets.UTF_8));
            }
            if (!tmp.renameTo(file)) {
                tmp.delete();
            }
        } catch (Exception e) {
            FileLog.e("ModelsCatalog", e);
            tmp.delete();
        }
    }

    private static Map<String, ModelInfo> parse(JSONObject root) {
        HashMap<String, ModelInfo> parsed = new HashMap<>();
        for (Iterator<String> providers = root.keys(); providers.hasNext(); ) {
            String providerId = providers.next();
            JSONObject provider = root.optJSONObject(providerId);
            JSONObject models = provider == null ? null : provider.optJSONObject("models");
            if (models == null) {
                continue;
            }
            for (Iterator<String> ids = models.keys(); ids.hasNext(); ) {
                String id = ids.next();
                JSONObject model = models.optJSONObject(id);
                if (model == null || id.trim().isEmpty()) {
                    continue;
                }
                String name = model.isNull("name") ? id : model.optString("name", id);
                boolean reasoning = model.optBoolean("reasoning", false);
                JSONObject limit = model.optJSONObject("limit");
                long context = limit == null ? 0 : limit.optLong("context", 0);
                ModelInfo info = new ModelInfo(id, name, reasoning, context);
                parsed.put(normalize(id), info);
                parsed.putIfAbsent(normalize(providerId) + "/" + normalize(id), info);
            }
        }
        return parsed;
    }

    private static String normalize(String id) {
        return id.trim().toLowerCase(Locale.ROOT);
    }

    private static OkHttpClient client() {
        OkHttpClient client = httpClient;
        if (client == null) {
            synchronized (ModelsCatalog.class) {
                client = httpClient;
                if (client == null) {
                    client = HttpClient.INSTANCE.getInstance().newBuilder()
                            .callTimeout(60, TimeUnit.SECONDS)
                            .connectTimeout(20, TimeUnit.SECONDS)
                            .readTimeout(30, TimeUnit.SECONDS)
                            .build();
                    httpClient = client;
                }
            }
        }
        return client;
    }
}
