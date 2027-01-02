"""The three independently drawn chat capsules share one measured animated row stack."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
def test_chat_header_capsule_geometry_and_blur(tmp_path):
    helper = (ROOT / "app/exteraless/appearance/ChatHeaderUiHelper.java").read_text()
    chat = (ROOT / "org/telegram/ui/ChatActivity.java").read_text()
    animated = (ROOT / "org/telegram/ui/Components/AnimatedLinearLayout.java").read_text()
    stack = (ROOT / "org/telegram/ui/Components/ChatActivityTopPanelLayout.java").read_text()
    voice = (ROOT / "org/telegram/ui/Components/FragmentContextView.java").read_text()
    translate = (ROOT / "org/telegram/ui/Components/TranslateButton.java").read_text()
    features = (ROOT / "app/exteraless/features/BuiltInFeatures.java").read_text()
    settings = (ROOT / "app/exteraless/settings/MateriallessSettingsActivity.java").read_text()
    plate = (ROOT / "app/exteraless/appearance/PlateStyle.java").read_text()
    header = (ROOT / "app/exteraless/appearance/HeaderPlate.java").read_text()
    backup = (ROOT / "tw/nekomimi/nekogram/helpers/SettingsBackupPolicy.java").read_text()
    width = java_block(chat, "private void checkUi_topPanelLayoutWidth()")
    assert "final int vertical = dp(7)" in width
    assert "topPanelLayout.setPadding(edge + (int) sideMenu, vertical, edge, vertical)" in width
    assert "pinnedPlateRect.set(left, inset, right, panel.getHeight() - inset)" in chat
    assert "getItemSpacing()" in stack and "Math.max(0, visible - 1) * spacing" in animated
    assert "updateTranslatePanelGap" not in chat and "setPinnedGap" not in translate
    assert "drawRoundRect(0, inset, getWidth(), getHeight() - inset" in translate
    assert "voicePlateClip.addRoundRect" in voice and "canvas.clipPath(voicePlateClip)" in voice
    assert "frameLayout.setBackground(null)" in java_block(voice,"private void updateAudioSurfaceBackground()")
    assert "if (voiceSave != -1) canvas.restoreToCount(voiceSave)" in voice
    assert "hasChatVoicePill() ? 14 : 15" in voice
    assert "hasIndependentPlate(entry.item.view)" in stack
    assert "SurfaceControlsPicker.header(" in settings
    controls = (ROOT / "app/exteraless/appearance/SurfaceControlsPicker.java").read_text()
    assert "Шапка и панели" in controls and "setHeaderSurfaceOptions" in controls
    assert '"chat_header_stack_blur"' in backup
    assert "chatHeaderStack && BuiltInFeatures.chatHeaderStackBlur()" in header
    assert "stackBlur || BuiltInFeatures.headerPlateBlur()" in header
    assert "headerPlate.setChatHeaderBottom" in chat
    assert "bottom - fadeTail" in plate
    assert "topPanelLayout.getY() + topPanelLayout.getPaddingTop()" in java_block(chat, "private void checkUi_headerPlate()")
    assert "HeaderPlate.chatStackFadeTail()" in chat
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    gap = java_block(helper,"public static int getTopPanelPillGap()")
    row = java_block(helper,"public static int getTopPanelRowHeightDp()")
    inset = java_block(helper,"public static int getTopPanelPillInset()")
    align = java_block(helper,"public static float getAlignedTopPanelTranslation(")
    originalY = java_block(helper,"public static float getTopPanelTranslationY(").replace("app.exteraless.features.BuiltInFeatures.", "")
    pref = java_block(features,"public static boolean chatHeaderStackBlur()")
    const = "CHAT_HEADER_STACK_BLUR"
    spacing = java_block(animated,"public int getSpacingEnd(boolean isLast)")
    test = tmp_path / "HeaderProbe.java"
    test.write_text('''import java.util.HashMap;
    import java.util.function.IntSupplier;
    class HeaderProbe{
      static class AndroidUtilities{static int dp(int d){return d;}}
      static boolean separate=true,redesign=true,m3=true,original;
      static boolean originalTelegramHeaders(){return original;}
      static boolean isSeparateButtonsStyle(){return separate;}
      static boolean isMaterial3ChatHeaderStyle(){return m3;}
      static class ActionBar{static int VISIBLE=0;int visibility=0, height=90, extra=5;float y=0;
        int getVisibility(){return visibility;}int getMeasuredHeight(){return height;}
        float getY(){return y;}int getExtraHeight(){return extra;}static int getCurrentActionBarHeight(){return 56;}}
      static class ChatActivityTopPanelLayout{int top=90,padding=7;
        int getTop(){return top;}int getPaddingTop(){return padding;}boolean hasMaterialChatSpacing(){return separate;}}
      static final String CHAT_HEADER_STACK_BLUR="chat_header_stack_blur",HEADER_PLATE_BLUR="header_plate_blur";
      static HashMap<String,Boolean> values=new HashMap<>();
      static boolean redesignsEnabled(){return redesign;}
      static boolean headerRedesignsEnabled(){return redesign;}
      static boolean bool(String key,boolean fallback){return values.getOrDefault(key,fallback);}
      static IntSupplier itemSpacing=HeaderProbe::getTopPanelPillGap;
    '''+gap+row+inset+align+originalY+pref+spacing+'''
      static void check(boolean b){if(!b)throw new AssertionError();}
      public static void main(String[] args){
        HeaderProbe p=new HeaderProbe();
        check(getTopPanelRowHeightDp()==48&&getTopPanelPillInset()==1);
        check(p.getSpacingEnd(false)+2*getTopPanelPillInset()==6);
        check(p.getSpacingEnd(true)==0);
        // Any visible subset uses the same shell size regardless of its predecessor.
        int top=0;
        for(int i=0;i<3;i++){int pillBottom=top+48-1;top+=48+p.getSpacingEnd(i==2);
          if(i<2)check(top+1-pillBottom==6);}
        check(top==152);
        ActionBar a=new ActionBar();ChatActivityTopPanelLayout panel=new ChatActivityTopPanelLayout();
        float translation=getAlignedTopPanelTranslation(a,panel,getTopPanelTranslationY(0,0,0));
        check(panel.getTop()+panel.getPaddingTop()+1+translation==a.height-a.extra-(56-46)/2+6);
        separate=false;check(getAlignedTopPanelTranslation(a,panel,4)==4);
        for(boolean m:new boolean[]{false,true}){
            m3=m;
            original=false;check(getTopPanelTranslationY(12,4,.5f)==(m ? 9f : 5f));
            original=true;check(getTopPanelTranslationY(12,4,.5f)==(m ? 9f : 5f));
        }
        check(chatHeaderStackBlur());values.put(HEADER_PLATE_BLUR,false);check(!chatHeaderStackBlur());
        values.put(CHAT_HEADER_STACK_BLUR,true);check(chatHeaderStackBlur());
        values.put(CHAT_HEADER_STACK_BLUR,false);values.put(HEADER_PLATE_BLUR,true);check(!chatHeaderStackBlur());
        redesign=false;values.put(CHAT_HEADER_STACK_BLUR,true);check(!chatHeaderStackBlur());
      }
    }''')
    subprocess.run([javac,"-d",str(tmp_path),str(test)],check=True,timeout=30)
    subprocess.run([java,"-cp",str(tmp_path),"HeaderProbe"],check=True,timeout=30)


def test_music_player_owns_rounded_row_without_stock_or_shared_backing(tmp_path):
    voice = (ROOT / "org/telegram/ui/Components/FragmentContextView.java").read_text()
    stack = (ROOT / "org/telegram/ui/Components/ChatActivityTopPanelLayout.java").read_text()
    dialogs = (ROOT / "org/telegram/ui/Components/DialogsActivityTopPanelLayout.java").read_text()
    player = (ROOT / "app/exteraless/player/PlayerBarView.java").read_text()
    assert "setClipToOutline(true)" in player
    assert "invalidateOutline()" in java_block(player, "public void applyStyle(")
    assert "updateAudioSurfaceBackground();" in java_block(voice, "private void updateStyleLayout()")
    assert "updateStyleLayout();" in java_block(voice, "private void checkMd3Bar()")
    dialogs_draw = java_block(dialogs, "protected void dispatchDraw(")
    assert "hasMaterialMusicBar()" in dialogs_draw
    assert "canvas.clipRect(0, top, getWidth(), bottom, Region.Op.DIFFERENCE);" in dialogs_draw
    assert "isIndependentPlayer(view)" in java_block(dialogs, "private boolean needsSharedBackground()")
    assert "hasMaterialMusicBar()" in java_block(dialogs, "private boolean isIndependentPlayer(View view)")
    java = shutil.which("java")
    if not java:
        pytest.skip("JDK required")
    probe = tmp_path / "MusicPlate.java"
    probe.write_text('''import java.util.HashMap;
    class MusicPlate {
        static class View {}
        static class TranslateButton extends View {boolean drawsGlassPlate(){return true;}}
        static class FragmentContextView extends View {
            final View parent = new View();
            View getParent(){return parent;}
            boolean md3Music, voice, materialChatSpacing;
            static final int STYLE_AUDIO_PLAYER=1;
            int currentStyle=STYLE_AUDIO_PLAYER;
            static class ChatActivity {}
            Object fragment;
            boolean original=false;
            boolean usesRedesignedTopPlayer(){return !original;}
            static class Theme {static final int key_inappPlayerBackground=17;}
            int getThemedColor(int color){return color;}
            boolean hasMaterialVoiceBar(){return currentStyle==STYLE_AUDIO_PLAYER && !md3Music && voice;}
            static class Frame {
                Object background, tag;
                void setBackground(Object b){background=b;}
                void setBackgroundColor(int color){background=color;}
                void setTag(Object t){tag=t;}
            }
            final Frame frameLayout = new Frame();
    ''' + java_block(voice,"public boolean hasMaterialMusicBar()") +
        java_block(voice,"private void updateAudioSurfaceBackground()") + '''
        }
        final HashMap<View,Integer> independentBackgrounds = new HashMap<>();
        boolean materialChatSpacing;
        View pinnedMessagePanel;
        FragmentContextView callFragmentContextView = new FragmentContextView();
    ''' + java_block(stack,"private boolean hasIndependentPlate(View view)") + '''
        static void check(boolean b){if(!b)throw new AssertionError();}
        public static void main(String[] args) {
            var p = new MusicPlate();
            var ctx = p.callFragmentContextView;
            var other = new View();
            ctx.updateAudioSurfaceBackground();
            check(ctx.frameLayout.background!=null && ctx.frameLayout.tag!=null);
            check(!p.hasIndependentPlate(ctx.parent));
            // Music paints its own rounded card when opted-in outside original mode, with or without row spacing.
            ctx.md3Music=true;
            ctx.updateAudioSurfaceBackground();
            check(ctx.frameLayout.background==null && ctx.frameLayout.tag==null);
            for (boolean spaced : new boolean[]{true,false}){
                p.materialChatSpacing=spaced;
                check(p.hasIndependentPlate(ctx.parent) && p.hasIndependentPlate(ctx));
                check(!p.hasIndependentPlate(other));
            }
            // Voice and classic playback still switch back to their pre-existing rules.
            ctx.md3Music=false;ctx.voice=true;p.materialChatSpacing=true;
            ctx.updateAudioSurfaceBackground();
            check(ctx.frameLayout.background==null && p.hasIndependentPlate(ctx.parent));
            p.materialChatSpacing=false;check(!p.hasIndependentPlate(ctx.parent));
            ctx.voice=false;ctx.updateAudioSurfaceBackground();
            check(ctx.frameLayout.background!=null && ctx.frameLayout.tag!=null);
            // Original Telegram chat mini-player draws on the parent's native glass.
            ctx.fragment=new FragmentContextView.ChatActivity();ctx.original=true;
            ctx.updateAudioSurfaceBackground();
            check(ctx.frameLayout.background==null && ctx.frameLayout.tag==null);
            check(!p.hasIndependentPlate(ctx.parent));
            ctx.original=false;ctx.updateAudioSurfaceBackground();
            check(ctx.frameLayout.background!=null && ctx.frameLayout.tag!=null);
            // Calls are not treated as music, even with a stale music flag.
            ctx.currentStyle=2;ctx.md3Music=true;
            check(!p.hasIndependentPlate(ctx.parent));
            p.independentBackgrounds.put(other,1);
            check(p.hasIndependentPlate(other));
        }
    }''')
    subprocess.run([java,str(probe)],check=True,timeout=30)
