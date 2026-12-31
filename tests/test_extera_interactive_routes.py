"""Exercise the adapted exteraGram 13.5.0 keyboard/predictive-back state and route ownership."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'
UI = ROOT / 'org/telegram/ui'
UTIL = ROOT / 'app/exteraless/utils'


def run(tmp_path, name, java):
    if not shutil.which('javac'):
        pytest.skip('JDK required')
    src = tmp_path / (name + '.java')
    src.write_text(java)
    subprocess.run(['javac', str(src)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), name], check=True)


def test_keyboard_drag_decision_and_nested_window_insets(tmp_path):
    src = (UTIL / 'InteractiveKeyboardDismissHelper.java').read_text()
    methods = java_block(src, 'static boolean shouldHideAfterDrag(') + java_block(src, 'private float toViewInset(')
    constants = '\n'.join(line for line in src.splitlines() if 'static final float' in line)
    run(tmp_path, 'DragProbe', '''class DragProbe {
        static class AndroidUtilities { static float dp(float f){return f*density;} }
        static float density=1; int windowBottomOffset;
        '''+constants+methods+'''
        static void ck(boolean ok){if(!ok)throw new AssertionError();}
        public static void main(String[] args){
            for(float d:new float[]{.75f,1f,1.5f,2f,3.5f}){
                density=d;
                for(int h:new int[]{220,300,600,1000}){
                    ck(!shouldHideAfterDrag(true,h,0,5000*d));
                    ck(!shouldHideAfterDrag(false,h,h,0));
                    ck(shouldHideAfterDrag(false,h,h,601*d));
                    ck(!shouldHideAfterDrag(false,h,h*.95f,301*d));
                    ck(shouldHideAfterDrag(false,h,h*.8f,301*d));
                    ck(!shouldHideAfterDrag(false,h,h*.8f,0));
                    ck(shouldHideAfterDrag(false,h,h*.5f,0));
                    ck(!shouldHideAfterDrag(false,h,h*.5f,-201*d));
                    for(int offset:new int[]{0,24,80,150}){
                        DragProbe p=new DragProbe(); p.windowBottomOffset=offset;
                        ck(p.toViewInset(h+offset)==h);
                        ck(p.toViewInset(offset)==0 && p.toViewInset(offset-5)==0);
                    }
                }
            }
        }
    }''')
    chat = (UI/'ChatActivity.java').read_text()
    holder = (UI/'Components/inset/WindowInsetsStateHolder.java').read_text()
    assert 'hideKeyboardOnScrollMode() == 1' in chat and 'hideKeyboardOnScrollMode() == 2' in chat
    assert 'cancel.setAction(MotionEvent.ACTION_CANCEL)' in chat
    assert 'interactiveKeyboardDismissHelper.onKeyboardRequested()' in chat
    assert 'windowInsetsStateHolder.release()' in java_block(chat, 'public void onFragmentDestroy()')
    assert 'Math.max(systemBottomInset(), interactiveImeBottomInset)' in holder
    assert 'if (interactiveImeActive) return;' in java_block(holder, 'private void setInsets(')
    assert 'controlSessionId++' in java_block(src,'public void cancel()')
    assert 'onCancelled(@Nullable WindowInsetsAnimationController' in src and 'sessionId != controlSessionId' in src


def test_ime_animations_only_notify_on_first_and_last_real_token(tmp_path):
    src = (UI/'Components/inset/WindowAnimatedInsetsProvider.java').read_text()
    fields = '\n'.join(line for line in src.splitlines() if 'private final HashSet<WindowInsetsAnimationCompat>' in line)
    methods = '\n'.join(java_block(src, prefix) for prefix in (
        'public boolean hasActiveAnimations()', 'public void onPrepare(',
        'public WindowInsetsAnimationCompat.@NonNull BoundsCompat onStart(',
        'public void onEnd(', 'public void resetActiveAnimations()')).replace('@NonNull ', '').replace('@Override','')
    run(tmp_path,'AnimationProbe','''import java.util.*;
        class ProbeParent {
            public void onPrepare(AnimationProbe.WindowInsetsAnimationCompat a){}
            public AnimationProbe.WindowInsetsAnimationCompat.BoundsCompat onStart(AnimationProbe.WindowInsetsAnimationCompat a,AnimationProbe.WindowInsetsAnimationCompat.BoundsCompat b){return b;}
            public void onEnd(AnimationProbe.WindowInsetsAnimationCompat a){}
        }
        class AnimationProbe extends ProbeParent {
            static class WindowInsetsAnimationCompat {int type;WindowInsetsAnimationCompat(int t){type=t;} int getTypeMask(){return type;} static class BoundsCompat{}}
            static class WindowInsetsCompat {static class Type {static int ime(){return 1;}}}
            static class BitwiseUtils {static boolean hasFlag(int a,int b){return (a&b)!=0;}}
            Object root; int starts, ends, restored=-1;
            void dispatchWindowInsetsAnimationStart(){starts++;}
            void dispatchWindowInsetsAnimationFinish(){ends++;}
            void restoreWindowInsetsAnimationCount(Object root,int count){restored=count;}
            '''+fields+methods+'''
            static void ck(boolean ok){if(!ok)throw new AssertionError();}
            public static void main(String[] args){
                AnimationProbe p=new AnimationProbe();
                var ime1=new WindowInsetsAnimationCompat(1);var ime2=new WindowInsetsAnimationCompat(1);var nav=new WindowInsetsAnimationCompat(2);var never=new WindowInsetsAnimationCompat(1);
                p.onStart(nav,null);ck(!p.hasActiveAnimations()&&p.starts==0);
                p.onStart(ime1,null);p.onStart(ime1,null);p.onStart(ime2,null);
                ck(p.hasActiveAnimations()&&p.starts==1);
                p.onPrepare(never);p.onEnd(never);ck(p.restored==3&&p.ends==0);
                p.onEnd(nav);p.onEnd(ime1);p.onEnd(ime1);ck(p.hasActiveAnimations()&&p.ends==0);
                p.onEnd(ime2);ck(!p.hasActiveAnimations()&&p.ends==1);
                p.onStart(ime1,null);p.resetActiveAnimations();p.onEnd(ime1);ck(!p.hasActiveAnimations()&&p.ends==1);
                p.onStart(ime2,null);p.onEnd(ime2);ck(p.starts==3&&p.ends==2);
            }
        }''')


def test_predictive_route_cancellation_and_modal_precedence(tmp_path):
    panel = (UI/'Components/TopicsSidePanel.java').read_text()
    methods = java_block(panel,'public boolean canCloseByPredictiveBack()') + java_block(panel,'public final PredictiveBackHandler predictiveBackHandler = new PredictiveBackHandler()')+';'
    run(tmp_path,'PanelProbe','''class PanelProbe {
        interface PredictiveBackHandler {void onBackProgress(float x);void onBackCancelled();boolean onBackInvoked();}
        static class PredictiveBackAnimationHelper {static float getGestureProgress(float x){return Math.max(0,Math.min(x,1));}}
        static class VelocityTracker {void recycle(){}}
        boolean predictiveBackInProgress,tracking,dragging; float progress=1f;
        static final float PREDICTIVE_BACK_TRAVEL=.35f;
        Object animator;VelocityTracker velocityTracker;
        int closes;
        void animateTo(float x,int ignored){progress=x;}
        boolean isOpen(){return progress>0;}
        void close(){progress=0;closes++;}
        void setProgress(float x){progress=x;}
        '''+methods+'''
        static void ck(boolean ok){if(!ok)throw new AssertionError();}
        public static void main(String[] args){
            PanelProbe p=new PanelProbe(); var back=p.predictiveBackHandler;
            ck(!back.onBackInvoked());
            p.dragging=true;back.onBackProgress(1);ck(!p.predictiveBackInProgress&&p.progress==1);
            p.dragging=false;back.onBackProgress(.5f);ck(p.predictiveBackInProgress&&Math.abs(p.progress-.825f)<.001f);
            back.onBackCancelled();ck(!p.predictiveBackInProgress&&p.progress==1&&p.closes==0);
            back.onBackProgress(1);ck(back.onBackInvoked()&&p.closes==1&&p.progress==0&&!back.onBackInvoked());
        }
    }''')
    launch=(UI/'LaunchActivity.java').read_text()
    story=(UI/'Stories/StoryViewer.java').read_text()
    chat=(UI/'ChatActivity.java').read_text()
    attach=(UI/'Components/AttachSheetDialog.java').read_text()
    sheet=(UI/'ActionBar/BottomSheet.java').read_text()
    assert 'top.getPredictiveBackHandler()' in launch and 'innerPredictiveBack.onBackCancelled()' in launch
    assert 'peerView.hasKeyboardOrEmojiToClose()' in story and 'keyboardVisible' in java_block(story,'public boolean canCloseByPredictiveBack()')
    assert 'actionBar.getOpenMenuOverlay() != null' in java_block(chat,'public app.exteraless.utils.PredictiveBackHandler getPredictiveBackHandler()')
    assert 'predictiveBack.detach()' in java_block(attach,'public void dismissInternal()')
    assert 'BottomSheet.this.onBackPressed()' in sheet and 'delegate != null && !delegate.canDismiss()' in sheet
