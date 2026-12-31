import java.util.*;
import java.util.function.Consumer;
import android.content.Context;
import android.text.TextUtils;
import app.exteraless.ai.*;
import app.exteraless.ai.data.*;
import app.exteraless.ai.network.GenerationCallback;

class FragmentStub {
    boolean isFinished;
    boolean isFinishing() { return false; }
    public void onFragmentDestroy() {isFinished = true;}
}

public class AiSettingsTest extends FragmentStub {
    static class Client {
        GenerationCallback callback;
        String running, cancelled;
        Role roleOverride;
        // CLIENT_ROLE
        static class Builder {
            Builder serviceOverride(Service service) {return this;}
            Client build() {return new Client();}
        }
        void generate(String id, List<Message> messages, GenerationCallback result) {
            running = id;
            callback = result;
        }
        void cancel(String id) {cancelled = id;}
    }
    static class TextSettingsCell {
        boolean loading;
        void setDrawLoading(boolean on, int size, boolean animated) {loading = on;}
        void setTextColor(int color) {}
        void setTextValueColor(int color) {}
        void setTextAndValue(String name, CharSequence value, boolean divider) {}
        void setText(String name, boolean divider) {}
    }
    static class Theme {
        static int key_windowBackgroundWhiteBlackText, key_windowBackgroundWhiteValueText,
                key_windowBackgroundWhiteBlueText, key_text_RedRegular, key_windowBackgroundWhiteGreenText;
    }
    static class R {
        static class string {
            static int OEAiNotConfigured, OEAiTestOk=1, OEAiFailed=2, OEAiProvider, OEAiUrl, OEAiModel,
                    OEAiReasoning, OEAiKey, OEAiGetKey, OEAiPresets, OEAiTest, OEAiRole, OEAiClearHistory,
                    OEAiPresetName, OEAiPresetSave, OEAiRoleAssistant, OEAiRoleSummarizer, OEAiRoleProofreader, Cancel;
        }
    }
    static class BulletinFactory {
        static BulletinFactory of(Object o) {return new BulletinFactory();}
        BulletinFactory createErrorBulletin(String text) {throw new AssertionError(text);}
        void show() {}
    }
    static class LinearLayout {
        static int VERTICAL;
        LinearLayout(Context c) {}
        void setOrientation(int v) {}
        void addView(Object row, Object params) {}
    }
    static class LayoutHelper {
        static int MATCH_PARENT;
        static Object createLinear(int w, int h) {return null;}
    }
    static class AlertDialog {
        void dismiss() {}
        static class Builder {
            Builder(Context c, Object provider) {}
            void setTitle(String title) {}
            void makeCustomMaxHeight() {}
            void setView(Object view) {}
            void setNegativeButton(String title, Object what) {}
            AlertDialog create() {return new AlertDialog();}
        }
    }
    static class InputType {static int TYPE_CLASS_TEXT;}
    final List<Consumer<Object>> presets = new ArrayList<>();
    Object optionRow(Context c, String name, String desc, String icon, boolean selected,
                     Consumer<Object> click, Consumer<Object> remove) {
        presets.add(click);
        return null;
    }
    Context getParentActivity() {return new Context();}
    Object resourcesProvider;
    Object scrollable(Context c, Object list) {return list;}
    void showDialog(AlertDialog dialog) {}
    String presetName = "copy";
    void showInput(String label, String current, int type, Consumer<String> submit) {
        if (presetName != null) submit.accept(presetName);
    }
    String getString(int id) {return "string" + id;}
    int getThemedColor(int id) {return id;}
    String describe(Service s) {return s.getShortModel();}
    String masked(String key) {return "";}
    String reasoningTitle() {return "";}
    String providerTitle() {return "";}
    String modelTitle() {return service().getModel();}
    static final int TYPE_SETTINGS = 1;
    int providerRow=1, urlRow=2, modelRow=3, reasoningRow=4, keyRow=5, getKeyRow=6, presetsRow=7,
            testRow=8, roleRow=9, clearHistoryRow=10;
    int notifications;
    Client testClient;
    String testRequestId;
    boolean testFailed;
    CharSequence testStatus;
    void notifyRow(int row) {notifications++;}
    void rebuildRowsAndNotify() {notifications++;}
    // SETTINGS
    static class AiModelPicker {
        static Consumer<String> pick;
        static void show(Context context, Object provider, String model, Consumer<String> callback) {pick = callback;}
    }
    void openPicker(int position) {
        // PICK_MODEL
    }
    // COMPAT_UPDATE
    void bind(TextSettingsCell item, int position) {
        var holder = new Object() {final Object itemView = item;};
        switch (TYPE_SETTINGS) {
            // BIND
        }
    }

