"""Recording policy and wiring for opt-in split round messages."""
from pathlib import Path
import subprocess

JAVA = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
POLICY = JAVA / "app/exteraless/camera/LongRoundConfig.java"
UI = JAVA / "org/telegram/ui"

def test_policy_and_partition(tmp_path):
    stub = tmp_path / "BuiltInFeatures.java"
    stub.write_text("""package app.exteraless.features;
    public class BuiltInFeatures {
      public static boolean enabled = false; public static int minutes=5, seconds=59;
      public static boolean bool(String key, boolean def) {return key.endsWith("enabled") ? enabled : def;}
      public static int integer(String key, int def) {return key.endsWith("minutes") ? minutes : seconds;}
    }""")
    test = tmp_path / "RoundPolicyTest.java"
    test.write_text("""import app.exteraless.camera.LongRoundConfig;
    import app.exteraless.features.BuiltInFeatures;
    public class RoundPolicyTest {
       public static void main(String[] args) {
         var standard=LongRoundConfig.snapshot(true);
         assert !standard.enabled && standard.limitMs==60000;
         assert standard.ringFraction(0)==0 && standard.ringFraction(30000)==.5f && standard.ringFraction(61000)==1;
         assert standard.partNumber(30000)==1;
         BuiltInFeatures.enabled=true;
         assert !LongRoundConfig.snapshot(false).enabled;
         var p=LongRoundConfig.snapshot(true);
         assert p.limitMs==300000 && p.partMs==59000;
         assert p.needsSplit(59001,-1,-1) && !p.needsSplit(120000,1000,59000);
         assert p.ringFraction(59000)==0 && p.partNumber(59000)==2;
         BuiltInFeatures.minutes=0; BuiltInFeatures.seconds=30;
         assert p.partMs==59000;
         assert LongRoundConfig.snapshot(true).limitMs==1800000;
         BuiltInFeatures.seconds=999; assert LongRoundConfig.snapshot(true).partMs==59000;
         for (int length=1001;length<120100;length+=137) {
           long end=1000+length, pos=1000;
           for (long[] range:LongRoundConfig.ranges(pos,end,59000)) {
             assert range[0]==pos && range[1]-pos>=1000 && range[1]-pos<=59000;
             pos=range[1];
           }
           assert pos==end;
         }
       }
    }""")
    subprocess.run(["javac", "-d", str(tmp_path), str(stub), str(POLICY), str(test)], check=True)
    subprocess.run(["java", "-ea", "-cp", str(tmp_path), "RoundPolicyTest"], check=True)

def test_recording_send_gates():
    cam = (UI/"Components/InstantCameraView.java").read_text()
    cam2 = (UI/"Components/InstantCameraView2.java").read_text()
    chat = (UI/"ChatActivity.java").read_text()
    send = (JAVA/"org/telegram/messenger/SendMessagesHelper.java").read_text()
    split = (JAVA/"org/telegram/utils/recorder/round/LongRoundVideoSplitter.java").read_text()
    assert "private final app.exteraless.camera.LongRoundConfig.Session recordingPolicy" in cam
    assert "if (recordingPolicy.enabled) return;" in cam
    assert "!recordingPolicy.enabled && send == ENCODER_SEND_SEND" in cam
    assert "upload = longRoundSession.enabled ? null" in cam2
    assert "setMaximumDurationMs(longRoundSession.limitMs)" in cam2
    assert "ttl != 0 || stars != 0 || !allowsLongRoundRecording()" in chat
    assert "threadMessageId != threadId" in chat and "!chatActivityEnterView.isVoiceOnce()" in chat
    assert chat.index("LongRoundVideoSplitter.split(source") < chat.index("part.file.getAbsolutePath()")
    assert "metadata.duration > 60_000" in split and "if (!success)" in split
    assert "mediaSendQueue.postRunnable(() ->" in send and "AutoDeleteMediaTask.lockFile(videoPath)" in send
