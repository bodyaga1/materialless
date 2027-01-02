"""The voice sheet shares native playback, profile and transport actions; M3 wave stays on elapsed time."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
AUDIO = (ROOT / "org/telegram/ui/Components/AudioPlayerAlert.java").read_text()
WAVE = (ROOT / "app/exteraless/player/WavySeekBar.java").read_text()


@pytest.mark.skipif(not shutil.which("javac"), reason="JDK required")
def test_real_draw_path_uses_m3_metrics_flat_remaining_and_settles(tmp_path):
    methods = "\n".join(java_block(WAVE, signature) for signature in (
        "public void useMaterialWave()", "public void setPlaying(boolean value)",
        "private float left()", "private float right()", "private boolean canAnimateSeek()", "private float renderedProgress(long now)",
        "protected void onDraw(@NonNull Canvas canvas)",
    )).replace("@NonNull ", "")
    probe = tmp_path / "VoiceWaveCheck.java"
    probe.write_text("""
public class VoiceWaveCheck {
    static final float TAU = (float)(Math.PI * 2);
    float wavelengthDp=34f, phaseSpeed=6f, maxAmplitude=dp(4);
    float amplitude, phase, progress, dragProgress;
    boolean playing, dragging, frozen, materialWave, seekAnimating, tapPending, messageTransition, hasRenderedProgress, pendingMessageTarget;
    static final long SEEK_DURATION_MS=180, MESSAGE_TRANSITION_MS=260; long seekStart; float seekFrom, tapFrom, lastRenderedProgress;
    long lastFrame;
    int frames, width=260, height=32;
    static int dp(float v){return Math.round(v);}
    static float dpf2(float v){return v;}
    static class SystemClock {static long now=1000;static long elapsedRealtime(){return now;}}
    static class app {static class exteraless {static class appearance {static class MaterialMotion {
        static boolean on=true;static boolean enabled(){return on;}
    }}}}
    static class Paint {}
    static class Path {
        float first,last,minY,maxY;
        void rewind(){minY=Float.MAX_VALUE;maxY=-Float.MAX_VALUE;}
        void moveTo(float x,float y){first=x;lineTo(x,y);}
        void lineTo(float x,float y){last=x;minY=Math.min(minY,y);maxY=Math.max(maxY,y);}
    }
    static class RectF {
        float l,t,r,b;
        void set(float l,float t,float r,float b){this.l=l;this.t=t;this.r=r;this.b=b;}
    }
    static class Canvas {
        int waves,lines,handles;float waveEnd,span,restStart,restEnd,thumbLeft,thumbRight;
        void drawPath(Path p,Paint paint){waves++;waveEnd=p.last;span=p.maxY-p.minY;if(p.first>p.last)throw new AssertionError();}
        void drawLine(float a,float b,float c,float d,Paint p){lines++;restStart=a;restEnd=c;if(b!=d||a>c)throw new AssertionError("remaining track is not flat");}
        void drawCircle(float x,float y,float r,Paint p){}
        void drawRoundRect(RectF r,float a,float b,Paint p){handles++;thumbLeft=r.l;thumbRight=r.r;}
    }
    Paint wavePaint=new Paint(),trackPaint=new Paint(),fillPaint=new Paint();
    Path path=new Path();
    RectF rect=new RectF();
    int getWidth(){return width;} int getHeight(){return height;}
    void invalidate(){} void postInvalidateOnAnimation(){frames++;}
""" + methods + """
    static void expect(boolean v,String m){if(!v)throw new AssertionError(m);}
    Canvas draw(){SystemClock.now+=16;Canvas c=new Canvas();onDraw(c);return c;}
    public static void main(String[] args) {
        VoiceWaveCheck p=new VoiceWaveCheck();
        expect(p.wavelengthDp==34f&&p.phaseSpeed==6f,"music defaults preserved");
        p.useMaterialWave();
        expect(p.wavelengthDp==40f && p.maxAmplitude==3f && Math.abs(p.phaseSpeed-TAU*15/40)<.0001,"M3 motion metrics");
        p.progress=.125f;p.setPlaying(true);
        Canvas c=null;
        for(int i=0;i<180;i++)c=p.draw();
        expect(c.waves==1&&c.lines==1&&c.handles==1,"played wave plus unplayed straight track");
        expect(p.hasRenderedProgress&&Math.abs(p.lastRenderedProgress-.125f)<.0001f,"actual frame remembered");
        expect(c.waveEnd<c.thumbLeft&&c.restStart>c.thumbRight,"gaps and only elapsed wave");
        expect(c.span>0&&c.span<=6.01,"actual moving amplitude");
        p.setPlaying(false);
        for(int i=0;i<240;i++)c=p.draw();
        expect(p.amplitude==0&&c.span==0,"pause settles wave");
        int frames=p.frames;p.draw();expect(p.frames==frames,"paused view stops frame requests");
        p.setPlaying(true);app.exteraless.appearance.MaterialMotion.on=false;c=p.draw();
        expect(c.span==0,"reduced motion is static");
        p.progress=0;c=p.draw();expect(c.waves==0&&c.lines==1,"zero progress has no elapsed section");
        p.progress=1;c=p.draw();expect(c.waves==1&&c.lines==0,"full progress has no remaining section");
        p.frozen=true;frames=p.frames;p.draw();expect(p.frames==frames,"dismissed/hidden wave not scheduled");
    }
}
""")
    subprocess.run(["javac", "-d", str(tmp_path), str(probe)], check=True, timeout=30)
    subprocess.run(["java", "-cp", str(tmp_path), "VoiceWaveCheck"], check=True, timeout=30)


def test_voice_sheet_keeps_native_controls_and_account_guards():
    constructor = java_block(AUDIO, "public AudioPlayerAlert(final Context context, Theme.ResourcesProvider resourcesProvider)")
    layout = java_block(AUDIO, "private void configureVoiceLayout(")
    assert "BuiltInFeatures.expressiveSettings() && messageObject != null" in constructor
    assert "messageObject.isVoice() && MediaController.getInstance().currentSavedMusicList == null" in constructor
    assert "if (expressiveVoicePlayer) configureVoiceLayout(context, bottomView)" in constructor
    for control in ("playButton", "backwardButton", "forwardButton", "playbackSpeedButton", "optionsButton",
                    "titleTextView", "authorTextView", "progressView", "timeTextView", "durationTextView"):
        assert control in layout
    assert "voiceSeekBar.useMaterialWave()" in layout
    assert "playing.currentAccount == currentAccount && playing == lastMessageObject" in layout
    assert "(target == null || target == playing)" in layout
    assert "MediaController.getInstance().seekVoiceProgress(playing, progress)" in layout
    assert "setFrozen(true)" in java_block(AUDIO, "public void dismiss()")
    download = java_block(AUDIO, "private void checkIfMusicDownloaded(")
    assert "voiceSeekBar.setEnabled(false)" in download
    assert "voiceSeekBar.setEnabled(true)" in download
    assert "expressiveVoicePlayer || duration > 60 * 10" in java_block(AUDIO, "private void updateTitle(boolean shutdown)")
    assert "saveToProfile(messageObject1, true" in constructor
    assert "if (isMyList() || noforwards)" in java_block(AUDIO, "private void setVisibleInProfile(")
    assert "fwd_from.from_name != null" in java_block(AUDIO, "private void bindVoiceAvatar(")
    # A single voice sheet reserves exactly enough space for its three sections and footer.
    assert "playerHeightDp()" in constructor and "playerHeightDp()" in java_block(AUDIO, "private void updateTitle(boolean shutdown)")


def test_voice_controls_press_morph_swipe_and_speed_anchor():
    layout = java_block(AUDIO, "private void configureVoiceLayout(")
    assert "moveVoiceView(playbackSpeedButton, playback, new LinearLayout.LayoutParams(dp(VOICE_AVATAR_DP), dp(VOICE_AVATAR_DP)))" in layout
    assert "identity.addView(voiceAvatar, new LinearLayout.LayoutParams(dp(VOICE_AVATAR_DP), dp(VOICE_AVATAR_DP)))" in layout
    assert "voiceAvatar.setRoundRadius(dp(VOICE_AVATAR_DP / 2))" in layout
    assert "voiceTransport = new ControlsRow(context)" in layout
    assert "voiceTransport.setVoiceMode()" in layout
    assert "voiceTransport.setStyle(VOICE_TRANSPORT_SCALE, false)" in layout
    assert "voiceTransport.prev.setOnClickListener(v -> seekVoiceBy(-5000))" in layout
    assert "voiceTransport.next.setOnClickListener(v -> seekVoiceBy(5000))" in layout
    assert "if (playButton.isEnabled()) playButton.callOnClick()" in layout
    playing = java_block(AUDIO, "private void updateVoicePlaying(")
    assert "voiceTransport.setPlaying(playing, voicePlaying != null)" in playing
    assert "voiceTransport.play.setEnabled(playButton.isEnabled())" in playing
    colors = java_block(AUDIO, "private void updateVoiceColors()")
    assert "VOICE_CARD_RADIUS_DP, VOICE_CARD_RADIUS_DP" in colors
    assert "VOICE_AVATAR_DP / 2, VOICE_AVATAR_DP / 2" in colors
    menu = (ROOT / "org/telegram/ui/ActionBar/ActionBarMenuItem.java").read_text()
    assert "surface.setCornerRadius(Math.min(button.getWidth(), button.getHeight()) / 2f)" in menu
    assert "linearLayout.setClipToOutline(true)" in menu
    assert "radius / sx, radius / sy" in menu
    assert "popupLayout.setBackgroundDrawable(null)" in menu
    assert "playbackSpeedButton.setAdditionalYOffset(0)" in layout
    assert "playbackSpeedButton.setAdditionalXOffset(0)" in layout
    assert "playbackSpeedButton.setShowOnTop(true)" in layout
    assert "playbackSpeedButton.setAnchorSizedReveal(true)" in layout
    assert "return expressiveVoicePlayer;" in java_block(AUDIO, "protected boolean canDismissWithSwipe()")
    dismiss = java_block(AUDIO, "public void dismiss()")
    assert "playbackSpeedButton.closeSubMenu(false)" in dismiss
    assert "pauseMessage" not in dismiss and "cleanupPlayer" not in dismiss
    assert "rect.set(0, playerLayout.getTop()," in AUDIO
    assert "VOICE_OUTER_RADIUS_DP = VOICE_CARD_RADIUS_DP + VOICE_CARD_INSET_DP" in AUDIO
    assert "canvas.drawRoundRect(rect, dp(VOICE_OUTER_RADIUS_DP), dp(VOICE_OUTER_RADIUS_DP), voiceSheetPaint)" in AUDIO
    assert "VOICE_CARD_INSET_DP, VOICE_CARD_INSET_DP, VOICE_CARD_INSET_DP, 0" in layout


@pytest.mark.skipif(not shutil.which("javac"), reason="JDK required")
def test_popup_anchor_bounds_reversible_after_layout(tmp_path):
    popup = (ROOT / "org/telegram/ui/ActionBar/ActionBarPopupWindow.java").read_text()
    method = java_block(popup, "static float anchorBoundsPivot(")
    src = tmp_path / "AnchorBounds.java"
    src.write_text("public class AnchorBounds {\n" + method + """
        public static void main(String[] args) {
            for (float full : new float[]{110, 220, 320, 480, 720})
            for (float anchor : new float[]{48, 52, 72})
            for (float start : new float[]{0, 40, 800, -60})
            for (float offset : new float[]{0, 20, full-anchor, -12}) {
                float target = anchor / full;
                for (float current : new float[]{target,.3f,.6f,1f}) {
                    float oldPivot = 0.6f * full;
                    float translated = start + oldPivot*(1-current);
                    float newPivot = anchorBoundsPivot(start+offset, translated, oldPivot,current,target);
                    float left = start + newPivot*(1-target);
                    float width = full*target;
                    if (Math.abs(left-(start+offset))>0.001f || Math.abs(width-anchor)>0.001f)
                        throw new AssertionError("popup collapsed to the wrong rectangle");
                }
            }
        }
    }
    """)
    subprocess.run(["javac", "-d", str(tmp_path), str(src)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "AnchorBounds"], check=True)
    assert "anchorScale(viewGroup, true)" in java_block(popup, "public void dismiss(boolean animated)")
    assert "anchorScale(viewGroup, false)" in java_block(popup, "public void dismiss(boolean animated)")


@pytest.mark.skipif(not shutil.which("javac"), reason="JDK required")
def test_voice_reuses_music_press_width_and_radius_springs(tmp_path):
    controls = (ROOT / "app/exteraless/player/ControlsRow.java").read_text()
    spring = (ROOT / "app/exteraless/player/Spring.java").read_text()
    methods = "\n".join(java_block(controls, sig) for sig in (
        "public void setPlaying(", "public void onPressChanged(", "private void updateTargets(", "private void updateVoiceTargets(", "private void setWidth("
    )).replace("app.exteraless.appearance.MaterialMotion.enabled()", "motion")
    (tmp_path / "Spring.java").write_text(spring.replace("package app.exteraless.player;", ""))
    (tmp_path / "VoiceMusicPhysics.java").write_text("""
