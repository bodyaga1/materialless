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
    predicate = java_block(source, "private boolean useMaterialMediaHeader()")
    measure = measure.replace("protected void onMeasure", "void onMeasure")
    probe = tmp_path / "HeaderProbe.java"
    probe.write_text('''import java.util.ArrayList;
    class HeaderProbe {
        boolean materialHeader=true,materialProfileHeader,editing,sendPhotoTypeIsPollMedia;
        ArrayList<Integer> imagesArr=new ArrayList<>();
        static int dp(int x){return x;}
        static class AndroidUtilities {static int statusBarHeight=24; static Size displaySize=new Size();}
        static class Size {int y=800;}
        static class app {static class exteraless {static class features {static class BuiltInFeatures {
          static boolean enabled=true;static boolean expressiveSettings(){return enabled;}
        }}}}
        static class MeasureSpec {
            static int EXACTLY=1;
            static int getSize(int n){return n;}static int makeMeasureSpec(int n,int mode){return n;}
        }
        static class View {static int VISIBLE=0;}
        static class Menu {int width=54,visibility=0;int getVisibility(){return visibility;}int getMeasuredWidth(){return width;}}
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
            h.materialProfileHeader=false;h.headerMenu.width=102;
            h.owner.status=false;h.onMeasure(800,48);check(h.container.height==48);
            h.onMeasure(120,48);check(h.container.width==0);
            h.materialHeader=false;h.onMeasure(360,48);check(h.leftInset==0&&h.container.width==360);
            check(!h.useMaterialMediaHeader());h.imagesArr.add(1);check(h.useMaterialMediaHeader());
            h.editing=true;check(!h.useMaterialMediaHeader());h.editing=false;
            h.sendPhotoTypeIsPollMedia=true;check(!h.useMaterialMediaHeader());h.sendPhotoTypeIsPollMedia=false;
            app.exteraless.features.BuiltInFeatures.enabled=false;check(!h.useMaterialMediaHeader());
        }
    }''')
    subprocess.run([javac,"-d",str(tmp_path),str(probe)],check=True,timeout=30)
    subprocess.run([java,"-cp",str(tmp_path),"HeaderProbe"],check=True,timeout=30)
