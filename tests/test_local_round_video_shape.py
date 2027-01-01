"""The upstream mask remains inside the received standard circle at every sample."""
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"


def test_round_shapes_geometry_and_local_preference(tmp_path):
    stubs = {
        "android/graphics/Path.java": """package android.graphics; public class Path {
          public int moves, curves; public void rewind() { moves=curves=0; }
          public void moveTo(float x,float y){moves++;} public void quadTo(float a,float b,float c,float d){curves++;}
          public void close(){} }""",
        "android/graphics/Canvas.java": """package android.graphics; public class Canvas {
          public int clips; public boolean clipPath(Path p){ if(p.moves!=1 || p.curves!=512)throw new AssertionError(); clips++; return true; } }""",
        "org/telegram/messenger/MessagesController.java": """package org.telegram.messenger; public class MessagesController {
          public static int saved=0; public static MessagesController getGlobalMainSettings(){return new MessagesController();}
          public int getInt(String k,int d){return saved;} public MessagesController edit(){return this;}
          public MessagesController putInt(String k,int v){saved=v;return this;} public void apply(){} }""",
        "Probe.java": """import org.telegram.utils.roundvideo.RoundVideoShapes;
          import app.exteraless.camera.LocalRoundVideoShape; import android.graphics.Canvas;
          public class Probe { static void ck(boolean ok){if(!ok)throw new AssertionError();}
            public static void main(String[] args) {
              for(int shape=0;shape<4;shape++) {float[] r=RoundVideoShapes.profile(shape); float min=1,max=0;
                for(int i=0;i<r.length;i++){ck(Float.isFinite(r[i])&&r[i]>0&&r[i]<=1.00001f);min=Math.min(min,r[i]);max=Math.max(max,r[i]);
                  ck(Math.abs(r[i]-r[(256-i+512)%512])<.001f);}
                ck(shape==0 ? min==1 && max==1 : min<.93f && max>.94f);}
              ck(LocalRoundVideoShape.selected()==0); Canvas canvas=new Canvas(); LocalRoundVideoShape.Mask m=new LocalRoundVideoShape.Mask();
              for(int shape=-1;shape<=4;shape++){LocalRoundVideoShape.select(shape); int normalized=shape>=1&&shape<=3?shape:0;
                ck(LocalRoundVideoShape.selected()==normalized); ck(m.clip(canvas,shape,0,0,120,120)==(normalized!=0));}
              ck(canvas.clips==3); ck(!m.clip(canvas,1,0,0,0,0));
              ck(m.clip(canvas,1,10,5,280,240)); ck(m.clip(canvas,1,10,5,280,240));
              ck(canvas.clips==5); LocalRoundVideoShape.select(0);
              for(int i=1;i<=12;i++){LocalRoundVideoShape.cycle();ck(LocalRoundVideoShape.selected()==i%4);}
              float[] mixed=new float[RoundVideoShapes.SAMPLES];
              for(int i=0;i<mixed.length;i++) mixed[i]=(RoundVideoShapes.profile(0)[i]+RoundVideoShapes.profile(2)[i])*.5f;
              m.clipMorph(canvas,mixed,0,0,120,120);ck(canvas.clips==6);
              ck(m.clip(canvas,2,0,0,120,120));ck(canvas.clips==7);
            }}""",
    }
    for path, source in stubs.items():
        p = tmp_path / path
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(source)
    subprocess.run(["javac", "-d", str(tmp_path),
                    *map(str, tmp_path.rglob("*.java")),
                    str(ROOT / "org/telegram/utils/roundvideo/RoundVideoShapes.java"),
                    str(ROOT / "app/exteraless/camera/LocalRoundVideoShape.java")], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "Probe"], check=True)


def test_masks_are_display_only_and_opt_in():
    for p in ("org/telegram/ui/Components/InstantCameraView.java", "org/telegram/ui/Components/InstantCameraView2.java",
              "org/telegram/utils/pip/FloatingHost.java", "org/telegram/ui/ChatActivity.java"):
        text = (ROOT / p).read_text()
        assert "LocalRoundVideoShape.Mask" in text
        assert "localShapeMask.clip(canvas" in text
        assert "canvas.restoreToCount(save)" in text
    cells = (ROOT / "org/telegram/ui/Cells/ChatMessageCell.java").read_text()
    assert "localRoundVideoMask.clip(canvas" in cells
    assert "currentMessageObject.isRoundVideo()" in cells
    # The recorder and uploader must never attach server-side shape metadata at layer 237.
    assert "LAYER = 237" in (ROOT / "org/telegram/tgnet/TLRPC.java").read_text()
    assert "LocalRoundVideoShape" not in (ROOT / "org/telegram/utils/recorder/round/RoundVideoSession.java").read_text()
    assert "LocalRoundVideoShape" not in (ROOT / "org/telegram/messenger/SendMessagesHelper.java").read_text()


def test_shape_button_is_reachable_in_both_recording_layouts():
    components = ROOT / "org/telegram/ui/Components"
    base = (components / "InstantCameraViewBase.java").read_text()
    assert "LocalRoundVideoShape.cycle()" in base
    assert "onRecorderShapeChanged();" in base
    assert "MaterialMotion.enabled()" in base
    assert "recorderShapeMorph.clone()" in base
    assert "finishRecorderShapeMorph();" in base
    for name in ("InstantCameraView.java", "InstantCameraView2.java"):
        source = (components / name).read_text()
        assert "addRecorderShapeControl(buttonsLayout," in source
        assert "protected void onRecorderShapeChanged()" in source
    panel = (components / "RoundRecorderPanel.java").read_text()
    assert "controls.removeView(shape)" in panel
    assert "oldButtons.addView(shape, 2, shapeParams)" in panel
    assert "hitVisibleControl(shape, x, y)" in panel
    assert "recorderPanel.bind(recorderCameraButtons, recorderSwitch, recorderFlash, recorderShape, recorderZoom)" in base
