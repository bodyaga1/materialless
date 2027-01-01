"""Exercise production preview callbacks against replaced and failing player instances."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'TMessagesProj/src/main/java/app/exteraless/media'


@pytest.fixture(scope='module')
def compiled(tmp_path_factory):
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    source = (JAVA / 'GalleryRoundComposer.java').read_text(encoding='utf-8')
    methods = java_block(source, 'final Runnable loop = new Runnable()') + ';\n' + '\n'.join(
        java_block(source, sig) for sig in ('void tryPrepare()', 'void failed()', 'void releasePlayer()', 'void seekStart()'))
    stub = '''
import java.util.ArrayList;
import app.exteraless.media.GalleryRoundGeometry;
class AndroidUtilities {
    static ArrayList<Runnable> tasks = new ArrayList<>();
    static void runOnUIThread(Runnable task) { tasks.add(task); }
    static void runOnUIThread(Runnable task, long delay) { tasks.add(task); }
    static void cancelRunOnUIThread(Runnable task) { tasks.removeIf(t -> t == task); }
}
class MediaPlayer {
    interface OnErrorListener { boolean onError(MediaPlayer mp, int what, int extra); }
    interface OnPreparedListener { void onPrepared(MediaPlayer mp); }
    interface OnCompletionListener { void onCompletion(MediaPlayer mp); }
    OnErrorListener error;
    OnPreparedListener ready;
    OnCompletionListener completed;
    boolean released, playing, broken;
    int seeks, starts, position;
    void setDataSource(String path) {}
    void setSurface(Object surface) {}
    void setVolume(float l,float r) {}
    void setOnErrorListener(OnErrorListener listener) { error=listener; }
    void setOnPreparedListener(OnPreparedListener listener) { ready=listener; }
    void setOnCompletionListener(OnCompletionListener listener) { completed=listener; }
    void prepareAsync() {}
    void seekTo(int pos) { if (broken || released) throw new IllegalStateException(); position=pos; seeks++; }
    void start() { if (broken || released) throw new IllegalStateException(); starts++; playing=true; }
    void pause() { playing=false; }
    boolean isPlaying() { if (broken || released) throw new IllegalStateException(); return playing; }
    int getCurrentPosition() { if (broken || released) throw new IllegalStateException(); return position; }
    void release() { released=true; }
}
class View {
    static final int VISIBLE=0;
    int getWindowVisibility() { return VISIBLE; }
    boolean hasWindowFocus() { return true; }
}
class Button {
    boolean enabled;
    void setEnabled(boolean enabled){this.enabled=enabled;}
}
class DialogInterface { static final int BUTTON_POSITIVE=-1; }
class Dialog { Button button=new Button(); Button getButton(int which){return button;} }
class TextView { String text; void setText(String value){text=value;} }
public class GalleryPreviewProbe {
    static String tr(String ru, String en){return en;}
    Object surface=new Object();
    String path="synthetic.mp4";
    GalleryRoundGeometry crop=new GalleryRoundGeometry(1920,1080,120000000L,-1,-1);
    MediaPlayer player;
    boolean closed,prepared;
    Button startBar=new Button(), endBar=new Button();
    Dialog dialog=new Dialog();
    View preview=new View();
    TextView status=new TextView();
'''
    probe = '''
    static void check(boolean yes, String message){if(!yes) throw new AssertionError(message);}
    void ready(){tryPrepare();player.ready.onPrepared(player);}
    public static void main(String[] args){
        GalleryPreviewProbe p=new GalleryPreviewProbe();
        p.ready(); MediaPlayer old=p.player;
        check(p.prepared && p.dialog.button.enabled && AndroidUtilities.tasks.size()==1,"initial preview not ready");
        p.releasePlayer(); p.ready(); MediaPlayer next=p.player;
        check(old.released&&next!=old,"preview not replaced");
        int seeks=next.seeks, starts=next.starts;
        switch(args[0]){
        case "old-error":
            old.error.onError(old,1,1);
            check(p.player==next&&!next.released&&p.prepared&&p.dialog.button.enabled,"stale error closed the replacement preview");
            break;
        case "old-completion":
            old.completed.onCompletion(old);
            check(p.player==next&&next.seeks==seeks&&next.starts==starts,"stale completion restarted the replacement preview");
            break;
        case "active-error":
            next.error.onError(next,1,1);
            check(next.released&&p.player==null&&!p.prepared&&!p.dialog.button.enabled&&!p.startBar.enabled&&!p.endBar.enabled,"active error did not clean up");
            check(AndroidUtilities.tasks.isEmpty(),"active error left preview polling");
            check(p.status.text.equals("Could not open this video"),"active error hidden from user");
            break;
        case "poll-error":
            next.broken=true;
            AndroidUtilities.tasks.remove(0).run();
            check(next.released&&p.player==null&&!p.prepared&&!p.dialog.button.enabled,"poll failed but Send remained enabled");
            check(AndroidUtilities.tasks.isEmpty(),"failed preview polls forever");
            check(p.status.text.equals("Could not open this video"),"poll error hidden from user");
            break;
        case "active-completion":
            next.completed.onCompletion(next);
            check(next.seeks==seeks+1&&next.starts==starts+1&&p.prepared,"active loop completion no longer restarts");
            break;
        default: throw new AssertionError();
        }
    }
}
'''
    output = tmp_path_factory.mktemp('gallery-preview')
    harness = output / 'GalleryPreviewProbe.java'
    harness.write_text(stub + methods + probe, encoding='utf-8')
    subprocess.run(['javac', '-encoding', 'UTF-8', '-d', str(output), str(JAVA/'GalleryRoundGeometry.java'), str(harness)], check=True)
    return output


@pytest.mark.parametrize('scenario', ['old-error', 'old-completion', 'active-error', 'poll-error', 'active-completion'])
def test_preview_player_lifecycle(compiled, scenario):
    subprocess.run(['java', '-cp', str(compiled), 'GalleryPreviewProbe', scenario], check=True)
