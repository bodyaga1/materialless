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


def test_keyboard_mode_preserves_legacy_switch_and_api_fallback(tmp_path):
    stubs = {
        'android/os/Build.java': 'package android.os; public class Build { public static class VERSION { public static int SDK_INT=30; } }',
        'org/telegram/messenger/ApplicationLoader.java': 'package org.telegram.messenger; public class ApplicationLoader { public static Object applicationContext=new Object(); }',
        'tw/nekomimi/nekogram/NekoConfig.java': '''package tw.nekomimi.nekogram;
            public class NekoConfig {
              public static final Config hideKeyboardOnChatScroll=new Config(), hideKeyboardOnChatScrollMode=new Config();
              public static class Config {boolean value;int mode=1;public boolean Bool(){return value;}public int Int(){return mode;}
                public void setConfigInt(int v){mode=v;}public void setConfigBool(boolean v){value=v;}}
            }''',
        'ModeProbe.java': '''import app.exteraless.utils.KeyboardDismissConfig;import tw.nekomimi.nekogram.NekoConfig;import android.os.Build;
            class ModeProbe {static void ck(int expected){if(KeyboardDismissConfig.hideKeyboardOnScrollMode()!=expected)throw new AssertionError();}
              public static void main(String[] args){ck(0);NekoConfig.hideKeyboardOnChatScroll.setConfigBool(true);ck(1);
                KeyboardDismissConfig.setHideKeyboardOnScrollMode(2);ck(2);Build.VERSION.SDK_INT=29;ck(1);
                KeyboardDismissConfig.setHideKeyboardOnScrollMode(2);ck(1);Build.VERSION.SDK_INT=30;ck(1);
                KeyboardDismissConfig.setHideKeyboardOnScrollMode(2);ck(2);NekoConfig.hideKeyboardOnChatScroll.setConfigBool(false);ck(0);
                NekoConfig.hideKeyboardOnChatScroll.setConfigBool(true);ck(2);KeyboardDismissConfig.setHideKeyboardOnScrollMode(0);ck(0);
                KeyboardDismissConfig.setHideKeyboardOnScrollMode(99);ck(0);}}''',
    }
    for path, source in stubs.items():
        target=tmp_path/path
        target.parent.mkdir(parents=True,exist_ok=True)
        target.write_text(source)
    subprocess.run(['javac','-d',str(tmp_path),str(UTIL/'KeyboardDismissConfig.java'),*map(str,tmp_path.rglob('*.java'))],check=True)
    subprocess.run(['java','-cp',str(tmp_path),'ModeProbe'],check=True)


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


def test_predictive_sheet_scale_restores_original_clip_outline_and_pivot(tmp_path):
    src=(UTIL/'PredictiveBackSheetScale.java').read_text()
    methods=java_block(src,'private static final class SavedTransform')+java_block(src,'public static void apply(View sheet, int sidePadding, float progress, boolean roundTopCorners)')+java_block(src,'public static void reset(View sheet)')+java_block(src,'private static final class TopCornerOutlineProvider')
    run(tmp_path,'ScaleProbe','''import java.util.*;
        class ScaleProbe {
            static final int MAX_SCALE_X_DISTANCE_DP=48;
            static final Rect CLIP_RECT=new Rect();
            static final WeakHashMap<View,SavedTransform> SAVED=new WeakHashMap<>();
            static class Rect {int l,t,r,b;void set(int l,int t,int r,int b){this.l=l;this.t=t;this.r=r;this.b=b;}}
            static class Build {static class VERSION {static int SDK_INT=34;}}
            static class Outline {void setRoundRect(int a,int b,int c,int d,float r) {if(r<0)throw new AssertionError();}}
            static abstract class ViewOutlineProvider {public abstract void getOutline(View view,Outline out);}
            static interface ViewParent{}
            static class View implements ViewParent {
                int width=400,height=800;float scaleX=1,scaleY=1,pivotX=30,pivotY=40;boolean clipped,pivotSet=true;Rect clip=new Rect();ViewOutlineProvider provider;ViewParent parent;
                int getWidth(){return width;}int getHeight(){return height;}int getLeft(){return 0;}int getRight(){return width;}
                float getScaleY(){return scaleY;}void setScaleX(float v){scaleX=v;}void setScaleY(float v){scaleY=v;}
                void setPivotX(float v){pivotX=v;pivotSet=true;}void setPivotY(float v){pivotY=v;pivotSet=true;}float getPivotX(){return pivotX;}float getPivotY(){return pivotY;}boolean isPivotSet(){return pivotSet;}void resetPivot(){pivotSet=false;}
                Rect getClipBounds(){return clip;}void setClipBounds(Rect v){clip=v;}void setClipToOutline(boolean v){clipped=v;}boolean getClipToOutline(){return clipped;}
                ViewOutlineProvider getOutlineProvider(){return provider;}void setOutlineProvider(ViewOutlineProvider v){provider=v;}void invalidateOutline(){}ViewParent getParent(){return parent;}
            }
            static float dpf2(float x){return x;}static float clamp01(float x){return Math.max(0,Math.min(x,1));}static float lerp(float a,float b,float t){return a+(b-a)*t;}static float getDisplayTopCornerRadius(View v){return 12;}
            '''+methods+'''
            static void ck(boolean ok){if(!ok)throw new AssertionError();}
            public static void main(String[] args){
                for(int width:new int[]{50,160,320,400,900})for(boolean round:new boolean[]{false,true})for(boolean clip:new boolean[]{false,true}){
                    View sheet=new View(),parent=new View();sheet.width=width;parent.width=width;sheet.parent=parent;
                    ViewOutlineProvider old=new ViewOutlineProvider(){public void getOutline(View s,Outline o){}};sheet.provider=old;sheet.clipped=clip;Rect prior=sheet.clip;
                    apply(sheet,4,0.5f,round); ck(sheet.scaleX>0&&sheet.scaleX<1&&sheet.scaleX==sheet.scaleY); ck(sheet.pivotY==sheet.height); if(round)ck(sheet.provider!=old&&sheet.clipped);else ck(sheet.clip!=prior);
                    apply(sheet,4,2f,round);ck(sheet.scaleX>=.5f);reset(sheet);ck(sheet.scaleX==1&&sheet.scaleY==1&&sheet.provider==old&&sheet.clip==prior&&sheet.clipped==clip&&sheet.pivotX==30&&sheet.pivotY==40);
                    // Never reset an unrelated sheet or destroy its original geometry.
                    sheet.scaleX=.8f;reset(sheet);ck(sheet.scaleX==.8f&&sheet.provider==old&&sheet.clip==prior);
                }
            }
        }''')
