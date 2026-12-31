"""The protected campaign entry opens a read-only expressive sheet, not a seal editor."""
from pathlib import Path
from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
ADMIN = (JAVA / "app/exteraless/settings/BadgesAdminActivity.java").read_text()


def test_campaign_recipient_keeps_existing_routing():
    route = java_block(ADMIN, "private void showRecipientMenu(long id)")
    assert "canOpen(currentAccount)" in route
    assert "showEntryMenu(manual)" in route
    assert "adminCampaignTree(id) != null) showCampaignTree(id, true)" in route
    manual = java_block(ADMIN, "private void showEntryMenu(")
    assert "showCampaignTree(e.id, false)" in manual


def test_campaign_sheet_keeps_verified_art_title_notice_and_actions():
    info = java_block(ADMIN, "private void showCampaignTree(")
    assert "if (tree == null) { update(); return; }" in info
    assert "SupporterSheet.kindName(tree.kind) + \" \" + tree.label()" in info
    assert "печать не редактируется и не отзывается" in info
    assert "R.drawable.materialless_badge_tree" in info
    assert "new ExpressiveStyle(getResourceProvider())" in info
    assert "new ExpressiveActionSheet(context, getResourceProvider(), null)" in info
    assert "sheet.prioritizeContentScrolling()" in info
    assert "sheet.addConfirmationButtons(close, add, false," in info
    assert "sheet.addCenteredChoice(close, true, false, null)" in info
    assert "new AlertDialog.Builder(context, getResourceProvider())" in info
    assert "if (allowAdd) info.setNeutralButton(add," in info
    assert "revoke" not in info.replace("cannot be edited or revoked", "")
    assert "publish(" not in info


def test_add_requires_official_key_explicit_selection_and_current_recipient():
    info = java_block(ADMIN, "private void showCampaignTree(")
    assert "allowAdd = canAdd && BadgesConfig.hasOfficialSigningKey()" in info
    assert "boolean[] selected = {false}" in info
    assert "() -> selected[0] = true" in info
    assert "showDialog(sheet, d ->" in info
    assert "if (!selected[0]) return" in info
    assert "context == getParentActivity() && account == currentAccount" in info
    assert "operator == getUserConfig().getClientUserId() && ready()" in info
    assert "tree.equals(BadgesRepository.INSTANCE.adminCampaignTree(id))) addBadgeTo(id)" in info
    ready = java_block(ADMIN, "private boolean ready()")
    assert "BadgesConfig.hasOfficialSigningKey()" in ready
    picker = java_block(ADMIN, "private void addBadgeTo(")
    assert "if (!ready()) return" in picker
    assert "BadgePicker.show(" in picker
    assert "BadgesRepository.INSTANCE.addBadge(id, documentId, text)" in picker


