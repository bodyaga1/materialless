package tw.nekomimi.nekogram.helpers;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import org.telegram.messenger.AccountInstance;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_bots;

import java.util.HashMap;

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

    private void invokeWebViewCustomMethod(String method, String data, Utilities.Callback2<String, String> callback) {
        final long expectedUser = getUserConfig().getClientUserId();
        invokeWebViewCustomMethod(method, data, true, expectedUser, callback);
    }

    private boolean matchesCloudUser(long expectedUser) {
        return expectedUser > 0 && getUserConfig().isClientActivated()
                && getUserConfig().getClientUserId() == expectedUser;
    }

    private void invokeWebViewCustomMethod(String method, String data, boolean searchUser, long expectedUser, Utilities.Callback2<String, String> callback) {
        if (!matchesCloudUser(expectedUser)) {
            if (callback != null) callback.run(null, "ACCOUNT_CHANGED");
            return;
        }
        TLRPC.User user = getMessagesController().getUser(WEBVIEW_BOT_ID);
        if (user == null) {
            if (searchUser) {
                getUserHelper().resolveUser(WEBVIEW_BOT, WEBVIEW_BOT_ID, arg -> invokeWebViewCustomMethod(method, data, false, expectedUser, callback));
            } else {
                if (callback != null) callback.run(null, "USER_NOT_FOUND");
            }
            return;
        }
        TL_bots.invokeWebViewCustomMethod req = new TL_bots.invokeWebViewCustomMethod();
        req.bot = getMessagesController().getInputUser(user);
        req.custom_method = method;
        req.params = new TLRPC.TL_dataJSON();
        req.params.data = data;
        getConnectionsManager().sendRequest(req, (res, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (callback != null) {
                if (!matchesCloudUser(expectedUser)) {
                    callback.run(null, "ACCOUNT_CHANGED");
                } else if (error != null) {
                    callback.run(null, error.text);
                } else if (res instanceof TLRPC.TL_dataJSON) {
                    callback.run(((TLRPC.TL_dataJSON) res).data, null);
                } else {
                    callback.run(null, "EMPTY_RESPONSE");
                }
            }
        }));
    }

    public void setItem(String key, String value, Utilities.Callback2<String, String> callback) {
        HashMap<String, String> map = new HashMap<>();
        map.put("key", key);
        map.put("value", value);
        invokeWebViewCustomMethod("saveStorageValue", gson.toJson(map), callback);
    }

    public void getItem(String key, Utilities.Callback2<String, String> callback) {
        getItems(new String[]{key}, (res, error) -> {
            if (error == null) {
                callback.run(res != null ? res.get(key) : null, res == null ? "EMPTY_RESPONSE" : null);
            } else {
                callback.run(null, error);
            }
        });
    }

    public void getItems(String[] keys, Utilities.Callback2<HashMap<String, String>, String> callback) {
        HashMap<String, String[]> map = new HashMap<>();
        map.put("keys", keys);
        invokeWebViewCustomMethod("getStorageValues", gson.toJson(map), (res, error) -> {
            if (error != null) { callback.run(null, error); return; }
            HashMap<String, String> values = new HashMap<>();
            try {
                JsonElement parsed = JsonParser.parseString(res);
                if (!parsed.isJsonObject()) throw new IllegalArgumentException("Expected object");
                for (java.util.Map.Entry<String, JsonElement> entry : parsed.getAsJsonObject().entrySet()) {
                    JsonElement value = entry.getValue();
                    if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString())
                        throw new IllegalArgumentException("Expected string");
                    values.put(entry.getKey(), value.getAsString());
                }
            } catch (RuntimeException invalid) {
                callback.run(null, "INVALID_RESPONSE");
                return;
            }
            callback.run(values, null);
        });
    }

    public void removeItem(String key, Utilities.Callback2<String, String> callback) {
        removeItems(new String[]{key}, callback);
    }

    public void removeItems(String[] keys, Utilities.Callback2<String, String> callback) {
        HashMap<String, String[]> map = new HashMap<>();
        map.put("keys", keys);
        invokeWebViewCustomMethod("deleteStorageValues", gson.toJson(map), callback);
    }

    public void getKeys(Utilities.Callback2<String[], String> callback) {
        invokeWebViewCustomMethod("getStorageKeys", "{}", (res, error) -> {
            if (error != null) { callback.run(null, error); return; }
            String[] values;
            try {
                JsonElement parsed = JsonParser.parseString(res);
                if (!parsed.isJsonArray()) throw new IllegalArgumentException("Expected array");
                values = new String[parsed.getAsJsonArray().size()];
                for (int i = 0; i < values.length; i++) {
                    JsonElement value = parsed.getAsJsonArray().get(i);
                    if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString())
                        throw new IllegalArgumentException("Expected string");
                    values[i] = value.getAsString();
                }
            } catch (RuntimeException invalid) {
                callback.run(null, "INVALID_RESPONSE");
                return;
            }
            callback.run(values, null);
        });
    }
}
