"""Static contracts supplement the existing JVM/coroutine behavioral suites."""
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"

def read(path):
    return (ROOT / path).read_text()

def test_auth_log_and_bounds():
    auth = read("org/telegram/messenger/AuthTokensHelper.java")
    login = read("org/telegram/ui/LoginActivity.java")
    assert "MAX_TOKENS = 20" in auth and "boundedCount(preferences)" in auth
    assert "saveLogInToken \" + new String" not in auth
    assert "login token to check" not in login
    assert "catch (Exception invalid)" in auth
    assert "BackupAgent.requestBackup();" in auth[auth.index("void clearLogInTokens()"):]

def test_required_java_gates_fail_closed():
    gate = read("app/exteraless/plugins/PluginSinkGate.java")
    engine = read("app/exteraless/plugins/PythonPluginsEngine.java")
    assert "installationReady = required && hookFailures == 0" in gate
    start = engine.index("boolean gateReady = false")
    assert engine.index("if (!gateReady &&", start) < engine.index('loader.callAttr("load_plugin"', start)

def test_selected_translation_never_silently_substituted():
    rich = read("tw/nekomimi/nekogram/parts/MessageTrans.kt")
    assert "Translator.translate(target, text, provider)" in rich
    assert "Translator.translate(target, text, Translator.providerGoogle)" not in rich
    translator = read("tw/nekomimi/nekogram/translate/source/TelegramAPITranslator.kt")
    assert "ConnectionsManager.getInstance(owner.account)" in translator
    assert "ConnectionsManager.getInstance(UserConfig.selectedAccount)" not in translator
    sheet = read("org/telegram/ui/Components/TranslateAlert2.java")
    assert "TelegramAiReplacement.translate(" not in sheet
    assert "if (protectedContent && reqPeer == null)" in sheet

def test_typed_owner_scoped_privacy_preferences():
    for path in ("com/radolyn/ayugram/utils/AyuGhostPreferences.java",
                 "com/radolyn/ayugram/messages/AyuSavePreferences.java"):
        assert '"ayuScoped_" + prefix + owner + "_" + dialogId' in read(path)
    backup = read("tw/nekomimi/nekogram/helpers/SettingsBackupPolicy.java")
    assert '!normalized.startsWith("ayuscoped_")' in backup

def test_chat_ai_scope_protection():
    chat = read("org/telegram/ui/ChatActivity.java")
    guard = chat[chat.index("private static String getMessageContent(MessageObject message)"):][:850]
    assert "isEncryptedDialog" in guard and "message.messageOwner.noforwards" in guard
    assert "isPeerNoForwards" in guard and "isVoiceOnce" in guard
