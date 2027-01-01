"""Profile avatar viewer uses the exact Materialless header roles, not a thumbnail accent."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

MAIN = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'
UI = MAIN / 'org/telegram/ui'


def test_avatar_opening_forwards_the_origin_theme():
    profile = (UI / 'ProfileActivity.java').read_text()
    viewer = (UI / 'PhotoViewer.java').read_text()
    opening = java_block(profile, 'private void openAvatar(boolean ignoreDragging)')
    assert opening.count('BuiltInFeatures.expressiveSettings() ? getResourceProvider() : null') == 2
    assert opening.count('openPhotoWithVideo(fileLocation, carouselImageLocation, videoLocation, provider)') == 2
    route = java_block(viewer, 'public boolean openPhotoWithVideo(final TLRPC.FileLocation fileLocation, ImageLocation imageLocation,')
    assert 'return openPhoto(null, fileLocation, imageLocation, videoLocation' in route
    show = java_block(viewer, 'private void onPhotoShow(')
    assert 'avatarsDialogId = object != null ? object.dialogId : 0' in show
    assert 'imagesArrLocations.add(imageLocation)' in show
    assert 'setImageIndex(0)' in show
    style = java_block(viewer, 'private void checkActionBarStyle()')
    assert 'profileMediaPlatePaint.setColor(surface)' in style
    assert 'countView.setMaterialProfileColors(profilePlate, headerSurface, headerText)' in style
    update = java_block(viewer, 'public void updateColors()')
    assert 'useMaterialProfileViewer() || useMaterialMediaHeader() || materialPickerHeaderStyled || useMaterialPickerHeader()' in update
    assert 'checkActionBarStyle()' in update
    simple = (UI / 'ActionBar/SimpleActionBar.java').read_text()
    assert 'ChatHeaderUiHelper.getHeaderButtonFillColor(resourcesProvider)' in java_block(simple, 'private void drawSolidCircle(')
    assert 'ChatHeaderUiHelper.getHeaderButtonIconColor(resourcesProvider)' in java_block(simple, 'private void resolveColors()')


def test_shared_header_colors_in_profile_and_other_viewer_modes(tmp_path):
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        pytest.skip('JDK required')
    source = (UI / 'PhotoViewer.java').read_text()
    helper = (MAIN / 'app/exteraless/appearance/ChatHeaderUiHelper.java').read_text()
    methods = '\n'.join(java_block(source, method) for method in (
        'private boolean useMaterialMediaHeader()', 'private boolean useMaterialProfileViewer()', 'private boolean useMaterialPickerHeader()',
        'private void checkActionBarStyle()',
    ))
    helper_methods = '\n'.join(java_block(helper, method) for method in (
        'public static int getButtonFillColor(', 'public static int getButtonIconColor(',
        'public static int getHeaderButtonFillColor(Theme.ResourcesProvider provider)',
        'public static int getHeaderButtonFillColor(Theme.ResourcesProvider provider, int style)',
        'public static int getHeaderButtonIconColor(Theme.ResourcesProvider provider)',
        'public static int getHeaderButtonIconColor(Theme.ResourcesProvider provider, int style)',
        'public static int getHeaderOutlineColor(Theme.ResourcesProvider provider)',
        'public static int getHeaderOutlineColor(Theme.ResourcesProvider provider, int style)',
    )).replace('org.telegram.ui.ActionBar.Theme', 'Theme').replace('androidx.core.graphics.ColorUtils', 'ColorUtils')
    harness = tmp_path / 'AvatarHeaderPalette.java'
    harness.write_text('''import java.util.ArrayList;
    class AvatarHeaderPalette {
        static int dp(int x) { return x; }
        static class Color {static int WHITE=0xffffffff,BLACK=0xff000000,TRANSPARENT=0;}
        static class ColorUtils {
            static double calculateLuminance(int c) {
                double r=channel((c>>16)&255),g=channel((c>>8)&255),b=channel(c&255);
                return .2126*r+.7152*g+.0722*b;
            }
            static double channel(int c) {
                double n=c/255.0; return n<=.04045?n/12.92:Math.pow((n+.055)/1.055,2.4);
            }
            static int blendARGB(int a,int b,float f) {
                int result=0;
                for(int shift=0;shift<=24;shift+=8)result|=Math.round(((a>>>shift)&255)*(1-f)+((b>>>shift)&255)*f)<<shift;
                return result;
            }
            static double calculateContrast(int a,int b) {
                double x=calculateLuminance(a)+.05,y=calculateLuminance(b)+.05;
                return Math.max(x,y)/Math.min(x,y);
            }
        }
        static class Theme {
            static int key_windowBackgroundWhite=0,key_windowBackgroundWhiteBlackText=1,key_windowBackgroundWhiteGrayText=2,
                key_windowBackgroundGray=3,key_chat_messagePanelBackground=4,key_chat_messagePanelIcons=5,
                key_featuredStickers_addButton=6,key_featuredStickers_unread=7;
            static class ResourcesProvider {int[] colors;ResourcesProvider(int... c){colors=c;}}
            static ResourcesProvider fallback=new ResourcesProvider(0xff554433,0xffeeeeee,0xffcccccc,0xff332211,
                    0xff402020,0xffffeeee,0xff2288ee,0xff8888ee);
            static int getColor(int key,ResourcesProvider provider){return (provider==null?fallback:provider).colors[key];}
            static Drawable createInsetRoundRectDrawable(int fill,int radius,int horizontal,int vertical){return new Drawable(fill,0);}
            static Theme active=new Theme();boolean night;
            static Theme getActiveTheme(){return active;}boolean isMonetNight(){return night;}
        }
        static class ChatHeaderUiHelper {
            static int style=0;
            static int getHeaderStyle(){return style;}
            static int getEdgeMargin(){return style==1?16:style==2?4:10;}
        ''' + helper_methods + '''}
        static class app {
            static class exteraless {
                static class features {static class BuiltInFeatures {
                    static boolean enabled=true;static boolean expressiveSettings(){return enabled;}
            static boolean headerRedesignsEnabled(){return enabled&&ChatHeaderUiHelper.style!=3;}
                }}
                static class appearance {static class MaterialMotion {
                    static boolean enabled(){return false;}
                }}
                static class settingslist {static class ExpressiveStyle {
                    int surface=0xff222830,text=0xfff4f4f4,secondary=0xffb0b0b0,primary=0xff6688ee;
                    static ExpressiveStyle media(Theme.ResourcesProvider provider){return new ExpressiveStyle();}
                    // A distinct representative rail tint. The header must not receive this value.
                    static int actionSurface(int surface,int accent,int text){return accent ^ 0x00151515;}
            static int ink(int surface){return ColorUtils.calculateContrast(Color.WHITE,surface)>=4.5?Color.WHITE:Color.BLACK;}
                }}
            }
        }
        static class Drawable {
            int surface,ink;Drawable(){}Drawable(int s,int i){surface=s;ink=i;}
            Drawable setColorProvider(Object p){return this;}Drawable setRadius(int r){return this;}Drawable setPadding(int p){return this;}
        }
        static class ViewGroup {static class LayoutParams {int width=48,height=68;}}
        static class PorterDuff {enum Mode {SRC_IN}}
        static class View {
            Drawable background;int color,translation;boolean lightStatus,lightNav;
            ViewGroup.LayoutParams lp=new ViewGroup.LayoutParams();
            View icon;
            void setBackground(Drawable d){background=d;}void setBackgroundColor(int c){color=c;}
            void setColorFilter(int c,PorterDuff.Mode m){color=c;}
            void setTranslationX(int x){translation=x;}void setStateListAnimator(Object a){}
            ViewGroup.LayoutParams getLayoutParams(){return lp;}void setLayoutParams(ViewGroup.LayoutParams p){lp=p;}
            View getIconView(){if(icon==null)icon=new View();return icon;}
        }
        static class Count {
            boolean enabled;int surface,text;
            void setMaterialProfileColors(boolean e,int s,int t){enabled=e;surface=s;text=t;}
        }
        static class Rail extends View {
            boolean enabled;int surface,accent;
            void setMaterialProfileStyle(boolean e,int s,int a){enabled=e;surface=s;accent=a;}
        }
        static class Title {
            boolean enabled,profile;int surface,text,secondary;
            View pickerCounter;
            void setMaterialPickerCounter(View counter){pickerCounter=counter;}
            int outline;
            void setMaterialHeader(boolean e,boolean p,int s,int t,int y,int o){enabled=e;profile=p;surface=s;text=t;secondary=y;outline=o;}
        }
        static class Paint {int color;void setColor(int c){color=c;}}
        static class Background {int color;void setViewerColor(int c){color=c;}}
        static class AndroidUtilities {
            static void setLightStatusBar(View v,boolean b){v.lightStatus=b;}
            static void setLightNavigationBar(View v,boolean b){v.lightNav=b;}
        }
        static class ScaleStateListAnimator {static void apply(View v){}}
        static class Blur3Utils {static Drawable wrapCenteredDrawable(Drawable d,int w,int h){return d;}}
        static class BlurredBackgroundProviderImpl {static Object photoViewer(Theme.ResourcesProvider p){return null;}}
        static class GlassFactory {Drawable create(View v){return new Drawable();}}
        final GlassFactory iBlur3FactoryFrostedLiquidGlass=new GlassFactory();
        int sendPhotoType,currentEditMode;long avatarsDialogId;
        static final int SELECT_TYPE_NO_SELECT=-1;
        static int SELECT_TYPE_AVATAR=2,EDIT_MODE_NONE=0;
        Object pageBlocksAdapter;
        boolean editing,sendPhotoTypeIsPollMedia,sendPhotoTypeIsPollMediaEdit,materialProfileViewerStyled,sendPhotoTypeIsGif,isDocumentsPicker;
        ArrayList<Integer> imagesArr=new ArrayList<>(),imagesArrLocations=new ArrayList<>(),imagesArrLocals=new ArrayList<>();
        Theme.ResourcesProvider resourcesProvider;
        static class Fragment {Theme.ResourcesProvider provider;Theme.ResourcesProvider getResourceProvider(){return provider;}}
        Fragment parentFragment;
        View menu=new View(),deleteItem=new View(),actionBarBackButton=new View(),menuItem=new View(),
            actionBar=new View(),windowView=new View(),containerView=new View();Title actionBarContainer=new Title();
        Count countView=new Count(); Rail groupedPhotosListView=new Rail();
        Paint profileMediaPlatePaint=new Paint(); Background backgroundDrawable=new Background();
        Drawable mediaMoreDefaultBackground=new Drawable(11,12),actionBarBackButtonDrawableDeafult=new Drawable(13,14),
            actionBarBackButtonDrawableGlass;
        Object setAvatarFor;int navColor;
        View photosCounterView=new View();
        boolean pickerStyled;int pickerSurface,pickerInk;
        void updatePickerHeaderControls(boolean enabled,int surface,int text,int outline){pickerStyled=enabled;pickerSurface=surface;pickerInk=text;}

        Drawable createMediaHeaderCircle(int surface,int text,int outline){return new Drawable(surface,text);}
        Drawable createProfileHeaderCircle(int surface,int text,int outline){return new Drawable(surface,text);}
        void setItemVisible(View v,boolean visible,boolean animated){}
        void animateNavBarColorTo(int c,boolean b){navColor=c;}
    ''' + methods + '''
        static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
        void verifyProfile(Theme.ResourcesProvider p,long dialog,boolean night){
            resourcesProvider=p; avatarsDialogId=dialog;imagesArrLocations.add(1);
            Theme.active.night=night;
            check(useMaterialProfileViewer(),"real profile route");
            checkActionBarStyle();
            int[] c=p.colors;
            check(actionBarBackButton.background.surface==c[4],"back uses message panel, not blue selection accent");
            check(menuItem.background.surface==c[4],"overflow same panel");
            check(actionBarBackButton.color==c[5] && menuItem.getIconView().color==c[5],"shared icon role");
            check(actionBarBackButton.background.ink==c[5] && menuItem.background.ink==c[5],"shared ripple ink");
            check(actionBarContainer.enabled && actionBarContainer.profile && actionBarContainer.surface==c[4],"title capsule matches buttons");
            check(ColorUtils.calculateContrast(actionBarContainer.text,c[4])>=4.5 &&
                  ColorUtils.calculateContrast(actionBarContainer.secondary,c[4])>=4.5,"readable title and subtitle on actual header fill");
            if(ColorUtils.calculateContrast(c[1],c[4])>=4.5) check(actionBarContainer.text==c[1],"keep readable title role");
            if(ColorUtils.calculateContrast(c[2],c[4])>=4.5) check(actionBarContainer.secondary==c[2],"keep readable subtitle role");
            check(countView.enabled && countView.surface==c[4] && countView.text==actionBarContainer.text,"counter matches title");
            check(profileMediaPlatePaint.color==c[0],"separate photo card");
            int accent=c[night?7:6];
            check(groupedPhotosListView.enabled && groupedPhotosListView.accent==accent &&
                  groupedPhotosListView.surface==(accent^0x00151515),"rail retains independent tint");
            check(backgroundDrawable.color==c[3] && navColor==c[3],"whole viewer follows active theme");
            check(actionBarBackButton.translation==10 && menu.translation==-10 && menuItem.lp.width==54,"profile geometry retained");
        }
        public static void main(String[] args){
            AvatarHeaderPalette v=new AvatarHeaderPalette();
            Theme.ResourcesProvider dark=new Theme.ResourcesProvider(0xff19191a,0xffececec,0xffb7b7b7,
                    0xff111111,0xff252525,0xffa3a3a3,0xff1a68fa,0xff778aff);
            Theme.ResourcesProvider light=new Theme.ResourcesProvider(0xfffdfdfd,0xff171717,0xff494949,
                    0xffeeeeee,0xffe8e4de,0xff454545,0xff1a68fa,0xff778aff);
            v.verifyProfile(dark,12,true);
            v.verifyProfile(light,-12,false);
            // A custom chat provider may define a dark header on a light settings/theme palette.
            Theme.ResourcesProvider mixed=new Theme.ResourcesProvider(0xfffdfdfd,0xff171717,0xff494949,
                    0xffeeeeee,0xff202020,0xffcccccc,0xff1a68fa,0xff778aff);
            v.verifyProfile(mixed,12,false);
            check(v.actionBarContainer.text==Color.WHITE && v.actionBarContainer.secondary==Color.WHITE,
                  "unreadable title/date replaced by contrasting ink");
            // A weak subtitle alone must not replace a title that is already legible.
            mixed.colors[1]=0xffececec;
            v.checkActionBarStyle();
            check(v.actionBarContainer.text==0xffececec && v.actionBarContainer.secondary==0xffececec,
                  "only weak subtitle falls back to existing readable title");
            v.verifyProfile(light,-12,false);
            // Change the theme provider and redraw without reopening, while still on the same avatar.
            light.colors[4]=0xffddceba;light.colors[5]=0xff383838;
            v.checkActionBarStyle();
            check(v.actionBarBackButton.background.surface==light.colors[4],"live provider refresh");
            // Close profile viewer, reuse the singleton for a normal message video.
            v.avatarsDialogId=0;v.imagesArrLocations.clear();v.imagesArr.add(1);
            v.checkActionBarStyle();
            check(v.actionBarContainer.enabled&&!v.actionBarContainer.profile,"ordinary media mode");
            check(v.actionBarBackButton.background.surface==light.colors[4] &&
                  v.menuItem.background.surface==light.colors[4] &&
                  v.actionBarContainer.surface==light.colors[4],"ordinary media header matches standard theme");
            check(v.actionBarBackButton.color==light.colors[5] && v.menuItem.getIconView().color==light.colors[5],
                  "ordinary media icons use standard theme role");
            check(v.profileMediaPlatePaint.color==0xff222830,"media control surface unchanged");
            // Shared-media screens can supply only the parent fragment: use its active header palette.
            v.parentFragment=new Fragment();v.parentFragment.provider=dark;v.resourcesProvider=null;
            v.checkActionBarStyle();
            check(v.actionBarBackButton.background.surface==dark.colors[4] &&
                  v.menuItem.background.surface==dark.colors[4] && v.actionBarContainer.surface==dark.colors[4],
                  "shared-media origin theme used without explicit provider");
            check(v.actionBarBackButton.color==dark.colors[5] && v.menuItem.getIconView().color==dark.colors[5],
                  "dark origin theme controls use the same icon color");
            v.resourcesProvider=light;v.parentFragment=null;
            v.checkActionBarStyle();
            check(!v.countView.enabled&&!v.groupedPhotosListView.enabled&&!v.materialProfileViewerStyled,"profile state reset");
            check(v.backgroundDrawable.color==Color.BLACK && !v.windowView.lightNav,"cinema background restored");
            check(v.actionBarBackButton.translation==0&&v.menu.translation==0,"profile geometry reset");
            // Rich-message/Instant View media has no message array but uses
            // exactly the same title, back, overflow and transparent backdrop.
            v.imagesArr.clear();v.pageBlocksAdapter=new Object();
            v.actionBar.color=0x7f000000;
            v.checkActionBarStyle();
            check(v.actionBarContainer.enabled&&!v.actionBarContainer.profile&&!v.pickerStyled,
                  "read-only page block media header");
            check(v.actionBar.color==Color.TRANSPARENT&&v.menuItem.background.surface==light.colors[4]&&
                  v.actionBarBackButton.background.surface==light.colors[4], "no legacy grey bar");
            // Cached media is not a send picker and must not gain selection controls.
            v.pageBlocksAdapter=null;v.imagesArrLocals.add(1);v.sendPhotoType=SELECT_TYPE_NO_SELECT;
            v.checkActionBarStyle();
            check(v.actionBarContainer.enabled&&!v.pickerStyled&&v.actionBarContainer.pickerCounter==null,
                  "cached media stays read-only");
            check(v.menuItem.background.surface==light.colors[4]&&v.actionBarBackButton.background.surface==light.colors[4],
                  "cached media uses the same theme");
            // Return to ordinary playback; the following existing cases verify editor/classic fallback.
            v.imagesArrLocals.clear();v.sendPhotoType=0;v.imagesArr.add(1);
            // Enter avatar crop/editor and then ordinary non-material viewing.
            v.editing=true;v.sendPhotoType=SELECT_TYPE_AVATAR;
            v.checkActionBarStyle();
            check(!v.actionBarContainer.enabled&&!v.countView.enabled,"editor is not profile playback");
            check(v.menuItem.background==v.mediaMoreDefaultBackground,"editor overflow unchanged");
            v.sendPhotoType=0;v.imagesArr.clear();v.imagesArrLocals.add(1);
            v.checkActionBarStyle();
            check(v.actionBarContainer.enabled && v.pickerStyled && v.actionBarContainer.pickerCounter==v.photosCounterView,
                  "local media send preview uses title capsule and selection surfaces");
            check(v.actionBarBackButton.background.surface==light.colors[4] && v.pickerSurface==light.colors[4] &&
                  v.actionBarBackButton.color==light.colors[5] && v.actionBarBackButton.translation==10,
                  "send preview uses the same standard header fill and edge geometry");
            check(ColorUtils.calculateContrast(v.pickerInk,v.pickerSurface)>=4.5,"picker check contrasting");
            v.imagesArrLocals.clear();v.editing=false;v.imagesArr.add(1);
            v.checkActionBarStyle();check(!v.pickerStyled && v.actionBarContainer.pickerCounter==null,
                 "viewer reuse removes picker controls");
            for(int preset:new int[]{1,2}) {
                ChatHeaderUiHelper.style=preset;
                v.checkActionBarStyle();
                int expectedFill=ChatHeaderUiHelper.getHeaderButtonFillColor(light);
                check(v.actionBarContainer.surface==expectedFill && v.actionBarBackButton.background.surface==expectedFill,
                      "viewer applies selected theme surface");
                check(v.actionBarContainer.outline==ChatHeaderUiHelper.getHeaderOutlineColor(light), "selected outline");
                if(preset==2) {
                    check(expectedFill==ChatHeaderUiHelper.getHeaderButtonFillColor(light,0) &&
                          (expectedFill>>>24)==255, "Telegram geometry only, opaque materialless fill");
                    check(ChatHeaderUiHelper.getHeaderButtonIconColor(light,2)==ChatHeaderUiHelper.getHeaderButtonIconColor(light,0),
                          "Telegram retains materialless icon palette");
                    check(v.actionBarContainer.outline==0, "Telegram has no separate glass rim");
                }
                check(v.actionBarBackButton.translation==(preset==1?11:-1), "selected physical edge");
                check(v.menu.translation==-v.actionBarBackButton.translation, "symmetric menu edge");
            }
            ChatHeaderUiHelper.style=3; v.checkActionBarStyle();
            check(!v.actionBarContainer.enabled && v.actionBarBackButton.background==v.actionBarBackButtonDrawableDeafult, "original Telegram header does not require disabling other redesigns");
            ChatHeaderUiHelper.style=0;
            app.exteraless.features.BuiltInFeatures.enabled=false;
            v.checkActionBarStyle();
            check(v.actionBarBackButton.background==v.actionBarBackButtonDrawableDeafult &&
                  v.actionBarBackButton.color==Color.WHITE,"classic control defaults restored");
        }
    }
    ''')
    subprocess.run([javac,'-d',str(tmp_path),str(harness)],check=True,timeout=30)
    subprocess.run([java,'-cp',str(tmp_path),'AvatarHeaderPalette'],check=True,timeout=30)
