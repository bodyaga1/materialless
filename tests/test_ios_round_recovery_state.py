"""Exercise the actual session recovery and completion dispatch with deterministic camera doubles.

This is a JVM state-machine probe, not an Android recording or codec test.
"""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'
STYLE = ROOT / 'app/exteraless/camera/RoundRecorderStyle.java'
SESSION = ROOT / 'org/telegram/utils/recorder/round/RoundVideoSession.java'


def test_failed_resume_preserves_media_without_implicit_send_or_duplicate_preview(tmp_path):
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        pytest.skip('JDK required')
    source = SESSION.read_text()
    error = java_block(source, 'private void handleCameraError(').replace('@NonNull ', '')
    stopped = java_block(source, 'private void handleRecordingStopped(')
    code = tmp_path / 'RecoveryProbe.java'
    code.write_text('''
public class RecoveryProbe {
 enum State {IDLE, STARTING, RESUMING, RECORDING, PAUSING, PREVIEWING, FINISHING, COMPLETED, ERROR, RELEASED}
 State state=State.STARTING;
 boolean restoreInterruptedResume=true, restoringFailedSegment, pauseAfterRecordingStarts=true;
 boolean cameraStopPending, cancelAfterCameraStops, finishAfterCameraStops, finishWithAudio;
 long recordedDurationMs=2000;
 int failCount, previewCount, cancelCount, outputCount, watchdogRemoved, effectsDisabled;
 static class RoundVideoMp4Writer { long duration=2000; long getDurationMs(){ return duration; } }
 RoundVideoMp4Writer writer=new RoundVideoMp4Writer();
 final Runnable segmentStartWatchdog=()->{};
 class H { void removeCallbacks(Runnable r){ if(r==segmentStartWatchdog)watchdogRemoved++; } }
 final H mainHandler=new H();
 class D { void error(String message, Exception e){} void log(String message){} }
 final D diagnostics=new D();
 class Camera { boolean accepted=true; int stops; boolean stopSegment(){stops++;return accepted;} }
 final Camera cameraController=new Camera();
 void setState(State value){ state=value; }
 void disableCameraEffects(){effectsDisabled++;}
 void createPreviewSnapshot(){previewCount++;}
 void finishCancellation(){cancelCount++;}
 void finishActiveRecording(boolean includeAudio){outputCount++;}
 void fail(Exception e){failCount++;state=State.ERROR;}
''' + error + '\n' + stopped + '''
 static void check(boolean condition){if(!condition)throw new AssertionError();}
 public static void main(String[] args){
  Exception failure=new Exception("camera lost");
  RecoveryProbe p=new RecoveryProbe();
  p.handleCameraError(failure);
  check(p.state==State.PAUSING && p.cameraStopPending && p.restoringFailedSegment);
  check(p.recordedDurationMs==2000 && p.writer.duration==2000);
  check(p.cameraController.stops==1 && p.previewCount==0 && p.outputCount==0 && p.failCount==0);
  p.handleCameraError(failure); // queued duplicate while camera shuts down
  check(p.cameraController.stops==1 && p.previewCount==0 && p.failCount==0);
  p.handleRecordingStopped();
  check(p.previewCount==1 && p.outputCount==0 && p.cancelCount==0);
  p.state=State.PREVIEWING;p.restoringFailedSegment=false;
  p.handleCameraError(failure); // late camera error must not destroy valid preview
  check(p.previewCount==1 && p.failCount==0);
  RecoveryProbe c=new RecoveryProbe();c.handleCameraError(failure);
  c.state=State.RELEASED;c.cancelAfterCameraStops=true;c.handleRecordingStopped();
  check(c.previewCount==0 && c.cancelCount==1 && c.outputCount==0);
  RecoveryProbe idle=new RecoveryProbe();idle.cameraController.accepted=false;
  idle.handleCameraError(failure);check(idle.previewCount==1 && idle.outputCount==0);
  RecoveryProbe old=new RecoveryProbe();old.restoreInterruptedResume=false;
  old.handleCameraError(failure);check(old.failCount==1 && old.previewCount==0);
  RecoveryProbe remux=new RecoveryProbe();remux.state=State.RESUMING;
  remux.handleCameraError(failure);check(remux.failCount==1 && remux.previewCount==0);
  RecoveryProbe empty=new RecoveryProbe();empty.writer.duration=0;
  empty.handleCameraError(failure);check(empty.failCount==1 && empty.previewCount==0);
  RecoveryProbe finishing=new RecoveryProbe();finishing.state=State.FINISHING;
  finishing.handleCameraError(failure);check(finishing.failCount==1 && finishing.previewCount==0);
 }
}
''')
    subprocess.run([javac, '-d', str(tmp_path), str(STYLE), str(code)], check=True, timeout=30)
    subprocess.run([java, '-cp', str(tmp_path), 'RecoveryProbe'], check=True, timeout=30)
