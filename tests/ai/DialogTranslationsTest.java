import java.util.*;
import java.util.function.BiConsumer;

public class TranslateController {
    @interface NonNull {}
    @interface Nullable {}
    static class Pair<T, U> {
        final T first;
        final U second;
        Pair(T a, U b) { first = a; second = b; }
    }
    static class Utilities {
        interface Callback<T> { void run(T value); }
        static final Utilities stageQueue = new Utilities();
        void postRunnable(Runnable task) { task.run(); }
        interface Callback3<A,B,C> { void run(A a, B b, C c); }
        interface Callback4<A,B,C,D> { void run(A a, B b, C c, D d); }
    }
    static class TLObject { static final int FLAG_0 = 1; }
    static class TL_iv { static class RichMessage {} }
    static class TLRPC {
        static class Message {
            boolean noforwards;
            String message = "original", voiceTranscription, translatedToLanguage, summary_from_language, originalLanguage;
            boolean voiceTranscriptionOpen, voiceTranscriptionFinal, summarizedOpen;
            TL_iv.RichMessage rich_message = new TL_iv.RichMessage();
            PollText translatedPoll;
            ArrayList<MessageEntity> entities;
        }
        static class MessageEntity {}
        static class MessageMedia {}
        static class TL_messageMediaPoll extends MessageMedia {}
        static class TL_textWithEntities {
            String text = "translation";
            ArrayList<MessageEntity> entities;
        }
        static class PollAnswer { TL_textWithEntities text; byte[] option; }
        static class TL_pollAnswer extends PollAnswer {}
        static class TL_messages_translateText {
            Object peer;
            String to_lang;
            int flags;
            ArrayList<Integer> id;
            ArrayList<TL_textWithEntities> text = new ArrayList<>();
        }
        static class TL_messages_translateRichMessage extends TL_messages_translateText {}
        static class TL_messages_summarizeText extends TLObject { int flags, id; Object peer; String to_lang; }
        static class TL_messages_translateResult {
            ArrayList<TL_textWithEntities> result = new ArrayList<>(List.of(new TL_textWithEntities()));
        }
        static class TL_messages_translatedRichMessage {
            ArrayList<TL_iv.RichMessage> result = new ArrayList<>(List.of(new TL_iv.RichMessage()));
        }
        record TL_error(String text) {}
    }
    static class PollText {
        TLRPC.TL_textWithEntities question = new TLRPC.TL_textWithEntities(), solution;
        ArrayList<TLRPC.PollAnswer> answers = new ArrayList<>();
        static PollText fromPoll(TLRPC.TL_messageMediaPoll poll) { return new PollText(); }
        int length() { return 10; }
    }
    static class DialogObject {static boolean isEncryptedDialog(long dialogId){return false;}}
    static class MessageObject {
        static final int TYPE_PAID_MEDIA=-100;
        boolean isEphemeral(){return false;}
        boolean isVoiceOnce(){return false;}
        boolean isRoundOnce(){return false;}
        static final int TYPE_ARTICLE = 2;
        int type;
        final long dialog;
        final int id;
        String caption, messageText;
        TLRPC.Message messageOwner = new TLRPC.Message();
        MessageObject(long dialog, int id) { this.dialog = dialog; this.id = id; }
        long getDialogId() { return dialog; }
        int getId() { return id; }
        static TLRPC.MessageMedia getMedia(MessageObject m) { return new TLRPC.TL_messageMediaPoll(); }
        static class GroupedMessages { List<MessageObject> messages = new ArrayList<>(); }
    }
    static class NotificationCenter {
        static int dialogTranslate, showBulletin;
        static NotificationCenter getInstance(int a) { return new NotificationCenter(); }
        static NotificationCenter getGlobalInstance() { return new NotificationCenter(); }
        void postNotificationName(Object... args) {}
    }
    static class FileLog { static void d(String text) {} }
    static class TextUtils {
        static boolean isEmpty(String text) { return text == null || text.isEmpty(); }
        static boolean equals(String a, String b) { return Objects.equals(a,b); }
    }
    static class MessageHelper { static boolean shouldSkipTranslation(String text) { return false; } }
    static class LocaleController { static String getString(int key) { return "error"; } }
    static String getString(int key) { return "error"; }
    static class Bulletin { static int TYPE_ERROR, DURATION_PROLONG; }
    static class R {
        static class string { static int TranslationFailedAlert1, TranslationFailedAlert2, SummaryLimit, SummaryLimitUpgrade; }
        static class raw { static int star_premium_2; }
    }
    static class BaseFragment { void presentFragment(Object fragment) {} }
    static class LaunchActivity { static BaseFragment getSafeLastFragment() { return null; } }
    static class PremiumPreviewFragment { PremiumPreviewFragment(String reason) {} }
    static class BulletinFactory {
        static BulletinFactory of(BaseFragment f) { return new BulletinFactory(); }
        BulletinFactory createSimpleBulletin(int icon, String title, String label, Runnable action) {return this;}
        BulletinFactory setDuration(int millis) {return this;}
        void show(boolean animated) {}
    }
    static class AiController { static void showErrorBulletin(BaseFragment f, int code) {} }
    static class TelegramAiReplacement {
        static boolean enabled = true;
        static final List<Runnable> pending = new ArrayList<>();
        static final List<Integer> stopped = new ArrayList<>();
        static boolean replacesSummaries(int account) { return enabled; }
        static Runnable summarize(int account, String text, String language, Utilities.Callback<TLRPC.TL_textWithEntities> cb,
                                  BiConsumer<Integer, String> fail) {
            int id = pending.size();
            pending.add(() -> cb.run(new TLRPC.TL_textWithEntities()));
            return () -> stopped.add(id);
        }
    }
    static class MessagesController {
        boolean isPeerNoForwards(long dialogId){return false;}
        static final HashMap<Integer, MessagesController> instances = new HashMap<>();
        static MessagesController getInstance(int account) { return instances.computeIfAbsent(account, k -> new MessagesController()); }
        static class ConfigString {
            String value = "enabled";
            String get() { return value; }
        }
        static class AppGlobalConfig { final ConfigString translationsAutoEnabled = new ConfigString(); }
        final AppGlobalConfig config = new AppGlobalConfig();
        Object getInputPeer(long dialog) { return dialog; }
    }
    static class LanguageDetector {
        static final List<Runnable> responses = new ArrayList<>();
        static boolean hasSupport() { return true; }
        static void detectLanguage(String text, Utilities.Callback<String> success, Utilities.Callback<Exception> fail) {
            responses.add(() -> { if (text.equals("error")) fail.run(new Exception()); else success.run(text); });
        }
    }
    static class AndroidUtilities {
        static List<Runnable> queue = new ArrayList<>();
        static void cancelRunOnUIThread(Runnable task) { queue.remove(task); }
        static void runOnUIThread(Runnable task) { task.run(); }
        static void runOnUIThread(Runnable task, long delay) { queue.add(task); }
        static void flush() { while (!queue.isEmpty()) queue.remove(0).run(); }
    }
    static class NekoConfig {
        static NekoConfig translationProvider = new NekoConfig();
        int value = 8;
        int Int() { return value; }
    }
    static class TranslatorKt { static String getCode2Locale(String language) { return language; } }
    static class Translator {
        static int providerTelegram = 8;
        static class Companion {
            interface TranslateCallBack2 {
                void onSuccess(TLRPC.TL_textWithEntities result);
                void onFailed(boolean unsupported, String error);
            }
            interface TranslateCallBack3 {
                void onSuccess(PollText result);
                void onFailed(boolean unsupported, String error);
            }
        }
        static final List<Runnable> pending = new ArrayList<>();
        static void translateWithContext(String lang, String text, Object entities, String context, Companion.TranslateCallBack2 cb) {
            pending.add(() -> cb.onSuccess(new TLRPC.TL_textWithEntities()));
        }
        static void translatePoll(String lang, PollText poll, Companion.TranslateCallBack3 cb) {
            pending.add(() -> cb.onSuccess(poll));
        }
    }
    static class TranslateAlert2 {
        static void setToLanguage(String lang) {}
        static TLRPC.TL_textWithEntities preprocess(Object src, TLRPC.TL_textWithEntities dst) { return dst; }
        static void alternativeTranslate(String text, String src, String lang, BiConsumer<String, Boolean> cb) {
            Translator.pending.add(() -> cb.accept("translated", false));
        }
    }
    static final int GROUPING_TRANSLATIONS_TIMEOUT = 80, MAX_MESSAGES_PER_REQUEST = 20, MAX_SYMBOLS_PER_REQUEST = 25000;
    final int currentAccount;
    TranslateController() { this(0); }
    TranslateController(int account) { currentAccount = account; }
    final HashMap<Long, Set<Integer>> manualTranslationsList = new HashMap<>();
    final HashMap<Long, Boolean> translatingDialogs = new HashMap<>();
    final HashMap<Long, String> translateDialogLanguage = new HashMap<>();
    String getDialogTranslateTo(long dialog) {return translateDialogLanguage.getOrDefault(dialog, "en");}
    static final String UNKNOWN_LANGUAGE = "und";
    boolean isTranslatable(MessageObject m) { return true; }
    boolean isDialogTranslatable(long id) { return false; }
    void checkDialogTranslatable(MessageObject m) {}
    TranslateController getMessagesStorage() { return this; }
    void updateMessageCustomParams(long dialog, TLRPC.Message msg) { results.add(msg.originalLanguage); }
    int sendRequestTyped(TLRPC.TL_messages_summarizeText request, java.util.concurrent.Executor ui,
                         BiConsumer<TLRPC.TL_textWithEntities, TLRPC.TL_error> callback) {
        return sendRequest(request, (result, error) -> ui.execute(() -> callback.accept((TLRPC.TL_textWithEntities)result, error)));
    }
    String buildLlmAutoTranslateContext(MessageObject m) { return null; }
    void saveTranslatingDialogsCache() {}
    boolean isTranslatingDialog(long dialog) { return translatingDialogs.getOrDefault(dialog, true); }
    TranslateController getConnectionsManager() { return this; }
    MessagesController getMessagesController() { return MessagesController.getInstance(currentAccount); }
    List<BiConsumer<Object, TLRPC.TL_error>> replies = new ArrayList<>();
    List<Object> requests = new ArrayList<>();
    List<Integer> cancelled = new ArrayList<>();
    int sendRequest(Object req, BiConsumer<Object, TLRPC.TL_error> callback) {
        requests.add(req);
        replies.add(callback);
        return replies.size();
    }
    void cancelRequest(int id, boolean server) { cancelled.add(id); }
    // CONTROLLER

