import java.util.*;

public class TranslationSettingsTest {
    static class ConfigItem {
        int value;
        boolean enabled;
        int Int() {return value;}
        boolean Bool() {return enabled;}
        void setConfigBool(boolean on) {enabled = on;}
    }
    static class NaConfig {
        static final NaConfig INSTANCE = new NaConfig();
        ConfigItem auto = new ConfigItem();
        ConfigItem getTelegramUIAutoTranslate() {return auto;}
    }
    static class NekoConfig {static final ConfigItem translationProvider = new ConfigItem();}
    static class Translator {static final int providerTelegram = 8;}
    static class UserConfig {
        static final UserConfig user = new UserConfig();
        boolean premium;
        static UserConfig getInstance(int account) {return user;}
        boolean isPremium() {return premium;}
    }
    static class R {
        static class raw {static int info;}
        static class string {static int LoginEmailResetPremiumRequiredTitle;}
    }
    static class BulletinFactory {
        static BulletinFactory of(Object o) {return new BulletinFactory();}
        BulletinFactory createSimpleBulletin(int icon, String title) {return this;}
        void show() {}
    }
    static class AndroidUtil {static void showInputError(Object cell) {}}
    static class ConfigCellTextCheck {Object cell = this;}
    static class AbstractConfigCell {}
    static class ConfigCellDivider extends AbstractConfigCell {}
    static class Rows {
        List<Object> rows = new ArrayList<>();
        // DIVIDER
    }
    static class Adapter {void notifyItemChanged(int position) {assert position >= 0;}}
    final Adapter listAdapter = new Adapter();
    final Rows cellGroup = new Rows();
    final Object translationProviderRow = new Object(), useTelegramUIAutoTranslateRow = new ConfigCellTextCheck();
    int currentAccount;
    String getString(int id) {return "";}
    void checkTranslationKeyRows() {}
    void showProviderSelectionPopup(Object view, ConfigItem config, Runnable chosen) {chosen.run();}
    // STATE
    TranslationSettingsTest() {
        cellGroup.rows.add(translationProviderRow);
        cellGroup.rows.add(useTelegramUIAutoTranslateRow);
        // INIT
    }
    void choose(int selected) {
        NekoConfig.translationProvider.value = selected;
        int position = 0;
        Object view = this;
        // PICKER
    }
    static class TextUtils {
        static boolean isEmpty(String value) {return value == null || value.isEmpty();}
        static boolean equals(String a, String b) {return Objects.equals(a, b);}
    }
    static class TL_aicompose {
        static class AiComposeTone {String title;}
        static class TL_aiComposeTone extends AiComposeTone {
            long id, access_hash;
            String prompt, slug;
            TL_aiComposeTone(long id, String prompt) {this.id = id; this.prompt = prompt;}
        }
        static class TL_aiComposeToneDefault extends AiComposeTone {String tone;}
        static class InputAiComposeTone {
            // TONES
        }
        static class inputAiComposeToneDefault extends InputAiComposeTone {String tone;}
        static class inputAiComposeToneSingleUse extends InputAiComposeTone {String custom_prompt;}
        static class inputAiComposeToneSlug extends InputAiComposeTone {String slug;}
        static class inputAiComposeToneID extends InputAiComposeTone {long id, access_hash;}
    }
    static class PromptTone extends TL_aicompose.AiComposeTone {}
    static class TLRPC {
        static class TL_messages_composeMessageWithAI {
            String translate_to_lang;
            TL_aicompose.InputAiComposeTone tone;
            boolean emojify, proofread;
        }
    }
    static class TranslateController {static final String UNKNOWN_LANGUAGE = "und";}
    static final String KEEP_FORMAT = "";
    static final int TAB_TRANSLATE = 0, TAB_STYLE = 1, TAB_FIX = 2;
    String to_lang = "fr", translateTone = "neutral", promptText;
    boolean emojify;
    String normalizeLanguage(String language) {return language;}
    final TL_aicompose.AiComposeTone translateToneObj = new TL_aicompose.TL_aiComposeTone(1, "translation-specific");
    final TranslationSettingsTest styleTabs = this;
    TL_aicompose.AiComposeTone getSelectedTone() {return new TL_aicompose.TL_aiComposeTone(2, "rewrite-specific");}
    // REQUEST
    // PROMPT
    String prompt(int tab) {
        var req = buildRequest(tab);
        return buildComposeTask(req, /* SELECTED */, "en");
    }
    public static void main(String[] args) {
        ConfigItem auto = NaConfig.INSTANCE.auto;
        auto.enabled = args[0].equals("disable");
        TranslationSettingsTest test = new TranslationSettingsTest();
        switch (args[0]) {
            case "divider":
                Rows group = new Rows();
                AbstractConfigCell row = new AbstractConfigCell();
                group.rows.add(row);
                assert !group.needSetDivider(row);
                group.rows.add(new AbstractConfigCell());
                assert group.needSetDivider(row);
                group.rows.set(1, new ConfigCellDivider());
                assert !group.needSetDivider(row);
                group.rows.clear();
                assert !group.needSetDivider(row);
                group.rows.add(new AbstractConfigCell());
                assert !group.needSetDivider(row);
                break;
            case "enable", "disable":
                auto.enabled = !auto.enabled;
                test.choose(3);
                assert auto.enabled == args[0].equals("enable");
                break;
            case "temporary-off":
                auto.enabled = true;
                test.choose(8);
                assert !auto.enabled;
                test.choose(8);
                test.choose(1);
                assert auto.enabled;
                break;
            case "premium":
                UserConfig.user.premium = true;
                auto.enabled = true;
                test.choose(8);
                assert auto.enabled;
                break;
            case "translate-tone":
                String prompt = test.prompt(TAB_TRANSLATE);
                assert prompt.contains("translation-specific") && !prompt.contains("rewrite-specific") : prompt;
                break;
            case "style-tone":
                assert test.prompt(TAB_STYLE).contains("rewrite-specific");
                break;
            case "unrelated-tone":
                var req = test.buildRequest(TAB_TRANSLATE);
                assert !buildComposeTask(req, test.getSelectedTone(), "en").contains("rewrite-specific");
                break;
            default: throw new AssertionError(args[0]);
        }
    }
}
