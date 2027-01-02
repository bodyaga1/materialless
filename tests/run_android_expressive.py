"""Render production profile controls, About and the release sheet in an isolated emulator app."""
import io
import re
import shutil
import sys
import tempfile
import zipfile
from pathlib import Path

from java_source import java_block
from run_android_formatting import GRADLE, JAVA, ROOT, between, run_instrumentation, source

PACKAGE = 'app.materialless.expressivetest'


def photo_probe():
    profile = source('org/telegram/ui/ProfileActivity.java')
    blur = source('org/telegram/ui/Components/ProfileGalleryBlurView.java')
    gallery = source('org/telegram/ui/Components/ProfileGalleryView.java')
    avatar = java_block(profile, 'public static class AvatarImageView')
    probe = (ROOT / 'tests/android/ProfilePhoto.java').read_text(encoding='utf-8')
    methods = ('private float calculateHeaderExtraDiff()', 'private int getHeaderOnlyExtraHeight()',
               'private double profileAvatarTargetCenter(', 'private int profileTextPosition()',
               'private float profileCenteredAmount()', 'private float profileAvatarSize(',
               'private int getActionRowSpace()', 'private int getActionsExtraHeight()', 'private int getActionsExtraHeight(boolean', 'private int getHeaderPillHeight()',
               'private int getHeaderExtraHeight()', 'private void refreshNameAndOnlineYBasedOnExpand(',
               'private float expressiveAvatarX()', 'private void positionPhotoTitles(', 'private void needLayoutText(float diff,',
               'private void layoutPhotoFrame(')
    probe = probe.replace('// PROFILE', '\n'.join(java_block(profile, m) for m in methods))
    probe = probe.replace('// AVATAR', '\n'.join(java_block(avatar, m) for m in (
        'public void createBlurEffect(', 'public void setBlurRadiusProgressForExpand(', 'protected void onDraw(')).replace('AvatarPhotoCrop.drawImage', 'drawCroppedImage')
        + '\n' + java_block(profile, 'protected float getMaterialStoryMaskProgress()', 'avatarImage = new AvatarImageView(context)'))
    probe = probe.replace('// MASK', java_block(profile, 'public void draw(Canvas canvas)', 'avatarImage = new AvatarImageView(context)'))
    probe = probe.replace('// BLUR', '\n'.join(java_block(blur, m) for m in (
        'public void setSize(', 'protected void onMeasure(', 'private void initRenderNode()',
        'public void drawOpeningRenderNode(', 'private void drawOpeningImageRenderNode(', 'public void drawRenderNode(',
        'private void drawViewWithRenderNode(',
        'private float getRenderNodeScale()')).replace('ProfileActivity.', ''))
    probe = probe.replace('// PADDING', between(gallery, 'setPadding(0, 0, 0, blurView', '        if (blurView != null)'))
    probe = probe.replace('// ROWS', between(profile, 'if (avatarImage != null) avatarImage.createBlurEffect(getActionsExtraHeight());',
                                            '\n        }'))
    probe = probe.replace('// TITLE_LAYER', between(profile, 'final boolean label = child == nameTextView', '                return super.drawChild(canvas, child, drawingTime);'))
    return probe