    final List<String> results = new ArrayList<>();
    void request(String mode, MessageObject msg, String lang) {
        switch (mode) {
            case "poll", "external-poll", "retry-poll" -> pushPollToTranslate(msg, lang, (id, poll, l) -> results.add(l));
            case "rich" -> pushRichMessageToTranslate(msg, lang, (id, text, l) -> results.add(l));
            default -> pushToTranslate(msg, lang, (voice, id, text, l) -> results.add(l));
        }
    }
    void runCase(String mode) {
        var first = new MessageObject(-100, 17);
        var second = new MessageObject(-200, 17);
        if (mode.equals("transcript")) {
            for (var msg : List.of(first, second)) {
                msg.messageOwner.voiceTranscription = "voice";
                msg.messageOwner.voiceTranscriptionOpen = msg.messageOwner.voiceTranscriptionFinal = true;
            }
        }
        switch (mode) {
            case "detect-collision", "detect-failed", "detect-retry" -> {
                var other = new MessageObject(-99, 48);
                assert Objects.hash(first.dialog, first.id) == Objects.hash(other.dialog, other.id);
                first.messageOwner.message = mode.equals("detect-failed") ? "error" : "fr";
                checkLanguage(first);
                checkLanguage(first);
                assert LanguageDetector.responses.size() == 1;
                if (mode.equals("detect-collision")) {
                    other.messageOwner.message = "es";
                    checkLanguage(other);
                    assert LanguageDetector.responses.size() == 2;
                    LanguageDetector.responses.get(1).run();
                    LanguageDetector.responses.get(0).run();
                    assert results.equals(List.of("es", "fr"));
                } else {
                    cancelAllTranslations();
                    first.messageOwner.message = "de";
                    checkLanguage(first);
                    assert LanguageDetector.responses.size() == 2;
                    LanguageDetector.responses.get(0).run();
                    assert results.isEmpty() && first.messageOwner.originalLanguage == null;
                    LanguageDetector.responses.get(1).run();
                    assert results.equals(List.of("de"));
                }
            }
            case "summary-collision", "summary-cancel", "summary-all", "summary-retry", "summary-plain", "summary-telegram" -> {
                first.messageOwner.summarizedOpen = true;
                TelegramAiReplacement.enabled = !mode.equals("summary-telegram");
                String target = mode.equals("summary-plain") ? null : "de";
                translatingDialogs.put(first.dialog, target != null);
                pushToSummarize(first, target, t -> results.add("first"));
                pushToSummarize(first, target, t -> results.add("duplicate"));
                assert isTranslating(first);
                if (mode.equals("summary-telegram")) {
                    assert replies.size() == 1;
                    cancelTranslations(first.dialog);
                    replies.get(0).accept(new TLRPC.TL_textWithEntities(), null);
                    assert cancelled.equals(List.of(1)) && results.isEmpty() && !isTranslating(first);
                    break;
                }
                assert TelegramAiReplacement.pending.size() == 1;
                if (mode.equals("summary-collision")) {
                    var other = new MessageObject(-99, 48);
                    other.messageOwner.summarizedOpen = true;
                    assert !isTranslating(other);
                    pushToSummarize(other, target, t -> results.add("other"));
                    assert TelegramAiReplacement.pending.size() == 2;
                    TelegramAiReplacement.pending.get(0).run();
                    assert isTranslating(other) && !isTranslating(first);
                    TelegramAiReplacement.pending.get(1).run();
                    assert results.equals(List.of("first", "other"));
                    break;
                }
                if (mode.equals("summary-all")) cancelAllTranslations(); else cancelTranslations(first.dialog);
                if (mode.equals("summary-plain")) {
                    assert isTranslating(first) && TelegramAiReplacement.stopped.isEmpty();
                    TelegramAiReplacement.pending.get(0).run();
                    assert results.equals(List.of("first"));
                    break;
                }
                assert !isTranslating(first) && TelegramAiReplacement.stopped.equals(List.of(0));
                if (mode.equals("summary-retry")) pushToSummarize(first, "es", t -> results.add("new"));
                TelegramAiReplacement.pending.get(0).run();
                assert results.isEmpty();
                if (mode.equals("summary-retry")) {
                    assert isTranslating(first);
                    TelegramAiReplacement.pending.get(1).run();
                    assert results.equals(List.of("new"));
                }
            }
            case "change-twice", "change-off", "change-cancel", "change-other" -> {
                setDialogTranslateTo(first.dialog, "de");
                var posted = AndroidUtilities.queue.get(0);
                switch (mode) {
                    case "change-twice" -> setDialogTranslateTo(first.dialog, "es");
                    case "change-off" -> toggleTranslatingDialog(first.dialog, false);
                    case "change-cancel" -> cancelAllTranslations();
                    case "change-other" -> setDialogTranslateTo(second.dialog, "fr");
                }
                posted.run();
                AndroidUtilities.flush();
                if (mode.equals("change-other")) {
                    assert isTranslatingDialog(first.dialog) && isTranslatingDialog(second.dialog);
                    assert getDialogTranslateTo(first.dialog).equals("de") && getDialogTranslateTo(second.dialog).equals("fr");
                } else if (mode.equals("change-twice")) {
                    assert getDialogTranslateTo(first.dialog).equals("es") && isTranslatingDialog(first.dialog);
                } else assert !isTranslatingDialog(first.dialog);
            }
            case "batch", "batch-cancel", "short-text", "short-rich", "short-poll" -> {
                var another = new MessageObject(first.dialog, 18);
                for (var msg : List.of(first, another)) {
                    if (mode.equals("short-rich")) pushRichMessageToTranslate(msg, "fr", (id, rich, l) -> results.add(rich == null ? "missing" : l));
                    else if (mode.equals("short-poll")) pushPollToTranslate(msg, "fr", (id, poll, l) -> results.add(poll == null ? "missing" : l));
                    else pushToTranslate(msg, "fr", (voice, id, text, l) -> results.add(text == null ? "missing" : l));
                }
                AndroidUtilities.flush();
                assert replies.size() == 1;
                if (mode.equals("batch-cancel")) {
                    cancelAllTranslations();
                    assert cancelled.equals(List.of(1));
                    replies.get(0).accept(null, new TLRPC.TL_error("error"));
                    assert results.isEmpty();
                } else {
                    var reply = new TLRPC.TL_messages_translateResult();
                    if (mode.equals("batch")) reply.result.add(new TLRPC.TL_textWithEntities());
                    replies.get(0).accept(mode.equals("short-rich") ? new TLRPC.TL_messages_translatedRichMessage() : reply, null);
                    assert results.equals(List.of("fr", mode.equals("batch") ? "fr" : "missing")) : results;
                }
                assert !isTranslating(first) && !isTranslating(another);
            }
            case "poll-language" -> {
                first.messageOwner.translatedPoll = new PollText();
                first.messageOwner.translatedToLanguage = "de";
                request("poll", first, "fr");
                AndroidUtilities.flush();
                assert ((TLRPC.TL_messages_translateText) requests.get(0)).text.size() == 1;
            }
            case "late-fallback" -> {
                request(mode, first, "de");
                AndroidUtilities.flush();
                replies.get(0).accept(null, new TLRPC.TL_error("TRANSLATIONS_DISABLED_ALT"));
                cancelTranslations(first.dialog);
                request(mode, first, "fr");
                AndroidUtilities.flush();
                Translator.pending.get(0).run();
                assert results.isEmpty() && isTranslating(first);
                replies.get(1).accept(new TLRPC.TL_messages_translateResult(), null);
                assert results.equals(List.of("fr"));
            }
            case "manual", "group", "toggle" -> {
                addAsManualTranslate(first);
                addAsTranslatingItem(first);
                if (mode.equals("manual")) assert !isTranslating(second);
                if (mode.equals("group")) {
                    var group = new MessageObject.GroupedMessages();
                    group.messages.add(second);
                    assert !isTranslating(new MessageObject(-200, 19), group);
                    group.messages.add(first);
                    assert isTranslating(new MessageObject(-200, 19), group);
                }
                if (mode.equals("toggle")) {
                    toggleTranslatingDialog(second.dialog, false);
                    assert isManualTranslated(first);
                }
                addAsTranslatingItem(second);
                removeAsTranslatingItem(second);
                assert isTranslating(first);
            }
            case "text", "poll", "rich", "transcript" -> {
                request(mode, first, "de");
                request(mode, second, "es");
                AndroidUtilities.flush();
                assert replies.size() == 2;
                Object result = mode.equals("rich") ? new TLRPC.TL_messages_translatedRichMessage() : new TLRPC.TL_messages_translateResult();
                replies.get(0).accept(result, null);
                assert !isTranslating(first) && isTranslating(second);
                replies.get(1).accept(result, null);
                assert !isTranslating(second) && results.equals(List.of("de", "es"));
            }
            case "cancel", "all", "cancel-sent" -> {
                request("text", first, "de");
                request("poll", second, "es");
                if (mode.equals("cancel-sent")) AndroidUtilities.flush();
                if (mode.equals("all")) cancelAllTranslations(); else cancelTranslations(first.dialog);
                assert !isTranslating(first);
                if (mode.equals("all")) {
                    assert !isTranslating(second);
                    request("text", first, "it");
                    AndroidUtilities.flush();
                    assert replies.size() == 1;
                } else assert isTranslating(second);
                if (mode.equals("cancel-sent")) assert cancelled.equals(List.of(1));
            }
            case "stale", "retry-poll" -> {
                request(mode, first, "de");
                AndroidUtilities.flush();
                if (mode.equals("stale")) cancelTranslations(first.dialog);
                else replies.get(0).accept(null, new TLRPC.TL_error("error"));
                results.clear();
                request(mode, first, "es");
                AndroidUtilities.flush();
                assert replies.size() == 2;
                replies.get(0).accept(new TLRPC.TL_messages_translateResult(), null);
                assert results.isEmpty() && isTranslating(first);
                replies.get(1).accept(new TLRPC.TL_messages_translateResult(), null);
                assert results.equals(List.of("es")) && !isTranslating(first);
            }
            case "external", "external-poll", "switch" -> {
                NekoConfig.translationProvider.value = 1;
                request(mode, first, "de");
                if (mode.equals("switch")) cancelTranslations(first.dialog);
                var other = mode.equals("switch") ? first : second;
                request(mode, other, "es");
                Translator.pending.get(0).run();
                assert isTranslating(other);
                if (mode.equals("switch")) assert results.isEmpty();
                Translator.pending.get(1).run();
                assert !isTranslating(other);
            }
            case "account-routes" -> {
                var otherAccount = new TranslateController(1);
                otherAccount.getMessagesController().config.translationsAutoEnabled.value = "alternative";
                request("text", first, "de");
                otherAccount.request("text", first, "es");
                AndroidUtilities.flush();
                assert replies.size() == 1 && otherAccount.replies.isEmpty() && Translator.pending.size() == 1;
                cancelAllTranslations();
                Translator.pending.get(0).run();
                replies.get(0).accept(new TLRPC.TL_messages_translateResult(), null);
                assert results.isEmpty() && otherAccount.results.equals(List.of("es"));
            }
            case "alternative", "fallback" -> {
                if (mode.equals("alternative")) getMessagesController().config.translationsAutoEnabled.value = "alternative";
                request(mode, first, "de");
                AndroidUtilities.flush();
                if (mode.equals("fallback")) replies.get(0).accept(null, new TLRPC.TL_error("TRANSLATIONS_DISABLED_ALT"));
                assert isTranslating(first);
                Translator.pending.get(0).run();
                assert !isTranslating(first) && results.equals(List.of("de"));
            }
            default -> throw new AssertionError(mode);
        }
    }
    public static void main(String[] args) { new TranslateController().runCase(args[0]); }
}
