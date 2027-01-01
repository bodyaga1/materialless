"""Chat backdrop choices: actual settings entry point, preview parity and cancel."""
from pathlib import Path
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
    for action in ("MENU_SEARCH", "MENU_INFO", "MENU_EXPORT_LOGS", "MENU_CLEAR_LOGS",
                   "MENU_EXPORT_PLUGINS", "MENU_IMPORT_PLUGINS", "addSortSubmenu(other)"):
        assert action in menu
    assert "HIDE_VIA_BOT" in (ROOT / "plugins/BundledPlugins.java").read_text()
    assert "BuiltInFeatures.hideViaBot()" in (ROOT / "plugins/BundledPlugins.java").read_text()
    assert 'toggle("hideViaBot",' in (ROOT / "settings/MateriallessSettingsActivity.java").read_text()


def _settings_entry_preserves_choice_and_cancel(tmp_path):
    settings = (ROOT / "settings/MateriallessSettingsActivity.java").read_text()
    colors = (ROOT / "appearance/ChatCardStyle.java").read_text()
    assert "this::chooseChatBackdrop" in settings
    methods = "\n".join(java_block(settings, name) for name in (
        "private String[] chatBackdropNames()", "private void chooseChatBackdrop()",
    ))
    palette = "\n".join(java_block(colors, method) for method in (
        "public static int backdropColor(Theme.ResourcesProvider provider)",
        "public static int backdropColor(Theme.ResourcesProvider provider, int preset)",
        "public static int cardColor(Theme.ResourcesProvider resourcesProvider)",
        "public static int cardColor(Theme.ResourcesProvider resourcesProvider, int preset)",
        "private static int cardColorFromResolvedColors(",
    ))
    test = tmp_path / "BackdropPickerProbe.java"
    test.write_text("""import java.util.*;
class BackdropPickerProbe {
    static class Activity { Resources getResources(){ return new Resources(); } }
    static class Resources { android.graphics.drawable.Drawable getDrawable(int id){return new android.graphics.drawable.Drawable();} }
    static class android { static class graphics {
        static class Color {static int WHITE=0xffffffff,BLACK=0xff000000;}
        static class drawable { static class Drawable {
            Drawable mutate(){return this;} void setTint(int x){} void setBounds(int a,int b,int c,int d){}
        }}
    }}
    static class app { static class exteraless { static class player { static class PlayerColors {
        int primaryContainer=0xff6633ff; static PlayerColors fromTheme(Theme.ResourcesProvider p){return new PlayerColors();}
    }}}}
    static class ColorUtils {
        static int blendARGB(int a,int b,float f){
            int result=0xff000000;
            for(int i=0;i<24;i+=8)result|=(int)(((a>>i)&255)*(1-f)+((b>>i)&255)*f)<<i;
            return result;
        }
        static double calculateLuminance(int a){return (((a>>16)&255)*.2126+((a>>8)&255)*.7152+(a&255)*.0722)/255;}
    }
    static class Theme {
        static class ResourcesProvider {boolean dark;}
        static final int key_windowBackgroundWhite=1,key_windowBackgroundWhiteBlackText=2;
        static int getColor(int k, ResourcesProvider p){return (k==1)==p.dark?0xff393939:0xffe6e6e6;}
    }
    static class ChatCardStyle {
        static final int BACKDROP_THEME=0,BACKDROP_NEUTRAL=1,BACKDROP_TONAL=2,BACKDROP_CONTRAST=3;
        static int selected=2,writes;
        static boolean enabled=true;
        static int getBackdropPreset(){return selected;}
        static boolean hasCustomBackdrop(){return enabled&&selected!=0;}
        static void setBackdropPreset(int n){selected=n; writes++;}
        PALETTE
    }
    static class R {static class string {static final int Cancel=1;} static class drawable {static final int baseline_check_24=2;}}
    static class Gravity {static final int CENTER_VERTICAL=1;}
    static class AndroidUtilities {static int dp(int d){return d;}}
    static class BuiltInFeatures {static boolean expressive=true; static boolean expressiveSettings(){return expressive;}}
    static class View {
        static final int LAYOUT_DIRECTION_RTL=1,LAYOUT_DIRECTION_LTR=0,IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS=4;
        int color; boolean selected; java.util.function.Consumer<View> click;
        View(Activity context){}
        void setBackground(int fill){color=fill;} void setSelected(boolean value){selected=value;}
        void setOnClickListener(java.util.function.Consumer<View> listener){click=listener;}
        void setContentDescription(CharSequence text){}
        void setImportantForAccessibility(int v){}
        void tap(){click.accept(this);}
    }
    static class LinearLayout extends View {
        static final int HORIZONTAL=0,VERTICAL=1;
        static class LayoutParams {LayoutParams(int w,int h){} LayoutParams(int w,int h,float weight){} void setMarginEnd(int m){}}
        List<View> children=new ArrayList<>();
        LinearLayout(Activity c){super(c);}
        void setLayoutDirection(int d){} void setOrientation(int o){} void setGravity(int g){}
        void setMinimumHeight(int h){} void setPadding(int a,int b,int c,int d){}
        void setPaddingRelative(int a,int b,int c,int d){} void addView(View v,LayoutParams p){children.add(v);}
    }
    static class TextView extends View {
        TextView(Activity c){super(c);} void setCompoundDrawablesRelative(Object... d){} void setCompoundDrawablePadding(int p){}
    }
    static class ExpressiveStyle {
        int primary=1,surface=2,text=3;
        ExpressiveStyle(Theme.ResourcesProvider p){}
        static int ink(int c){return c;}
        static int mix(int a,int b,float f){return ColorUtils.blendARGB(a,b,f);}
        static int ripple(int a,int b){return a;} static int shape(int c,int t,int b){return c;}
        static TextView label(Activity c,String title,int size,int ink,boolean bold){return new TextView(c);}
        static LinearLayout.LayoutParams row(int w,int h,float weight,int top){return new LinearLayout.LayoutParams(w,h,weight);}
    }
    static class ExpressiveActionSheet {
        boolean dismissed; List<LinearLayout> rows=new ArrayList<>(); Runnable cancel;
        ExpressiveActionSheet(Activity c,Theme.ResourcesProvider p,String title){}
        void addContentView(LinearLayout r){rows.add(r);}
        boolean isDismissed(){return dismissed;} void dismiss(){dismissed=true;}
        void addCenteredChoice(String title,boolean primary,boolean textOnly,Runnable a){cancel=()->{dismiss();if(a!=null)a.run();};}
    }
    static class org {static class telegram {
        static class messenger {static class LocaleController {static boolean isRTL; static String getString(int n){return "Cancel";}}}
        static class ui {static class Components {static class AlertsCreator {
            static class Classic {java.util.function.BiConsumer<Object,Integer> cb; int selected; }
            static Classic createSingleChoiceDialog(Activity c,String[] names,String title,int selected,java.util.function.BiConsumer<Object,Integer> cb){
                Classic d=new Classic();d.cb=cb;d.selected=selected;return d;
            }
        }}}
    }}
    Activity activity=new Activity(); Object shown; int refreshes;
    Theme.ResourcesProvider provider=new Theme.ResourcesProvider();
    Activity getParentActivity(){return activity;}
    Theme.ResourcesProvider getResourceProvider(){return provider;}
    void showDialog(Object dialog){shown=dialog;}
    void updateRows(){refreshes++;}
    static class Adapter {void notifyDataSetChanged(){}}
    Adapter listAdapter=new Adapter();
    static String tr(String ru,String en){return ru;}
    METHODS
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        BackdropPickerProbe screen=new BackdropPickerProbe();
        for(boolean dark:new boolean[]{false,true}){
            screen.provider.dark=dark;
            for(int selected=0;selected<4;selected++){
                ChatCardStyle.selected=selected; int writes=ChatCardStyle.writes;
                screen.chooseChatBackdrop();
                ExpressiveActionSheet dialog=(ExpressiveActionSheet)screen.shown;
                check(dialog.rows.size()==4 && ChatCardStyle.writes==writes);
                for(int n=0;n<4;n++){
                    LinearLayout row=dialog.rows.get(n);
                    check(row.selected==(n==selected));
                    LinearLayout preview=(LinearLayout)row.children.get(0);
                    check(preview.children.size()==2);
                    // The preview uses the same palette as a real selected setting.
                    ChatCardStyle.selected=n;
                    check(preview.color==ChatCardStyle.backdropColor(screen.provider));
                    check(preview.children.get(0).color==ChatCardStyle.cardColor(screen.provider));
                }
                ChatCardStyle.selected=selected;
                dialog.cancel.run(); check(dialog.dismissed && ChatCardStyle.writes==writes && ChatCardStyle.selected==selected);
                for(int n=0;n<4;n++){
                    screen.chooseChatBackdrop(); dialog=(ExpressiveActionSheet)screen.shown;
                    int before=ChatCardStyle.writes, refresh=screen.refreshes;
                    dialog.rows.get(n).tap(); check(dialog.dismissed && ChatCardStyle.selected==n && ChatCardStyle.writes==before+1 && screen.refreshes==refresh+1);
                    dialog.rows.get((n+1)%4).tap(); check(ChatCardStyle.selected==n && ChatCardStyle.writes==before+1);
                }
            }
        }
        ChatCardStyle.selected=1; BuiltInFeatures.expressive=false;
        screen.chooseChatBackdrop();
        org.telegram.ui.Components.AlertsCreator.Classic classic=(org.telegram.ui.Components.AlertsCreator.Classic)screen.shown;
        check(classic.selected==1);classic.cb.accept(null,3);check(ChatCardStyle.selected==3);
        ChatCardStyle.enabled=false;check(ChatCardStyle.backdropColor(screen.provider)==Theme.getColor(1,screen.provider));
    }
}
""".replace("PALETTE", palette).replace("METHODS", methods))
    subprocess.run(["java", str(test)], check=True, timeout=30)

class ChatBackdropPickerTest(unittest.TestCase):
    def test_plugin_menu(self):
        _plugins_overflow_does_not_offer_bundled_hide_via_bot()

    @unittest.skipUnless(shutil.which("java"), "Java required")
    def test_picker(self):
        with tempfile.TemporaryDirectory() as folder:
            _settings_entry_preserves_choice_and_cancel(Path(folder))
