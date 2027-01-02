"""Dialog-list speech layout and overflow anchor surface regressions."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui"


def test_dialogs_share_chat_speech_controls_without_joining_other_rows(tmp_path):
    voice = (ROOT / "Components/FragmentContextView.java").read_text()
    panel = (ROOT / "Components/DialogsActivityTopPanelLayout.java").read_text()
    draw = java_block(voice, "protected void dispatchDraw(@NonNull Canvas canvas)")
    assert "speechPlaybackProgress.drawProgress(canvas, playButton, fraction" in draw
    assert "applySpeechControls(messageObject);" in java_block(voice, "private void checkPlayer(")
    assert "ensureSpeechControls();" in java_block(voice, "private void applySpeechControls(")
    assert "hasChatVoicePill()" in java_block(voice, "public int getStyleHeight()")
    assert "hasDialogSpeechBar()" in java_block(panel, "protected void dispatchDraw(")
    assert "independent || previousIndependent" in panel
    assert "!isIndependentPlayer(view)" in java_block(panel, "private boolean needsSharedBackground()")
    if not shutil.which("java"):
        pytest.skip("JDK required")
    source = "".join(java_block(voice, marker) for marker in (
        "public boolean hasDialogSpeechBar()", "private boolean hasChatVoicePill()",
        "public boolean hasChatSpeechBar()",
    ))
    source = source.replace("app.exteraless.appearance.ChatHeaderUiHelper", "ChatHeaderUiHelper")
    probe = tmp_path / "SpeechProbe.java"
    probe.write_text("""class SpeechProbe {
        static class ChatActivity {boolean pinnedPlateStyle(){return ChatHeaderUiHelper.separate;}}
        static class DialogsActivity {}
        static class ProfileActivity {}
        static class ChatHeaderUiHelper {
            static boolean separate;
            static boolean isSeparateButtonsStyle(){return separate;}
        }
        Object fragment;
        boolean material, chatSpeech;
        boolean hasMaterialVoiceBar(){return material;}
        """ + source + """
        static void check(boolean b){if(!b)throw new AssertionError();}
        public static void main(String[] args) {
            SpeechProbe p=new SpeechProbe();
            for(Object host:new Object[]{new DialogsActivity(),new ChatActivity(),new ProfileActivity(),new Object()})
            for(boolean material:new boolean[]{false,true})
            for(boolean speech:new boolean[]{false,true})
            for(boolean separate:new boolean[]{false,true}){
                p.fragment=host;p.material=material;p.chatSpeech=speech;
                ChatHeaderUiHelper.separate=separate;
                boolean dialogs=host instanceof DialogsActivity && material && speech;
                check(p.hasDialogSpeechBar()==dialogs);
                check(p.hasChatSpeechBar()==(dialogs ||
                    host instanceof ProfileActivity && material && speech ||
                    host instanceof ChatActivity && material && speech && separate));
            }
        }
    }""")
    subprocess.run(["java", str(probe)], check=True, timeout=30)


def test_overflow_plate_does_not_depend_on_stale_menu_width(tmp_path):
    bar = (ROOT / "ActionBar/ActionBar.java").read_text()
    menu = (ROOT / "ActionBar/ActionBarMenu.java").read_text()
    assert "float alpha = separateAlpha[i] * previewChromeFactor();" in bar
    assert "bottomPreviewChromeProgress < 0f ? 1f : bottomPreviewChromeProgress" in java_block(bar, "private float previewChromeFactor()")
    assert "float alpha = item.getAlpha() * fadeT;" in bar
    assert "separateReserved[separateCount] = item == openMenuItem && openMenuOverlay != null && openMenuOverlay.takesAnchorSurface()" in bar
    assert "separateAlpha[separateCount] = separateReserved[separateCount] ? 0f : item.getAlpha()" in bar
    if not shutil.which("java"):
        pytest.skip("JDK required")
    probe = tmp_path / "AnchorWidthProbe.java"
    probe.write_text("""import java.util.*;
    class AnchorWidthProbe {
        static class View {
            static final int VISIBLE=0;
            int visibility=VISIBLE,width=48;float alpha=1,x=0;
            int getVisibility(){return visibility;} int getWidth(){return width;}
            float getAlpha(){return alpha;} float getX(){return x;}
        }
        static class ActionBarMenuItem extends View {}
        static class ActionBarPopupWindow {
            static View anchor;static boolean isReplacedAnchor(View v){return anchor==v;}
        }
        List<View> children=new ArrayList<>();
        int getChildCount(){return children.size();}
        View getChildAt(int i){return children.get(i);}
        """+java_block(menu,"public int getItemsWidth()")+java_block(menu,"public int getItemsWidth(boolean ignoreAlpha)")+"""
        static void check(boolean b){if(!b)throw new AssertionError();}
        public static void main(String[] args) {
            AnchorWidthProbe p=new AnchorWidthProbe();
            ActionBarMenuItem overflow=new ActionBarMenuItem();
            p.children.add(overflow);
            check(p.getItemsWidth()==48);
            // During popup morph the only item disappears visually, but its slot stays.
            ActionBarPopupWindow.anchor=overflow;overflow.alpha=0;
            check(p.getItemsWidth()==48);
            ActionBarPopupWindow.anchor=null;overflow.alpha=1;
            check(p.getItemsWidth()==48);
            // Real hidden controls, such as a dock-replaced search, reserve no slot.
            overflow.alpha=0; check(p.getItemsWidth()==0 && p.getItemsWidth(true)==48);
            overflow.visibility=8; ActionBarPopupWindow.anchor=overflow;
            check(p.getItemsWidth()==0 && p.getItemsWidth(true)==0);
        }
    }""")
    subprocess.run(["java", str(probe)], check=True, timeout=30)
