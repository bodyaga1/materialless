import java.util.*;
import java.util.function.Consumer;

class BottomSheet {
    boolean dismissed;
    void dismiss() {dismissed = true;}
    boolean isDismissed() {return dismissed;}
    public void dismissInternal() {dismiss();}
}
public class TranslateSheetTest extends BottomSheet {
    static class Utilities {interface Callback2<A, B> {void run(A a, B b);}}
    static class TL_iv {static class RichMessage {}}
    static class TLRPC {
        static class TL_error {String text;}
        static class MessageEntity {}
        static class TL_textWithEntities {
            String text;
            ArrayList<MessageEntity> entities;
            TL_textWithEntities() {}
            TL_textWithEntities(String text) {this.text = text;}
        }
        static class TL_messages_translateText {
            int flags;
            Object peer;
            ArrayList<Integer> id = new ArrayList<>();
            ArrayList<TL_textWithEntities> text = new ArrayList<>();
            String to_lang;
        }
        static class TL_messages_translateRichMessage extends TL_messages_translateText {}
        static class TL_messages_summarizeText extends TL_messages_translateText {int id;}
        static class TL_messages_translatedRichMessage {List<TL_iv.RichMessage> result = List.of(new TL_iv.RichMessage());}
        static class TL_messages_translateResult {List<TL_textWithEntities> result = List.of(new TL_textWithEntities("telegram"));}
    }
    static class ConnectionsManager {
        static final ConnectionsManager instance = new ConnectionsManager();
        static ConnectionsManager getInstance(int account) {return instance;}
        final List<Utilities.Callback2<Object, TLRPC.TL_error>> callbacks = new ArrayList<>();
        final List<Object> requests = new ArrayList<>();
        int sendRequest(Object req, Utilities.Callback2<Object, TLRPC.TL_error> cb) {
            requests.add(req);
            callbacks.add(cb);
            return callbacks.size();
        }
        int sendRequestTyped(Object req, Consumer<Runnable> ui, Utilities.Callback2<TLRPC.TL_textWithEntities, TLRPC.TL_error> cb) {
            return sendRequest(req, (res, err) -> ui.accept(() -> cb.run((TLRPC.TL_textWithEntities) res, err)));
        }
        void cancelRequest(int id, boolean notify) {}
    }
    static class TelegramAiReplacement {
        static boolean enabled;
        static boolean replacesSummaries(int account) {return enabled;}
        static final List<Consumer<TLRPC.TL_textWithEntities>> success = new ArrayList<>();
        static final List<Utilities.Callback2<Integer, String>> failure = new ArrayList<>();
        static Runnable translate(String text, String lang, Consumer<TLRPC.TL_textWithEntities> ok, Utilities.Callback2<Integer, String> fail) {
            success.add(ok);
            failure.add(fail);
            return () -> {};
        }
    }
    static class AiController {static void showErrorBulletin(Object... args) {errors++;}}
    static class LaunchActivity {static Object getSafeLastFragment() {return null;}}
    static class Translator {static final int providerTelegram = 8;}
    static class TranslatorUtils {
        interface TranslateCallback {void onSuccess(TLRPC.TL_textWithEntities result); void onFailed();}
        static TranslateCallback pending;
        static int selected;
        static void translate(CharSequence text, String lang, ArrayList<TLRPC.MessageEntity> entities, int provider, TranslateCallback cb) {
            selected = provider;
            pending = cb;
        }
    }
    static class NekoConfig {
        static final NekoConfig translationProvider = new NekoConfig();
        int value = 1;
        void setConfigInt(int id) {value = id;}
    }
    static class NekoTranslatorSettingsActivity {static String getProviderName(int provider) {return "#" + provider;}}
    static class UserConfig {static UserConfig getInstance(int id) {return new UserConfig();} boolean isPremium() {return true;}}
    static class MessagesController {
        static final MessagesController instance = new MessagesController();
        static MessagesController getInstance(int account) {return instance;}
        static class AppGlobalConfig {
            final ConfigString translationsManualEnabled = new ConfigString();
        }
        static class ConfigString { String value = "enabled"; String get() { return value; } }
        final AppGlobalConfig config = new AppGlobalConfig();
    }
    static class AndroidUtilities {
        static final Queue<Runnable> ui = new ArrayDeque<>();
        static void runOnUIThread(Runnable callback) {ui.add(callback);}
        static void drain() {while (!ui.isEmpty()) ui.remove().run();}
    }
    static class FrameLayout {}
    static class Widget {
        CharSequence value;
        void setText(CharSequence value) {this.value = value;}
        void set(TL_iv.RichMessage message) {value = "rich";}
    }
    static class Header {Widget toLanguageTextView = new Widget(), titleTextView = new Widget();}
    static class Adapter {Object mMainView; void updateMainView(Object view) {mMainView = view;}}
    static class NotificationCenter {
        static int showBulletin;
        static NotificationCenter getGlobalInstance() {return new NotificationCenter();}
        void postNotificationName(Object... args) {errors++;}
    }
    static class Bulletin {static int TYPE_ERROR;}
    static class BulletinFactory {
        static BulletinFactory of(Object... args) {return new BulletinFactory();}
        BulletinFactory createErrorBulletin(String message) {return this;}
        void show() {errors++;}
    }
    static class LocaleController {static String getString(int key) {return "error";}}
    static class R {static class string {static int TranslationFailedAlert1, TranslationFailedAlert2;}}
    static class SpannableStringBuilder {static CharSequence valueOf(String value) {return value;}}
    static class MessageObject {static void addEntitiesToText(Object... args) {}}
    static String normalizeLanguage(String value) {return value;}
    static String languageName(String code) {return code;}
    static CharSequence preprocessText(CharSequence text) {return text;}
    static TLRPC.TL_textWithEntities preprocess(Object source, TLRPC.TL_textWithEntities text) {return text;}
    Utilities.Callback2<String, Boolean> alternative;
    void alternativeTranslate(String text, String from, String to, Utilities.Callback2<String, Boolean> cb) {alternative = cb;}
    static int errors;
    int providerRequest, currentAccount, reqMessageId, sheetProvider = 1;
    boolean reqSum, nekoProviders = true, firstTranslation = true, protectedContent;
    Integer reqId;
    Runnable aiReplacementCancel;
    String reqText = "source", toLanguage = "fr", fromLanguage = "en", prevToLanguage;
    Object reqPeer = new Object(), resourcesProvider, containerView = new FrameLayout(), textViewContainer = new Object();
    ArrayList<TLRPC.MessageEntity> reqMessageEntities;
    TL_iv.RichMessage reqRichMessage;
    Widget loadingTextView = new Widget(), richLoadingPreviewView = new Widget(), richPreviewView = new Widget(), textView = new Widget();
    Header headerView = new Header();
    Adapter adapter = new Adapter();
    // REQUESTS

