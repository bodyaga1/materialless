"""Nonanimated binding restores the play/pause icon even after a canceled animation."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

PLAYER = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/player"


@pytest.mark.skipif(not shutil.which("javac") or not shutil.which("java"), reason="requires JDK")
@pytest.mark.parametrize("scenario", ["snap_paused", "snap_playing", "animated_repeat", "settled_repeat"])
def test_ring_playing_state_respects_nonanimated_binding(tmp_path, scenario):
    source = (PLAYER / "RingPlayButton.java").read_text(encoding="utf-8")
    method = java_block(source, "public void setPlaying(")
    harness = """
import app.exteraless.player.Spring;
class RingStateProbe {
    final Spring alt=new Spring(0,520f,0.6f,0.002f);
    boolean playing;
    long lastFrame;
    int invalidates;
    void invalidate(){invalidates++;}
    // METHOD
    static void check(boolean yes,String reason){if(!yes)throw new AssertionError(reason);}
    void snapSameTarget(boolean target){
        setPlaying(!target,false);
        setPlaying(target,true);
        alt.step(.016f);
        check(alt.value!=(target?1f:0f),"fixture did not leave icon mid-animation");
        int old=invalidates;lastFrame=123;
        // Reattached mini bar or a nonanimated preview bind repeats the target
        // without requesting another animation.
        setPlaying(target,false);
        check(alt.value==(target?1f:0f)&&alt.settled(),"nonanimated binding left play/pause icon mid-animation");
        check(playing==target&&lastFrame==0&&invalidates==old+1,"snapped icon was not redrawn");
    }
    void animatedRepeat(){
        setPlaying(true,true);alt.step(.016f);
        float value=alt.value;int old=invalidates;lastFrame=123;
        setPlaying(true,true);
        check(alt.value==value&&lastFrame==123&&invalidates==old,"duplicate animation notification restarted the spring");
    }
    void settledRepeat(){
        setPlaying(true,false);
        int old=invalidates;lastFrame=123;
        setPlaying(true,false);
        check(alt.value==1f&&alt.settled()&&invalidates==old&&lastFrame==123,"settled binding caused unnecessary redraw");
    }
    public static void main(String[] args){
        RingStateProbe p=new RingStateProbe();
        switch(args[0]){
            case "snap_paused"->p.snapSameTarget(false);
            case "snap_playing"->p.snapSameTarget(true);
            case "animated_repeat"->p.animatedRepeat();
            case "settled_repeat"->p.settledRepeat();
            default->throw new AssertionError("unknown scenario");
        }
    }
}
"""
    java = tmp_path / "RingStateProbe.java"
    java.write_text(harness.replace("// METHOD", method), encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(tmp_path),
                    str(PLAYER / "Spring.java"), str(java)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "RingStateProbe", scenario], check=True)
