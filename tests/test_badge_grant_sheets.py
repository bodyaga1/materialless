"""Owner seal issuance: themed sheets with the existing signed grant authorization."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
SOURCE = (ROOT / "app/exteraless/badges/BadgeGrant.java").read_text()


def test_both_grant_entry_points_use_themed_numeric_sheet_and_preserve_explicit_approval():
    chat = (ROOT / "org/telegram/ui/ChatActivity.java").read_text()
    profile = (ROOT / "org/telegram/ui/ProfileActivity.java").read_text()
    assert "BadgeGrant.show(this, badgeTarget)" in chat
    assert "BadgeGrant.show(ProfileActivity.this, userId != 0 ? userId : -chatId)" in profile
    show = java_block(SOURCE, "public static void show(")
    assert "BadgesRepository.validClientUserId(id) && BadgesConfig.canPublishClientAccess()" in show
    assert "openSealPrompt(f, context, account, operator, id, SupporterBadge.Kind.GUITAR_YUI)" in show
    assert "openSealPrompt(f, context, account, operator, id, SupporterBadge.Kind.PIONEER)" in show
    assert "openSealPrompt(f, context, account, operator, id, SupporterBadge.Kind.SUPPORTER_SILVER)" in show
    assert "if (!NewYearClaims.configured() || operator == id)" in show
    route = java_block(SOURCE, "private static void openSealPrompt(")
    assert "if (!sameGrantContext(f, context, account, operator, id)) return;" in route
    assert "if (kind == SupporterBadge.Kind.PIONEER) confirmPioneer(f, id);" in route
    preview = java_block(SOURCE, "private static TextView sealPreview(")
    assert "SupporterSealDrawable.artwork(context, kind)" in preview
    assert "SupporterSheet.kindName(kind)" in preview and "title(f, id)" in preview
    assert '"Telegram ID " + id' in preview

    prompt = java_block(SOURCE, "private static void promptSupporter(BaseFragment f, long id, SupporterBadge.Kind kind, boolean evidenceVerified)")
    assert "new ExpressiveActionSheet(context, f.getResourceProvider(), heading, true)" in prompt
    assert "sealPreview(sheet, colors, f, id, kind, true)" in prompt
    assert 'tr("Отмена", "Cancel"), tr("Выдать печать", "Issue seal")' in prompt
    assert prompt.index("!sameGrantContext(f, context, account, operator, id)") < prompt.index("grantPioneerAfterVerification")
    assert "kind == SupporterBadge.Kind.PIONEER && !evidenceVerified" in prompt
    assert "evidenceVerified && BadgesRepository.INSTANCE.grantPioneerAfterVerification(id, supporter, account)" in prompt
    assert "BadgesRepository.INSTANCE.grantSupporter(id, supporter, account)" in prompt
    assert "java.time.LocalDate.now(java.time.ZoneOffset.UTC)" in prompt
    assert prompt.index("if (!granted)") < prompt.index("publish(f,")
    assert "confirm.setEnabled(valid)" in prompt
    assert 'String.format(java.util.Locale.ROOT, "#%04d", number)' in prompt

    field = java_block(SOURCE, "private static EditTextBoldCursor grantField(")
    for marker in ("edit.setTextColor(colors.text)", "edit.setHintTextColor(colors.secondary)",
                   "edit.setCursorColor(colors.primary)", "edit.setRawInputType(InputType.TYPE_CLASS_NUMBER)",
                   "edit.setTextDirection(View.TEXT_DIRECTION_LTR)", "edit.setMinHeight(dp(56))"):
        assert marker in field
    assert "LengthFilter" not in field  # Pastes must be validated, not truncated to another serial.
    assert "AlertDialog" not in SOURCE


def test_pioneer_still_requires_personally_verified_dated_evidence_for_exact_account():
    pioneer = java_block(SOURCE, "private static void confirmPioneer(")
    assert "BadgesConfig.canPublishClientAccess() || !BadgesRepository.validClientUserId(id)" in pioneer
    assert "sealPreview(sheet, colors, f, id, SupporterBadge.Kind.PIONEER, false)" in pioneer
    assert "Лично проверь датированное доказательство участия именно этого аккаунта" in pioneer
    assert "по условиям проекта" in pioneer and "старое сообщение о тестировании ранней сборки с этого аккаунта" in pioneer
    assert "Одиночный скрин, самоотчёт, текущая версия приложения и анонимный счётчик установок" in pioneer
    assert "Печать персональная, её нельзя передать" in pioneer
    assert 'tr("Доказательство проверено", "Evidence verified")' in pioneer
    assert pioneer.index("if (sameGrantContext(f, context, account, operator, id))") < pioneer.index(
        "promptSupporter(f, id, SupporterBadge.Kind.PIONEER, true)")
    assert "grantPioneerAfterVerification" not in pioneer


def test_actual_serial_validation_and_context_guard(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK unavailable")
    serial = java_block(SOURCE, "private static int sealNumber(")
    guard = java_block(SOURCE, "private static boolean sameGrantContext(")
    file = tmp_path / "BadgeGrantProbe.java"
    file.write_text(
        """class BadgeGrantProbe {
            static class Context {}
            static class BaseFragment {
                Context parent=new Context(); int account=0; boolean ready=true;
                Context getParentActivity(){return parent;}
                int getCurrentAccount(){return account;}
            }
            static class UserConfig {
                static long operator=54321;
                static UserConfig getInstance(int a){return new UserConfig();}
                long getClientUserId(){return operator;}
            }
            static class BadgesConfig {
                static boolean publish=true;
                static boolean canPublishClientAccess(){return publish;}
            }
            static class BadgesRepository { static boolean validClientUserId(long id){return id>0 && id<10000000000L;} }
            static boolean ready(BaseFragment f){return f.ready;}
        """ + serial + guard + """
            static void check(boolean b){if(!b)throw new AssertionError();}
            public static void main(String[] args) {
                check(sealNumber("0")==0 && sealNumber("#0000")==0 && sealNumber("1")==1 && sealNumber("#0001")==1 && sealNumber(" 999999999 ")==999999999);
                for(String s:new String[]{"", "#", "1000000000", "12x3", "12 3", "+2", "１２３", "-4", "# 1"}) {
                    try {sealNumber(s);throw new AssertionError("Invalid serial accepted");}
                    catch(IllegalArgumentException expected){}
                }
                BaseFragment f=new BaseFragment(); Context c=f.parent;
                check(sameGrantContext(f,c,0,54321,99));
                check(!sameGrantContext(f,c,0,54321,-99));
                check(!sameGrantContext(f,c,0,0,99));
                check(!sameGrantContext(f,new Context(),0,54321,99));
                f.account=1; check(!sameGrantContext(f,c,0,54321,99));f.account=0;
                UserConfig.operator=12345;check(!sameGrantContext(f,c,0,54321,99));UserConfig.operator=54321;
                f.ready=false;check(!sameGrantContext(f,c,0,54321,99));f.ready=true;
                BadgesConfig.publish=false;check(!sameGrantContext(f,c,0,54321,99));
            }
        }"""
    )
    subprocess.run([javac, "-d", str(tmp_path), str(file)], check=True, timeout=30)
    subprocess.run([java, "-cp", str(tmp_path), "BadgeGrantProbe"], check=True, timeout=30)