    void run(String scenario) {
        var network = ConnectionsManager.instance.callbacks;
        switch (scenario) {
            case "provider-telegram":
                translate();
                onProviderSelected(8);
                TranslatorUtils.pending.onFailed();
                TranslatorUtils.pending.onSuccess(new TLRPC.TL_textWithEntities("old"));
                assert textView.value == null && reqId == 1;
                network.get(0).run(new TLRPC.TL_messages_translateResult(), null);
                AndroidUtilities.drain();
                assert "telegram".equals(textView.value);
                break;
            case "telegram-provider":
                onProviderSelected(8);
                network.get(0).run(new TLRPC.TL_messages_translateResult(), null);
                onProviderSelected(3);
                TranslatorUtils.pending.onSuccess(new TLRPC.TL_textWithEntities("new"));
                AndroidUtilities.drain();
                assert "new".equals(textView.value);
                break;
            case "alternative":
                MessagesController.instance.config.translationsManualEnabled.value = "alternative";
                onProviderSelected(8);
                onProviderSelected(3);
                alternative.run(null, true);
                alternative.run("old", false);
                assert textView.value == null;
                break;
            case "dismiss":
                translate();
                dismissInternal();
                TranslatorUtils.pending.onSuccess(new TLRPC.TL_textWithEntities("old"));
                TranslatorUtils.pending.onFailed();
                assert dismissed && textView.value == null && errors == 0;
                return;
            case "rich", "summary":
                reqSum = scenario.equals("summary");
                if (!reqSum) reqRichMessage = new TL_iv.RichMessage();
                nekoProviders = false;
                translate();
                translate();
                network.get(0).run(null, new TLRPC.TL_error());
                AndroidUtilities.drain();
                assert reqId == 2 && firstTranslation;
                network.get(1).run(reqSum ? new TLRPC.TL_textWithEntities("summary") : new TLRPC.TL_messages_translatedRichMessage(), null);
                AndroidUtilities.drain();
                assert !firstTranslation && reqId == null;
                break;
            case "native-summary-late-error", "native-summary-late-success":
                // Summary replacement permission must not redirect native sheet translation.
                reqSum = true;
                nekoProviders = false;
                TelegramAiReplacement.enabled = true;
                translate();
                translate();
                assert TelegramAiReplacement.success.isEmpty() && TelegramAiReplacement.failure.isEmpty();
                assert network.size() == 2 && reqId == 2;
                if (scenario.equals("native-summary-late-error")) network.get(0).run(null, new TLRPC.TL_error());
                else network.get(0).run(new TLRPC.TL_textWithEntities("old"), null);
                AndroidUtilities.drain();
                assert reqId == 2 && firstTranslation && textView.value == null && errors == 0;
                network.get(1).run(new TLRPC.TL_textWithEntities("new"), null);
                AndroidUtilities.drain();
                assert reqId == null && "new".equals(textView.value);
                break;
            case "protected-peer", "protected-summary":
                protectedContent = true;
                nekoProviders = false;
                reqSum = scenario.equals("protected-summary");
                TelegramAiReplacement.enabled = true;
                MessagesController.instance.config.translationsManualEnabled.value = "alternative";
                translate();
                assert network.size() == 1 && alternative == null && TranslatorUtils.pending == null;
                assert TelegramAiReplacement.success.isEmpty();
                TLRPC.TL_messages_translateText protectedRequest = (TLRPC.TL_messages_translateText) ConnectionsManager.instance.requests.get(0);
                assert protectedRequest.peer != null && protectedRequest.text.isEmpty();
                TLRPC.TL_error altDisabled = new TLRPC.TL_error();
                altDisabled.text = "TRANSLATIONS_DISABLED_ALT";
                network.get(0).run(null, altDisabled);
                AndroidUtilities.drain();
                assert alternative == null && errors == 1 && dismissed;
                return;
            case "protected-plaintext":
                protectedContent = true;
                nekoProviders = false;
                reqPeer = null;
                translate();
                AndroidUtilities.drain();
                assert network.isEmpty() && TranslatorUtils.pending == null && alternative == null;
                assert dismissed && errors == 1;
                return;
            case "provider-error":
                translate();
                TranslatorUtils.pending.onSuccess(new TLRPC.TL_textWithEntities("first"));
                onProviderSelected(8);
                network.get(0).run(null, new TLRPC.TL_error());
                AndroidUtilities.drain();
                assert "fr".equals(toLanguage) && "first".equals(textView.value) && errors == 1 && !dismissed;
                return;
            case "provider-pin":
                NekoConfig.translationProvider.value = 7;
                translate();
                assert TranslatorUtils.selected == sheetProvider;
                break;
            default: throw new AssertionError(scenario);
        }
        assert errors == 0 && !dismissed;
    }
    public static void main(String[] args) {new TranslateSheetTest().run(args[0]);}
}
