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
    assert show.count("sheet.addAction(") == 2
    assert 'tr("Выдать бейдж", "Issue badge")' in show
    assert 'tr("Выдать печать", "Issue seal")' in show
    assert "openSealPicker(f, context, account, operator, id)" in show
    picker = java_block(SOURCE, "private static void openSealPicker(")
    assert "if (!sameGrantContext(f, context, account, operator, id)) return;" in picker
    assert "for (SupporterBadge.Kind kind : SupporterBadge.Kind.values())" in picker
    assert "if (kind == SupporterBadge.Kind.TREE && NewYearClaims.configured() && operator != id) continue;" in picker
    assert "openSealPrompt(f, context, account, operator, id, kind)" in picker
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

def test_two_choice_menu_routes_every_kind_and_rechecks_original_account(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK unavailable")
    methods = "\n".join(java_block(SOURCE, signature) for signature in (
        "public static void show(", "private static boolean sameGrantContext(",
        "private static void openSealPicker(", "private static void openSealPrompt(",
    ))
    file = tmp_path / "BadgeGrantMenuProbe.java"
    file.write_text("""import java.util.*;
        class BadgeGrantMenuProbe {
            static class Context {}
            static class BaseFragment {
                Context parent=new Context(); int account=0; boolean ready=true;
                ExpressiveActionSheet sheet;
                Context getParentActivity(){return parent;}
                int getCurrentAccount(){return account;}
                Object getResourceProvider(){return null;}
                void showDialog(ExpressiveActionSheet s){sheet=s;}
            }
            static class ExpressiveActionSheet {
                Map<CharSequence,Runnable> items=new LinkedHashMap<>();
                ExpressiveActionSheet(Context c,Object resources,CharSequence title){}
                void addSubtitle(CharSequence title){}
                void addAction(CharSequence title,int icon,boolean destructive,Runnable action){
                    if(items.put(title,action)!=null)throw new AssertionError("Duplicate action");
                }
            }
            static class R {static class drawable { static final int msg_emoji_gem=1,msg_gift_premium=2; }}
            static class UserConfig {
                static long operator=54321;
                static UserConfig getInstance(int a){return new UserConfig();}
                long getClientUserId(){return operator;}
            }
            static class BadgesConfig {
                static boolean publish=true;
                static boolean canPublishClientAccess(){return publish;}
            }
            static class BadgesRepository {
                static boolean validClientUserId(long id){return id>0 && id<10000000000L;}
            }
            static class NewYearClaims {
                static boolean enabled=false;
                static boolean configured(){return enabled;}
            }
            static class SupporterSheet {
                static String kindName(SupporterBadge.Kind kind){return kind.name();}
            }
            static SupporterBadge.Kind selected;
            static int ordinary, pioneer;
            static long target;
            static String tr(String ru,String en){return ru;}
            static boolean ready(BaseFragment f){return f.ready;}
            static CharSequence title(BaseFragment f,long id){return Long.toString(id);}
            static void openBadges(BaseFragment f,long id){ordinary++;target=id;}
            static void confirmPioneer(BaseFragment f,long id){pioneer++;target=id;}
            static void promptSupporter(BaseFragment f,long id,SupporterBadge.Kind kind){selected=kind;target=id;}
        """ + methods + """
            static void check(boolean b){if(!b)throw new AssertionError();}
            public static void main(String[] args) {
                BaseFragment f=new BaseFragment();
                show(f,99);
                check(new ArrayList<>(f.sheet.items.keySet()).equals(List.of("Выдать бейдж","Выдать печать")));
                f.sheet.items.get("Выдать бейдж").run();
                check(ordinary==1 && target==99);
                for (SupporterBadge.Kind kind : SupporterBadge.Kind.values()) {
                    show(f,99);
                    f.sheet.items.get("Выдать печать").run();
                    check(f.sheet.items.size()==SupporterBadge.Kind.values().length);
                    selected=null; pioneer=0;
                    f.sheet.items.get(kind.name()).run();
                    check(target==99);
                    if(kind==SupporterBadge.Kind.PIONEER)check(pioneer==1&&selected==null);
                    else check(pioneer==0&&selected==kind);
                }
                NewYearClaims.enabled=true;
                show(f,99);
                f.sheet.items.get("Выдать печать").run();
                check(!f.sheet.items.containsKey("TREE"));
                show(f,54321);
                f.sheet.items.get("Выдать печать").run();
                check(f.sheet.items.containsKey("TREE"));
                f.sheet.items.get("TREE").run();
                check(selected==SupporterBadge.Kind.TREE && target==54321);
                show(f,99); ExpressiveActionSheet top=f.sheet;
                UserConfig.operator=12345;
                top.items.get("Выдать печать").run();
                top.items.get("Выдать бейдж").run();
                check(f.sheet==top && ordinary==1);
                UserConfig.operator=54321;
                top.items.get("Выдать печать").run();
                selected=null; f.account=1;
                f.sheet.items.get("ORBIT").run();
                check(selected==null);
                show(f,-99);
                check(ordinary==2 && target==-99);
            }
        }""")
    # Compile with the actual seal enum so new kinds automatically join the chooser.
    seal = ROOT / "app/exteraless/badges/SupporterBadge.java"
    file.write_text("import app.exteraless.badges.SupporterBadge;\n" + file.read_text())
    subprocess.run([javac, "-d", str(tmp_path), str(seal), str(file)], check=True, timeout=30)
    subprocess.run([java, "-cp", str(tmp_path), "BadgeGrantMenuProbe"], check=True, timeout=30)
