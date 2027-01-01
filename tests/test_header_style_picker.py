"""Regression coverage for the four persisted header presets and their shared preview."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
HELPER = (JAVA / "app/exteraless/appearance/ChatHeaderUiHelper.java").read_text()
FEATURES = (JAVA / "app/exteraless/features/BuiltInFeatures.java").read_text()
PICKER = (JAVA / "app/exteraless/appearance/HeaderStylePicker.java").read_text()
SETTINGS = (JAVA / "app/exteraless/settings/MateriallessSettingsActivity.java").read_text()


def test_picker_is_staged_and_uses_actual_rendering_roles():
    assert 'link("headerStyle"' in SETTINGS
    assert "HeaderStylePicker.create(" in SETTINGS
    assert "BuiltInFeatures.setInt(BuiltInFeatures.HEADER_STYLE, selected[0]);" in PICKER
    assert PICKER.index(".setPositiveButton(") < PICKER.index("BuiltInFeatures.setInt(")
    assert "for (int id = 0; id < choices.length; id++)" in PICKER
    assert "HEADER_STYLE_ORIGINAL" in PICKER and "Telegram · оригинал" in PICKER
    assert "if (style == BuiltInFeatures.HEADER_STYLE_ORIGINAL)" in PICKER
    assert "Theme.key_actionBarDefault" in PICKER
    for method in ("getEdgeMargin(style)", "getHeaderGap(style)",
                   "getHeaderButtonFillColor(provider, style)",
                   "getHeaderButtonIconColor(provider, style)",
                   "getHeaderOutlineColor(provider, style)"):
        assert method in PICKER
    assert "LocaleController.isRTL" in PICKER
    for source in ("org/telegram/ui/ActionBar/ActionBar.java",
                   "org/telegram/ui/ActionBar/SimpleActionBar.java"):
        body = (JAVA / source).read_text()
        assert "ChatHeaderUiHelper.getHeaderButtonFillColor(" in body
        assert "ChatHeaderUiHelper.drawHeaderOutline(" in body
    assert "ChatHeaderUiHelper.getInputEdgeMargin()" in (
        JAVA / "org/telegram/ui/Components/chat/layouts/ChatActivityChannelButtonsLayout.java"
    ).read_text()


def test_geometry_and_preference_fallback(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    methods = "\n".join(java_block(HELPER, name) for name in (
        "public static int getHeaderStyle()", "public static boolean isSeparateButtonsStyle()",
        "public static boolean isSeparateControlsStyle()", "public static void applyChatHeaderGlassStyle(ActionBar actionBar)",
        "public static int getInputEdgeMargin()", "public static int getInputGap()",
        "public static int getEdgeMargin()", "public static int getEdgeMargin(int style)",
        "public static int getLeftGap()", "public static int getRightGap()",
        "public static int getHeaderGap(int style)", "public static int getTitleInsetWithBackButton()",
        "public static int getCenteredChatTitleWidth(int containerWidth)",
        "public static int getCenteredChatRightMargin(int visibleMenuWidth)",
    )).replace("app.exteraless.appearance.", "").replace("app.exteraless.features.", "")
    preference = "\n".join(java_block(FEATURES, name) for name in ("public static int headerStyle()", "public static boolean originalTelegramHeaders()", "public static boolean headerRedesignsEnabled()"))
    source = tmp_path / "HeaderPresetProbe.java"
    source.write_text("""