public class VoiceMusicPhysics {
    static boolean motion=true;
    static final int VISIBLE=0;
    boolean playing,shuffleOn,repeatOn,voiceMode;
    boolean isAttachedToWindow(){return true;}
    static int dp(float v){return Math.round(v);}
    int getWidth(){return 0;}
    int getHeight(){return 0;}
    void measureButtons(){}
    void layoutButtons(int w, int h){}
    void startTick(){}
    static class MorphButton {
        Spring width=new Spring(0,700f,1f,.5f);
        Spring radius=new Spring(0,520f,.55f,.3f);
        boolean alternate,pressed,enabled=true;
        boolean isEnabled(){return enabled;}
        boolean isPressed(){return pressed;}
        int getVisibility(){return VISIBLE;}
        void setRadius(float value,boolean animated){if(animated)radius.target=value;else radius.snap(value);}
        void setRadius(float left,float right,boolean animated){setRadius(left,animated);}
        void setAlt(boolean value,boolean animated){alternate=value;}
    }
    MorphButton prev=new MorphButton(),next=new MorphButton(),play=new MorphButton(),
        shuffle=new MorphButton(),repeat=new MorphButton(),pressed;
    MorphButton[] buttons={shuffle,prev,play,next,repeat};
    void press(MorphButton b,boolean p){b.pressed=p;onPressChanged(b,p);}
""" + methods + """
    void settle(){
        for(int i=0;i<180;i++) for(MorphButton b:new MorphButton[]{shuffle,prev,play,next,repeat}) {
            b.radius.step(.016f);
            b.width.step(.016f);
        }
    }
    void check(float a,float b){if(Math.abs(a-b)>.01)throw new AssertionError(a+" != "+b);}
    void test(){
        setPlaying(false,false);
        check(play.width.value,88);check(play.radius.value,44);
        press(play,true);settle();
        check(play.width.value,100);check(play.radius.value,20);
        check(prev.width.value,58);check(next.width.value,58);
        press(play,false);setPlaying(true,true);settle();
        check(play.radius.value,28);if(!play.alternate)throw new AssertionError();
        press(next,true);settle();
        check(next.width.value,76);check(next.radius.value,18);check(play.width.value,80);
        press(next,false);setPlaying(false,true);settle();
        check(next.width.value,64);check(next.radius.value,32);check(play.radius.value,44);
        voiceMode=true;setPlaying(true,true);settle();
        check(play.width.value,84);check(play.radius.value,27);
        check(shuffle.radius.value,34);check(prev.radius.value,7);
        press(play,true);settle();check(play.width.value,90);check(play.radius.value,40);
        press(play,false);setPlaying(false,true);settle();
        check(play.width.value,64);check(play.radius.value,40);
        motion=false;press(prev,true);
        check(prev.radius.value,18);check(play.width.value,64);
    }
    public static void main(String[] args){new VoiceMusicPhysics().test();}
}
""")
    subprocess.run(["javac", "-d", str(tmp_path), str(tmp_path / "Spring.java"), str(tmp_path / "VoiceMusicPhysics.java")],check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "VoiceMusicPhysics"],check=True)


def test_speed_uses_the_native_md3_slider_and_keeps_real_speed_callback():
    layout = java_block(AUDIO, "private void configureVoiceLayout(")
    assert "speedSlider.useExpressiveTrack()" in layout
    slider = (ROOT / "org/telegram/ui/ActionBar/ActionBarMenuSlider.java").read_text()
    use = java_block(slider, "public void useExpressiveTrack()")
    assert "new SeekBarView(getContext(), resourcesProvider)" in use
    assert "setSliderStyleOverride(SeekBarView.SLIDER_STYLE_MD3)" in use
    assert "expressiveTrack.setReportChanges(true)" in use
    assert "updateValue(progress, stop)" in use
    assert "expressiveTrackPendingFinal" in use
    assert "updateValue(expressiveTrack.getProgress(), true)" in use
    value = java_block(slider, "public void setValue(float value, boolean animated)")
    assert "if (!expressiveTrack.isDragging())" in value
    assert "expressiveTrack.setProgress(value, animated && MaterialMotion.enabled())" in value
    assert "MathUtils.clamp(value, 0, 1)" in value
    update = java_block(slider, "protected final void updateValue(")
    assert "onValueChange.run(this.value, isFinal)" in update
    ctor = java_block(AUDIO, "public AudioPlayerAlert(final Context context, Theme.ResourcesProvider resourcesProvider)")
    assert "setPlaybackSpeed(true, speedSlider.getSpeed(value))" in ctor
    assert "MIN_SPEED = 0.2f" in slider and "MAX_SPEED = 3.0f" in slider
    assert "updateValue((progress - MIN_SPEED) / (MAX_SPEED - MIN_SPEED), true)" in slider
    assert "if (expressiveTrack != null) return false;" in java_block(slider, "public boolean onTouchEvent(MotionEvent event)")
    assert "super.onDraw(canvas)" in java_block(slider, "protected void onDraw(Canvas canvas)")

def test_voice_speed_selection_surface_contrast_and_custom_drag():
    color_update = java_block(AUDIO, "private void updateSpeedItemColors(")
    assert "ActionBarPopupWindow.expressiveSurfaceColor(resourcesProvider)" in color_update
    assert "ExpressiveStyle.readableInk(preferred, surface)" in color_update
    assert "speedItems[a].setSelected(selected)" in color_update
    assert "speedItems[a].getRightIcon().setAlpha(selected ? 1f : 0f)" in color_update
    assert "item.setRightIcon(R.drawable.msg_check)" in AUDIO
    for signature in ("private void updatePlaybackButton(", "private void updateThemeColorsInternal("):
        assert "updateSpeedItemColors(" in java_block(AUDIO, signature)
    assert "if (expressiveVoicePlayer) playbackSpeedButton.toggleSubMenuFromLongPress(speedSlider)" in AUDIO
    menu = (ROOT / "org/telegram/ui/ActionBar/ActionBarMenuItem.java").read_text()
    popup = (ROOT / "org/telegram/ui/ActionBar/ActionBarPopupWindow.java").read_text()
    assert "popupLayout.setExpressiveCornerRadius(Math.min(button.getWidth(), button.getHeight()) / 2f)" in menu
    assert "expressiveCornerRadius >= 0 ? expressiveCornerRadius : dp(MENU_CORNER_DP)" in popup
    assert "menuDragSelection.setOnTargetChanged(enabled ? () -> app.exteraless.appearance.TapFeedback.perform(this)" in menu

@pytest.mark.skipif(not shutil.which("javac"), reason="JDK required")
def test_speed_selected_indicator_remains_visible_for_monochrome_palette(tmp_path):
    method = java_block(AUDIO, "private void updateSpeedItemColors(")
    test = tmp_path / "SpeedIndicator.java"
    test.write_text("""
