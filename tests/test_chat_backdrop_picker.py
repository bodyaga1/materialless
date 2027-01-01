"""Exercise the staged native chat-card editor and the same runtime geometry."""
from pathlib import Path
import re
import subprocess
import shutil
import unittest
import tempfile
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless"


def _plugins_overflow_does_not_offer_bundled_hide_via_bot():
    plugins = (ROOT / "plugins/ui/PluginsActivity.java").read_text()
    menu = java_block(plugins, "public View createView(Context context)")
    assert "MENU_INSTALL_HIDE_VIA_BOT" not in plugins and "BundledPlugins.HIDE_VIA_BOT" not in menu
    for action in ("MENU_SEARCH", "MENU_INFO", "MENU_EXPORT_LOGS", "MENU_IMPORT_PLUGINS", "MENU_EXPORT_PLUGINS",
                   "addSortSubmenu(other)"):
        assert action in menu
    assert "HIDE_VIA_BOT" in (ROOT / "plugins/BundledPlugins.java").read_text()
    assert "BuiltInFeatures.hideViaBot()" in (ROOT / "plugins/BundledPlugins.java").read_text()
    assert 'toggle("hideViaBot",' in (ROOT / "settings/MateriallessSettingsActivity.java").read_text()


def _settings_entry_preserves_choice_and_cancel(tmp_path):
    settings = (ROOT / "settings/MateriallessSettingsActivity.java").read_text()
    assert "ChatCardStylePicker.create(" in settings and "chooseChatBackdrop(" not in settings
    source = (ROOT / "appearance/ChatCardStyle.java").read_text()
    picker = (ROOT / "appearance/ChatCardStylePicker.java").read_text()
    picker = re.sub(r"^(?:package|import) .*?;\n", "", picker, flags=re.M).replace("public final class ChatCardStylePicker", "static final class ChatCardStylePicker")
    assert "new DialogCell(null, context" in picker and "prioritizeContentScrollingWhenOverflowing()" in picker
    cell = (ROOT.parent.parent / "org/telegram/ui/Cells/DialogCell.java").read_text()
    assert "if (cardStylePreview == null) SharedLocalPremium.loadNameDecoration" in cell
    assert "if (!invalidate && cardStylePreview == null)" in cell
    assert "Synthetic editor samples have no real peer/story identity" in cell
    assert "cell.setDialog(example)" in picker and "dispatchTouchEvent(MotionEvent event) { return false; }" in picker
    constants = "\n".join(line for line in source.splitlines() if re.search(
        r"(?:private|public) static final (?:String|float|int) (?:PREF_KEY|BACKDROP|DENSITY|RADIUS|BIG_RADIUS|SMALL_RADIUS|GAP_DP)", line))
    methods = "\n".join(java_block(source, method) for method in (
        "public record Options(", "private static int validPreset(", "public static float gapDp(",
        "public static float outerRadiusDp(", "public static float innerRadiusDp(", "public static boolean enabled()",
        "private static boolean storedEnabled(", "private static int readPreset(", "public static int getDensityPreset(",
        "public static int getRadiusPreset(", "public static Options options(", "public static void applyOptions(",
        "public static int getBackdropPreset(", "public static int backdropColor(Theme.ResourcesProvider provider, int preset)",
        "public static void applyMargins(View view, boolean cards, int density)",
        "public static int cardColor(Theme.ResourcesProvider resourcesProvider, int preset)", "private static int cardColorFromResolvedColors(",
    )).replace("app.exteraless.features.BuiltInFeatures", "BuiltInFeatures").replace("app.exteraless.player.PlayerColors", "PlayerColors").replace("android.graphics.Color", "Color")
    test = tmp_path / "CardPickerProbe.java"
    test.write_text(r'''
import java.util.*;
import java.util.function.*;
class CardPickerProbe {
    static int dp(float x){return (int)Math.ceil(x);} static String tr(String ru,String en){return ru;}
    static class Color {static int WHITE=0xffffffff,BLACK=0xff000000;}
    static class ColorUtils {
        static int blendARGB(int a,int b,float f){int r=0xff000000;for(int i=0;i<24;i+=8)r|=(int)(((a>>i)&255)*(1-f)+((b>>i)&255)*f)<<i;return r;}
        static double calculateLuminance(int a){return (((a>>16)&255)*.2126+((a>>8)&255)*.7152+(a&255)*.0722)/255;}
    }
    static class Theme {
        static class ResourcesProvider {boolean dark;}
        static final int key_windowBackgroundWhite=1,key_windowBackgroundWhiteBlackText=2;
        static int getColor(int k, ResourcesProvider p){return (k==1)==p.dark?0xff393939:0xffe6e6e6;}
    }
    static class PlayerColors {int primaryContainer=0xff6633ff;static PlayerColors fromTheme(Theme.ResourcesProvider p){return new PlayerColors();}}
    static class BuiltInFeatures {static boolean redesignsEnabled(){return true;}}
    static class ChatHeaderUiHelper {static int getInputEdgeMargin(){return 10;}}
    static class AndroidUtilities {static int dp(float x){return CardPickerProbe.dp(x);} static void runOnUIThread(Runnable r){r.run();}}
    static class MessagesController {static Prefs prefs=new Prefs();static Prefs getGlobalMainSettings(){return prefs;}}
    static class Prefs {
        final Map<String,Object> data=new HashMap<>();int writes;
        boolean getBoolean(String k,boolean fallback){return (Boolean)data.getOrDefault(k,fallback);}
        int getInt(String k,int fallback){return (Integer)data.getOrDefault(k,fallback);}
        Edit edit(){return new Edit();}
        class Edit {
            Map<String,Object> staged=new HashMap<>();
            Edit putBoolean(String k,boolean v){staged.put(k,v);return this;}
            Edit putInt(String k,int v){staged.put(k,v);return this;}
            void apply(){writes++;data.putAll(staged);}
        }
    }
    static class ChatCardStyle {
        static Boolean enabled;static int backdropPreset=-1;
        CONSTANTS
        METHODS
    }
    static class Config {int screenWidthDp=400;float fontScale=1f;}
    static class Resources {Config getConfiguration(){return new Config();}}
    static class Context {Resources getResources(){return new Resources();}}
    static class Activity extends Context{}
    static class Dialog {}
    static class MotionEvent {}
    static class Gravity {static int CENTER;}
    static class LocaleController {static boolean isRTL;static String getString(int n){return "Sample "+n;}}
    static class UserConfig {static int selectedAccount;}
    static class R {static class string {static int Cancel,ApplyTheme,ThemePreviewDialog1,ThemePreviewDialog2,ThemePreviewDialog3,ThemePreviewDialogMessage1,ThemePreviewDialogMessage2,ThemePreviewDialogMessage3;}}
    static class View {
        static final int LAYOUT_DIRECTION_RTL=1,LAYOUT_DIRECTION_LTR=0,IMPORTANT_FOR_ACCESSIBILITY_YES=1,IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS=4;
        ViewGroup.LayoutParams lp; boolean enabled=true,selected; int color; Consumer<View> tap;
        void setLayoutParams(ViewGroup.LayoutParams v){lp=v;}ViewGroup.LayoutParams getLayoutParams(){return lp;}
        void setPadding(int a,int b,int c,int d){}void setPaddingRelative(int a,int b,int c,int d){}
        void setLayoutDirection(int x){}void setContentDescription(CharSequence x){}void setImportantForAccessibility(int x){}
        void setBackground(int fill){color=fill;}void setFocusable(boolean b){}void setSelected(boolean b){selected=b;}
        void setEnabled(boolean b){enabled=b;}void setAlpha(float x){}void setOnClickListener(Consumer<View> c){tap=c;}
        void setClipToOutline(boolean b){}void click(){if(enabled&&tap!=null)tap.accept(this);}boolean dispatchTouchEvent(MotionEvent e){return false;}
    }
    static class ViewGroup extends View {
        static class LayoutParams {LayoutParams(int w,int h){}}
        static class MarginLayoutParams extends LayoutParams {int leftMargin,rightMargin,topMargin,bottomMargin;MarginLayoutParams(int w,int h){super(w,h);}void setMargins(int l,int t,int r,int b){leftMargin=l;topMargin=t;rightMargin=r;bottomMargin=b;}}
    }
    static class LinearLayout extends ViewGroup {
        static final int VERTICAL=1,HORIZONTAL=0;List<View> children=new ArrayList<>();LinearLayout(Context c){}void setOrientation(int n){}
        static class LayoutParams extends ViewGroup.MarginLayoutParams {LayoutParams(int w,int h){super(w,h);}LayoutParams(int w,int h,float weight){super(w,h);}void setMarginStart(int x){}}
        void addView(View v,LayoutParams p){children.add(v);v.setLayoutParams(p);}
    }
    static class TextView extends View {void setGravity(int n){}void setMinHeight(int n){}void setTextColor(int n){}}
    static class ExpressiveStyle {
        int primary=0xff334466,text=0xff000000,secondary=0xff555555,surface=0xffdddddd;
        ExpressiveStyle(Theme.ResourcesProvider p){}static TextView label(Context c,CharSequence v,int size,int color,boolean bold){return new TextView();}
        static int mix(int a,int b,float f){return ColorUtils.blendARGB(a,b,f);}static int ink(int c){return Color.BLACK;}
        static int shape(int c,int a,int b){return c;}static int ripple(int c,int f){return c;}
        static LinearLayout.LayoutParams row(int w,int h,float weight,int top){return new LinearLayout.LayoutParams(w,h,weight);}
    }
    static class PressMorph {
        static class Surface {static int flat(View v,int fill,int ink,int rest,int pressed){return fill;}}
    }
    static class ExpressiveActionSheet extends Dialog {
        List<View> content=new ArrayList<>();Runnable apply;boolean handled;
        ExpressiveActionSheet(Context c,Theme.ResourcesProvider p,String t){}void prioritizeContentScrollingWhenOverflowing(){}void addSubtitle(String s){}
        void addContentView(View v){content.add(v);}void addConfirmationButtons(CharSequence c,CharSequence p,boolean b,Runnable r){apply=r;}
        void cancel(){handled=true;}void confirm(){if(!handled){handled=true;apply.run();}}
    }
    static class DialogCell extends View {
        static class CustomDialog {int id,date,unread_count;String name,message;boolean pinned,muted;}
        CustomDialog sample;ChatCardStyle.Options options;boolean first,last,useSeparator;
        DialogCell(Object f,Context c,boolean x,boolean y,int account,Theme.ResourcesProvider p){}
        void setDialog(CustomDialog d){sample=d;}void setChatCardPreview(ChatCardStyle.Options o){options=o;ChatCardStyle.applyMargins(this,o.enabled(),o.density());}
        void setCardPosition(boolean a,boolean b){first=a;last=b;}
    }
    PICKER
    static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
    public static void main(String[] args){
        Activity context=new Activity();Theme.ResourcesProvider p=new Theme.ResourcesProvider();Prefs prefs=MessagesController.prefs;
        ChatCardStyle.Options original=ChatCardStyle.options();int[] callbacks={0};
        check(original.enabled()&&original.backdrop()==0&&original.density()==1&&original.radius()==1,"default changed");
        for(boolean dark:new boolean[]{false,true}){
            p.dark=dark;int writes=prefs.writes;
            ExpressiveActionSheet sheet=(ExpressiveActionSheet)ChatCardStylePicker.create(context,p,()->callbacks[0]++);
            var preview=(ChatCardStylePicker.Preview)sheet.content.get(0);
            var style=(ChatCardStylePicker.ChoiceGroup)sheet.content.get(1);
            var density=(ChatCardStylePicker.ChoiceGroup)sheet.content.get(2);
            var radius=(ChatCardStylePicker.ChoiceGroup)sheet.content.get(3);
            var background=(ChatCardStylePicker.ChoiceGroup)sheet.content.get(4);
            check(preview.cells.length==3&&preview.cells[0].sample.pinned&&preview.cells[2].sample.muted,"not native samples");
            int[] gaps=new int[3];
            for(int i=0;i<3;i++){
                density.buttons[i].click();radius.buttons[i].click();
                gaps[i]=((ViewGroup.MarginLayoutParams)preview.cells[0].getLayoutParams()).topMargin;
                check(preview.cells[0].options.density()==i&&preview.cells[0].options.radius()==i,"draft preview mismatch");
            }
            check(gaps[0]<gaps[1]&&gaps[1]<gaps[2],"density must change actual row spacing");
            for(int i=0;i<4;i++){background.buttons[i].click();check(preview.color==ChatCardStyle.backdropColor(p,i),"preview backdrop divergence");}
            style.buttons[1].click();check(!preview.cells[0].options.enabled()&&preview.cells[0].options.backdrop()==3&&preview.color==ChatCardStyle.backdropColor(p,0),"classic preserves choices");
            style.buttons[0].click();check(preview.cells[0].options.density()==2&&preview.cells[0].options.radius()==2,"turning cards back on reset choices");
            check(prefs.writes==writes&&ChatCardStyle.options().equals(original),"draft mutated live settings");
            sheet.cancel();sheet.confirm();check(prefs.writes==writes&&callbacks[0]==0,"cancel wrote preferences");
        }
        ExpressiveActionSheet sheet=(ExpressiveActionSheet)ChatCardStylePicker.create(context,p,()->callbacks[0]++);
        ((ChatCardStylePicker.ChoiceGroup)sheet.content.get(2)).buttons[0].click();
        ((ChatCardStylePicker.ChoiceGroup)sheet.content.get(3)).buttons[2].click();
        ((ChatCardStylePicker.ChoiceGroup)sheet.content.get(4)).buttons[3].click();
        sheet.confirm();sheet.confirm();
        check(prefs.writes==1&&callbacks[0]==1&&ChatCardStyle.options().equals(new ChatCardStyle.Options(true,3,0,2)),"apply not atomic or exactly once");
        check(ChatCardStyle.outerRadiusDp(1)==28&&ChatCardStyle.innerRadiusDp(1)==10&&ChatCardStyle.gapDp(1)==1.5f,"original geometry changed");
        check(ChatCardStyle.outerRadiusDp(0)<ChatCardStyle.outerRadiusDp(1)&&ChatCardStyle.outerRadiusDp(1)<ChatCardStyle.outerRadiusDp(2),"radius choices inert");
        check(new ChatCardStyle.Options(true,99,99,-2).equals(new ChatCardStyle.Options(true,3,1,1)),"invalid values not normalized");
    }
}
'''.replace("PICKER", picker).replace("METHODS", methods).replace("CONSTANTS", constants))
    subprocess.run(["java", str(test)], check=True, timeout=30)


class ChatBackdropPickerTest(unittest.TestCase):
    def test_plugin_menu(self):
        _plugins_overflow_does_not_offer_bundled_hide_via_bot()

    @unittest.skipUnless(shutil.which("java"), "Java required")
    def test_picker(self):
        with tempfile.TemporaryDirectory() as folder:
            _settings_entry_preserves_choice_and_cancel(Path(folder))
