"""Exercise the shared row geometry and interrupted reply transitions without a device."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/org/telegram/ui'


def test_shared_row_geometry_and_rapid_reply_switch(tmp_path):
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    stack = (ROOT / 'Components/ChatActivityTopPanelLayout.java').read_text()
    reply = (ROOT / 'Components/ChatReplyContainer.java').read_text()
    translate = (ROOT / 'Components/TranslateButton.java').read_text()
    chat = (ROOT / 'ChatActivity.java').read_text()
    for method in ('private void drawSharedBackground(', 'protected boolean drawChild(', 'protected void dispatchDraw('):
        block = java_block(stack, method)
        assert 'setMaterialRowBounds(' in block and 'materialRowRadius()' in block
    assert 'drawSharedBackground(canvas)' in java_block(stack, 'protected void dispatchDraw(')
    assert 'nativeHeaderStyle' not in stack
    assert 'Gravity.END | Gravity.CENTER_VERTICAL' in java_block(translate, 'public void applyGlassMenuStyle()')
    assert 'Theme.key_chat_searchPanelText' in java_block(translate, 'public void updateColors()')
    assert 'setIndependentBackground(addProfilePictureButton' in java_block(chat, 'private void createAddProfilePictureButton()')
    assert 'iconColor == replyCloseIconApplied' in java_block(chat, 'private void updateReplyCloseGlass()')
    assert 'selector == replyCloseSelectorApplied' in java_block(chat, 'private void updateReplyCloseGlass()')

    code = '''import java.util.function.Consumer;
class ChatPanelProbe {
    static int dp(int d) { return d; }
    static class app { static class exteraless { static class appearance {
        static class ChatHeaderUiHelper { static int getTopPanelPillInset() { return 1; } }
    } } }
    static class Rect {
        float left, top, right, bottom;
        void set(float l, float t, float r, float b) {left=l;top=t;right=r;bottom=b;}
        float width() {return right-left;} float height() {return bottom-top;}
    }
    Rect materialRowRect=new Rect();
    int getPaddingLeft(){return 7;} int getPaddingRight(){return 7;} int getWidth(){return 400;}
    float radiusCap=30; float localRadius(float r){return Math.min(r,radiusCap);}
''' + java_block(stack, 'private void setMaterialRowBounds(') + java_block(stack, 'private float materialRowRadius()') + '''
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args) {
        ChatPanelProbe p=new ChatPanelProbe();
        p.setMaterialRowBounds(0,48);
        check(p.materialRowRect.left==7 && p.materialRowRect.right==393);
        check(p.materialRowRect.top==1 && p.materialRowRect.bottom==47 && p.materialRowRadius()==23);
        p.setMaterialRowBounds(52,100); check(p.materialRowRect.top-47==6);
        p.radiusCap=12; check(p.materialRowRadius()==12);
        p.setMaterialRowBounds(0,10); check(p.materialRowRadius()==4);
        p.setMaterialRowBounds(0,0); check(p.materialRowRadius()==0);
        ChatReplyContainer c=new ChatReplyContainer();
        ChatReplyContainer.Layout a=c.layouts[0], b=c.layouts[1];
        c.switchLayouts(true); check(b.active && !a.active && b.visibility==0);
        b.materialTransition.step(.8f); a.materialTransition.step(.2f);
        c.switchLayouts(true);
        check(a.active && !b.active && a.alpha>.39f && a.alpha<.41f && a.translation<0);
        a.materialTransition.finish(); b.materialTransition.finish();
        check(a.visibility==0 && a.alpha==1 && a.translation==0 && b.visibility==8);
        check(a.access==0 && b.access==4 && a.sx==1 && a.sy==1);
        c.switchLayouts(false); check(a.visibility==8 && b.active && b.alpha==1 && b.visibility==0);
        MaterialMotion.enabled=false;
        c.switchLayouts(true); check(b.visibility==8 && a.active && a.visibility==0 && a.translation==0);
    }
}
class BuiltInFeatures { static boolean redesignsEnabled(){return true;} }
class MaterialMotion {static boolean enabled=true;static boolean enabled(){return enabled;} }
class MaterialSpring {
    enum Speed { DEFAULT }
    private float value,target; private final Consumer<Float> listener;
    MaterialSpring(Object owner,Speed speed,boolean effects,float initial,Consumer<Float> listener){value=target=initial;this.listener=listener;}
    float value(){return value;} void animateTo(float v){target=v;}
    void snapTo(float v){target=v;step(v);} void cancel(){snapTo(value);}
    void step(float v){if(v!=value){value=v;listener.accept(v);}} void finish(){step(target);}
}
class View {
    static final int VISIBLE=0,GONE=8,IMPORTANT_FOR_ACCESSIBILITY_AUTO=0,IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS=4;
    int visibility=VISIBLE,access=0;float alpha=1,translation=0,sx=1,sy=1;
    void setVisibility(int v){visibility=v;} int getVisibility(){return visibility;}
    void setScaleX(float v){sx=v;} void setScaleY(float v){sy=v;}
    void setAlpha(float v){alpha=v;} void setTranslationY(float v){translation=v;}
    void setImportantForAccessibility(int v){access=v;}
    Animator animate(){return new Animator();}
}
class Animator {
    Animator withEndAction(Runnable r){return this;} void cancel(){} Animator scaleX(float f){return this;}
    Animator scaleY(float f){return this;} Animator alpha(float f){return this;} Animator translationY(float f){return this;}
    Animator setInterpolator(Object i){return this;} Animator setDuration(int d){return this;} void start(){}
}
class CubicBezierInterpolator {static final Object EASE_OUT_QUINT=new Object();}
class ChatReplyContainer extends View {
    static int dp(int d){return d;} Layout[] layouts={new Layout(),new Layout()};
    ChatReplyContainer(){layouts[0].active=true;layouts[1].visibility=GONE;}
''' + java_block(reply, 'public void switchLayouts(boolean animated)') + '''
    class Layout extends View {
        boolean active; MaterialSpring materialTransition;
''' + java_block(reply, 'private void applyMaterialReply(') + java_block(reply, 'private void setMaterialActive(') + '''
    }
}
'''
    source=tmp_path / 'ChatPanelProbe.java'
    source.write_text(code)
    subprocess.run(['javac','-d',str(tmp_path),str(source)],check=True,timeout=30)
    subprocess.run(['java','-cp',str(tmp_path),'ChatPanelProbe'],check=True,timeout=30)
