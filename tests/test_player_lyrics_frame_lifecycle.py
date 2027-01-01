"""Synthetic local LRC with production position and frame-scheduling code."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/player"


@pytest.fixture(scope="module")
def compiled(tmp_path_factory):
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK required")
    out = tmp_path_factory.mktemp("lyrics-frame")
    source = (JAVA / "LyricsView.java").read_text()
    methods = "\n".join(java_block(source, signature) for signature in (
        "public void setLyrics(", "public void setPosition(", "private boolean isPlaying()"
    )).replace("app.exteraless.appearance.MaterialMotion.", "MaterialMotion.")
    schedule = java_block(source, "if (animating || (live && isPlaying()))")
    stub = out / "android/text/TextUtils.java"
    stub.parent.mkdir(parents=True)
    stub.write_text("package android.text; public class TextUtils { public static boolean isEmpty(CharSequence c){return c==null||c.length()==0;} }")
    harness = out / "LyricsFrameProbe.java"
    harness.write_text(r'''
import app.exteraless.player.Lyrics;
public class LyricsFrameProbe {
    static final int VISIBLE=0, GONE=8, STATE_LYRICS=1;
    Lyrics lyrics;
    int state, active=-1, scrolls, roles, blurs;
    long positionMs, positionAt, userScrollAt;
    boolean userDragging, positionPlaying;
    static class SystemClock {static long elapsedRealtime(){return 1000;}}
    static class MaterialMotion {static boolean on=true; static boolean enabled(){return on;}}
    static class MediaController {
        static final MediaController controller=new MediaController();
        boolean paused=true;
        static MediaController getInstance(){return controller;}
        boolean isMessagePaused(){return paused;}
    }
    static class View {void setVisibility(int value){} void invalidate(){}}
    class LineView extends View {
        int position, invalidations, frames;
        long lastFrame;
        LineView(int n){position=n;}
        void setRole(int role, boolean animated){roles++; invalidate();}
        void invalidate(){invalidations++;}
        void postInvalidateOnAnimation(){frames++;}
        void renderSchedule(boolean animating, boolean live) {
''' + schedule + r'''
        }
    }
    class ListStub extends View {
        LineView first=new LineView(0), second=new LineView(1);
        boolean attached=true;
        int getChildCount(){return attached ? 2 : 0;}
        View getChildAt(int i){return i==0 ? first : second;}
        int getChildAdapterPosition(View v){return ((LineView)v).position;}
    }
    ListStub list=new ListStub();
    class LayoutManager {
        View findViewByPosition(int p){return !list.attached ? null : p==0 ? list.first : p==1 ? list.second : null;}
        void scrollToPositionWithOffset(int p,int offset){}
    }
    LayoutManager layoutManager=new LayoutManager();
    static class Adapter {void notifyDataSetChanged(){}}
    Adapter adapter=new Adapter();
    View empty=new View();
    void stopFollowing(){userDragging=false; userScrollAt=0;}
    void applyPadding(){}
    int roleFor(int position){return position==active ? 1 : 0;}
    void scrollToActive(boolean smooth){scrolls++;}
    void updateBlur(){blurs++;}
''' + methods + r'''
    static void check(boolean yes,String message){if(!yes)throw new AssertionError(message);}
    void clear(){
        list.first.invalidations=list.second.invalidations=0;
        list.first.frames=list.second.frames=0;
        roles=scrolls=blurs=0;
    }
    void verifySameLine(int expected){
        check(active==0,"active line changed");
        check(list.first.invalidations==expected,"active text invalidations "+list.first.invalidations+", expected "+expected);
        check(list.second.invalidations==0,"sibling text invalidated");
        check(roles==0 && scrolls==0 && blurs==0,"same line must not rebind, scroll, or update blur");
    }
    static Lyrics fixture(){
        return Lyrics.parse("[00:01.000]<00:01.000>Alpha<00:03.000> <00:03.000>Beta<00:05.000>\n[00:06.000]Gamma", Lyrics.SOURCE_FILE);
    }
    public static void main(String[] args) {
        LyricsFrameProbe p=new LyricsFrameProbe();
        Lyrics data=fixture();
        check(data.synced && data.wordSynced && data.indexAt(1500)==0 && data.indexAt(4500)==0,"invalid synthetic fixture");
        boolean startsPlaying=args[0].equals("playing-tick") || args[0].equals("pause");
        MediaController.controller.paused=!startsPlaying;
        p.setLyrics(data,1500);
        p.clear();
        p.list.first.renderSchedule(false,true);
        check(p.list.first.frames==(startsPlaying?1:0),"production renderer did not stop/start its own next frame as expected");
        switch(args[0]){
            case "paused-seek":
                p.setPosition(4500);
                p.verifySameLine(1);
                break;
            case "resume":
                MediaController.controller.paused=false;
                p.setPosition(1500);
                p.verifySameLine(1);
                p.list.first.renderSchedule(false,true);
                check(p.list.first.frames==1,"resumed renderer not scheduling");
                break;
            case "pause":
                MediaController.controller.paused=true;
                p.setPosition(1500);
                p.verifySameLine(1);
                break;
            case "paused-unchanged":
                p.setPosition(1500);
                p.verifySameLine(0);
                break;
            case "playing-tick":
                p.setPosition(1700);
                p.setPosition(1900);
                p.verifySameLine(0);
                break;
            case "paused-motion-disabled":
                MaterialMotion.on=false;
                p.setPosition(4500);
                p.verifySameLine(0);
                break;
            case "resume-motion-disabled":
                MaterialMotion.on=false;
                MediaController.controller.paused=false;
                p.setPosition(1500);
                p.verifySameLine(0);
                break;
            case "no-child":
                p.list.attached=false;
                p.setPosition(4500);
                p.verifySameLine(0);
                break;
            case "recycled-child":
                p.list.first.position=1;
                p.setPosition(4500);
                p.verifySameLine(0);
                break;
            case "before-first":
                p.setLyrics(data,100);
                p.clear();
                p.setPosition(200);
                check(p.active==-1 && p.list.first.invalidations==0 && p.list.second.invalidations==0,"inactive text invalidated");
                break;
            case "plain":
                p.setLyrics(Lyrics.parse("Alpha\nBeta",Lyrics.SOURCE_FILE),0);
                p.clear();
                MediaController.controller.paused=false;
                p.setPosition(100);
                check(p.list.first.invalidations==0 && p.list.second.invalidations==0,"plain text invalidated");
                break;
            case "new-line":
                p.setPosition(6500);
                check(p.active==1 && p.roles==2 && p.blurs==1 && p.scrolls==1,"normal line transition regressed");
                break;
            default: throw new AssertionError("unknown scenario");
        }
    }
}
''', encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(out), str(stub),
                    str(JAVA / "Lyrics.java"), str(harness)], check=True)
    return out


@pytest.mark.parametrize("scenario", [
    "paused-seek", "resume", "pause", "paused-unchanged", "playing-tick",
    "paused-motion-disabled", "resume-motion-disabled", "no-child", "recycled-child",
    "before-first", "plain", "new-line",
])
def test_local_lyrics_frame_lifecycle(compiled, scenario):
    subprocess.run(["java", "-cp", str(compiled), "LyricsFrameProbe", scenario], check=True)