    private void run(String scenario) {
        Service a = new Service("a", "https://a.example", "one", "a");
        Service b = new Service("b", "https://b.example", "two", "b");
        Service c = new Service("c", "https://c.example", "three", "c");
        Role writer = new Role("Writer", "original");
        Role reader = new Role("Reader", "other");
        if (scenario.equals("default-edit")) {
            Service first = service();
            first.setKey("edited");
            store(first);
            AiController.removeService(first);
            assert !AiController.canUseAI() : "Removed settings leaked into the default";
            assert service().getKey() == null && service().getId().equals("default");
            assert service().getUrl().equals(AiConfig.DEFAULT_SERVICE.getUrl());
            Service plugin = AiController.getSelected();
            plugin.setModel("unsaved");
            assert !service().getModel().equals("unsaved");
            return;
        }
        for (Service preset : List.of(a, b, c)) AiController.saveService(preset);
        assert AiController.addRole(writer) && AiController.addRole(reader);
        AiConfig.setSelectedAiRole(writer);
        switch (scenario) {
            case "pick-model": case "pick-switch": case "pick-edit": case "pick-destroy": case "pick-removed":
                openPicker(modelRow);
                if (scenario.equals("pick-switch")) store(b);
                if (scenario.equals("pick-edit")) { c.setUrl("https://another.example"); store(c); }
                if (scenario.equals("pick-removed")) AiController.removeService(c);
                if (scenario.equals("pick-destroy")) onFragmentDestroy();
                Service beforePick = service();
                AiModelPicker.pick.accept("new-model");
                if (scenario.equals("pick-model")) assert service().getModel().equals("new-model");
                else assert service().equals(beforePick) && service().getId().equals(beforePick.getId());
                break;
            case "remove-inactive":
                AiController.removeService(b);
                assert c.isSelected() && service().equals(c) && AiConfig.getServices().equals(List.of(a, c));
                break;
            case "remove-active":
                AiController.removeService(c);
                assert a.isSelected() && service().equals(a);
                break;
            case "legacy-selection":
                AiConfig.setSelectedServiceId(null);
                AiController.removeService(b);
                assert service().equals(c);
                break;
            case "remove-missing":
                AiController.removeService(c.copy());
                assert service().equals(c) && AiConfig.getServices().size() == 3;
                break;
            case "null-entries":
                AiConfig.getPreferences().edit()
                        .putString("services", "[null,{\"id\":\"c\",\"url\":\"https://c.example\",\"model\":\"three\",\"key\":\"c\"}]")
                        .putString("roles", "[null,{\"name\":\"Writer\",\"prompt\":\"original\"}]")
                        .putString("history", "[null,{\"role\":\"user\",\"content\":\"hi\"}]").apply();
                assert service().equals(c) && AiConfig.getServices().size() == 1;
                assert AiController.getSelectedRole().equals(writer);
                assert AiConfig.getConversationHistory().equals(List.of(new Message("user", "hi")));
                break;
            case "model":
                for (String value : Arrays.asList(null, "", "/", "///", "vendor/model:v1/")) {
                    a.setModel(value);
                    assert a.getShortModel().equals(value != null && value.startsWith("vendor") ? "model" : "");
                }
                break;
            case "message":
                Message user = new Message("user", "same");
                Message reply = new Message("assistant", "same");
                assert !user.equals(reply) && !reply.equals(user);
                assert new HashSet<>(List.of(user, reply)).contains(new Message("user", "same"));
                break;
            case "reserved-name":
                for (Suggestions suggestion : Suggestions.values()) {
                    assert !AiController.addRole(new Role(suggestion.getRole().getName(), "duplicate"));
                }
                break;
            case "legacy-role":
                Role custom = new Role("Assistant", "old prompt").setEmojiId(42);
                Role taken = new Role("Assistant (2)", "existing");
                AiConfig.saveRoles(new ArrayList<>(List.of(custom, taken)));
                AiConfig.setSelectedAiRole(custom);
                Role actual = new Client().role();
                assert actual.getPrompt().equals("old prompt") && actual.getEmojiId() == 42;
                assert AiController.getSelectedRole().getPrompt().equals(actual.getPrompt());
                List<Role> roles = AiController.getAllRoles();
                assert roles.size() == Suggestions.values().length + 2;
                assert AiConfig.getSelectedRole().equals("Assistant (3)");
                assert roles.size() == new HashSet<>(roles).size() && roles.contains(taken);
                assert AiConfig.getRoles().size() == 2;
                assert AiConfig.getRoles().get(0).getName().equals("Assistant (3)");
                assert AiController.getSelectedRole().getPrompt().equals("old prompt");
                AiConfig.setSelectedAiRole(Suggestions.ASSISTANT.getRole());
                assert new Client().role().isSuggestion();
                assert AiConfig.getRoles().contains(actual);
                break;
            case "rename-conflict":
                assert !updateRole(writer, reader);
                assert AiConfig.getRoles().equals(List.of(writer, reader)) && writer.isSelected();
                break;
            case "rename-suggested":
                assert !updateRole(writer, Suggestions.ASSISTANT.getRole());
                assert AiConfig.getRoles().equals(List.of(writer, reader)) && writer.isSelected();
                break;
            case "rename-selected":
                Role editor = new Role("Editor", "new");
                assert updateRole(writer, editor);
                assert AiConfig.getRoles().equals(List.of(editor, reader)) && editor.isSelected();
                break;
            case "edit-same-name":
                assert updateRole(writer, new Role("Writer", "updated"));
                assert writer.isSelected() && new Client().role().getPrompt().equals("updated");
                break;
            case "missing-role":
                assert !updateRole(new Role("gone", "old"), new Role("new", "new"));
                assert AiConfig.getRoles().equals(List.of(writer, reader));
                break;
            case "recycle":
                TextSettingsCell cell = new TextSettingsCell();
                testConnection();
                bind(cell, testRow);
                assert cell.loading;
                bind(cell, modelRow);
                assert !cell.loading : "A recycled model row is still loading";
                break;
            case "cancel-duplicate":
                testConnection();
                Client pending = testClient;
                presetName = null;
                savePresetAs();
                assert pending.cancelled == null && pending.running.equals(testRequestId);
                pending.callback.onResponse("ok");
                assert testStatus.equals(getString(R.string.OEAiTestOk));
                break;
            case "finish":
                testConnection();
                Client active = testClient;
                testConnection();
                assert active == testClient;
                active.callback.onError(503, "failed");
                assert testFailed && testStatus.toString().endsWith("503") && testRequestId == null;
                testConnection();
                testClient.callback.onResponse("ok");
                assert !testFailed && testStatus.equals(getString(R.string.OEAiTestOk));
                break;
            default:
                testConnection();
                Client old = testClient;
                switch (scenario) {
                    case "store": store(b); break;
                    case "switch": showPresets(); presets.get(0).accept(null); break;
                    case "duplicate": savePresetAs(); break;
                    case "destroy": onFragmentDestroy(); break;
                    default: throw new IllegalArgumentException(scenario);
                }
                assert old.running.equals(old.cancelled) && testRequestId == null : "Old test still running";
                int before = notifications;
                old.callback.onResponse("late");
                assert testStatus == null && notifications == before;
                if (!scenario.equals("destroy")) {
                    testConnection();
                    Client current = testClient;
                    old.callback.onError(500, "old");
                    assert current.running.equals(testRequestId) && !testFailed && testStatus == null;
                    current.callback.onResponse("ok");
                    assert testStatus.equals(getString(R.string.OEAiTestOk));
                }
        }
    }
    public static void main(String[] args) {new AiSettingsTest().run(args[0]);}
}