class HeaderPresetProbe {
    static double density=1;
    static class AndroidUtilities {static int dp(int d){return (int)Math.ceil(d*density);}}
    static boolean legacy=false, backdrop=false, ios=false;
    static boolean isMaterial3ChatHeaderStyle(){return legacy;}
    static class HeaderPlate {static boolean enabled(){return backdrop;}}
    static class ActionBar { boolean separate; void setSeparateGlassButtons(boolean value){separate=value;} }
    static class ApplicationLoader {static Object applicationContext=new Object();}
    static class BuiltInFeatures {
        static final String HEADER_STYLE="header_style";
        static final int HEADER_STYLE_ORIGINAL=3;
        static Object stored=0; static boolean master=true;
        static boolean redesignsEnabled(){return master;}
        static int integer(String key,int fallback){return (Integer)stored;}
    """ + preference + """
    }
    """ + methods + """
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args) {
        for(double d : new double[]{.75,1,1.25,2,2.625,4}) {
            density=d;
            for(int style=0;style<3;style++){
                BuiltInFeatures.stored=style;
                int edge=AndroidUtilities.dp(21)/2, gap=AndroidUtilities.dp(25)/2;
                check(getHeaderStyle()==style);
                check(getInputEdgeMargin()==edge && getInputGap()==gap);
                check(getEdgeMargin()==(style==1?AndroidUtilities.dp(16):style==2?AndroidUtilities.dp(4):edge));
                check(getRightGap()==getLeftGap());
                check(getRightGap()==(style==0?gap:AndroidUtilities.dp(6)));
                check(getTitleInsetWithBackButton()==getEdgeMargin()+AndroidUtilities.dp(46)+getLeftGap());
                // Every Materialless preset, even style 0 with no backdrop, owns opaque capsules.
                check(isSeparateButtonsStyle());
                for(boolean b:new boolean[]{false,true}) for(boolean l:new boolean[]{false,true}) for(boolean i:new boolean[]{false,true}) {
                    backdrop=b; legacy=l; ios=i;
                    check(isSeparateButtonsStyle());
                    ActionBar bar=new ActionBar(); applyChatHeaderGlassStyle(bar); check(bar.separate);
                    // The prior composer behavior is not dragged along with the header fix.
                    check(isSeparateControlsStyle()==(style!=0||b||l));
                }
                backdrop=legacy=ios=false;
                for(int screenDp:new int[]{240,320,360,600,1080}) {
                    int w=AndroidUtilities.dp(screenDp), l=getTitleInsetWithBackButton();
                    int button=AndroidUtilities.dp(46);
                    for(int extraActions:new int[]{0,1,2}) {
                        int menu=extraActions*(AndroidUtilities.dp(48)+2*AndroidUtilities.dp(2));
                        int r=w-getCenteredChatRightMargin(menu);
                        int titleWidth=getCenteredChatTitleWidth(r-l);
                        if(r-l>=button+getRightGap()) {
                            check(r-button-(l+titleWidth)==getRightGap());
                            if(extraActions==0) {
                                check(w-r==getEdgeMargin());
                                check(l+titleWidth/2.0==w/2.0);
                            } else {
                                int menuCircleLeft=w-menu+2*AndroidUtilities.dp(3)-getEdgeMargin();
                                check(menuCircleLeft-r==getRightGap());
                            }
                        } else check(titleWidth==0);
                    }
                }
            }
        }
        BuiltInFeatures.master=false;
        check(getHeaderStyle()==0 && !isSeparateButtonsStyle() && BuiltInFeatures.headerStyle()==2);
        BuiltInFeatures.master=true;
        check(getHeaderStyle()==2 && isSeparateButtonsStyle());
        BuiltInFeatures.stored=3; check(getHeaderStyle()==3 && !isSeparateButtonsStyle());
        check(BuiltInFeatures.originalTelegramHeaders() && !BuiltInFeatures.headerRedesignsEnabled() && isSeparateControlsStyle());
        legacy=true; backdrop=true; ios=true; check(!isSeparateButtonsStyle() && isSeparateControlsStyle());
        ActionBar reused=new ActionBar(); reused.separate=true;
        applyChatHeaderGlassStyle(reused); check(!reused.separate);
        BuiltInFeatures.master=false; check(!isSeparateControlsStyle());
        BuiltInFeatures.stored=0; check(!isSeparateButtonsStyle());
        reused.separate=true; applyChatHeaderGlassStyle(reused); check(!reused.separate);
        BuiltInFeatures.master=true; legacy=false;
        for(Object malformed : new Object[]{-1,4,"2"}) {
            BuiltInFeatures.stored=malformed; check(getHeaderStyle()==0);
        }
        legacy=true; check(isSeparateButtonsStyle());
        ApplicationLoader.applicationContext=null; check(getHeaderStyle()==0);
    }
}
""")
    subprocess.run([javac, "-d", str(tmp_path), str(source)], check=True)
    subprocess.run([java, "-cp", str(tmp_path), "HeaderPresetProbe"], check=True)


def test_ios_header_places_avatar_and_title_in_independent_touchable_plates():
    chat = (JAVA / "org/telegram/ui/ChatActivity.java").read_text()
    bar = (JAVA / "org/telegram/ui/ActionBar/ActionBar.java").read_text()
    avatar = (JAVA / "org/telegram/ui/Components/ChatAvatarContainer.java").read_text()
    assert "&& (avatarContainer.hasSeparatedCenteredHeader() || useSavedHeaderActions())) {" in chat
    assert "!app.exteraless.features.BuiltInFeatures.originalTelegramHeaders()" in chat
    assert "headerItem.setForceHidden(isTitleCentered() && avatarContainer.hasVisibleAvatar());" in chat
    assert "case MODE_SEARCH, MODE_SAVED, MODE_QUICK_REPLIES, MODE_WELCOME_MESSAGES, MODE_EDIT_BUSINESS_LINK -> false" in chat
    measure = java_block(bar, "protected void measureChildWithMargins(")
    assert "avatar.hasSeparatedCenteredHeader()" in measure
    assert "lp.leftMargin = (int) getTitlePlateVisibleLeft();" in measure
    assert "lp.rightMargin = app.exteraless.appearance.ChatHeaderUiHelper.getCenteredChatRightMargin(menuWidth);" in measure
    draw = java_block(bar, "protected void dispatchDraw(", after="private Path sectionsPath;")
    # The outer 46dp avatar plate uses exactly the same solid theme draw as
    # the title and back plate, and is omitted only while its menu owns it.
    assert "getCenteredChatTitleWidth(centeredAvatar.getWidth()) + p" in draw
    assert "avatarLeft - p, t, avatarLeft + s + p, b, p, centeredAvatar.getAlpha()" in draw
    assert "openMenuItem.getAnchor() != avatarView" in draw
    assert "drawSolidShape(canvas, edgeMargin - p" in draw
    measure_avatar = java_block(avatar, "protected void onMeasure(")
    assert "splitHeader ? dp(46)" in measure_avatar
    assert "getCenteredChatTitleWidth(width) - dp(20)" in measure_avatar
    layout = java_block(avatar, "protected void onLayout(")
    assert "avatarLeft = getWidth() - avatarImageView.getMeasuredWidth();" in layout
    assert "getCenteredChatTitleWidth(getWidth()) - titleTextView.getMeasuredWidth()" in layout
    assert "getCenteredChatTitleWidth(getWidth()) - subtitleTextView.getMeasuredWidth()" in layout
    assert "menuItem.setAnchor(avatarImageView);" in java_block(avatar, "public void setAvatarOptionsMenuItem(")
    assert "item.getAnchor() == avatarView" in java_block(bar, "public boolean getMenuItemGlassRect(")


def test_live_header_preview_is_reusable_theme_aware_and_draft_only():
    factory = java_block(PICKER, "public static Preview createPreview(")
    assert "new Preview(context, provider, style, backdrop, blurMode, chatPlate)" in factory
    state = java_block(PICKER, "public void setState(")
    assert "invalidate();" in state and "BuiltInFeatures.set" not in state
    assert "livePreview.setState(choice, backdrop, blurMode, chatPlate)" in PICKER
    assert "BuiltInFeatures.bool(BuiltInFeatures.CHAT_HEADER_STACK_BLUR, blur)" in PICKER
    assert "new IconsResources(resources)" in PICKER
    for icon in ("ic_ab_back", "outline_header_search", "ic_ab_other", "msg_pinnedlist"):
        assert "R.drawable." + icon in PICKER
    assert "R.drawable.ic_ab_done" not in PICKER
    assert "new AvatarDrawable(provider)" in PICKER
    assert "Theme.getCachedWallpaperNonBlocking()" in PICKER
    assert "getConstantState().newDrawable(resources).mutate()" in PICKER
    for key in ("chat_wallpaper", "chat_inBubble", "chat_outBubble",
                "chat_messageTextIn", "chat_messageTextOut"):
        assert "Theme.key_" + key in PICKER
    assert "blurMode == 2 ? pinBottom" in PICKER
    assert "AppearancePreviewScene.blurAvailable() && canvas.isHardwareAccelerated()" in PICKER
    assert "RenderEffect.createBlurEffect" in PICKER


def test_original_header_hides_ineffective_legacy_header_switches_without_mutating_them():
    source = (JAVA / 'app/exteraless/settings/OpenExteraAppearanceActivity.java').read_text()
    rows = java_block(source, 'private void addAppearanceBasicsRows()')
    assert 'BuiltInFeatures.headerRedesignsEnabled() ? addRow("md3ChatHeader") : -1' in rows
    assert 'BuiltInFeatures.headerRedesignsEnabled() ? addRow("iosChatHeader") : -1' in rows
    assert 'AppearanceConfig.newChatHeaderStyle()' in java_block(source, 'private int md3SelectedCount()')
    assert 'AppearanceConfig.iosChatHeader()' in java_block(source, 'private int iosSelectedCount()')
    assert 'if (BuiltInFeatures.headerRedesignsEnabled()) AppearanceConfig.newChatHeaderStyle.setConfigBool(enable);' in java_block(source, 'private void toggleAllMd3Styles()')
    assert 'if (BuiltInFeatures.headerRedesignsEnabled()) AppearanceConfig.iosChatHeader.setConfigBool(enable);' in java_block(source, 'private void toggleAllIosStyles()')
    assert 'MD3_STYLE_COUNT - (BuiltInFeatures.headerRedesignsEnabled() ? 0 : 1)' in source
    assert 'IOS_STYLE_COUNT - (BuiltInFeatures.headerRedesignsEnabled() ? 0 : 1)' in source
