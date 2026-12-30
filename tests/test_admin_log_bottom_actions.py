"""Admin-log bottom actions retain filter/help, use actual safe-area geometry."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
SOURCE = (ROOT / "org/telegram/ui/ChannelAdminLogActivity.java").read_text()


def test_log_entry_keeps_original_actions_and_uses_weighted_accessible_controls():
    create = java_block(SOURCE, "public View createView(Context context)")
    assert "new AdminLogFilterAlert2(this, currentFilter, selectedAdmins, currentChat.megagroup)" in create
    assert "adminLogFilterAlert.setCurrentAdmins(admins)" in create
    assert "currentFilter = filter;" in create and "selectedAdmins = admins;" in create
    assert "R.string.EventLogSelectedEvents" in create and "R.string.EventLogAllEvents" in create
    assert "loadMessages(true)" in create and "showDialog(adminLogFilterAlert)" in create
    assert "R.string.EventLogInfoDetail" in create and "R.string.EventLogInfoDetailChannel" in create
    assert "createMaterialLogActions(context, filterAction, helpAction)" in create
    assert "BuiltInFeatures.redesignsEnabled()" in create
    assert "bottomOverlayChatText.setOnClickListener(filterAction)" in create
    assert "bottomOverlayChat2.setButtonOnClickListener(ChatActivityChannelButtonsLayout.BUTTON_RECENT_ACTIONS_INFO, helpAction)" in create

    panel = java_block(SOURCE, "private void createMaterialLogActions(")
    assert "materialLogActions.setLayoutDirection(LocaleController.isRTL" in panel
    assert "new LinearLayout.LayoutParams(0, dp(48), 1f)" in panel
    assert "settingsParams.setMarginEnd" in panel
    assert "new LinearLayout.LayoutParams(dp(48), dp(48))" in panel
    assert "LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 56, Gravity.BOTTOM, 0, 0, 0, 5)" in panel
    assert "makeViewWrapContent" not in panel
    assert "IconsResources(base)" in panel
    assert "icons.getDrawable(R.drawable.msg_settings)" in panel
    assert "icons.getDrawable(R.drawable.msg_help)" in panel
    assert "filterAction.onClick(v)" in panel and "helpAction.onClick(v)" in panel
    assert panel.count("TapFeedback.perform(v)") == 2 and panel.count("MaterialMotion.pressCard(") == 2
    assert "materialLogHelp.setContentDescription" in panel
    assert "materialLogSettings.setContentDescription" in panel
    colors = java_block(SOURCE, "private void updateMaterialLogActionColors(")
    assert "ChatHeaderUiHelper.getButtonFillColor(resourceProvider)" in colors
    assert "calculateContrast(text, fill) < 4.5" in colors
    assert "updateMaterialLogActionColors();" in java_block(SOURCE, "public void onThemeColorsChanged()")


def test_actual_inset_geometry_reserves_panel_without_accumulating_padding(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK unavailable")
    insets = java_block(SOURCE, "public WindowInsetsCompat onInsetsInternal(")
    assert "super.onInsetsInternal(view, insets)" in insets
    assert "AndroidUtilities.getDefaultWindowInsets(insets, false)" in insets
    assert "actionBar.isSearchFieldVisible()" in insets
    assert "visibleDialog == null || !visibleDialog.isShowing()" in insets
    assert "Math.max(system.bottom, ime)" in insets

    actual = java_block(SOURCE, "private void updateMaterialLogActionInsets(")
    actual = actual.replace("app.exteraless.appearance.ChatHeaderUiHelper", "ChatHeaderUiHelper")
    probe = tmp_path / "AdminLogInsets.java"
    probe.write_text(
        """class AdminLogInsets {
            static class ChatHeaderUiHelper { static int getInputEdgeMargin(){return 10;} }
            static int dp(int d){return d;}
            static class Panel {
                int left,right,y;
                void setPadding(int l,int t,int r,int b){left=l;right=r;}
                void setTranslationY(int v){y=v;}
            }
            static class ListView {
                int left=3,top=111,right=4,bottom,updates;
                int getPaddingLeft(){return left;}int getPaddingTop(){return top;}
                int getPaddingRight(){return right;}int getPaddingBottom(){return bottom;}
                void setPadding(int l,int t,int r,int b){left=l;top=t;right=r;bottom=b;updates++;}
            }
            static class Fade {int bottom;void setFadeZoneBottom(int b){bottom=b;}}
            Panel materialLogActions=new Panel();
            ListView chatListView=new ListView(); Fade chatActivityFadeView=new Fade();
            int recommendedAdditionalSizeY=300;
        """ + actual +
        """
            static void check(boolean b){if(!b)throw new AssertionError();}
            public static void main(String[] args) {
                AdminLogInsets p=new AdminLogInsets();
                p.updateMaterialLogActionInsets(0,0,20);
                check(p.materialLogActions.left==10 && p.materialLogActions.right==10);
                check(p.materialLogActions.y==-20 && p.chatActivityFadeView.bottom==84);
                check(p.chatListView.bottom==384 && p.chatListView.left==3 && p.chatListView.top==111 && p.chatListView.right==4);
                p.updateMaterialLogActionInsets(0,0,20);check(p.chatListView.updates==1);
                p.updateMaterialLogActionInsets(50,30,260);
                check(p.materialLogActions.left==60 && p.materialLogActions.right==40 && p.materialLogActions.y==-260);
                check(p.chatListView.bottom==624 && p.chatActivityFadeView.bottom==324);
                p.updateMaterialLogActionInsets(50,30,20);check(p.chatListView.bottom==384);
                p.materialLogActions=null;p.updateMaterialLogActionInsets(0,0,0);check(p.chatListView.bottom==384);
            }
        }"""
    )
    subprocess.run([javac, "-d", str(tmp_path), str(probe)], check=True, timeout=30)
    subprocess.run([java, "-cp", str(tmp_path), "AdminLogInsets"], check=True, timeout=30)