public class SpeedIndicator {
    int resourcesProvider;
    boolean expressiveVoicePlayer=true;
    float[] speeds={.5f,1f,1.2f,1.5f,1.7f,2f};
    ActionBarMenuSubItem[] speedItems=new ActionBarMenuSubItem[6];
    static class Theme {
        static final int key_actionBarDefaultSubmenuItem=1,key_featuredStickers_addButtonPressed=2;
    }
    static class ActionBarPopupWindow {
        static int expressiveSurfaceColor(int provider){return 0;}
    }
    static class ExpressiveStyle {
        int primary=1;
        static ExpressiveStyle dialog(int provider){return new ExpressiveStyle();}
        static int readableInk(int preferred,int surface){return 0xffffffff;}
    }
    static class PorterDuff {static class Mode{static final int SRC_IN=0;}}
    static class Icon {float alpha;int tint;
        void setColorFilter(int value,int mode){tint=value;}
        void setAlpha(float value){alpha=value;}
    }
    static class ActionBarMenuSubItem {boolean selected;int text,icon;Icon right=new Icon();
        void setColors(int text,int icon){this.text=text;this.icon=icon;}
        void setSelected(boolean value){selected=value;}
        Icon getRightIcon(){return right;}
    }
    int getThemedColor(int key){return key==1?0xffffffff:0xff111111;}
    boolean equals(float a,float b){return Math.abs(a-b)<.05f;}
""" + method + """
    void check(int selected) {
        for(int i=0;i<speedItems.length;i++){
            var item=speedItems[i];
            if (item.selected!=(i==selected)||item.right.alpha!=(i==selected?1f:0f)
                ||item.text!=0xffffffff||item.right.tint!=item.text) throw new AssertionError(i);
        }
    }
    public static void main(String[] args) {
        var p=new SpeedIndicator();
        for(int i=0;i<p.speedItems.length;i++)p.speedItems[i]=new ActionBarMenuSubItem();
        p.updateSpeedItemColors(1,true);p.check(1);
        p.updateSpeedItemColors(1.7f,true);p.check(4);
        p.updateSpeedItemColors(1.7f,false);p.check(-1);
        p.updateSpeedItemColors(1.35f,true);p.check(-1);
        p.expressiveVoicePlayer=false;p.updateSpeedItemColors(1,true);
        if(p.speedItems[1].text!=0xff111111||p.speedItems[0].text!=0xffffffff)throw new AssertionError("music changed");
    }
}
""")
    subprocess.run(["javac", "-d", str(tmp_path), str(test)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "SpeedIndicator"], check=True)