def generate(out):
    def write(name, code):
        (out / f'{name}.java').write_text(f'package {PACKAGE};\n' + code, encoding='utf-8')

    icons = set()
    player_config = set()
    for path in ('settingslist/ExpressiveStyle', 'settingslist/SettingsCardLayout', 'settingslist/ProfileActionGroup', 'settingslist/MaterialSvgShapes', 'settingslist/MorphingBadgeView', 'settingslist/ExpressiveProfile', 'settingslist/ProfileStudioStyle', 'settingslist/ExpressiveAbout', 'settingslist/AvatarPositionDrag',
                 'settingslist/ExpressivePreference', 'components/ProfileAudioBadge', 'components/ProfileMusicCard', 'pillstack/AppTime', 'ActionBar/BackDrawable', 'ActionBar/MenuDrawable', 'features/MessageMotion',
                 'settingslist/ExpressiveSettings', 'settingslist/AccountsMorphMenu', 'settingslist/AccountsMenuGeometry', 'settingslist/ProfileAvatarShape', 'settingslist/MaterialAvatarContours', 'features/AvatarShapeIds', 'settingslist/ProfileShapeAvatarView',
                 'settingslist/AvatarFrameStyle', 'settingslist/AvatarFrameValues', 'settingslist/AvatarPhotoCrop', 'settingslist/AvatarPhotoCropValues', 'settingslist/AvatarPalette', 'appearance/InterfaceFonts', 'appearance/SelectionGarland',
                 'appearance/MaterialMotion', 'appearance/MotionPreset', 'appearance/ScrollMotion', 'appearance/M3CircularProgress', 'appearance/PlateStyle', 'appearance/HeaderButtonPills',
                 'appearance/Material3SwitchHelper', 'player/WavySeekBar', 'player/PlayerStyleEditor', 'player/PlayerStyle',
                 'player/PlayerIcon', 'player/MorphButton', 'player/Spring', 'settings/MaterialFontsActivity',
                 'Components/SlideChooseView', 'Components/Switch', 'Components/AnimatedFloat', 'Components/ScrollSlidingTextTabStrip', 'Components/CubicBezierInterpolator',
                 'Components/ProfileMusicView', 'Components/ProfileBalanceView', 'Components/StarRatingView', 'Business/ProfileLocationCell',
                 'updater/ChangelogEntries', 'updater/ReleaseChangelog', 'updater/ChangelogSections', 'updater/ExpressiveChangelog', 'updater/ChangelogActivity'):
        base = 'org/telegram/ui/' if path.startswith(('Components/', 'Business/', 'ActionBar/')) else 'app/exteraless/'
        code = source(base + path + '.java')
        if path == 'appearance/M3CircularProgress':
            code = code.replace('import com.google.android.material.progressindicator.MateriallessCircularIndicator;', '')
        if path == 'settingslist/MorphingBadgeView':
            # This isolated APK tests layout, not the library's animation engine.
            # The production build uses the actual Material 1.14 LoadingIndicator;
            # keep the native-shaped static contour in this no-Material-resources fixture.
            code = re.sub(r'^import com.google.android.material.loadingindicator.*;\n', '', code, flags=re.M)
            code = code.replace('new LoadingIndicator(new ContextThemeWrapper(context,\n                com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar))', 'new LoadingIndicator(context)')
        if path == 'settings/MaterialFontsActivity':
            code = code.replace('new AlertDialog.Builder(getParentActivity(), getResourceProvider())',
                                'new android.app.AlertDialog.Builder(getParentActivity())')
        if path == 'pillstack/AppTime':
            code = code.replace('SystemClock.elapsedRealtime()', 'ForegroundDetector.elapsed').replace('Calendar.getInstance()', '(Calendar) ForegroundDetector.now.clone()')
        if path == 'Components/Switch':
            code = code.replace('import me.vkryl.android.animator.BoolAnimator;', '').replace('import androidx.core.content.ContextCompat;', '')
            code = code.replace('app.exteraless.appearance.Material3SwitchHelper.', 'Material3SwitchHelper.')
            code = code.replace('BaseCell.RippleDrawableSafe', 'RippleDrawable').replace('ContextCompat.getDrawable(context, ', 'context.getDrawable(')
        if path.startswith('player/'):
            player_config.update(re.findall(r'AppearanceConfig\.(player\w+)(?!\w|\()', code))
        if path == 'Business/ProfileLocationCell':
            code = code[:code.index('    public static void openLocation(')] + '}\n'
        if path == 'features/MessageMotion':
            code = code.replace('import androidx.recyclerview.widget.RecyclerView;', '')
        if path == 'Components/ProfileMusicView':
            code = code[:code.index('    public void setMusicDocument(')] + code[code.index('    public static CharSequence getTitle('):]
            code = code.replace('import static org.telegram.messenger.LocaleController.formatString;', '')
            code = code.replace('import static org.telegram.ui.ActionBar.Theme.multAlpha;', '')
        code = re.sub(r'^(?:package |import (?:org.telegram|app.exteraless|androidx.annotation|tw.nekomimi|xyz.nextalone)\.).*$', '', code, flags=re.M)
        code = re.sub(r'import static (?:org.telegram.messenger|org.telegram.ui.Components|app.exteraless.\w+)\.',
                      f'import static {PACKAGE}.', code)
        icons.update(re.findall(r'R.drawable.(\w+)', code))
        code = code.replace('org.telegram.messenger.LocaleController.', 'LocaleController.')
        code = code.replace('app.exteraless.appearance.MaterialMotion.', 'MaterialMotion.')
        code = code.replace('app.exteraless.features.BuiltInFeatures.', 'BuiltInFeatures.')
        code = code.replace('app.exteraless.settingslist.ExpressiveStyle', 'ExpressiveStyle')
        code = code.replace('org.telegram.messenger.AndroidUtilities.', 'AndroidUtilities.')
        code = code.replace('org.telegram.messenger.BuildVars.', 'BuildVars.')
        code = code.replace('org.telegram.messenger.R.', 'R.')
        code = code.replace('@NonNull ', '').replace('@Nullable', '').replace('@Keep', '')
        code = code.replace('R.string.BusinessProfileLocation','-2').replace('R.string.AddToContacts','-1')
        write(path.split('/')[1], re.sub(r'R\.string\.\w+', '1', code))

    write('HeroLoadingLayoutFixture', '''import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
class LoadingIndicator {
    private final LoadingIndicatorDrawable drawable = new LoadingIndicatorDrawable();
    LoadingIndicator(Context context) {}
    void setContainerColor(int color) {}
    void setIndicatorColor(int color) { drawable.paint.setColor(color); drawable.invalidateSelf(); }
    void setIndicatorSize(int size) {}
    void setContainerWidth(int width) {}
    void setContainerHeight(int height) {}
    LoadingIndicatorDrawable getDrawable() { return drawable; }
}
class LoadingIndicatorDrawable extends Drawable {
    final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Path path = new Path();
    boolean setVisible(boolean visible, boolean restart, boolean animate) { return super.setVisible(visible,restart); }
    public void draw(Canvas canvas) {
        Rect b=getBounds();
        ProfileAvatarShape.write(path,48,b.left,b.top,b.width(),b.height(),0,0);
        canvas.drawPath(path,paint);
    }
    public void setAlpha(int alpha) { paint.setAlpha(alpha); }
    public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
    public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}''')
    write('MateriallessCircularIndicator', (ROOT / 'tests/android/TransferIndicatorBridgeStub.java').read_text(encoding='utf-8'))
    resources = source('tw/nekomimi/nekogram/ui/icons/IconsResources.java')
    resources = re.sub(r'^(?:package |import (?:androidx|app.exteraless|xyz.nextalone)\.).*$', '', resources, flags=re.M)
    write('IconsResources', resources.replace('@Nullable', ''))
    glass = 'org/telegram/utils/glass/'
    for path in (glass+'GlassCaptureSourceCanvas',glass+'positions/GlassPositionsArray',glass+'source/GlassSource',
                 'org/telegram/messenger/utils/RenderNodeEffects','org/telegram/ui/Components/blur3/capture/IBlur3Capture',
                 'org/telegram/ui/Components/blur3/capture/IBlur3Hash','org/telegram/ui/Components/chat/ViewPositionWatcher',
                 'org/telegram/ui/Components/blur3/ViewGroupPartRenderer'):
        code = source(path + '.java')
        code = re.sub(r'^(?:package |import (?:androidx|org.telegram)\.|@RequiresApi).*$', '', code, flags=re.M)
        code = code.replace('@NonNull', '').replace('@Nullable', '')
        write(path.split('/')[-1], code.replace('org.telegram.messenger.AndroidUtilities.dpf2', PACKAGE+'.AndroidUtilities.dpf2'))
    fade = source(glass + 'fade/GlassFadeBlurredDrawable.java')
    probe = (ROOT/'tests/android/HeaderCapture.java').read_text(encoding='utf-8')
    write('HeaderCapture', probe.replace('// DOWNSAMPLED', java_block(fade, 'public interface GlassFadeDownsampledSource').replace('@NonNull ', '')))
    write('ProfilePhoto', photo_probe())
    icons.update(('msg_customize', 'msg_theme', 'msg_notifications', 'msg_edit', 'msg_log', 'msg_calendar', 'outline_header_qr_24', 'ic_ab_other', 'msg_emoji_gem'))
    fonts = out / 'assets/fonts'
    fonts.mkdir(parents=True)
    for lang in ('ru', 'en'):
        notes = (JAVA.parent / 'assets/changelog' / (lang + '.md')).read_text(encoding='utf-8')
        (out / 'assets' / (lang + '.md')).write_text(notes.split('\n## ', 1)[0],encoding='utf-8')
    for name in ('rregular.ttf', 'rmedium.ttf', 'rmediumitalic.ttf', 'ritalic.ttf', 'rextrabold.ttf', 'mw_bold.ttf'):
        shutil.copyfile(JAVA.parent / 'assets/fonts' / name, fonts / name)

    for icon in icons:
        candidates = [p for folder in ('drawable', 'drawable-nodpi', 'drawable-xxhdpi', 'drawable-xhdpi', 'drawable-mdpi')
                      for p in (JAVA.parent / 'res' / folder).glob(icon + '.*')]
        assert candidates, icon
        path = candidates[0]
        dest = out / 'res' / path.parent.name
        dest.mkdir(exist_ok=True, parents=True)
        shutil.copyfile(path, dest / path.name)

    utilities = source('org/telegram/messenger/AndroidUtilities.java')
    actions = source('org/telegram/ui/Components/ProfileActionsView.java')
    update = source('app/exteraless/updater/UpdateSheet.java')
    about = source('app/exteraless/settings/MateriallessAboutActivity.java')
    gifts = source('org/telegram/ui/Stars/ProfileGiftsView.java')
    gift_methods = '\n'.join(java_block(gifts, sig) for sig in ('public void setMaterialRow(', 'private boolean rowVisible()',
                       'private void drawMaterialRow(', 'public Gift getGiftUnder(', 'public boolean onTouchEvent(', 'private float giftPressScale('))
    gift_methods = re.sub(r'(?:org.telegram.messenger|app.exteraless.\w+)\.', '', gift_methods)
    profile_bar = source('org/telegram/ui/ActionBar/SimpleActionBar.java')
    header = source('app/exteraless/appearance/ChatHeaderUiHelper.java')
    buttons = '\n'.join(java_block(profile_bar, sig) for sig in ('private int solidEdge()', 'private void drawSolidCircle(',
                       'private void drawSolidButtons(', 'private static void setMargins('))
    buttons = buttons.replace('app.exteraless.appearance.ChatHeaderUiHelper.', 'ChatHeaderUiHelper.')
    geometry = '\n'.join(java_block(header, sig) for sig in (
                         'public static int getHeaderStyle()', 'public static int getInputEdgeMargin()',
                         'public static int getInputGap()', 'public static int getEdgeMargin()', 'public static int getEdgeMargin(int style)',
                         'public static int getLeftGap()', 'public static int getRightGap()', 'public static int getHeaderGap(int style)',
                         'public static int getPlateBottomRadius()', 'public static int getButtonFillColor(',
                         'public static int getButtonIconColor(', 'public static int getHeaderButtonFillColor(Theme.ResourcesProvider provider)',
                         'public static int getHeaderButtonFillColor(Theme.ResourcesProvider provider, int style)',
                         'public static int getHeaderButtonIconColor(Theme.ResourcesProvider provider)',
                         'public static int getHeaderButtonIconColor(Theme.ResourcesProvider provider, int style)',
                         'public static int getHeaderOutlineColor(Theme.ResourcesProvider provider)',
                         'public static int getHeaderOutlineColor(Theme.ResourcesProvider provider, int style)',
                         'public static void drawHeaderOutline('))
    geometry = re.sub(r'org.telegram.(?:messenger|ui.ActionBar)\.', '', geometry)
    geometry = geometry.replace('app.exteraless.settingslist.ExpressiveStyle.', 'ExpressiveStyle.')
    controls = (ROOT / 'tests/android/ProfileControls.java').read_text(encoding='utf-8')
    status = source('app/exteraless/settings/MateriallessUpdateActivity.java')
    title = '\n'.join(java_block(status, sig) for sig in ('private static String currentTitle(', 'private static String checkingTitle(',
                       'private static TextView addStatusTitle(', 'private static TextView text('))
    controls = controls.replace('// STATUS_TITLE', title.replace('private static', 'static'))
    menu = source('org/telegram/ui/ActionBar/ActionBarMenu.java')
    chat_input = source('org/telegram/ui/Components/chat/ChatInputViewsContainer.java')
    selection = between(chat_input, 'private float actionPlateVisibility;', '    /** [DICTATION]')
    selection = selection.replace('org.telegram.ui.Components.blur3.', '').replace('app.exteraless.appearance.', '')
    controls = controls.replace('// MEASURE_SELECTION', java_block(menu, 'protected void onMeasure('))
    controls = controls.replace('// SELECTION_PLATE', selection)
    write('ProfileControls', controls.replace('// GIFT_METHODS', gift_methods).replace('// BUTTON_METHODS', buttons)
          .replace('// GEOMETRY', geometry).replace('// BUTTON_TOP', between(profile_bar, 'final int buttonTop = rowTop', '        final float menuWidth ='))
          .replace('app.exteraless.appearance.ChatHeaderUiHelper.', 'ChatHeaderUiHelper.')
          .replace('app.exteraless.features.BuiltInFeatures.', 'BuiltInFeatures.'))
    keys = '\n'.join(re.findall(r'public static final int KEY_\w+ = \d+;', actions))
    write('Adapters', '''import android.graphics.*;
import android.text.*;
import android.text.style.*;
import android.view.View;
import android.view.ViewGroup;
import java.util.regex.*;
class AndroidUtilities {
    static Point displaySize = new Point();
    static boolean isTablet(){return false;}
    static int statusBarHeight;
    static int lerp(int a, int b, float t) {return (int)(a+(b-a)*t);}
    static final RectF rectTmp=new RectF();
    static int getDominantColor(Bitmap b){return b.getPixel(0,0);}
    // FONTS
    static float density;
    static int getOffsetColor(int a,int b,float progress,float alpha){return androidx.core.graphics.ColorUtils.blendARGB(a,b,progress);}
    static float touchSlop=8;
    static void vibrateCursor(View v){}
    static void runOnUIThread(Runnable runnable){runnable.run();}
    static final android.os.Handler ui=new android.os.Handler(android.os.Looper.getMainLooper());
    static void runOnUIThread(Runnable runnable,long delay){ui.postDelayed(runnable,delay);}
    static void cancelRunOnUIThread(Runnable runnable){ui.removeCallbacks(runnable);}
    static void forEachViews(android.view.ViewGroup group,java.util.function.Consumer<View> action){for(int i=0;i<group.getChildCount();i++)action.accept(group.getChildAt(i));}
    static int dpr(float value){return Math.round(density*value);}
    static float computePerceivedBrightness(int color){return Color.red(color)/255f;}
    static void lerp(RectF a,RectF b,float t,RectF dest){dest.set(lerp(a.left,b.left,t),lerp(a.top,b.top,t),lerp(a.right,b.right,t),lerp(a.bottom,b.bottom,t));}
    static int dp(float x) { return (int)Math.ceil(density * x); }
    static float dpf2(float x) {return x * density;}
    static float lerp(float a, float b, float t) {return a+(b-a)*t;}
    static void clearTypefaceCache(){}
    static Typeface regular() { return Typeface.DEFAULT; }
    static Typeface bold() { return Typeface.DEFAULT_BOLD; }
    static Typeface mono() { return Typeface.MONOSPACE; }
}
class FloatingDockConfig {
    static boolean ru;
    static String tr(String ru, String en) { return FloatingDockConfig.ru ? ru : en; }
}
class LocaleController {
    static boolean isRTL;
    static String getString(int id) {return id==-2?FloatingDockConfig.tr("Адрес","Address"):id==-1?FloatingDockConfig.tr("Добавить в контакты","Add to contacts"):FloatingDockConfig.tr("Добавить участника", "Add member");}
}
class Emoji {static CharSequence replaceEmoji(CharSequence text, Object metrics, boolean value) {return text;}}
class Theme {
    static final int key_player_button=2;
    static final int key_fill_RedNormal=6,key_switch2TrackChecked=2,key_switchTrackBlueSelector=6,key_switchTrackBlueSelectorChecked=2;
    static final int key_dialogRoundCheckBox=2,key_statisticChartRipple=4,key_chat_outInstant=4;
    static int blendOver(int base,int overlay){return androidx.core.graphics.ColorUtils.compositeColors(overlay,base);}
    static boolean isCurrentThemeDay(){return !dark;}
    static final Paint DEBUG_GREEN_STROKE=new Paint(),DEBUG_RED_STROKE=new Paint();
    static final int key_actionBarDefaultTitle=5,key_profile_title=5,key_windowBackgroundWhiteBlueIcon=2;
    static int adaptHSV(int color,float saturation,float value){return color;}
    static final int key_actionBarDefaultIcon=5,key_actionBarDefault=4,key_actionBarActionModeDefaultIcon=2,key_actionBarActionModeDefault=1;
    static android.graphics.drawable.Drawable createRadSelectorDrawable(int color,int top,int bottom){return new android.graphics.drawable.ColorDrawable(0);}
    static int key_windowBackgroundWhiteGrayText2=6,key_chat_messagePanelBackground=4,key_chat_messagePanelIcons=5;
    static String key_paint_divider="divider";
    static Paint dividerPaint=new Paint();
    static Paint getThemePaint(String key,ResourcesProvider params){return dividerPaint;}
    interface Colorable {void updateColors();default void addColorKeys(java.util.HashSet<Integer> colors){}}
    static final int key_actionBarTabLine=2,key_actionBarTabActiveText=2,key_actionBarTabUnactiveText=5,key_actionBarTabSelector=6,RIPPLE_MASK_ROUNDRECT_6DP=0;
    static android.graphics.drawable.Drawable createSelectorDrawable(int color,int mask,int radius){return new android.graphics.drawable.ColorDrawable(0);}
    interface ResourcesProvider {}
    static boolean dark;
    static final int key_windowBackgroundGray=1, key_featuredStickers_addButton=2, key_featuredStickers_unread=3,
        key_windowBackgroundWhite=4, key_windowBackgroundWhiteBlackText=5, key_windowBackgroundWhiteGrayText=6;
    static Theme getActiveTheme() {return new Theme();}
    boolean isMonetNight() {return false;}
    static boolean isCurrentThemeDark() {return dark;}
    static boolean isCurrentThemeMonet() {return false;}
    static final int key_switchTrackBlueThumbChecked=7;
    static final int key_switchTrack=6,key_switchTrackChecked=2,key_windowBackgroundWhiteBlueText=2;
    static int multAlpha(int color,float factor){return (color&0xffffff)|Math.round(255*factor)<<24;}
    static void refreshInterfaceFonts(){}
    static int getColor(int key, ResourcesProvider ignored) {
        switch(key) {
            case 1: return dark ? 0xff16110e : 0xfff1f3fa;
            case 4: return dark ? 0xff29201a : 0xffffffff;
            case 5: return dark ? 0xfffff1e4 : 0xff1c1b25;
            case 6: return dark ? 0xffd4c7ba : 0xff585668;
            default:return dark ? 0xffe89967 : 0xff5654af;
        }
    }
    static int getColor(int key){return getColor(key,null);}
}
class NaConfig {
    boolean disabled; NaConfig getDisableAvatarBlur(){return this;} boolean Bool(){return disabled;}
    static final NaConfig INSTANCE=new NaConfig(), toggle=new NaConfig(); int value=2;
    NaConfig getSwitchStyle(){return toggle;} NaConfig getSliderStyle(){return this;} NaConfig getIconReplacements(){return this;} int Int(){return value;}
}
class MediaActionDrawable {static float getCircleValue(float angle){return angle%360;}}
class SolarIcons {static class Companion {static int getConversion(int id){return id;}}}
class IconPackManager {
    static final IconPackManager instance=new IconPackManager();
    static IconPackManager getInstance(){return instance;}
    boolean active;
    android.graphics.drawable.Drawable getDrawable(IconsResources r,int id,int density,android.content.res.Resources.Theme theme){
        return active && id==R.drawable.ic_ab_back ? new android.graphics.drawable.ColorDrawable(0xffffffff) : null;
    }
}
class SeekBarView {static final int SLIDER_STYLE_MD3=2;}
abstract class SeekBarAccessibilityDelegate {
    void onInitializeAccessibilityNodeInfoInternal(View v,android.view.accessibility.AccessibilityNodeInfo info){}
    boolean performAccessibilityActionInternal(View v,int a,android.os.Bundle args){return false;}
}
abstract class IntSeekBarAccessibilityDelegate extends SeekBarAccessibilityDelegate {
    abstract int getProgress(); abstract int getMaxValue(); abstract void setProgress(int i);
    abstract CharSequence getContentDescription(View host);
}
class ScaleStateListAnimator {static void apply(View v,float... args) {} static void apply(View v,float d,long p,long r,android.animation.TimeInterpolator i) {} static void reset(View v) {}}
class LayoutHelper {
    static android.widget.FrameLayout.LayoutParams createFrame(int w,int h){return createFrame(w,h,0,0,0,0,0);}
    static android.widget.LinearLayout.LayoutParams createLinear(int w,int h,float weight,int gravity){var p=createLinear(w,h,weight);p.gravity=gravity;return p;}
    static int size(int v){return v<0?v:AndroidUtilities.dp(v);}
    static android.widget.FrameLayout.LayoutParams createFrame(int w,int h,int gravity,float l,float t,float r,float b){
        var p=new android.widget.FrameLayout.LayoutParams(size(w),size(h),gravity);p.setMargins(AndroidUtilities.dp(l),AndroidUtilities.dp(t),AndroidUtilities.dp(r),AndroidUtilities.dp(b));return p;
    }
    static android.widget.LinearLayout.LayoutParams createLinear(int w,int h,float weight){var p=createLinear(w,h);p.weight=weight;return p;}
    static android.widget.LinearLayout.LayoutParams createLinear(int w,int h,float weight,float l,float t,float r,float b){var p=createLinear(w,h,l,t,r,b);p.weight=weight;return p;}
    static android.widget.LinearLayout.LayoutParams createLinear(int w,int h,float l,float t,float r,float b){return createLinear(w,h,-1,l,t,r,b);}
    static android.widget.LinearLayout.LayoutParams createLinear(int w,int h,int gravity,float l,float t,float r,float b){
        var p=createLinear(w,h);p.gravity=gravity;p.setMargins(AndroidUtilities.dp(l),AndroidUtilities.dp(t),AndroidUtilities.dp(r),AndroidUtilities.dp(b));return p;
    }
    static final int WRAP_CONTENT=-2,MATCH_PARENT=-1;
    static android.widget.LinearLayout.LayoutParams createLinear(int w,int h){return new android.widget.LinearLayout.LayoutParams(size(w),size(h));}
}
class AnimatedEmojiSpan {static class TextViewEmojis extends android.widget.TextView {TextViewEmojis(android.content.Context c){super(c);}}}
class NotificationCenter {
    interface NotificationCenterDelegate {void didReceivedNotification(int id,int account,Object... args);}
    static final int messagePlayingDidStart=1,messagePlayingDidReset=2,messagePlayingPlayStateChanged=3;
    static final NotificationCenter center=new NotificationCenter();
    static NotificationCenter getInstance(int account){return center;}
    static void listenEmojiLoading(View view){}
    void addWeakObserver(NotificationCenterDelegate o,int id){} void removeObserver(NotificationCenterDelegate o,int id){}
}
class HintView2 {static float measureCorrectly(CharSequence s,TextPaint p){return p.measureText(s.toString());}}
class Shaker {Shaker(View view){}void concat(Canvas c,float p,float x,float y){}}
class BlurredBackgroundDrawable extends android.graphics.drawable.ColorDrawable {
    boolean isLiquidGlassEffectAllowed(){return false;}void setLiquidGlassEffectAllowed(boolean v){}
    void setRadius(float a,float b,float c,float d,boolean v){}boolean shouldHaveDisplayList(){return false;}
    void setRadius(float r){} void setShadowAlpha(float a){} void updateColors(){}
}
class UItem {
    View view;
    static UItem asCustomShadow(View view,int height) {UItem i = new UItem(); i.view=view; return i;}
}
class BuiltInFeatures {
    static boolean motion=true,cascade=true;
    static boolean bool(String key,boolean def){return MessageMotion.CASCADE.equals(key)?cascade:motion;}
    static int integer(String key,int def){return def;}
    static boolean redesignsEnabled(){return true;}
    static boolean originalTelegramHeaders(){return false;}
    static boolean headerRedesignsEnabled(){return true;}
    static boolean headerSurface(){return true;}
    static boolean headerPlateBlur(){return true;}
    static boolean groupHeaderButtons(){return false;}
    static boolean bottomSurface(){return true;}
    static boolean inputPlateBlur(){return true;}
    static int plateStyle(){return 0;}
    static int headerStyle(){return 0;}
    static boolean large,centered,enabled=true,animated=true,lights=true;
    static final int AVATAR_LEFT=0, AVATAR_CENTER=1, AVATAR_RIGHT=2;
    static Integer avatarPosition;
    static final int AVATAR_SHAPE_COUNT=40, AVATAR_SHAPE_DEFAULT=2;
    static int profileAvatarShape(){return AVATAR_SHAPE_DEFAULT;}
    static boolean profileAvatarPalette(){return false;}
    static void setInt(String key,int value){}
    static boolean largeCards(){return large;}
    static int profileAvatarPosition(){return avatarPosition != null ? avatarPosition : centered ? AVATAR_CENTER : LocaleController.isRTL ? AVATAR_RIGHT : AVATAR_LEFT;}
    static void setProfileAvatarPosition(int position){avatarPosition=position;}
    static boolean centeredProfile(){return enabled&&profileAvatarPosition()==AVATAR_CENTER;}
    static boolean expressiveSettings(){return enabled;}
    static boolean materialMotion(){return animated;}
    static boolean springNavigation(){return true;}
    static boolean scrollAppear(){return true;}
    static boolean scrollBlur(){return true;}
    static int scrollAppearSpeed(){return 100;}
    static int scrollAppearDistance(){return 100;}
    static int scrollAppearScale(){return 100;}
    static int scrollAppearBounce(){return 50;}
    static boolean garland(){return lights;}
}
class BuildVars {static String BUILD_VERSION_STRING="1.9.5-beta.3-closed.17";static String displayVersion(String version){return version;}}
class PlayerBarView {static void styleChanged(){}}
class ApplicationLoader {static android.content.Context applicationContext;}
class ForegroundDetector {
    interface Listener {void onBecameForeground();void onBecameBackground();}
    static long elapsed;
    static java.util.Calendar now=java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Europe/Amsterdam"));
    static void advance(int seconds){elapsed+=seconds*1000L;now.add(java.util.Calendar.SECOND,seconds);}
}
class TapFeedback {static void perform(android.view.View view){}}
class NekoConfig {static NekoConfig typeface=new NekoConfig(),disableVibration=new NekoConfig(); boolean Bool(){return false;}}
class TypefaceHelper {static Typeface createTypeface(String ignored){return Typeface.DEFAULT;}}
class LiteMode {static boolean saver;static boolean isPowerSaverApplied(){return saver;}}
class FileLog {static void e(Throwable error){throw new AssertionError(error);}}
class MessagesController {
    static class PeerColor {
        int patternColor;
        int getBgColor1(boolean dark){return 0;}
        int getBgColor2(boolean dark){return 0;}
        static PeerColor fromCollectible(TLRPC.EmojiStatus status){return null;}
    }
    static class PeerColors { PeerColor getColor(int id){return null;} }
    PeerColors profilePeerColors;
    static boolean animated=true;
    static MessagesController getGlobalMainSettings(){return new MessagesController();}
    static MessagesController getInstance(int account){return new MessagesController();}
    static boolean isSupportUser(TLRPC.User user){return false;}
    boolean isPremiumUser(TLRPC.User user){return false;}
    boolean getBoolean(String key,boolean def){return animated;}
}
class UserObject {
    static String getUserName(TLRPC.User user){return "";}
    static int getProfileColorId(TLRPC.User user){return -1;}
    static long getProfileEmojiId(TLRPC.User user){return 0;}
    static Long getEmojiStatusDocumentId(TLRPC.User user){return null;}
}
class SimpleTextView extends android.widget.TextView {
    SimpleTextView(android.content.Context context){super(context);}
    void setDrawablePadding(int padding){setCompoundDrawablePadding(padding);}
    void setRightDrawable(android.graphics.drawable.Drawable drawable){setCompoundDrawablesWithIntrinsicBounds(null,null,drawable,null);}
}
class PeerColorActivity {static int adaptProfileEmojiColor(int color){return color;}}
class StarGiftPatterns {
    static void drawProfileAnimatedPattern(Canvas canvas,android.graphics.drawable.Drawable pattern,
            int width,float height,float progress,RectF avatar,float alpha){}
}
class AppearanceConfig extends PlayerOptions {static boolean newLoadingStyle(){return true;}static int sectionRadius(){return 20;}}
class Utilities {
    static int clamp(int value,int max,int min){return Math.max(min,Math.min(max,value));}
    static Utilities globalQueue=new Utilities();void postRunnable(Runnable work){}
    static final ThemeQueue themeQueue=new ThemeQueue();
    static class ThemeQueue {boolean postRunnable(Runnable work){return false;}}
    static float clamp01(float v){return Math.max(0f,Math.min(1f,v));}
}
class ActionBar {
    boolean occupyStatusBar;
    boolean getOccupyStatusBar(){return occupyStatusBar;} float getTranslationY(){return 0;}
    int getExtraHeight(){return AndroidUtilities.dp(6);}
    boolean doNotDrawCenterGlass;
    boolean material, symmetricTitlePill, transparentHeaderSurface;
    void setCenterTitleAndGlass(boolean value){material=value;}
    void setSymmetricTitlePill(boolean value){symmetricTitlePill=value;}
    void setTransparentHeaderSurface(boolean value){transparentHeaderSurface=value;}
    void setBackgroundColor(int color){}
    void setupGlass(Object factory,Object colors){}
    static int getCurrentActionBarHeight(){return AndroidUtilities.dp(56);}
    void setBackButtonImage(int image){} void setTitle(String value){}
    static abstract class ActionBarMenuOnItemClick {public abstract void onItemClick(int id);}
    ActionBarMenuOnItemClick click;
    void setActionBarMenuOnItemClick(ActionBarMenuOnItemClick listener){click=listener;}
}
class SectionsScrollView extends android.widget.ScrollView {
    SectionsScrollView(android.content.Context c,android.widget.LinearLayout child,Theme.ResourcesProvider colors){super(c);int p=AndroidUtilities.dp(12);child.setPadding(p,p,p,p);}
    void setDrawBackground(boolean value){}
    void setDrawSectionSurfaces(boolean value){}
    void setDrawSectionCorners(boolean value){}
}
class BaseFragment {
    interface Capture {void draw(Canvas c,RectF p);}
    void setViews(android.widget.FrameLayout root,ActionBar bar,Theme.ResourcesProvider colors){
        if (bar != null) bar.setCenterTitleAndGlass(true);
    }
    android.graphics.drawable.Drawable createHeaderContinuation(View view,int height){
        return new android.graphics.drawable.ColorDrawable(72 << 24);
    }
    void setCapture(Capture capture){}
    BlurredBackgroundDrawableViewFactory factory,frostedFactory;
    final BaseFragment glassEngine=this;
    void invalidate(){}
    Rect mSystemInsets=new Rect();
    public void onInsets(int l,int t,int r,int b){}
    public boolean isSwipeBackEnabled(android.view.MotionEvent e){return true;}
    public boolean canBeginSlide(){return true;}
    public boolean onBackPressed(boolean invoked){return true;}
    int getThemedColor(int key){return Theme.getColor(key,null);}
    Object factoryColor;
    BaseFragment getBaseSimpleGlass(){return this;}
    void applyMaterialHeader(ActionBar bar,Theme.ResourcesProvider colors){}
    boolean applyStandaloneSettingsHeader(){return false;}
    boolean applyStandaloneSettingsHeader(android.view.ViewGroup view){return false;}
    protected boolean drawSimpleGlassNavigationBar(){return true;}
    protected int getSimpleGlassBottomInset(){return 0;}
    ActionBar actionBar=new ActionBar();View fragmentView;boolean isFinished;
    public View createView(android.content.Context c){return null;}
    Theme.ResourcesProvider getResourceProvider(){return null;}
    android.app.Activity getParentActivity(){return null;}
    void showDialog(android.app.Dialog dialog){}
    void startActivityForResult(android.content.Intent intent,int id){}
    public void onActivityResultFragment(int code,int result,android.content.Intent intent){}
    void finishFragment(){isFinished=true;} boolean isFinishing(){return isFinished;}
    BaseFragment getParentLayout(){return this;} void rebuildAllFragmentViews(boolean last,boolean show){}
    public void onFragmentDestroy(){} protected SectionsScrollView getScrollViewForSimpleGlass(){return null;}
    public boolean isSupportEdgeToEdge(){return true;}
}
class BulletinFactory {
    static BulletinFactory of(BaseFragment fragment){return new BulletinFactory();}
    BulletinFactory createErrorBulletin(String message){throw new AssertionError(message);}void show(){}
}
class AvatarDrawable extends android.graphics.drawable.ColorDrawable {void setBackgroundClippedByParent(boolean value){}}
class BackupImageView extends android.widget.ImageView {
    final ImageReceiver receiver=new ImageReceiver(this);
    Object animatedEmojiDrawable;
    protected void onImageReceiverContentChanged(ImageReceiver receiver){}
    public void onNewImageSet(){}
    BackupImageView(android.content.Context c){super(c);}
    ImageReceiver getImageReceiver(){return receiver;}
    void setRoundRadius(int r){} void setImageResource(int id,int tint){setImageResource(id);setColorFilter(tint);}
    void setImage(ImageLocation l,String key,android.graphics.drawable.Drawable fallback,int size,Object owner){setImageDrawable(fallback);}
}
class GitHubUpdater {
    static class Release {String displayVersion(){return "1.7.6";}}
    static Release available(){return null;}
}
class ProfileActionsView { // KEYS
}
class UpdateSheet {
    // FORMAT
}
class BaseFragmentSimpleGlass {
    // LIST_INSETS
}
'''.replace('// FONTS', between(utilities, 'public final static String TYPEFACE_ROBOTO_MEDIUM', 'public static Typeface mediumTypeface')).replace('// KEYS', keys)
          .replace('// FORMAT', between(update, 'private static final Pattern LINK', 'private final Delegate delegate')
                   + java_block(update, 'public static CharSequence format(').replace('URLSpanNoUnderline', 'URLSpan')
                   + java_block(update, 'private static void applyMarker('))
          .replace('// LIST_INSETS', 'static int dp(int value) { return AndroidUtilities.dp(value); }\n'
                   + java_block(source(glass + 'BaseFragmentSimpleGlass.java'), 'public static int getOverscan(')
                   + between(source(glass + 'BaseFragmentSimpleGlass.java'), '    public static void setListViewParams(', '\n}')
                     .replace('AndroidUtilities.setViewLayoutMargins', 'setViewLayoutMargins')
                   + java_block(utilities, 'public static void setViewLayoutMargins(')))
    test = (ROOT / 'tests/android/ExpressiveTest.java').read_text(encoding='utf-8')
    route = source('org/telegram/ui/ActionBar/ActionBarLayout.java')
    navigation = source('app/exteraless/settings/OpenExteraAppNavigationActivity.java')
    drawer = source('app/exteraless/drawer/DrawerContainer.java')
    gestures = (ROOT / 'tests/android/BackGestures.java').read_text(encoding='utf-8')
    fields = between(route, '    public static final int BACK_ANIMATION_SPRING', '    private static final float SPRING_STIFFNESS =')
    gestures = gestures.replace('// ROUTE_STATE', fields.replace('app.exteraless.features.', '').replace('app.exteraless.appearance.', ''))
    gestures = gestures.replace('// BEGIN_GESTURE', between(route, '    private void prepareForMoving(boolean horizontalGesture) {', '        maybeStartTracking = false;').split('endPreviewExpandAnimation();',1)[1])
    gestures = gestures.replace('// HORIZONTAL_VISUALS', '\n'.join(java_block(route, method) for method in (
        'private static void getSwipeBackBounds(', 'static float swipeBackEdgeOpacity(')))
    gestures = gestures.replace('// SELECT_STYLE', between(navigation, 'NaConfig.INSTANCE.getBackAnimationStyle().setConfigInt(which);', '                        update();'))
    gestures = gestures.replace('// RELEASE', between(route, 'final boolean cancelled = ev.getActionMasked()', 'animateBackEndAnimation(backAnimation,'))
    gestures = gestures.replace('// SHIFT', between(route, 'springRouteYRatio = MathUtils.clamp(', 'containerView.setTranslationY('))
    gestures = gestures.replace('// DRAWER', java_block(drawer, 'private void finishTracking('))
    gestures = gestures.replace('// END_DRAWER', between(drawer, '        if (tracking) {\n            finishTracking(', '        startedEdgeSwipe = false;'))
    write('BackGestures', gestures)
    write('MessageControls', (ROOT / 'tests/android/MessageControls.java').read_text(encoding='utf-8'))
    write('ExpressiveTest', test.replace('// INSETS', java_block(about, 'public void onInsets(')))
    fields = '\n'.join(f'    static ConfigItem {key} = new ConfigItem();' for key in sorted(player_config))
    host = (ROOT / 'tests/android/WindowControls.java').read_text(encoding='utf-8')
    write('WindowControls', host.replace('// PLAYER_OPTIONS', fields))


