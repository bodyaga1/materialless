package app.exteraless.ai.data;

import android.text.TextUtils;

import java.io.Serializable;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

import app.exteraless.ai.AiConfig;

public class Service implements Serializable {

    public static final int REASONING_OFF = 0;
    public static final int REASONING_LOW = 1;
    public static final int REASONING_MEDIUM = 2;
    public static final int REASONING_HIGH = 3;

    private String id;
    private String name;
    private String url;
    private String model;
    private String key;
    private boolean reasoningEnabled;
    private Integer reasoningEffort;

    public Service(String id, String url, String model, String key) {
        this(id, url, model, key, false);
    }

    public Service(String id, String url, String model, String key, boolean reasoningEnabled) {
        this.id = id;
        this.url = url;
        this.model = model;
        this.key = key;
        this.reasoningEnabled = reasoningEnabled;
    }

    public Service(String url, String model, String key, boolean reasoningEnabled) {
        this(UUID.randomUUID().toString(), url, model, key, reasoningEnabled);
    }

    public boolean ensureId() {
        if (id != null && !id.isEmpty()) {
            return false;
        }
        id = UUID.randomUUID().toString();
        return true;
    }

    public String getId() {
        ensureId();
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDisplayName() {
        if (!TextUtils.isEmpty(name)) {
            return name;
        }
        Provider provider = Provider.matching(url);
        if (provider != null) {
            return provider.getTitle();
        }
        return getShortModel();
    }

    public Service copy() {
        Service copy = new Service(url, model, key, false);
        copy.setName(name);
        copy.setReasoningEffort(getReasoningEffort());
        return copy;
    }

    /** Freeze the configuration for dispatch without creating a new service identity. */
    public Service snapshot() {
        Service copy = copy();
        copy.setId(getId());
        return copy;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = normalizeUrl(url);
    }

    public static String normalizeUrl(String value) {
        if (value == null || value.trim().isEmpty()) return "";
        String candidate = value.trim();
        if (!candidate.contains("://")) candidate = "https://" + candidate;
        if (candidate.indexOf("://") != candidate.lastIndexOf("://")) return "";
        try {
            java.net.URI uri = new java.net.URI(candidate);
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (host == null || uri.getRawUserInfo() != null || uri.getRawQuery() != null
                    || uri.getRawFragment() != null || uri.getPort() > 65535) return "";
            if ("https".equalsIgnoreCase(scheme)) return uri.toASCIIString();
            // Plaintext is permitted only for explicitly typed local endpoints.
            if ("http".equalsIgnoreCase(scheme) && isLocalHost(host)) return uri.toASCIIString();
        } catch (java.net.URISyntaxException invalid) {
            // Do not repair malformed input into another host.
        }
        return "";
    }

    private static boolean isLocalHost(String host) {
        if ("localhost".equalsIgnoreCase(host) || "[::1]".equals(host) || "::1".equals(host)) return true;
        String[] parts = host.split("\\.", -1);
        if (parts.length != 4) return false;
        int[] octets = new int[4];
        try {
            for (int i = 0; i < 4; i++) {
                if (!parts[i].matches("0|[1-9][0-9]{0,2}")) return false;
                octets[i] = Integer.parseInt(parts[i]);
                if (octets[i] > 255) return false;
            }
        } catch (NumberFormatException invalid) {
            return false;
        }
        return octets[0] == 127 || octets[0] == 10 ||
                octets[0] == 192 && octets[1] == 168 ||
                octets[0] == 172 && octets[1] >= 16 && octets[1] <= 31;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public String getKey() {
        return key;
    }

    public void setKey(String key) {
        this.key = key;
    }

    public boolean isReasoningEnabled() {
        return getReasoningEffort() > 0;
    }

    public void setReasoningEnabled(boolean reasoningEnabled) {
        this.reasoningEnabled = reasoningEnabled;
        this.reasoningEffort = reasoningEnabled ? REASONING_MEDIUM : REASONING_OFF;
    }

    public int getReasoningEffort() {
        if (reasoningEffort == null) {
            return reasoningEnabled ? REASONING_MEDIUM : REASONING_OFF;
        }
        return Math.max(REASONING_OFF, Math.min(REASONING_HIGH, reasoningEffort));
    }

    public void setReasoningEffort(int effort) {
        this.reasoningEffort = Math.max(REASONING_OFF, Math.min(REASONING_HIGH, effort));
        this.reasoningEnabled = this.reasoningEffort > REASONING_OFF;
    }

    public String getShortModel() {
        if (model == null) {
            return "";
        }
        int end = model.length();
        while (end > 0 && model.charAt(end - 1) == '/') {
            end--;
        }
        if (end == 0) {
            return "";
        }
        int slash = model.lastIndexOf('/', end - 1);
        String tail = model.substring(slash + 1, end);
        int colon = tail.indexOf(':');
        return colon != -1 ? tail.substring(0, colon) : tail;
    }

    public int getLegacyHash() {
        return (url + model + key).hashCode();
    }

    public boolean isSelected() {
        String selectedId = AiConfig.getSelectedServiceId();
        if (!TextUtils.isEmpty(selectedId)) {
            return Objects.equals(selectedId, getId());
        }
        Service selected = AiConfig.getSelectedService();
        return selected != null && Objects.equals(selected.getId(), getId());
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (other == null || getClass() != other.getClass()) {
            return false;
        }
        Service service = (Service) other;
        return Objects.equals(url, service.url)
                && Objects.equals(model, service.model)
                && Objects.equals(key, service.key);
    }

    @Override
    public int hashCode() {
        return Objects.hash(url, model, key);
    }
}
