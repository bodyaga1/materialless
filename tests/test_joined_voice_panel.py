"""Regression coverage for the shared pin + voice/round mini-player surface."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
GEOMETRY = ROOT / "app/exteraless/appearance/JoinedVoicePanelGeometry.java"


@pytest.mark.skipif(not shutil.which("javac"), reason="JDK required")
def test_joined_surface_grows_and_reverses_without_shifting_first_edge(tmp_path):
    probe = tmp_path / "JoinedVoiceProbe.java"
    probe.write_text("""
import app.exteraless.appearance.JoinedVoicePanelGeometry;
class JoinedVoiceProbe {
    static void same(float actual, float expected) {
        if (Math.abs(actual-expected)>0.01f) throw new AssertionError(actual + " != " + expected);
    }
    public static void main(String[] args) {
        for (int density = 1; density <= 6; density++) {
            float pinTop=7*density, pinBottom=55*density;
            float voiceTop=59*density, voiceBottom=107*density;
            // Pinned-only -> voice row -> pinned-only: exact endpoints and
            // monotonic reversible extension including the old 4dp gap.
            same(JoinedVoicePanelGeometry.top(pinTop, voiceTop), pinTop);
            same(JoinedVoicePanelGeometry.bottom(pinBottom, voiceBottom,0),pinBottom);
            same(JoinedVoicePanelGeometry.bottom(pinBottom, voiceBottom,1),voiceBottom);
            float previous=pinBottom;
            for (int index=0; index<=100; index++) {
                float t=index/100f;
                float bottom=JoinedVoicePanelGeometry.bottom(pinBottom,voiceBottom,t);
                if (bottom < previous) throw new AssertionError("non-monotonic expansion");
                same(bottom,pinBottom+(voiceBottom-pinBottom)*t);
                previous=bottom;
                // Pin appearing/disappearing while voice stays visible.
                // Its row moves into the old top position without moving the top plate.
                same(JoinedVoicePanelGeometry.top(pinTop,pinTop+52*density*t),pinTop);
            }
            same(JoinedVoicePanelGeometry.bottom(pinBottom,voiceBottom,-1),pinBottom);
            same(JoinedVoicePanelGeometry.bottom(pinBottom,voiceBottom,2),voiceBottom);
            // Voice then translation, as used by the shared surface. The
            // second row extends the existing union instead of opening a new plate.
            float translationBottom=voiceBottom+52*density;
            previous=voiceBottom;
            for(int i=0;i<=100;i++) {
                float fraction=i/100f;
                float first=JoinedVoicePanelGeometry.bottom(pinBottom,voiceBottom,1f);
                float bottom=JoinedVoicePanelGeometry.bottom(first,translationBottom,fraction);
                if(bottom<previous) throw new AssertionError("third row shrink");
                previous=bottom;
            }
            same(previous,translationBottom);
        }
    }
}
""")
    subprocess.run(["javac", "-d", str(tmp_path), str(GEOMETRY), str(probe)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "JoinedVoiceProbe"], check=True)


def test_real_chat_pin_and_playback_paths_use_one_surface_and_original_handlers():
    chat = (ROOT / "org/telegram/ui/ChatActivity.java").read_text()
    stack = (ROOT / "org/telegram/ui/Components/ChatActivityTopPanelLayout.java").read_text()
    voice = (ROOT / "org/telegram/ui/Components/FragmentContextView.java").read_text()
    draw = java_block(stack, "protected void dispatchDraw(")
    assert "drawJoinedVoicePlate(canvas);" in draw
    assert "super.dispatchDraw(canvas);" in draw
    assert "drawingJoinedVoice = false;" in draw
    surface = java_block(stack, "private void drawJoinedVoicePlate(")
    assert "JoinedVoicePanelGeometry.bottom(pinBottom, firstBottom, firstAlpha)" in surface
    assert "getMetadata().getTotalHeight()" in surface
    assert "Math.max(pinAlpha, firstAlpha)" in surface
    assert "if (pinEntry == null) return;" in surface
    assert "top > upperTop + dp(1) && top < lowerTop - dp(1)" in java_block(stack, "private boolean canJoin(")
    assert "canvas.clipPath(joinedVoiceClip)" in java_block(stack, "protected boolean drawChild(")
    assert "setPinnedMessagePanel(pinnedMessageView)" in java_block(chat, "private void createPinnedMessageView(")
    assert "topPanelLayout.isDrawingJoinedPin(panel)" in java_block(chat, "private void drawPinnedTextPlate(")
    assert "isDrawingJoinedVoice(this)" in java_block(voice, "protected void dispatchDraw(@NonNull Canvas canvas)")
    assert "if (!joined)" in java_block(voice, "protected void dispatchDraw(@NonNull Canvas canvas)")
    speech_draw = java_block(voice, "protected void dispatchDraw(@NonNull Canvas canvas)")
    assert "speechPlaybackProgress.drawProgress(canvas, playButton, fraction" in speech_draw
    assert "getThemedColor(Theme.key_inappPlayerPlayPause), playing" in speech_draw
    assert "controller.isPlayingMessage(speechMessage) && !controller.isMessagePaused()" in speech_draw
    assert "drawVoiceControlPlate(canvas, playbackSpeedButton, button)" not in java_block(speech_draw, "if (speechBar)")
    assert "drawVoiceControlPlate(canvas, playButton, button)" not in java_block(speech_draw, "if (speechBar)")
    assert ".add(NotificationCenter.messagePlayingDidSeek)" in voice

    assert "drawVoiceControlPlate(canvas, playbackSpeedButton, button)" in speech_draw
    assert "speechPlaybackProgress.bind(message.currentAccount, message.getDialogId())" in voice
    player = java_block(voice, "private void checkPlayer(")
    assert "messageObject.isVoice() || messageObject.isRoundVideo()" in player
    assert "applySpeechControls(messageObject);" in player
    assert "chatSpeech && hasChatVoicePill()" in java_block(voice, "public boolean hasChatSpeechBar()")
    controls = java_block(voice, "private void applySpeechControls(")
    assert "speechAvatar.getImageReceiver().setCurrentAccount(message.currentAccount)" in controls
    assert "message.messageOwner.fwd_from.from_name != null" in controls
    assert "playButton.setLayoutParams(" in controls and "setOnClickListener(" not in controls
    reset = java_block(voice, "private void resetSpeechControls(")
    assert "speechAvatar.setVisibility(GONE)" in reset and "speechAvatar.setImageDrawable(null)" in reset
    assert "playButton.setLayoutParams(LayoutHelper.createFrame(36, 36, Gravity.TOP | Gravity.LEFT" in reset
    assert "MaterialMotion.enabled()" in java_block(stack, "public void setViewVisible(")
    assert " ? 1.5f : 5f" in java_block(stack, "protected void onMeasure(")


def test_translation_registers_native_row_and_shared_plate(tmp_path):
    chat = (ROOT / 'org/telegram/ui/ChatActivity.java').read_text()
    stack = (ROOT / 'org/telegram/ui/Components/ChatActivityTopPanelLayout.java').read_text()
    translate = (ROOT / 'org/telegram/ui/Components/TranslateButton.java').read_text()
    entry = java_block(chat, 'private void createTranslateButton(')
    assert 'setTranslationPanel(translateButton)' in entry
    assert 'toggleTranslatingDialog(getDialogId())' in entry
    assert 'protected void onCloseClick()' in entry
    assert 'getHeaderButtonFillColor(themeDelegate)' in entry
    assert 'topPanelLayout.setViewVisible(translateButton, showTranslate, animated)' in chat
    assert 'translationPanel.setJoinedPlate(drawingJoinedTranslation)' in stack
    assert 'if (!glassMenu || joinedPlate) return;' in java_block(translate, 'protected void onDraw(Canvas canvas) {\n        if')
    assert 'invalidate();' in java_block(translate, 'public void setJoinedPlate(')
    assert 'drawingJoinedTranslation && child == translationPanel' in java_block(stack, 'protected boolean drawChild(')
    measure = java_block(stack, 'protected void onMeasure(')
    assert 'translationStyle() && isViewVisible(pinnedMessagePanel) ? 1.75f : 12f' in measure
    assert 'translationPanel.drawsGlassPlate()' in java_block(stack, 'private boolean translationStyle(')
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    source = ''.join(java_block(stack, marker) for marker in ('private float panelTop(', 'private float panelBottom(', 'private boolean canJoin('))
    source = source.replace('app.exteraless.appearance.ChatHeaderUiHelper', 'ChatHeaderUiHelper')
    fixture = '''import java.util.*;
class JoinedRowsProbe {
    static int dp(int d){return d;}
    static class ChatHeaderUiHelper {static int getTopPanelPillGap(){return 4;}}
    static class View {int getMeasuredHeight(){return 48;}}
    static class Holder {View view=new View();}
    static class Rect {float top; Rect(float t){top=t;}}
    static class ListAnimator {static class Entry<T> {
        final Holder item=new Holder(); float alpha=1; Rect rect;
        Entry(float top){rect=new Rect(top);}
        Rect getRectF(){return rect;} float getVisibility(){return alpha;}
    }}
    List<ListAnimator.Entry<Holder>> entries=new ArrayList<>();
    int getPaddingTop(){return 7;}
    int getEntriesCount(){return entries.size();}
    ListAnimator.Entry<Holder> getEntry(int i){return entries.get(i);}
''' + source + '''
    static void same(boolean expected,boolean actual){if(expected!=actual)throw new AssertionError();}
    public static void main(String[] args){
        JoinedRowsProbe p=new JoinedRowsProbe();
        ListAnimator.Entry<Holder> pin=new ListAnimator.Entry<>(0), voice=new ListAnimator.Entry<>(52),
            translation=new ListAnimator.Entry<>(104), unrelated=new ListAnimator.Entry<>(26);
        p.entries.add(pin);p.entries.add(voice);p.entries.add(translation);
        same(true,p.canJoin(pin,voice,translation));
        same(true,p.canJoin(voice,translation,pin));
        same(false,p.canJoin(pin,translation,voice)); // do not bridge a missing middle row
        translation.rect.top=52; voice.alpha=0;
        same(true,p.canJoin(pin,translation,null));
        p.entries.add(unrelated);same(false,p.canJoin(pin,translation,null));
        unrelated.alpha=0;same(true,p.canJoin(pin,translation,null));
        for(int i=0;i<=52;i++) {
            translation.rect.top=i; // animate from overlap to settled placement
            same(true,p.canJoin(pin,translation,null));
        }
        translation.rect.top=54;same(false,p.canJoin(pin,translation,null));
        same(false,p.canJoin(pin,null,null));
    }
}
'''
    probe = tmp_path / 'JoinedRowsProbe.java'
    probe.write_text(fixture)
    subprocess.run(['javac', str(probe)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'JoinedRowsProbe'], check=True)


def test_speech_progress_retains_final_frame_and_routes_exact_message(tmp_path):
    voice = (ROOT / "org/telegram/ui/Components/FragmentContextView.java").read_text()
    controller = (ROOT / "org/telegram/messenger/MediaController.java").read_bytes().decode("utf-8")
    assert "NotificationCenter.messagePlayingDidReset, lastFile.getId(), stopService, byVoiceEnd" in controller
    notification = java_block(voice, "public void didReceivedNotification(")
    assert "matchesSpeechNotification(account, args) && args.length > 2 && Boolean.TRUE.equals(args[2])" in notification
    assert "speechProgress = 1f;" in notification
    assert "refreshSpeechProgress(MediaController.getInstance())" in notification
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    # Execute the actual two small helpers used by the notification and draw paths.
    methods = []
    for sig in ("private boolean matchesSpeechNotification(", "private void refreshSpeechProgress("):
        methods.append(java_block(voice, sig))
    probe = tmp_path / "SpeechProgressProbe.java"
    probe.write_text("""
