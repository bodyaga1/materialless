"""Run actual screen-transition preview animation methods with deterministic stale frames."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
from java_source import java_block

SOURCE = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/settings/SectionAnimationSettingsActivity.java"


@unittest.skipUnless(shutil.which("java") and shutil.which("javac"), "JDK required")
class SectionAnimationPreviewLifecycle(unittest.TestCase):
    def run_scenario(self, scenario):
        source = SOURCE.read_text()
        methods = java_block(source, "private void play()") + "\n" + java_block(source, "public void onFragmentDestroy()")
        for signature in ("private void stopPreview()", "public void onPause()", "public void clearViews()"):
            if signature in source:
                methods += "\n" + java_block(source, signature)
        harness = r'''
class BaseFragment {
    boolean isFinished,paused,finishing;
    boolean isPaused(){return paused;}boolean isFinishing(){return finishing;}
    public void onPause(){paused=true;}public void clearViews(){}public void onFragmentDestroy(){isFinished=true;}
}
class View {float visible=1;boolean attached=true;boolean isAttachedToWindow(){return attached;}}
class MaterialMotion {static boolean enabled=true;static Object ROUTE_EASING=new Object();static boolean enabled(){return enabled;}}
class SectionMotion {
    static final int RISE=0,INSTANT=3;static int selected=RISE;
    record Options(int style,int duration,int distance){void apply(View v,float visible){v.visible=visible;}}
    static Options current(){return preset(selected);}static Options preset(int style){return new Options(style,260,18);}
}
class ValueAnimator {
    interface Update {void frame(ValueAnimator a);}
    Update listener;float visible;boolean canceled,started;static ValueAnimator ofFloat(float a,float b){return new ValueAnimator();}
    void setDuration(int duration){}void setInterpolator(Object value){}void addUpdateListener(Update update){listener=update;}
    void removeAllUpdateListeners(){listener=null;}void cancel(){canceled=true;}void start(){started=true;}
    Object getAnimatedValue(){return visible;}
    void frame(float value){visible=value;if(listener!=null)listener.frame(this);}
}
class SectionPreviewProbe extends BaseFragment {
    View previewPage=new View();ValueAnimator animator;
    // METHODS
    static void expect(boolean v,String m){if(!v)throw new AssertionError(m);}
    public static void main(String[] args){
        var f=new SectionPreviewProbe();var initial=f.previewPage;f.play();var old=f.animator;var stale=old.listener;
        old.frame(.4f);expect(initial.visible==.4f,"ordinary animation did not update its preview");
        switch(args[0]){
        case "rebind":
            // Old update has been posted while the view is being replaced.
            f.previewPage=new View();old.visible=.2f;stale.frame(old);
            expect(f.previewPage.visible==1f,"old frame mutated a replacement page");break;
        case "pause":
            f.onPause();expect(old.canceled&&f.animator==null&&initial.visible==1f,"paused preview remained animated/invisible");
            old.visible=.2f;stale.frame(old);expect(initial.visible==1f,"paused preview received stale frame");break;
        case "clear":
            f.clearViews();expect(old.canceled&&f.animator==null&&f.previewPage==null&&initial.visible==1f,"view clear retained an active preview");
            old.visible=.2f;stale.frame(old);expect(initial.visible==1f,"cleared preview received stale frame");break;
        case "replay":
            f.play();var fresh=f.animator;fresh.frame(.8f);old.visible=.2f;stale.frame(old);
            expect(old.canceled&&fresh!=old&&initial.visible==.8f,"superseded frame interrupted new animation");break;
        case "instant":
            SectionMotion.selected=SectionMotion.INSTANT;f.play();
            expect(old.canceled&&f.animator==null&&initial.visible==1f,"instant preset retained the old animator");
            old.visible=.2f;stale.frame(old);expect(initial.visible==1f,"instant preset received stale frame");break;
        case "destroy":
            f.onFragmentDestroy();expect(old.canceled&&f.animator==null&&f.previewPage==null&&initial.visible==1f,"destroy retained an active preview");
            old.visible=.2f;stale.frame(old);expect(initial.visible==1f,"destroyed preview received stale frame");break;
        }
    }
}
'''
        with tempfile.TemporaryDirectory() as tmp:
            java = Path(tmp) / "SectionPreviewProbe.java"
            java.write_text(harness.replace("// METHODS", methods))
            subprocess.run(["javac", "-d", tmp, str(java)], check=True, timeout=30)
            result = subprocess.run(["java", "-cp", tmp, "SectionPreviewProbe", scenario], text=True, capture_output=True, timeout=30)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)

    def test_preview_stale_frames_do_not_mutate_rebuilt_page(self):
        self.run_scenario("rebind")

    def test_pause_settles_and_retires_animation(self):
        self.run_scenario("pause")

    def test_clear_settles_and_releases_view(self):
        self.run_scenario("clear")

    def test_replay_supersedes_old_animation(self):
        self.run_scenario("replay")

    def test_instant_transition_stops_old_animator(self):
        self.run_scenario("instant")

    def test_destroy_settles_and_releases_view(self):
        self.run_scenario("destroy")

    def test_create_view_cancels_before_replacing_preview(self):
        create = java_block(SOURCE.read_text(), "public View createView(Context context)")
        self.assertIn("stopPreview();", create[:create.index("previewPage = foreground;")])


if __name__ == "__main__":
    unittest.main()
