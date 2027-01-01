"""Sent-media viewer uses the native title and video settings with new Material surfaces."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui"

def test_material_media_header_and_popup(tmp_path):
    source = (ROOT / "PhotoViewer.java").read_text()
    container = java_block(source, "private static class PhotoViewerActionBarContainer")
    assert "container.setWillNotDraw(false)" in container
    chat = (ROOT / "ChatActivity.java").read_text()
    article = (ROOT / "ArticleViewer.java").read_text()
    cache = (ROOT / "CachedMediaLayout.java").read_text()
    assert "new ChatArticlePageBlocksAdapter(richMessage, pageBlocks, messageObject)" in java_block(chat, "private boolean openArticlePhoto(")
    assert "new RealPageBlocksAdapter(adapter.currentPage, pageBlocks)" in java_block(article, "public boolean openPhoto(TL_iv.PageBlock block,")
    assert "openPhoto(null, null, null, null, null, null, null, index, provider, null, 0, 0, 0, true, pageBlocksAdapter, null)" in java_block(source, "public boolean openPhoto(int index, PageBlocksAdapter")
    assert "PhotoViewer.SELECT_TYPE_NO_SELECT" in java_block(cache, "private void openPhoto(")
    assert "if (mediaPlate)" in java_block(source, "private void checkActionBarStyle()")
    assert "actionBar.setBackgroundColor(Color.TRANSPARENT);" in java_block(source, "private void checkActionBarStyle()")
    assert "canvas.drawRoundRect(plateRect, h / 2f, h / 2f, platePaint)" in container
    assert "plate.setLayerSize(0, dp(44), dp(44))" in source
    assert source.index("videoSettingsMenuRow = menuItem.addSubItem(gallery_menu_speed") < source.index("galleryButton = menuItem.addSwipeBackItem")
    route = java_block(source, "else if (id == gallery_menu_speed)")
    assert route.index("menuItem.closeSubMenu(false)") < route.index("videoItem.toggleSubMenu(null, menuItem)")
    assert "videoItem.setAnchor(moveVideoSettings ? menuItem : null)" in source
    assert "videoItem.setVisibility(moveVideoSettings ? View.GONE : View.VISIBLE)" in source
    assert "menuItem.setSubItemShown(gallery_menu_speed, moveVideoSettings)" in source
    assert "menuItem.hideSubItem(gallery_menu_speed)" in java_block(source, "private void onPhotoShow(")
    assert "videoItem.closeSubMenu(false)" in java_block(source, "private void onPhotoShow(")
    assert "chooseSpeed(speed, isFinal, false)" in source
    assert "videoItem.closeSubMenu()" in java_block(source, "private void chooseSpeed(")
    assert "videoItem.closeSubMenu()" in java_block(source, "private void chooseQuality(")
    assert "videoItem.addSubItem(gallery_menu_loop" in source and "videoItem.addSubItem(gallery_menu_chromecast" in source
    popup = (ROOT / "ActionBar/ActionBarMenuItem.java").read_text()
    assert "popupWindow.dismiss(animated)" in java_block(popup, "public void closeSubMenu(boolean animated)")
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    # Execute the real view measurement and route predicate in a host-side harness.
    measure = java_block(container, "protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {\n            int width =")
    predicate = java_block(source, "private boolean useMaterialMediaHeader()") + java_block(source, "private boolean useMaterialPickerHeader()")
    measure = measure.replace("protected void onMeasure", "void onMeasure")
    probe = tmp_path / "HeaderProbe.java"
    probe.write_text('''import java.util.ArrayList;
    class HeaderProbe {
        boolean materialHeader=true,materialProfileHeader,editing,sendPhotoTypeIsPollMedia;
        ArrayList<Integer> imagesArr=new ArrayList<>(),imagesArrLocals=new ArrayList<>();
        boolean sendPhotoTypeIsGif,isDocumentsPicker;
        static final int SELECT_TYPE_NO_SELECT=-1;
        int sendPhotoType;
        Object setAvatarFor,pageBlocksAdapter;
        static int dp(int x){return x;}
        static class AndroidUtilities {static int statusBarHeight=24; static Size displaySize=new Size();}
        static class ChatHeaderUiHelper {
            static int style;
            static int getHeaderStyle(){return style;}
            static int getEdgeMargin(){return style==1?16:style==2?4:10;}
            static int getLeftGap(){return style==0?12:6;}
            static int getRightGap(){return getLeftGap();}
        }
        static class Size {int y=800;}
        static class app {static class exteraless {static class features {static class BuiltInFeatures {
          static boolean enabled=true;static boolean expressiveSettings(){return enabled;}
            static boolean headerRedesignsEnabled(){return enabled&&ChatHeaderUiHelper.style!=3;}
        }}}}
        static class MeasureSpec {
            static int EXACTLY=1;
            static int getSize(int n){return n;}static int makeMeasureSpec(int n,int mode){return n;}
        }
        static class View {static int VISIBLE=0;}
        static class Menu {int width=54,visibility=0;int getVisibility(){return visibility;}int getMeasuredWidth(){return width;}}
        static class Counter {
            int visibility=0,width=32;boolean occupied;
            int getVisibility(){return visibility;} boolean occupiesHeader(){return occupied;}
            int getPillWidth(){return width;}
        }
        Counter materialPickerCounter;
        static class Owner {boolean status=true;boolean getOccupyStatusBar(){return status;}}
        static class Container {int width,height;void measure(int w,int h){width=w;height=h;}}
        Menu headerMenu=new Menu();Owner owner=new Owner();Container container=new Container();
        int lastHeight,leftInset;void updateOrientation(){}void setMeasuredDimension(int w,int h){}
    ''' + measure + predicate + '''
        static void check(boolean v){if(!v)throw new AssertionError();}
        public static void main(String[] args) {
            HeaderProbe h=new HeaderProbe();
            h.onMeasure(360,80);check(h.leftInset==60&&h.container.width==240&&h.container.height==56);
            h.headerMenu.width=102;h.onMeasure(360,80);check(h.container.width==192);
            h.materialProfileHeader=true;h.headerMenu.width=54;h.onMeasure(390,80);check(h.leftInset==72&&h.container.width==246);
            h.headerMenu.visibility=1;
            h.materialPickerCounter=new Counter();
            h.onMeasure(390,80);check(h.container.width==246);
            h.materialPickerCounter.occupied=true;
            h.onMeasure(390,80);check(h.container.width==206);
            h.materialPickerCounter.width=50;
            h.onMeasure(390,80);check(h.container.width==188);
            h.materialPickerCounter.visibility=1;
            h.onMeasure(390,80);check(h.container.width==246);
            h.materialPickerCounter=null;h.headerMenu.visibility=0;
            h.materialProfileHeader=false;h.headerMenu.width=102;
            h.owner.status=false;h.onMeasure(800,48);check(h.container.height==48);
            h.onMeasure(120,48);check(h.container.width==0);
            h.headerMenu.width=54;
            for(int preset:new int[]{1,2}) {
                ChatHeaderUiHelper.style=preset;
                int inset=ChatHeaderUiHelper.getEdgeMargin()+44+6;
                h.onMeasure(360,48);check(h.leftInset==inset&&h.container.width==360-2*inset);
                h.materialProfileHeader=true;h.materialPickerCounter=new Counter();h.materialPickerCounter.occupied=true;
                h.onMeasure(360,48);check(h.leftInset==ChatHeaderUiHelper.getEdgeMargin()+48+6);
                check(h.container.width==360-h.leftInset-(ChatHeaderUiHelper.getEdgeMargin()+48+12+32));
                h.materialPickerCounter=null;h.materialProfileHeader=false;
            }
            ChatHeaderUiHelper.style=0;
            h.materialHeader=false;h.onMeasure(360,48);check(h.leftInset==0&&h.container.width==360);
            check(!h.useMaterialMediaHeader());
            h.pageBlocksAdapter=new Object();check(h.useMaterialMediaHeader());
            h.editing=true;check(!h.useMaterialMediaHeader());h.editing=false;
            h.sendPhotoTypeIsPollMedia=true;check(!h.useMaterialMediaHeader());h.sendPhotoTypeIsPollMedia=false;
            app.exteraless.features.BuiltInFeatures.enabled=false;check(!h.useMaterialMediaHeader());
            app.exteraless.features.BuiltInFeatures.enabled=true;
            h.pageBlocksAdapter=null;check(!h.useMaterialMediaHeader());
            h.imagesArrLocals.add(1);check(!h.useMaterialMediaHeader());
            h.sendPhotoType=SELECT_TYPE_NO_SELECT;check(h.useMaterialMediaHeader()&&!h.useMaterialPickerHeader());
            h.imagesArrLocals.clear();check(!h.useMaterialMediaHeader());h.sendPhotoType=0;
            h.imagesArr.add(1);check(h.useMaterialMediaHeader());
            h.editing=true;check(!h.useMaterialMediaHeader());h.editing=false;
            h.sendPhotoTypeIsPollMedia=true;check(!h.useMaterialMediaHeader());h.sendPhotoTypeIsPollMedia=false;
            check(!h.useMaterialPickerHeader());h.imagesArrLocals.add(1);check(h.useMaterialPickerHeader());
            h.sendPhotoType=2;check(h.useMaterialPickerHeader());
            h.sendPhotoType=4;check(h.useMaterialPickerHeader());
            h.sendPhotoType=5;check(h.useMaterialPickerHeader());
            h.sendPhotoType=1;check(!h.useMaterialPickerHeader());h.sendPhotoType=0;
            h.sendPhotoTypeIsPollMedia=true;check(!h.useMaterialPickerHeader());h.sendPhotoTypeIsPollMedia=false;
            h.sendPhotoTypeIsGif=true;check(!h.useMaterialPickerHeader());h.sendPhotoTypeIsGif=false;
            h.isDocumentsPicker=true;check(!h.useMaterialPickerHeader());h.isDocumentsPicker=false;
            h.setAvatarFor=new Object();check(!h.useMaterialPickerHeader());h.setAvatarFor=null;
            ChatHeaderUiHelper.style=3;check(!h.useMaterialMediaHeader()&&!h.useMaterialPickerHeader());
            ChatHeaderUiHelper.style=0;
            app.exteraless.features.BuiltInFeatures.enabled=false;check(!h.useMaterialMediaHeader()&&!h.useMaterialPickerHeader());
        }
    }''')
    subprocess.run([javac,"-d",str(tmp_path),str(probe)],check=True,timeout=30)
    subprocess.run([java,"-cp",str(tmp_path),"HeaderProbe"],check=True,timeout=30)


def test_picker_header_selection_keeps_native_state(tmp_path):
    source = (ROOT / "PhotoViewer.java").read_text()
    controls = java_block(source, "private void updatePickerHeaderControls(")
    assert "checkImageView.setSize(enabled ? 48 : 34)" in controls
    assert "checkImageView.setUncheckedColors(enabled ? Color.TRANSPARENT : 0x44000000," in controls
    assert "check.width = check.height = size" in controls
    assert "enabled ? createProfileHeaderCircle(surface, text, outline) : null" in controls
    assert "checkImageView.setOnClickListener(v -> {" in source
    assert "setPhotoChecked();" in source.split("checkImageView.setOnClickListener(v -> {", 1)[1][:300]
    assert "setPhotoChecked(currentIndex, getCurrentVideoEditedInfo())" in java_block(source, "private void setPhotoChecked()")
    assert "(ActionBar.getCurrentActionBarHeight() - layoutParams.height) / 2" in source
    container = java_block(source, "private static class PhotoViewerActionBarContainer")
    binding = java_block(container, "public void setMaterialPickerCounter(")
    assert "materialPickerCounter.headerContainer = null" in binding
    assert "counter.headerContainer = this" in binding
    counter = java_block(source, "private static class CounterView")
    for route in ("public void setScaleX(", "public void setVisibility(", "public void setCount("):
        assert "headerContainer.requestLayout()" in java_block(counter, route)
    checkbox = (ROOT / "Components/CheckBox.java").read_text()
    method = java_block(checkbox, "public void setSize(int size)")
    java = shutil.which("java")
    if not java:
        pytest.skip("JDK required")
    # Exercise bitmap resizing across picker/classic reuse; the native selection
    # state is separate from backing bitmap dimensions.
    probe = tmp_path / "SizeProbe.java"
    probe.write_text("""class SizeProbe {
        int size=34,visibility=0;
        boolean checked=true;
        float progress=1f;
        Object drawBitmap=new Object(),checkBitmap=new Object(),bitmapCanvas=new Object(),checkCanvas=new Object();
        static class AndroidUtilities {static int dp(int size){return size;}}
        static class Paint {void setTextSize(int n){}}
        Paint textPaint=new Paint();
        int allocated=34; int getVisibility(){return visibility;}
        void setVisibility(int n){
            visibility=n;
            if(n==0 && drawBitmap==null){
                allocated=size; drawBitmap=new Object();checkBitmap=new Object();
                bitmapCanvas=new Object();checkCanvas=new Object();
            }
        }
        """ + method + """
        static void check(boolean yes){if(!yes)throw new AssertionError();}
        public static void main(String[] args){
            SizeProbe v=new SizeProbe();
            v.setSize(48); check(v.allocated==48&&v.checked&&v.progress==1f);
            Object before=v.drawBitmap; v.setSize(48);check(v.drawBitmap==before);
            v.visibility=8;v.setSize(34);check(v.drawBitmap==null&&v.checkBitmap==null);
            v.setVisibility(0);check(v.allocated==34&&v.checked&&v.progress==1f);
        }
    }""")
    subprocess.run([java,str(probe)],check=True,timeout=30)