class MessageObject {
    int currentAccount=1; int getId(){return 123;} float audioProgress;
}
class MediaController {
    MessageObject selected; boolean playing, downloading;
    MessageObject getPlayingMessageObject(){return selected;}
    boolean isPlayingMessage(MessageObject m){return selected==m && playing;}
    boolean isDownloadingCurrentMessage(){return downloading;}
}
class SpeechProgressProbe {
    MessageObject speechMessage=new MessageObject(); float speechProgress;
""" + "\n".join(methods) + """
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args) {
        SpeechProgressProbe p=new SpeechProgressProbe(); MediaController c=new MediaController();
        c.selected=p.speechMessage;c.playing=true;
        check(p.matchesSpeechNotification(1,123));check(!p.matchesSpeechNotification(0,123));
        check(!p.matchesSpeechNotification(1,124));check(!p.matchesSpeechNotification(1));
        c.selected.audioProgress=.5f;p.refreshSpeechProgress(c);check(p.speechProgress==.5f);
        c.selected.audioProgress=0f;p.refreshSpeechProgress(c);check(p.speechProgress==0f); // valid seeking
        c.selected.audioProgress=1f;p.refreshSpeechProgress(c);check(p.speechProgress==1f);
        c.playing=false;c.selected.audioProgress=0f;p.refreshSpeechProgress(c);check(p.speechProgress==1f);
        c.selected=new MessageObject();c.playing=true;c.selected.audioProgress=.7f;
        p.refreshSpeechProgress(c);check(p.speechProgress==1f);
        c.selected=null;p.refreshSpeechProgress(c);check(p.speechProgress==1f);
    }
}
""")
    subprocess.run(["javac", str(probe)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "SpeechProgressProbe"], check=True)

@pytest.mark.skipif(not shutil.which("javac"), reason="JDK required")
def test_speech_bar_uses_selected_chat_header_not_stale_actionbar_state(tmp_path):
    voice = (ROOT / "org/telegram/ui/Components/FragmentContextView.java").read_text()
    chat = (ROOT / "org/telegram/ui/ChatActivity.java").read_text()
    methods = "\n".join(java_block(voice, signature) for signature in (
        "private boolean usesRedesignedTopPlayer()", "public boolean hasMaterialVoiceBar()", "public boolean hasDialogSpeechBar()",
        "private boolean hasChatVoicePill()", "public boolean hasChatSpeechBar()", "private boolean computeMd3Music()"))
    methods = methods.replace("app.exteraless.features.BuiltInFeatures.", "").replace("app.exteraless.player.", "")
    predicate = java_block(chat, "public boolean pinnedPlateStyle()").replace(
        "app.exteraless.appearance.ChatHeaderUiHelper.", "").replace("app.exteraless.features.BuiltInFeatures.", "")
    probe = tmp_path / "SpeechRoutingProbe.java"
    probe.write_text("""
