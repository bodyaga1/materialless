"""The actual composer gesture-exclusion entry point leaves Android's back strip open while idle."""
from pathlib import Path
import re
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/org/telegram/ui'
CHAT = (ROOT / 'ChatActivity.java').read_text()
ENTER = (ROOT / 'Components/ChatActivityEnterView.java').read_text()


def run(tmp_path, name, java):
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    p = tmp_path / (name + '.java')
    p.write_text(java)
    subprocess.run(['javac', str(p)], check=True, timeout=30)
    subprocess.run(['java', '-cp', str(tmp_path), name], check=True, timeout=30)


def test_system_back_right_edge_while_idle_and_recorder_owned_strip(tmp_path):
    owner = java_block(CHAT, 'public void onRecordGestureOwnershipChanged(')
    update = java_block(CHAT, 'private void updateEnterViewGestureExclusionRects()')
    setter = java_block(ENTER, 'private void setRecordingAudioVideo(boolean recording)')
    getter = java_block(ENTER, 'public boolean ownsRecordingGestureExclusion()')
    source = f'''import java.util.*;
    class ExclusionProbe {{
        static class Build {{static class VERSION {{static int SDK_INT=34;}}static class VERSION_CODES {{static int Q=29;}}}}
        static float density=3;
        static int dp(float d){{return (int)Math.ceil(density*d);}}
        static class Rect {{int left,top,right,bottom;void set(int l,int t,int r,int b){{left=l;top=t;right=r;bottom=b;}}void setEmpty(){{set(0,0,0,0);}}}}
        interface ViewParent {{}}
        static class View implements ViewParent {{
            static final int VISIBLE=0,GONE=8;int width=1080,height=160,visibility=VISIBLE,top=0,right=1080;float alpha=1,translationY=0;ViewParent parent;
            int getWidth(){{return width;}}int getHeight(){{return height;}}int getVisibility(){{return visibility;}}float getAlpha(){{return alpha;}}int getTop(){{return top;}}int getRight(){{return right;}}float getTranslationY(){{return translationY;}}ViewParent getParent(){{return parent;}}
            int updates;List<Rect> excluded=Collections.emptyList();
            void setSystemGestureExclusionRects(List<Rect> rs){{updates++;excluded=new ArrayList<>();for(Rect r:rs){{Rect copy=new Rect();copy.set(r.left,r.top,r.right,r.bottom);excluded.add(copy);}}}}
            boolean excludes(int x,int y){{for(Rect r:excluded)if(x>=r.left&&x<r.right&&y>=r.top&&y<r.bottom)return true;return false;}}
        }}
        static class ChatActivityEnterView extends View {{
            static final int DEFAULT_HEIGHT=44;
            static class SendButton extends View {{int visualWidth;int width(){{return visualWidth;}}}}
            View sendButtonContainer=new View(),mic=new View();SendButton send=new SendButton();boolean recordingAudioVideo;ExclusionProbe parentFragment;
            View getAudioVideoButtonContainer(){{return mic;}}View getSendButtonInternal(){{return send;}}
            {setter}{getter}
        }}
        final Rect enterViewGestureExclusionRect=new Rect();
        final List<Rect> enterViewGestureExclusionRects=Collections.singletonList(enterViewGestureExclusionRect);
        boolean enterViewGestureExclusionActive;View chatInputBubbleContainer=new View();ChatActivityEnterView chatActivityEnterView=new ChatActivityEnterView();
        ExclusionProbe(){{
            chatActivityEnterView.parentFragment=this;chatActivityEnterView.parent=chatInputBubbleContainer;
            chatActivityEnterView.sendButtonContainer.parent=chatActivityEnterView;
        }}
        {owner}{update}
        static void ck(boolean ok){{if(!ok)throw new AssertionError();}}
        public static void main(String[] args){{
            for(float d:new float[]{{1f,1.25f,2f,2.625f,3f,4f}}){{
                density=d;ExclusionProbe p=new ExclusionProbe();var enter=p.chatActivityEnterView;var bubble=p.chatInputBubbleContainer;
                bubble.width=dp(360);bubble.height=dp(56);enter.right=bubble.width-dp(2);enter.sendButtonContainer.top=dp(4);enter.sendButtonContainer.height=dp(44);enter.send.visualWidth=dp(72);
                int edge=bubble.width-1,middle=dp(20);
                // User's actual entry: idle visible microphone, keyboard open or closed changes only composer position.
                for(boolean text:new boolean[]{{false,true}}){{
                    enter.mic.visibility=text?View.GONE:View.VISIBLE;enter.send.visibility=text?View.VISIBLE:View.GONE;
                    enter.translationY=dp(1);p.updateEnterViewGestureExclusionRects();
                    ck(!bubble.excludes(edge,middle)&&bubble.updates==0);
                }}
                enter.mic.visibility=View.VISIBLE;enter.send.visibility=View.GONE;
                // Ordinary recording initiated from the microphone preserves the native right-side reservation.
                enter.setRecordingAudioVideo(true);ck(bubble.excludes(edge,middle)&&bubble.updates==1);ck(!bubble.excludes(1,middle));
                enter.setRecordingAudioVideo(true);p.updateEnterViewGestureExclusionRects();ck(bubble.updates==1);
                // Locked state may render a wider send control; the existing rectangle follows the slot.
                enter.send.visibility=View.VISIBLE;p.updateEnterViewGestureExclusionRects();ck(bubble.updates==2&&bubble.excludes(edge,middle));
                // Pause/stop/cancel is immediate even without layout; subsequent edge swipes reach Android again.
                enter.setRecordingAudioVideo(false);ck(!bubble.excludes(edge,middle)&&bubble.updates==3);
                enter.setRecordingAudioVideo(false);p.updateEnterViewGestureExclusionRects();ck(bubble.updates==3);
                // A stale recorder object from another chat cannot alter the visible composer's exclusions.
                ChatActivityEnterView stale=new ChatActivityEnterView();stale.parentFragment=p;stale.setRecordingAudioVideo(true);ck(bubble.updates==3);
                enter.setRecordingAudioVideo(true);enter.visibility=View.GONE;p.updateEnterViewGestureExclusionRects();ck(bubble.excluded.isEmpty());
                enter.visibility=View.VISIBLE;enter.sendButtonContainer.parent=null;p.updateEnterViewGestureExclusionRects();ck(bubble.excluded.isEmpty());
                enter.sendButtonContainer.parent=enter;p.updateEnterViewGestureExclusionRects();ck(bubble.excludes(edge,middle));enter.setRecordingAudioVideo(false);
                int before=bubble.updates;Build.VERSION.SDK_INT=28;enter.setRecordingAudioVideo(true);ck(bubble.updates==before);Build.VERSION.SDK_INT=34;
            }}
        }}
    }}'''
    run(tmp_path, 'ExclusionProbe', source)
    # All actual recorder assignments now pass through the state publisher; commented legacy code is ignored.
    actual_assignments = re.findall(r'^\s*recordingAudioVideo\s*=.*;$', ENTER, re.M)
    assert len(actual_assignments) == 1 and 'recordingAudioVideo = recording;' in actual_assignments[0]
    assert 'setRecordingAudioVideo(false);' in java_block(ENTER, 'public void reset()', after='public int getStickersExpandedHeight()')
    # Actual native entry points remain connected; list/predictive back guard stays unchanged.
    assert 'chatInputBubbleContainer.addOnLayoutChangeListener' in CHAT
    assert 'onRecordGestureOwnershipChanged(this)' in setter
    assert 'chatActivityEnterView.swipeToBackEnabled()' in java_block(CHAT, 'public boolean canBeginSlide()')


