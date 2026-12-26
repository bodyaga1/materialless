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

    private void invokeWebViewCustomMethod(String method, String data, boolean searchUser, BooleanSupplier isCurrent, Utilities.Callback2<String, String> callback) {
        if (!isCurrent.getAsBoolean()) {
            callback.run(null, "ACCOUNT_CHANGED");
            return;
        }
        TLRPC.User user = getMessagesController().getUser(WEBVIEW_BOT_ID);
        if (user == null) {
            if (searchUser) {
                getUserHelper().resolveUser(WEBVIEW_BOT, WEBVIEW_BOT_ID, arg -> invokeWebViewCustomMethod(method, data, false, isCurrent, callback));
            } else {
                callback.run(null, "USER_NOT_FOUND");
            }
            return;
        }
        TL_bots.invokeWebViewCustomMethod req = new TL_bots.invokeWebViewCustomMethod();
        req.bot = getMessagesController().getInputUser(user);
        req.custom_method = method;
        req.params = new TLRPC.TL_dataJSON();
        req.params.data = data;
        getConnectionsManager().sendRequest(req, (res, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (!isCurrent.getAsBoolean()) {
                callback.run(null, "ACCOUNT_CHANGED");
            } else if (error != null) {
                callback.run(null, error.text == null ? "REQUEST_FAILED" : error.text);
            } else if (res instanceof TLRPC.TL_dataJSON && ((TLRPC.TL_dataJSON) res).data != null) {
                callback.run(((TLRPC.TL_dataJSON) res).data, null);
            } else {
                callback.run(null, "EMPTY_RESPONSE");
            }
        }));
    }

    void setItem(BooleanSupplier isCurrent, String key, String value, Utilities.Callback2<String, String> callback) {
        HashMap<String, String> map = new HashMap<>();
        map.put("key", key);
        map.put("value", value);
        invokeWebViewCustomMethod("saveStorageValue", gson.toJson(map), true, isCurrent, callback);
    }

    void getItem(BooleanSupplier isCurrent, String key, Utilities.Callback2<String, String> callback) {
        getItems(isCurrent, new String[]{key}, (res, error) -> {
            if (error == null) {
                callback.run(res != null ? res.get(key) : null, res == null ? "EMPTY_RESPONSE" : null);
            } else {
                callback.run(null, error);
            }
        });
    }

    void getItems(BooleanSupplier isCurrent, String[] keys, Utilities.Callback2<HashMap<String, String>, String> callback) {
        HashMap<String, String[]> map = new HashMap<>();
        map.put("keys", keys);
        invokeWebViewCustomMethod("getStorageValues", gson.toJson(map), true, isCurrent, (res, error) -> {
            if (error != null) { callback.run(null, error); return; }
            HashMap<String, String> values;
            try {
                values = readValues(res, keys);
            } catch (IOException | RuntimeException invalid) {
                callback.run(null, "INVALID_RESPONSE");
                return;
            }
            callback.run(values, null);
        });
    }

    void removeItems(BooleanSupplier isCurrent, String[] keys, Utilities.Callback2<String, String> callback) {
        HashMap<String, String[]> map = new HashMap<>();
        map.put("keys", keys);
        invokeWebViewCustomMethod("deleteStorageValues", gson.toJson(map), true, isCurrent, callback);
    }

    void getKeys(BooleanSupplier isCurrent, Utilities.Callback2<String[], String> callback) {
        invokeWebViewCustomMethod("getStorageKeys", "{}", true, isCurrent, (res, error) -> {
            if (error != null) { callback.run(null, error); return; }
            String[] values;
            try {
                values = readKeys(res);
            } catch (IOException | RuntimeException invalid) {
                callback.run(null, "INVALID_RESPONSE");
                return;
            }
            callback.run(values, null);
        });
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