def test_campaign_sheet_selection_runtime(tmp_path):
    import subprocess
    import shutil
    import pytest
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK unavailable")
    method = java_block(ADMIN, "private void showCampaignTree(")
    assert method.startswith("private void showCampaignTree("), method[:100]
    source = r"""
public class CampaignDialogHarness {
    boolean isFinished, materialDashboard = true;
    int currentAccount = 1;
    long operator = 10, opened;
    int updates;
    Context context = new Context();
    ExpressiveActionSheet sheet;
    AlertDialog classic;
    java.util.function.Consumer<Object> dismiss;
    static String tr(String ru,String en) { return ru; }
    Context getParentActivity() { return context; }
    Object getResourceProvider() { return null; }
    void update() { updates++; }
    boolean ready() { return !isFinished && context != null && BadgesConfig.hasOfficialSigningKey(); }
    void addBadgeTo(long id) { opened = id; }
    CampaignDialogHarness getUserConfig() { return this; }
    long getClientUserId() { return operator; }
    void showDialog(ExpressiveActionSheet s) { sheet=s; }
    void showDialog(ExpressiveActionSheet s, java.util.function.Consumer<Object> d) { sheet=s; dismiss=d; }
    void showDialog(AlertDialog d) { classic=d; }
    static int dp(int d) {return d;}
    static class Context {}
    static class View { static int IMPORTANT_FOR_ACCESSIBILITY_NO=0; }
    static class Gravity { static int CENTER_VERTICAL=1, START=2; }
    static class LinearLayout extends View {
        static int HORIZONTAL=0;
        static class LayoutParams {
            LayoutParams(int w,int h) {}
            LayoutParams(int w,int h,float weight) {}
            void setMarginEnd(int m) {}
        }
        LinearLayout(Context c) {}
        void setOrientation(int o) {}
        void setGravity(int g) {}
        void setPaddingRelative(int a,int b,int c,int d) {}
        void setBackground(Object o) {}
        void addView(View v,LayoutParams p) {}
    }
    static class TextView extends View { void setPaddingRelative(int a,int b,int c,int d) {} }
    static class ImageView extends View {
        enum ScaleType {FIT_CENTER}
        ImageView(Context c) {}
        void setImageResource(int id) {}
        void setScaleType(ScaleType type) {}
        void setImportantForAccessibility(int v) {}
    }
    static class R { static class drawable { static int materialless_badge_tree=1; } }
    static class ExpressiveStyle {
        int surface=1,primary=2,text=3;
        ExpressiveStyle(Object o) {}
        static Object shape(int a,int b,int c) { return null; }
        static int mix(int a,int b,float f) {return a;}
        static TextView label(Context c,String t,int s,int i,boolean b) {return new TextView();}
    }
    static class ExpressiveActionSheet {
        int buttons,views;
        Runnable action;
        ExpressiveActionSheet(Context c,Object p,String t) {}
        void addContentView(View v) {views++;}
        void prioritizeContentScrolling() {}
        void addCenteredChoice(String t,boolean p,boolean textOnly,Runnable r) {buttons=1;action=r;}
        void addConfirmationButtons(String c,String a,boolean destructive,Runnable r) {
            if (destructive) throw new AssertionError("Campaign must not be destructive");
            buttons=2;action=r;
        }
    }
    static class AlertDialog {
        interface Click { void accept(Object d,int w); }
        Click neutral;
        static class Builder {
            AlertDialog dialog=new AlertDialog();
            Builder(Context c,Object p) {}
            Builder setTitle(String t) {return this;}
            Builder setMessage(String t) {return this;}
            Builder setPositiveButton(String t,Click c) {return this;}
            Builder setNeutralButton(String t,Click c) {dialog.neutral=c;return this;}
            AlertDialog create() {return dialog;}
        }
    }
    static class AndroidUtilities { static void runOnUIThread(Runnable r) {r.run();} }
    static class SupporterBadge {
        final String kind="TREE";
        final String serial;
        SupporterBadge(String serial){this.serial=serial;}
        String label(){return serial;}
        public boolean equals(Object other) {return other instanceof SupporterBadge t && serial.equals(t.serial);}
    }
    static class SupporterSheet { static String kindName(String kind){return "Tree";} }
    static class BadgesRepository {
        static final BadgesRepository INSTANCE=new BadgesRepository();
        SupporterBadge tree;
        SupporterBadge adminCampaignTree(long id){return tree;}
    }
    static class BadgesConfig {
        static boolean key=true;
        static boolean hasOfficialSigningKey(){return key;}
    }
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    static CampaignDialogHarness start(boolean allow, boolean key) {
        BadgesConfig.key=key;
        BadgesRepository.INSTANCE.tree=new SupporterBadge("#0020");
        CampaignDialogHarness activity=new CampaignDialogHarness();
        activity.showCampaignTree(123,allow);
        return activity;
    }
    public static void main(String[] args) {
        CampaignDialogHarness a=start(true,true);
        check(a.sheet.buttons==2 && a.sheet.views==2 && a.opened==0);
        a.dismiss.accept(null); // close never advances
        check(a.opened==0);
        a=start(true,true);
        a.sheet.action.run();check(a.opened==0); // wait for dismissal
        a.dismiss.accept(null);check(a.opened==123);
        a=start(false,true);check(a.sheet.buttons==1 && a.sheet.action==null);
        a=start(true,false);check(a.sheet.buttons==1 && a.sheet.action==null);
        a=start(true,true);a.sheet.action.run();BadgesConfig.key=false;a.dismiss.accept(null);check(a.opened==0);
        a=start(true,true);a.sheet.action.run();a.currentAccount=2;a.dismiss.accept(null);check(a.opened==0);
        a=start(true,true);a.sheet.action.run();a.operator=11;a.dismiss.accept(null);check(a.opened==0);
        a=start(true,true);a.sheet.action.run();a.context=new Context();a.dismiss.accept(null);check(a.opened==0);
        a=start(true,true);a.sheet.action.run();BadgesRepository.INSTANCE.tree=new SupporterBadge("#0021");a.dismiss.accept(null);check(a.opened==0);
        a=start(true,true);a.sheet.action.run();BadgesRepository.INSTANCE.tree=null;a.dismiss.accept(null);check(a.opened==0);
        a=new CampaignDialogHarness();a.showCampaignTree(123,true);check(a.updates==1 && a.sheet==null);
        a=new CampaignDialogHarness();a.materialDashboard=false;BadgesRepository.INSTANCE.tree=new SupporterBadge("#0020");
        a.showCampaignTree(123,true);check(a.classic.neutral!=null);a.classic.neutral.accept(null,0);check(a.opened==123);
    }
""" + method + "\n}\n"
    java = tmp_path / "CampaignDialogHarness.java"
    java.write_text(source)
    subprocess.run(["javac", "-d", str(tmp_path), str(java)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "CampaignDialogHarness"], check=True)
