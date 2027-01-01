"""Exact source wiring; JDK metadata model, with synthetic callbacks only."""
import shutil
import subprocess
import pytest
from media_button_source import CASES, JAVA, extract


@pytest.mark.parametrize('case', CASES)
def test_button_semantics_belong_to_action_owner(tmp_path, case):
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    fixture = r'''
import java.util.*;
public class MediaButtonA11yProbe {
    static class Context{}
    static class Button{}
    static class AccessibilityNodeInfo {
        CharSequence text,klass; boolean clickable,longClickable,actionClick,actionLongClick;
        void setText(CharSequence v){text=v;} void setClassName(CharSequence v){klass=v;}
        void setClickable(boolean v){clickable=v;} void setLongClickable(boolean v){longClickable=v;}
    }
    static class View {
        static final int IMPORTANT_FOR_ACCESSIBILITY_AUTO=0,IMPORTANT_FOR_ACCESSIBILITY_YES=1,IMPORTANT_FOR_ACCESSIBILITY_NO=2;
        int importance; boolean focusable,focusableInTouch;
        Runnable click,longClick;
        View(Context c){}
        void setImportantForAccessibility(int value){importance=value;}
        void setFocusable(boolean value){focusable=value;}
        void setFocusableInTouchMode(boolean value){focusableInTouch=value;if(value)focusable=true;}
        void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo n){n.clickable=n.actionClick=click!=null;n.longClickable=n.actionLongClick=longClick!=null;}
        AccessibilityNodeInfo node(){var n=new AccessibilityNodeInfo();onInitializeAccessibilityNodeInfo(n);return n;}
        boolean action(boolean longer){Runnable r=longer?longClick:click;if(r==null)return false;r.run();return true;}
        void setPivotX(float v){} void setPivotY(float v){}
        protected void onSizeChanged(int w,int h,int ow,int oh){}
    }
    static class FrameLayout extends View {FrameLayout(Context c){super(c);}}
    static class ImageView extends View {ImageView(Context c){super(c);}}
    static class ChatActivityEnterView {
        static class SendButton extends View {
            SendButton(Context c,int r,Object p){super(c);}
            public boolean isOpen(){return false;} public boolean isInScheduleMode(){return false;}
            public boolean isInactive(){return false;} public boolean shouldDrawBackground(){return false;}
            public int getFillColor(){return 0;} protected int getMediaForegroundColor(){return 0;}
        }
    }
    static class BuiltInFeatures{static boolean expressiveSettings(){return true;}}
    static class ExpressiveStyle{static int ink(int color){return color;}}
    static class Theme{static final int key_dialogFloatingButton=1;}
    static class R{static class drawable{static final int send_plane_24=1;}static class string{static final int Send=2;}}
    static class LocaleController{static String formatPluralString(String key,int count){return key+":"+count;}static String getString(int key){return "Send";}}
    static class Layout{int count;Layout(int n){count=n;}int getSelectedItemsCount(){return count;}}
    final Layout photoLayout=new Layout(2),photoPreviewLayout=new Layout(7),documentLayout=new Layout(3),audioLayout=new Layout(4);
    Layout currentAttachLayout=photoLayout;
    final List<Integer> selectedPhotos=new ArrayList<>(List.of(1,2));
    Context context=new Context();Object resourcesProvider; boolean sendButtonEnabled=true;
    FrameLayout writeButtonContainer;View writeButton;int clicks,longClicks;
    int dp(int value){return value;} int getThemedColor(int key){return key;}
    void build(){
        // ACTUAL
        writeButton.click=()->clicks++;writeButton.longClick=()->longClicks++;
    }
    static void expect(boolean v,String m){if(!v)throw new AssertionError(m);}
    void assertLabel(String expected){
        var p=writeButtonContainer.node();var c=writeButton.node();
        expect(writeButtonContainer.importance==View.IMPORTANT_FOR_ACCESSIBILITY_NO && !writeButtonContainer.focusable,"wrapper must not own accessibility or keyboard focus");
        expect(p.klass==null&&!p.clickable&&!p.longClickable&&!p.actionClick&&!p.actionLongClick,"wrapper must not advertise duplicate actions");
        expect(writeButton.importance==View.IMPORTANT_FOR_ACCESSIBILITY_YES && writeButton.focusable && !writeButton.focusableInTouch,"real child owns keyboard focus without consuming first touch");
        expect(Button.class.getName().contentEquals(c.klass)&&expected.equals(String.valueOf(c.text)),"real child role and current count");
        expect(c.clickable&&c.longClickable&&c.actionClick&&c.actionLongClick,"super metadata from real listeners");
    }
    public static void main(String[] args){
        var p=new MediaButtonA11yProbe();p.build();p.assertLabel("AccDescrSendPhotos:2");
        if(args[0].equals("attach")){
            p.currentAttachLayout=p.documentLayout;p.assertLabel("AccDescrSendFiles:3");
            p.currentAttachLayout=p.audioLayout;p.assertLabel("AccDescrSendAudio:4");
            p.currentAttachLayout=p.photoLayout;p.photoLayout.count=5;p.assertLabel("AccDescrSendPhotos:5");
            p.currentAttachLayout=p.photoPreviewLayout;p.assertLabel("AccDescrSendPhotos:7");
            p.currentAttachLayout=new Layout(1);p.assertLabel("Send");
            p.currentAttachLayout=null;p.assertLabel("Send");
        }else{
            p.selectedPhotos.add(3);p.selectedPhotos.add(4);p.selectedPhotos.add(5);p.assertLabel("AccDescrSendPhotos:5");
        }
        expect(!p.writeButtonContainer.action(false)&&!p.writeButtonContainer.action(true),"wrapper cannot dispatch duplicate");
        expect(p.writeButton.action(false)&&p.writeButton.action(true),"one synthetic callback per action");
        expect(p.clicks==1&&p.longClicks==1,"exactly once callbacks");
    }
}
'''
    path = tmp_path / 'MediaButtonA11yProbe.java'
    path.write_text(fixture.replace('// ACTUAL', extract(case)), encoding='utf-8')
    subprocess.run(['javac', '-encoding', 'UTF-8', '-d', str(tmp_path), str(path)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'MediaButtonA11yProbe', 'attach' if case.startswith('Components/') else 'photo'], check=True)


def test_image_gif_tabs_reuse_same_accessible_button():
    source = (JAVA / 'PhotoPickerSearchActivity.java').read_text(encoding='utf-8')
    for i in (0, 1):
        assert f'new PhotoPickerActivity({i}, null, selectedPhotos, selectedPhotosOrder,' in source
    assert 'gifsSearch.setLayoutViews(imagesSearch.frameLayout2, imagesSearch.writeButtonContainer, imagesSearch.selectedCountView, imagesSearch.shadow, imagesSearch.commentTextView );' in source
    assert 'sizeNotifierFrameLayout.addView(imagesSearch.writeButtonContainer, LayoutHelper.createFrame(60, 60' in source
    assert 'imagesSearch.setDelegate(delegate);' in source and 'gifsSearch.setDelegate(delegate);' in source
    picker = (JAVA / 'PhotoPickerActivity.java').read_text(encoding='utf-8')
    from java_source import java_block
    shared = java_block(picker, 'public void setLayoutViews(')
    assert 'writeButtonContainer = button;' in shared and 'needsBottomLayout = false;' in shared
