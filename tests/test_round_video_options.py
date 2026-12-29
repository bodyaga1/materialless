"""Exercise round-video delivery up to the encoder queue or the media delegate."""
import re
import subprocess
from pathlib import Path

import pytest

from java_source import java_block

UI = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/org/telegram/ui'


@pytest.fixture(scope='module')
def round_video(tmp_path_factory):
    out = tmp_path_factory.mktemp('round-video')
    camera = (UI / 'Components/InstantCameraView.java').read_text('utf-8')
    chat = (UI / 'ChatActivity.java').read_text('utf-8')
    composer = (UI / 'Components/ChatActivityEnterView.java').read_text('utf-8')
    submit = re.search(r'delegate.needStartRecordVideo\(4, notify, scheduleDate, .*?\);', composer)[0]
    metadata = re.findall(r'videoEditedInfo\.framerate = encoderFrameRate;.*?(?=videoEditedInfo\.originalPath =)', camera, re.S)
    assert len(metadata) == 3
    shutdown = camera[camera.index('public void shutdown(int send,'):camera.index('public void requestRender(')]
    delivery = camera[camera.index('final VideoEditedInfo info = videoEditedInfo;'):camera.index('setupVideoPlayer(videoFile);')]
    code = '''import java.io.File;
class RoundVideo {
    static class VideoEditedInfo {
        int resultWidth, resultHeight, originalWidth, originalHeight, framerate, bitrate;
        long startTime, endTime, estimatedDuration, estimatedSize;
        Object file, encryptedFile, key, iv;
        boolean needConvert() {return false;}
    }
    static class MediaController {
        static class PhotoEntry {int ttl; long effectId; PhotoEntry(Object... args) {}}
        static MediaController getInstance(){return new MediaController();}
        void requestRecordAudioFocus(boolean enable){}
    }
    static class NotificationCenter {
        static int recordStopped, audioRecordTooShort;
        static NotificationCenter getInstance(int a){return new NotificationCenter();}
        void postNotificationName(Object... args){}
    }
    static class Player {void releasePlayer(boolean release){}}
    static class FileLoader {
        static FileLoader getInstance(int a){return new FileLoader();}
        void cancelFileUpload(String path, boolean encrypted){}
    }
    static class BuildVars {static boolean DEBUG_VERSION;}
    static class FileLog {static void e(Exception e){throw new AssertionError(e);}}
    class VideoRecorder {
        static final int ENCODER_SEND_SEND = 1;
        void stopRecording(int send, SendOptions options) {result = options;}
    }
    interface OnDate {void select(boolean notify, int date, int period);}
    static class AlertsCreator {
        static int prompts;
        static void createScheduleDatePickerDialog(Object host,long dialog,OnDate callback,Runnable cancel,Object theme){
            prompts++;
            callback.select(false,1900000000,604800);
        }
    }
    boolean isInScheduleMode() {return true;}
    Object getParentActivity() {return null;}
    long getDialogId() {return 1;}
    Object resourcesProvider;
    void deliver(SendOptions sendOptions){
        int send=1, ENCODER_SEND_SEND=1;
        File videoFile=cameraFile;
        // DELIVERY
        }
    }
    // OPTIONS
    class Handler {
        void removeMessages(int what) {}
        SendOptions obtainMessage(int what, int send, int zero, SendOptions options) {return options;}
    }
    class CameraThread {
        int DO_RENDER_MESSAGE, DO_SHUTDOWN_MESSAGE;
        Handler getHandler() {return new Handler();}
        void sendMessage(SendOptions options, int delay) {result = options;}
        // SHUTDOWN
    }
    class ListStub {void stopScroll(){} void updateRowsSafe(){}}
    RoundVideo delegate=this, instantCameraView=this;
    ListStub chatListView, chatAdapter;
    void checkInstantCameraView(){} void showCamera(boolean a){} void cancel(boolean a){}
    int currentAccount, recordingGuid, videoWidth, videoHeight, encoderFrameRate;
    long recordedTime=2000, size=14000;
    Object file, encryptedFile, key, iv, textureView=new Object();
    File cameraFile=new File("test.mp4");
    VideoEditedInfo videoEditedInfo=new VideoEditedInfo();
    VideoRecorder videoEncoder;
    CameraThread cameraThread=new CameraThread();
    Player videoPlayer;
    boolean cancelled, recording, flashing, voiceOnce=true;
    long effectId=12345678900L;
    void updateFlash(){} void stopProgressTimer(){} void saveLastCameraBitmap(){}
    void startAnimation(boolean open,boolean paused){} void cancelCameraFlip(){} void cancelZoomGestures(){}
    SendOptions result;
    Object longRoundSession;
    boolean needsLongRoundSplit(long duration, long start, long end) {return false;}
    void sendLongRoundMedia(File file, VideoEditedInfo info, Object config, boolean notify, int date, int repeat, int ttl, long effect, long stars) {throw new AssertionError("ordinary recording split");}
    void sendMedia(MediaController.PhotoEntry entry,VideoEditedInfo info,boolean notify,int date,int repeat,boolean doc,long stars){
        result=new SendOptions(notify,date,repeat,entry.ttl,entry.effectId,stars);
    }
    void submit(boolean notify,int scheduleDate,int scheduleRepeatPeriod,long payStars) { // SUBMIT
    }
    // START
    // SEND
    void format(int route,int side){
        videoWidth=videoHeight=side;
        encoderFrameRate=60;
        switch(route){
            // METADATA
        }
        assert videoEditedInfo.originalWidth==side && videoEditedInfo.resultWidth==side &&
            videoEditedInfo.originalHeight==side && videoEditedInfo.resultHeight==side && videoEditedInfo.framerate==60 :
            "route="+route+" expected="+side+" actual="+videoEditedInfo.resultWidth+"x"+videoEditedInfo.resultHeight;
    }
    void test(int route) {
        if(route==6||route==7){
            boolean preset=route==6;
            deliver(new SendOptions(!preset,preset?1850000000:0,preset?86400:0,0,effectId,47));
            assert AlertsCreator.prompts==(preset?0:1)&&!result.notify&&result.scheduleDate==(preset?1850000000:1900000000)
                && result.scheduleRepeatPeriod==(preset?86400:604800) : "prompts="+AlertsCreator.prompts+" notify="+result.notify;
            return;
        }
        if(route>=3){for(int side:new int[]{512,640,720})format(route-3,side);return;}
        if(route==1)videoEncoder=new VideoRecorder();
        if(route==2)send(1,false,1850000000,86400,2147483647,effectId,47L);
        else submit(false,1850000000,86400,47L);
        assert result!=null && !result.notify && result.scheduleDate==1850000000 && result.scheduleRepeatPeriod==86400 &&
            result.ttl==2147483647 && result.effectId==effectId && result.stars==47L :
            "route="+route+" repeat="+result.scheduleRepeatPeriod+" stars="+result.stars;
    }
    public static void main(String[] args) {new RoundVideo().test(Integer.parseInt(args[0]));}
}'''
    for marker, content in {
        'OPTIONS': java_block(camera, 'public static class SendOptions'),
        'SHUTDOWN': shutdown,
        'DELIVERY': delivery,
        'SUBMIT': submit,
        'START': java_block(chat, 'public void needStartRecordVideo('),
        'SEND': java_block(camera, 'public void send(int state,'),
        'METADATA': '\n'.join(f'case {i}: {block} break;' for i, block in enumerate(metadata)),
    }.items():
        code = code.replace('// ' + marker, content)
    path = out / 'RoundVideo.java'
    path.write_text(code, encoding='utf-8')
    subprocess.run(['javac', '-encoding', 'UTF-8', path], check=True)
    return out


@pytest.mark.parametrize('route', range(8), ids=['preview', 'paused', 'direct', 'pause-size', 'direct-size', 'edited-size',
                                                 'scheduled', 'pick-silent'])
def test_round_video_options(round_video, route):
    subprocess.run(['java', '-ea', '-cp', round_video, 'RoundVideo', str(route)], check=True)
