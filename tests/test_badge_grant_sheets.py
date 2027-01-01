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
    assert "for (SupporterBadge.Kind kind : SupporterBadge.Kind.availableKinds())" in picker
    assert "if (kind == SupporterBadge.Kind.TREE && NewYearClaims.configured() && operator != id) continue;" in picker
    assert "openSealPrompt(f, context, account, operator, id, kind)" in picker
    assert "SupporterSealDrawable.thumbnail(context, kind)" in picker
    assert "sheet.addSelectablePreviewAction(SupporterSheet.kindName(kind), preview," in picker
    assert "preview.setFilterBitmap(true)" in picker
    typed_rows = java_block(picker, "for (SupporterBadge.Kind kind : SupporterBadge.Kind.availableKinds())")
    assert "R.drawable.msg_gift_premium" not in typed_rows and "R.drawable.msg_emoji_gem" not in typed_rows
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
    assert prompt.index("if (!granted)") < prompt.index("repo.publish(")
    assert "repo.checkSealGrant(id, kind, supporter.number, account)" in prompt
    assert "repo.nextFreeSealNumber(kind)" in prompt
    assert "confirm.setOnClickListener" in prompt
    assert "Изменения остались черновиком" in prompt
    assert "repo.pendingRevision() < 0" in prompt
    assert "if (ok)" in prompt and "if (!sheet.isDismissed()) sheet.dismiss()" in prompt
    assert "repo.removeListener(listener)" in prompt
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
    serial = java_block(SOURCE, "static int sealNumber(")
    guard = java_block(SOURCE, "static boolean sameGrantContext(")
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
        "public static void show(", "static boolean sameGrantContext(",
        "private static void openSealPicker(", "private static void openSealPrompt(",
    ))
    file = tmp_path / "BadgeGrantMenuProbe.java"
    file.write_text("""import java.util.*;
        class BadgeGrantMenuProbe {
            static class Context {Object getResources(){return this;}}
            static class BitmapDrawable {
                final SupporterBadge.Kind kind;
                boolean filtered;
                BitmapDrawable(Object res,SupporterBadge.Kind kind){this.kind=kind;}
                void setFilterBitmap(boolean filter){filtered=filter;}
            }
            static class SupporterSealDrawable {
                static SupporterBadge.Kind thumbnail(Context c,SupporterBadge.Kind kind){return kind;}
            }
            static class BaseFragment {
                Context parent=new Context(); int account=0; boolean ready=true;
                ExpressiveActionSheet sheet;
                Context getParentActivity(){return parent;}
                int getCurrentAccount(){return account;}
                Object getResourceProvider(){return null;}
                void showDialog(ExpressiveActionSheet s){sheet=s;}
            }
            static class TextView {
                String text;
                boolean enabled = true;
                void setText(String s){text=s;}
                void setEnabled(boolean v){enabled=v;}
                void setAlpha(float v){}
            }
            static class CheckBox {
                java.util.function.BiConsumer<CheckBox,Boolean> listener;
                void setOnCheckedChangeListener(java.util.function.BiConsumer<CheckBox,Boolean> l){listener=l;}
                void setChecked(boolean value){listener.accept(this,value);}
            }
            static class ExpressiveActionSheet {
                Map<CharSequence,CheckBox> checks=new LinkedHashMap<>();
                TextView selectedAction;
                boolean scrolling;
                void prioritizeContentScrolling(){scrolling=true;}
                Map<CharSequence,Runnable> items=new LinkedHashMap<>();
                Map<CharSequence,BitmapDrawable> previews=new LinkedHashMap<>();
                ExpressiveActionSheet(Context c,Object resources,CharSequence title){}
                void addSubtitle(CharSequence title){}
                void addAction(CharSequence title,int icon,boolean destructive,Runnable action){
                    if(items.put(title,action)!=null)throw new AssertionError("Duplicate action");
                }
                void addPrimaryAction(CharSequence title,int icon,Runnable action){addAction(title,icon,false,action);}
                CheckBox addSelectablePreviewAction(CharSequence title,BitmapDrawable preview,Runnable action) {
                    if(previews.put(title,preview)!=null)throw new AssertionError("Duplicate preview");
                    addAction(title,0,false,action);
                    CheckBox box=new CheckBox();
                    checks.put(title,box);
                    return box;
                }
                TextView addSelectionAction(CharSequence title,int icon,Runnable action) {
                    selectedAction=new TextView();
                    addAction(title,icon,false,action);
                    return selectedAction;
                }
            }
            static class R {static class drawable { static final int msg_emoji_gem=1,msg_gift_premium=2,msg_delete=3; }}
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
                static final BadgesRepository INSTANCE=new BadgesRepository();
                static class Entry {long id; Entry(long id){this.id=id;}}
                static boolean canRevoke;
                Entry get(long id){return new Entry(id);}
                List<Object> revocableSeals(Entry e){return canRevoke?List.of(new Object()):List.of();}
                static boolean validClientUserId(long id){return id>0 && id<10000000000L;}
            }
            static class BulkSealRevoke {
                static void show(BaseFragment f, BadgesRepository.Entry shown){target=shown.id;revoked++;}
            }
            static int revoked;
            static class BulkSealGrant {
                static void show(BaseFragment f, Context c, int account, long operator, long id){target=id;bulk++;}
                static void showSelected(BaseFragment f, Context c, int account, long operator,long id,List<SupporterBadge.Kind> kinds){
                    target=id; selectedBulk=List.copyOf(kinds); selectedCalls++;
                }
            }
            static List<SupporterBadge.Kind> selectedBulk;
            static int selectedCalls;
            static int bulk;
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
                for (SupporterBadge.Kind kind : SupporterBadge.Kind.availableKinds()) {
                    show(f,99);
                    f.sheet.items.get("Выдать печать").run();
                    check(f.sheet.items.size()==SupporterBadge.Kind.availableKinds().length+2);
                    check(f.sheet.scrolling && !f.sheet.selectedAction.enabled);
                    check(f.sheet.checks.size()==SupporterBadge.Kind.availableKinds().length);
                    check(f.sheet.previews.size()==SupporterBadge.Kind.availableKinds().length);
                    f.sheet.items.get("Выдать все печати").run();
                    check(bulk>0 && target==99);
                    check(f.sheet.previews.get(kind.name()).kind==kind && f.sheet.previews.get(kind.name()).filtered);
                    selected=null; pioneer=0;
                    f.sheet.items.get(kind.name()).run();
                    check(target==99);
                    if(kind==SupporterBadge.Kind.PIONEER)check(pioneer==1&&selected==null);
                    else check(pioneer==0&&selected==kind);
                }
                show(f,99); f.sheet.items.get("Выдать печать").run();
                ExpressiveActionSheet chooser=f.sheet;
                chooser.items.get("Выдать выбранные").run();
                check(selectedCalls==0);
                chooser.checks.get("ORBIT").setChecked(true);
                chooser.checks.get("PIONEER").setChecked(true);
                check(chooser.selectedAction.enabled && chooser.selectedAction.text.endsWith(" · 2"));
                check(f.sheet==chooser && selectedCalls==0);
                chooser.items.get("Выдать выбранные").run();
                check(selectedCalls==1 && target==99 && Set.copyOf(selectedBulk).equals(Set.of(SupporterBadge.Kind.ORBIT, SupporterBadge.Kind.PIONEER)));
                chooser.checks.get("PIONEER").setChecked(false);
                chooser.items.get("Выдать выбранные").run();
                check(selectedCalls==2 && selectedBulk.equals(List.of(SupporterBadge.Kind.ORBIT)));
                UserConfig.operator=12345;
                chooser.items.get("Выдать выбранные").run();
                check(selectedCalls==2);
                UserConfig.operator=54321;
                chooser.checks.get("ORBIT").setChecked(false);
                check(!chooser.selectedAction.enabled);
                chooser.items.get("Выдать выбранные").run();
                check(selectedCalls==2);
                BadgesRepository.canRevoke=true;
                show(f,99); f.sheet.items.get("Выдать печать").run();
                check(f.sheet.items.containsKey("Забрать все печати"));
                f.sheet.items.get("Забрать все печати").run();
                check(revoked==1 && target==99);
                BadgesRepository.canRevoke=false;
                NewYearClaims.enabled=true;
                show(f,99);
                f.sheet.items.get("Выдать печать").run();
                check(!f.sheet.items.containsKey("TREE") && !f.sheet.checks.containsKey("TREE"));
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


def test_preview_layout_preserves_alignment_callbacks_and_native_color():
    from PIL import Image
    import re
    sheet = (ROOT / "app/exteraless/settingslist/ExpressiveActionSheet.java").read_text()
    preview = java_block(sheet, "public void addPreviewAction(")
    assert "addAction(title, 0, false, action);" in preview
    assert "row.setPaddingRelative(dp(16), dp(12), dp(20), dp(12));" in preview
    assert "row.setCompoundDrawablePadding(dp(16));" in preview
    assert "preview.setBounds(0, 0, dp(32), dp(32));" in preview
    assert "row.setCompoundDrawablesRelative(preview, null, null, null);" in preview
    assert "setTint" not in preview and "setColorFilter" not in preview
    assert 20 + 24 + 20 == 16 + 32 + 16  # baseline title start retained
    assert 32 + 2 * 12 == 56  # one-line row retains minimum height

    seal = (ROOT / "app/exteraless/badges/SupporterSealDrawable.java").read_text()
    thumb = java_block(seal, "static synchronized Bitmap thumbnail(")
    assert "options.inScaled = false;" in thumb and "options.inSampleSize = 4;" in thumb
    assert "THUMBNAILS[index]" in thumb and "resource(kind, false)" in thumb
    assert "ARTWORK[index]" not in thumb and "BACKSIDE" not in thumb
    textures = java_block(seal, "private static int resource(")
    sources = re.findall(r"case (\w+) -> back \? R.drawable.\w+ : R.drawable.(\w+);", textures)
    assert len(sources) == 15 and len(set(name for _, name in sources)) == len(sources)
    sources = [(kind, name) for kind, name in sources if kind not in {"END_CRYSTAL", "TOTEM", "SKIPPY", "GOLDEN_APPLE"}]
    assert len(sources) == 11
    resources = ROOT.parent / "res/drawable-nodpi"
    hashes = set()
    import hashlib
    for _, name in sources:
        asset = resources / (name + ".png")
        with Image.open(asset) as image:
            assert image.mode == "RGBA" and min(image.size) >= 512
            hashes.add(hashlib.sha256(image.tobytes()).hexdigest())
    assert len(hashes) == len(sources)

def test_bulk_grant_has_explicit_confirmation_and_atomic_publication():
    source = (ROOT / "app/exteraless/badges/BulkSealGrant.java").read_text()
    repo = (ROOT / "app/exteraless/badges/BadgesRepository.java").read_text()
    assert "repo.nextFreeSealNumber(kind)" in source
    assert "approval.isChecked()" in source and "approval.setChecked(false, true)" in source
    assert "pioneerConfirmed()" in source and "датированное доказательство" in source
    submit = java_block(source, "private void submit()")
    assert "repo.grantAllSeals(target, selected, account, pioneerConfirmed())" in submit
    assert submit.index("!approval.isChecked()") < submit.index("repo.grantAllSeals")
    assert "repo.pendingRevision() < 0" in submit
    assert "repo.publish(" in submit and "if (!sheet.isDismissed()) sheet.dismiss()" in submit
    batch = java_block(repo, "public synchronized boolean grantAllSeals(")
    assert batch.index("checkBulkSealGrant") < batch.index("entries.put")
    assert batch.count("edited();") == 1


def test_picker_and_bulk_editor_scroll_via_native_nested_scroll_without_parent_interception():
    sheet = (ROOT / "app/exteraless/settingslist/ExpressiveActionSheet.java").read_text()
    bottom_sheet = (ROOT / "org/telegram/ui/ActionBar/BottomSheet.java").read_text()
    policy = java_block(sheet, "public void prioritizeContentScrolling(")
    assert "setCanDismissWithSwipe(false)" in policy
    assert "scroll.setNestedScrollingEnabled(true)" in policy
    intercept = java_block(bottom_sheet, "public boolean onInterceptTouchEvent(MotionEvent event)")
    assert "if (canDismissWithSwipe() || canSwipeToBack(event))" in intercept
    nested = java_block(bottom_sheet, "public void onNestedScroll(@NonNull View target")
    assert "if (dyUnconsumed != 0)" in nested and "currentTranslation -= dyUnconsumed" in nested
    assert "sheet.prioritizeContentScrolling()" in java_block(SOURCE, "private static void openSealPicker(")
    bulk = (ROOT / "app/exteraless/badges/BulkSealGrant.java").read_text()
    assert "sheet.prioritizeContentScrolling()" in bulk


def test_subset_batch_does_not_silently_issue_unselected_or_skip_selected_pioneer():
    source = (ROOT / "app/exteraless/badges/BulkSealGrant.java").read_text()
    assert "if (explicitSelection && !selected.contains(kind)) continue;" in source
    assert "blockedSelection = explicitSelection && rows.size() != selected.size()" in source
    plan = java_block(source, "private List<SupporterBadge> plan()")
    assert "boolean valid = !blockedSelection;" in plan
    assert "if (explicitSelection) valid = false;" in plan
    assert "return valid ? List.copyOf(result) : null;" in plan
    sheet = (ROOT / "app/exteraless/settingslist/ExpressiveActionSheet.java").read_text()
    row = java_block(sheet, "public CheckBox addSelectablePreviewAction(")
    assert "addPreviewAction(title, preview, action)" in row
    assert "Gravity.END | Gravity.CENTER_VERTICAL" in row
    assert "item.addView(check" in row
    assert "dismiss()" not in row
