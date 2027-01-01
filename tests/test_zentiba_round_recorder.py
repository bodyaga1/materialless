"""Probe the prototype's native Android geometry and the real recorder routes."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
J = ROOT / "TMessagesProj/src/main/java"
C = J / "org/telegram/ui/Components"
GEOMETRY = J / "app/exteraless/camera/ZentibaRoundGeometry.java"

def test_geometry_spring_continuity_fit_and_pour(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java: pytest.skip("JDK required")
    probe = tmp_path / "ZentibaProbe.java"
    probe.write_text("""
import app.exteraless.camera.ZentibaRoundGeometry;
class ZentibaProbe {
    static void yes(boolean v){if(!v)throw new AssertionError();}
    static void near(double a,double b,double e){if(Math.abs(a-b)>e)throw new AssertionError(a+" != "+b);}
    static void fit(double[] s){for(int i=0;i<180;i++){double r=ZentibaRoundGeometry.fit(s)*ZentibaRoundGeometry.edgeAtIndex(s,i);yes(r>0&&r<=1.00001);}}
    public static void main(String[] args){
        for(int i=0;i<4;i++){double[] s=ZentibaRoundGeometry.coefficients(i);fit(s);yes(ZentibaRoundGeometry.contains(s,50,50,100,100));yes(!ZentibaRoundGeometry.contains(s,0,0,100,100));}
        var m=new ZentibaRoundGeometry.ShapeMotion();m.reset(0,0);m.to(1,.1);
        double t=.175;double[] a=m.at(t),before=m.at(t-.0001);m.to(3,t);double[] b=m.at(t),after=m.at(t+.0001);
        for(int i=0;i<14;i++){near(a[i],b[i],.000001);near((a[i]-before[i])/.0001,(after[i]-b[i])/.0001,.02);}
        for(int i=0;i<500;i++)fit(m.at(t+i*.002));
        near(ZentibaRoundGeometry.rowCollapse(0,.05,true),0,1e-8);
        yes(ZentibaRoundGeometry.rowCollapse(3,.05,true)>0);
        near(ZentibaRoundGeometry.rowCollapse(0,.05,false),1,1e-8);
        near(ZentibaRoundGeometry.drop(0,true),0,1e-8);
        near(ZentibaRoundGeometry.pourProgress(0,0,false),0,1e-8);
        yes(ZentibaRoundGeometry.pourProgress(.05,0,false)>ZentibaRoundGeometry.pourProgress(.05,1,false));
        near(ZentibaRoundGeometry.pourProgress(.3,1,true),0,1e-8);
        float[] p=new float[2];ZentibaRoundGeometry.pourPoint(p,0,200,100,220,200,100,400,700,0,false);
        near(p[0],400,1e-4);near(p[1],700,1e-4);
        ZentibaRoundGeometry.pourPoint(p,0,200,100,220,200,100,400,700,.62,false);
        near(p[0],200,.005);near(p[1],100,.005);
        ZentibaRoundGeometry.pourPoint(p,0,200,100,220,200,100,400,700,.3,true);
        near(p[0],400,1e-4);near(p[1],700,1e-4);
    }
}
""")
    subprocess.run([javac,"-d",str(tmp_path),str(GEOMETRY),str(probe)],check=True)
    subprocess.run([java,"-cp",str(tmp_path),"ZentibaProbe"],check=True)

def test_actual_camera_and_user_entry_shape_is_session_local():
    base=(C/"InstantCameraViewBase.java").read_text()
    panel=(C/"RoundRecorderPanel.java").read_text()
    controls=(C/"ZentibaRoundControls.java").read_text()
    settings=(J/"app/exteraless/settings/MateriallessSettingsActivity.java").read_text()
    assert 'link("roundRecorderStyle"' in settings
    assert "recorderPanel.configureZentiba(zentibaVisual, this::chooseZentibaShape" in base
    assert "recorderIosStyle ? zentibaVisual.selected()" in base
    method=java_block(base,"protected final void chooseZentibaShape(")
    assert "LocalRoundVideoShape.select(" not in method
    assert "zentibaChosenShape = shape" in method
    assert "zentiba.hit(x, y)" in panel and "zentiba.update()" in panel
    assert "shapeAction.accept(over)" in controls and "ZentibaRoundGeometry.selector(" in controls
    assert "ZentibaRoundGeometry.rowCollapse(" in controls and "host.pauseRoundRecorderPanel()" in controls
    assert "host::sendRoundRecorderPanel" in controls
    for filename in ("InstantCameraView.java","InstantCameraView2.java"):
        source=(C/filename).read_text()
        assert "clipZentiba(canvas, 0, 0, getWidth(), getHeight())" in source
        assert "prepareZentibaPour(true)" in source
        assert "prepareZentibaPour(false)" in source
        assert "ZentibaRoundGeometry.contains(" in source
        assert "updateZentibaZoom(" in source
    assert "texture.getBitmap(256,256)" in base and "zentibaVisual.pour(canvas, zentibaPourFrame" in base
    assert "usesZentibaSendTransition()" in (C.parent/"ChatActivity.java").read_text()

def test_zoom_is_real_and_no_fake_camera():
    dial=(C/"ZentibaZoomDial.java").read_text()
    assert "action.accept(ratio)" in dial
    assert "Math.max(min,Math.min(max,value))" in dial
    assert "heldRatio*Math.pow(2" in dial
    v2=(C/"InstantCameraView2.java").read_text()
    assert "updateZentibaZoom(1f, stateInfo != null && stateInfo.canControlCamera()" in v2
    legacy=(C/"InstantCameraView.java").read_text()
    assert "applyZoomStep((float)value, true)" in legacy


def test_cancelled_or_delivered_session_cannot_start_reverse_genie():
    v2=(C/"InstantCameraView2.java").read_text()
    cancel=java_block(v2,"public void cancel(boolean byGesture)")
    assert cancel.index("State.RELEASED || state == RoundVideoSession.State.COMPLETED") < cancel.index("prepareZentibaPour(true)")
    assert cancel.index("isSendFinishing()") < cancel.index("prepareZentibaPour(true)")
