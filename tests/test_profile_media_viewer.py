"""The real avatar viewer uses tonal card geometry, native fit and the existing photo rail."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

UI = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/org/telegram/ui'

def test_profile_viewer_geometry_and_route(tmp_path):
    source = (UI / 'PhotoViewer.java').read_text()
    rail = (UI / 'Components/GroupedPhotosListView.java').read_text()
    style = java_block(source, 'private void checkActionBarStyle()')
    draw = java_block(source, 'private void onDraw(Canvas canvas) {\n        Canvas realCanvas = canvas;')
    assert 'profileHeaderPlate = profilePlate && app.exteraless.features.BuiltInFeatures.headerRedesignsEnabled()' in style
    assert 'mediaPlate = useMaterialMediaHeader() || profileHeaderPlate || sendPreviewPlate' in style
    assert 'setMaterialProfileStyle(profilePlate, thumbnailSurface, accent)' in style
    assert 'setMaterialProfileColors(profilePlate, headerSurface, headerText)' in style
    assert 'createProfileHeaderCircle(headerSurface, headerIcon, headerOutline)' in style
    assert 'setViewerColor(viewerBackground)' in style
    assert 'Theme.key_windowBackgroundGray, resourcesProvider' in style
    assert 'Theme.key_windowBackgroundWhite, resourcesProvider' in style
    assert 'Theme.getActiveTheme().isMonetNight()' in style
    assert 'Theme.key_featuredStickers_unread' in style
    assert 'ChatHeaderUiHelper.getHeaderButtonFillColor(headerProvider)' in style
    assert 'ChatHeaderUiHelper.getHeaderButtonIconColor(headerProvider)' in style
    assert 'setMaterialHeader(mediaPlate, largePlate, headerSurface, headerText, headerSecondary, headerOutline)' in style
    assert 'profileMediaPlateRect.set(-half, -half, half, half)' in source
    assert 'View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR' in java_block(source, 'private void updateContainerFlags(')
    assert 'canvas.clipPath(profileMediaPlatePath)' in java_block(source, 'private void drawProfileMediaCard(')
    assert 'if (currentScale <= 1.001f) drawProfileMediaCard' in draw
    assert draw.count('mediaFitScale(containerWidth, containerHeight,') >= 4
    assert '!useMaterialProfileViewer()' in source.split('if (ALLOW_USE_SURFACE && injectingVideoPlayerSurface == null', 1)[1][:70]
    assert 'if (!materialProfileStyle) canvas.drawRect' in rail
    assert 'profileThumbnailPaint.setStyle(Paint.Style.STROKE)' in rail
    assert 'delegate.setCurrentIndex(idx)' in java_block(rail, 'public boolean onSingleTapUp(')
    java = shutil.which('java')
    if not java:
        pytest.skip('JDK required')
    probe = tmp_path / 'AvatarFit.java'
    methods = '\n'.join(java_block(source, sig) for sig in (
        'private boolean useMaterialProfileViewer()', 'private int profileMediaSize(',
        'private float mediaFitScale('))
    probe.write_text('''import java.util.ArrayList;
    class AvatarFit {
        boolean editing, sendPhotoTypeIsPollMedia;
        int currentEditMode,sendPhotoType;
        static final int EDIT_MODE_NONE=0, SELECT_TYPE_AVATAR=2;
        long avatarsDialogId=100;
        ArrayList<Integer> imagesArrLocations=new ArrayList<>();
        static int dp(int x){return x;}
        static class app {static class exteraless {static class features {static class BuiltInFeatures {
            static boolean enabled=true;static boolean expressiveSettings(){return enabled;}
        }}}}
    ''' + methods + '''
        static void check(boolean ok){if(!ok)throw new AssertionError();}
        public static void main(String[] args) {
            AvatarFit v=new AvatarFit();
            check(!v.useMaterialProfileViewer());
            v.imagesArrLocations.add(1);
            check(v.useMaterialProfileViewer());
            check(v.profileMediaSize(390,844)==374);
            check(Math.abs(v.mediaFitScale(390,844,1000,1000)-.374f)<.0001f);
            check(Math.abs(v.mediaFitScale(390,844,1000,1600)-374/1600f)<.0001f);
            check(v.profileMediaSize(844,390)==182);
            check(v.profileMediaSize(5,5)==1);
            check(Math.abs(v.mediaFitScale(844,390,500,500)-182/500f)<.0001f);
            check(v.profileMediaSize(390,500)==292);
            v.sendPhotoType=SELECT_TYPE_AVATAR;check(!v.useMaterialProfileViewer());
            check(Math.abs(v.mediaFitScale(390,844,1000,1000)-.39f)<.0001f);
            v.sendPhotoType=0;v.avatarsDialogId=0;check(!v.useMaterialProfileViewer());
            v.avatarsDialogId=-100;check(v.useMaterialProfileViewer());
            v.editing=true;check(!v.useMaterialProfileViewer());v.editing=false;
            v.currentEditMode=1;check(!v.useMaterialProfileViewer());v.currentEditMode=0;
            v.sendPhotoTypeIsPollMedia=true;check(!v.useMaterialProfileViewer());v.sendPhotoTypeIsPollMedia=false;
            app.exteraless.features.BuiltInFeatures.enabled=false;check(!v.useMaterialProfileViewer());
        }
    }''')
    subprocess.run([java,str(probe)],check=True,timeout=30)