def test_system_cancel_cannot_turn_pending_mic_press_into_tap(tmp_path):
    touch = java_block(ENTER, 'public boolean onTouchEvent(MotionEvent motionEvent)', after='audioVideoButtonContainer =')
    cancel = java_block(touch, 'if (motionEvent.getAction() == MotionEvent.ACTION_CANCEL && !recordingAudioVideo)')
    assert touch.index(cancel) < touch.index('if (motionEvent.getAction() == MotionEvent.ACTION_CANCEL && recordingAudioVideo)')
    assert touch.index(cancel) < touch.index('delegate.onSwitchRecordMode(!isInVideoMode())')
    assert 'AndroidUtilities.runOnUIThread(recordAudioVideoRunnable, 150)' in touch
    assert 'startLockTransition()' in touch and 'RECORD_STATE_CANCEL_BY_GESTURE' in touch
    run(tmp_path, 'CancelProbe', '''class CancelProbe {
        static class MotionEvent {static final int ACTION_CANCEL=3,ACTION_UP=1;int a;MotionEvent(int x){a=x;}int getAction(){return a;}}
        static class AndroidUtilities {static int cancellations;static void cancelRunOnUIThread(Runnable r){cancellations++;}}
        Runnable recordAudioVideoRunnable=()->{};boolean recordingAudioVideo,calledRecordRunnable=true,recordAudioVideoRunnableStarted=true;float startedDraggingX=12f;
        int nativePath;
        boolean release(MotionEvent motionEvent){
        '''+cancel+'''
            nativePath++; return false;
        }
        static void ck(boolean b){if(!b)throw new AssertionError();}
        public static void main(String[] args){
            CancelProbe p=new CancelProbe();ck(p.release(new MotionEvent(MotionEvent.ACTION_CANCEL)));ck(!p.recordAudioVideoRunnableStarted&&!p.calledRecordRunnable&&p.startedDraggingX==-1&&p.nativePath==0&&AndroidUtilities.cancellations==1);
            p.recordingAudioVideo=true;ck(!p.release(new MotionEvent(MotionEvent.ACTION_CANCEL))&&p.nativePath==1&&AndroidUtilities.cancellations==1);
            p.recordingAudioVideo=false;ck(!p.release(new MotionEvent(MotionEvent.ACTION_UP))&&p.nativePath==2&&AndroidUtilities.cancellations==1);
        }
    }''')