class SpeechRoutingProbe {
    static boolean expressive=true, original, global;
    static boolean expressiveSettings(){return expressive;}
    static boolean originalTelegramHeaders(){return original;}
    static boolean isSeparateButtonsStyle(){return !original&&global;}
    static final int STYLE_AUDIO_PLAYER=7;
    int currentStyle=STYLE_AUDIO_PLAYER;
    boolean md3Music, chatSpeech=true;
    Object fragment;
    static class ActionBar {boolean separate;boolean hasSeparateGlassButtons(){return separate;}}
    static class ChatActivity {ActionBar actionBar=new ActionBar(); """ + predicate + """}
    static class DialogsActivity {}
    static class ProfileActivity {}
    static class Md3Player {static boolean enabled=true;static boolean miniEnabled(){return enabled;}}
    static class MessageObject {boolean music=true;boolean isMusic(){return music;}}
    static class MediaController {
        static MediaController instance=new MediaController();
        MessageObject message=new MessageObject();
        static MediaController getInstance(){return instance;}
        MessageObject getPlayingMessageObject(){return message;}
    }
    """ + methods + """
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args) {
        SpeechRoutingProbe p=new SpeechRoutingProbe();
        ChatActivity chat=new ChatActivity();
        p.fragment=chat;
        for(boolean o:new boolean[]{false,true})
        for(boolean g:new boolean[]{false,true})
        for(boolean actual:new boolean[]{false,true}) {
            original=o; global=g; chat.actionBar.separate=actual;
            check(p.hasChatSpeechBar()==(!o&&g));
            check(p.computeMd3Music()==!o);
        }
        original=true;
        p.fragment=new DialogsActivity();
        check(!p.hasDialogSpeechBar() && !p.computeMd3Music());
        original=false; check(p.hasDialogSpeechBar() && p.computeMd3Music()); original=true;
        p.fragment=new ProfileActivity();
        check(p.hasChatSpeechBar() && p.computeMd3Music());
        Md3Player.enabled=false; check(!p.computeMd3Music()); Md3Player.enabled=true;
        MediaController.instance.message.music=false; check(!p.computeMd3Music());
        MediaController.instance.message=null; check(!p.computeMd3Music());
        p.md3Music=true;
        check(!p.hasChatSpeechBar());
        p.md3Music=false; p.chatSpeech=false;
        check(!p.hasChatSpeechBar());
    }
}""")
    subprocess.run(["javac", "-d", str(tmp_path), str(probe)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "SpeechRoutingProbe"], check=True)
