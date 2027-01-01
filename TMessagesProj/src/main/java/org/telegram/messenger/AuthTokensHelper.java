package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;



import org.telegram.tgnet.SerializedData;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;

public class AuthTokensHelper {
    private static final int MAX_TOKENS = 20;
    private static final int MAX_TOKEN_HEX_LENGTH = 2 * 1024 * 1024;

    private static int boundedCount(SharedPreferences preferences) {
        try {
            return Math.min(MAX_TOKENS, Math.max(0, preferences.getInt("count", 0)));
        } catch (ClassCastException invalid) {
            return 0;
        }
    }

    private static SerializedData readToken(SharedPreferences preferences, String key) {
        String value = preferences.getString(key, "");
        if (value.length() < 8 || value.length() > MAX_TOKEN_HEX_LENGTH || (value.length() & 1) != 0) {
            throw new IllegalArgumentException("Invalid stored auth token");
        }
        return new SerializedData(Utilities.hexToBytes(value));
    }

    public static ArrayList<TLRPC.TL_auth_loggedOut> getSavedLogOutTokens() {
        SharedPreferences preferences = ApplicationLoader.applicationContext.getSharedPreferences("saved_tokens", Context.MODE_PRIVATE);
        int count = boundedCount(preferences);

        if (count == 0) {
            return null;
        }

        ArrayList<TLRPC.TL_auth_loggedOut> tokens = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            try {
                SerializedData serializedData = readToken(preferences, "log_out_token_" + i);
                TLRPC.TL_auth_loggedOut token = TLRPC.TL_auth_loggedOut.TLdeserialize(serializedData, serializedData.readInt32(true), true);
                if (token != null && token.future_auth_token != null && token.future_auth_token.length > 0) {
                    tokens.add(token);
                }
            } catch (Exception invalid) {
                // A stale/corrupt backup cannot prevent authentication.
            }
        }

        return tokens;
    }

    public static synchronized void saveLogOutTokens(ArrayList<TLRPC.TL_auth_loggedOut> tokens) {
        SharedPreferences preferences = ApplicationLoader.applicationContext.getSharedPreferences("saved_tokens", Context.MODE_PRIVATE);
        ArrayList<TLRPC.TL_auth_loggedOut> activeTokens = new ArrayList<>();
        SharedPreferences.Editor editor = preferences.edit().clear();
        for (int i = 0; i < Math.min(MAX_TOKENS, tokens.size()); i++) {
            activeTokens.add(tokens.get(i));
        }
        if (activeTokens.size() > 0) {
            editor.putInt("count", activeTokens.size());
            for (int i = 0; i < activeTokens.size(); i++) {
                SerializedData data = new SerializedData(activeTokens.get(i).getObjectSize());
                activeTokens.get(i).serializeToStream(data);
                editor.putString("log_out_token_" + i, Utilities.bytesToHex(data.toByteArray()));
            }
        }
        editor.apply();
    }

    public static ArrayList<TLRPC.TL_auth_authorization> getSavedLogInTokens() {
        SharedPreferences preferences = ApplicationLoader.applicationContext.getSharedPreferences("saved_tokens_login", Context.MODE_PRIVATE);
        int count = boundedCount(preferences);

        if (count == 0) {
            return null;
        }

        ArrayList<TLRPC.TL_auth_authorization> tokens = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            try {
                SerializedData serializedData = readToken(preferences, "log_in_token_" + i);
                TLRPC.auth_Authorization token = TLRPC.auth_Authorization.TLdeserialize(serializedData, serializedData.readInt32(true), true);
                if (token instanceof TLRPC.TL_auth_authorization && ((TLRPC.TL_auth_authorization) token).future_auth_token != null) {
                    tokens.add((TLRPC.TL_auth_authorization) token);
                }
            } catch (Exception invalid) {
                // Never log stored authentication data.
            }
        }

        return tokens;
    }

    public static synchronized void saveLogInToken(TLRPC.TL_auth_authorization token) {
        if (token == null || token.future_auth_token == null || token.future_auth_token.length == 0) return;
        ArrayList<TLRPC.TL_auth_authorization> tokens = getSavedLogInTokens();
        if (tokens == null) {
            tokens = new ArrayList<>();
        }
        tokens.add(0, token);
        saveLogInTokens(tokens);
    }

    private static void saveLogInTokens(ArrayList<TLRPC.TL_auth_authorization> tokens) {
        SharedPreferences preferences = ApplicationLoader.applicationContext.getSharedPreferences("saved_tokens_login", Context.MODE_PRIVATE);
        ArrayList<TLRPC.TL_auth_authorization> activeTokens = new ArrayList<>();
        SharedPreferences.Editor editor = preferences.edit().clear();
        for (int i = 0; i < Math.min(MAX_TOKENS, tokens.size()); i++) {
            activeTokens.add(tokens.get(i));
        }
        if (activeTokens.size() > 0) {
            editor.putInt("count", activeTokens.size());
            for (int i = 0; i < activeTokens.size(); i++) {
                SerializedData data = new SerializedData(activeTokens.get(i).getObjectSize());
                activeTokens.get(i).serializeToStream(data);
                editor.putString("log_in_token_" + i, Utilities.bytesToHex(data.toByteArray()));
            }
        }
        editor.apply();
        BackupAgent.requestBackup();
    }

    public static synchronized void addLogOutToken(TLRPC.TL_auth_loggedOut response) {
        if (response == null || response.future_auth_token == null || response.future_auth_token.length == 0) return;
        ArrayList<TLRPC.TL_auth_loggedOut> tokens = getSavedLogOutTokens();
        if (tokens == null) tokens = new ArrayList<>();
        tokens.add(0, response);
        saveLogOutTokens(tokens);
        BackupAgent.requestBackup();
    }

    public static synchronized void clearLogInTokens() {
        ApplicationLoader.applicationContext.getSharedPreferences("saved_tokens_login", Context.MODE_PRIVATE).edit().clear().apply();
        ApplicationLoader.applicationContext.getSharedPreferences("saved_tokens", Context.MODE_PRIVATE).edit().clear().apply();
        BackupAgent.requestBackup();
    }
}