def graphics_jar(temp):
    core = next((GRADLE / 'caches/modules-2/files-2.1/androidx.core/core/1.19.0').glob('*/*.aar'))
    jar = Path(temp) / 'colors.jar'
    with zipfile.ZipFile(core) as aar, zipfile.ZipFile(io.BytesIO(aar.read('classes.jar'))) as src, zipfile.ZipFile(jar, 'w') as dest:
        for path in src.namelist():
            if path.startswith(('androidx/core/graphics/ColorUtils', 'androidx/core/graphics/PathParser', 'androidx/core/math/MathUtils')):
                dest.writestr(path, src.read(path))
    return jar


def run():
    with tempfile.TemporaryDirectory() as temp:
        spring = next((GRADLE / 'caches/modules-2/files-2.1/androidx.dynamicanimation/dynamicanimation').glob('*/*/*.aar'))
        spring_jar = Path(temp) / 'spring.jar'
        with zipfile.ZipFile(spring) as aar:
            spring_jar.write_bytes(aar.read('classes.jar'))
        palette = next((GRADLE / 'caches/modules-2/files-2.1/androidx.palette/palette').glob('*/*/*.aar'))
        palette_jar = Path(temp) / 'palette.jar'
        with zipfile.ZipFile(palette) as aar:
            palette_jar.write_bytes(aar.read('classes.jar'))
        run_instrumentation(sys.argv[1], PACKAGE, 'ExpressiveTest', 'expressive', generate, [graphics_jar(temp),spring_jar,palette_jar],
                            components='<activity android:name=".WindowControls" android:theme="@android:style/Theme.Material.Light.NoActionBar"/>',
                            screenshots=Path(sys.argv[2]), timeout=90)


if __name__ == '__main__':
    run()
