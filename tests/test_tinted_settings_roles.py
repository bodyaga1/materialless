"""Text and icon ink must follow actual generated group/error backgrounds."""
from pathlib import Path
import re
import shutil
import subprocess

import pytest
from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"


@pytest.mark.parametrize("role", ["settings", "actions"])
@pytest.mark.skipif(not shutil.which("java"), reason="Java source launcher required")
def test_tinted_rows_use_readable_ink(tmp_path, role):
    style = (JAVA / "app/exteraless/settingslist/ExpressiveStyle.java").read_text()
    palette = "\n".join(java_block(style, marker) for marker in (
        "public static int mix(", "public static int ink(",
    ))
    if "public static int readableInk(" in style:
        palette += "\n" + java_block(style, "public static int readableInk(")
    settings = java_block((JAVA / "org/telegram/ui/SettingsActivity.java").read_text(),
                          "public void updateColors()", "public static class SettingCell extends LinearLayout")
    settings = settings.replace("app.exteraless.settingslist.", "")
    sheet = (JAVA / "app/exteraless/settingslist/ExpressiveActionSheet.java").read_text()
    methods = java_block(sheet, "private void addAction(CharSequence title, int icon, int style, Runnable action, boolean defer)")
    for marker in ("private int actionFill(", "private int actionInk(", "private void refreshActionSurfaces("):
        if marker in sheet:
            methods += "\n" + java_block(sheet, marker)
    methods = methods.replace("android.graphics.drawable.", "")
    theme = (JAVA / "org/telegram/ui/ActionBar/ThemeColors.java").read_text()
    defaults = [re.search(r"defaultColors\[key_" + key + r"\] = (0x[0-9a-fA-F]+);", theme).group(1)
                for key in ("windowBackgroundWhiteGrayText", "windowBackgroundWhiteBlueText", "text_RedRegular")]
    probe = tmp_path / "TintedInkProbe.java"
    probe.write_text("""
import java.util.ArrayList;
import java.util.function.Consumer;
class TintedInkProbe {
    static final int GRAY = GRAY_DEFAULT, BLUE = BLUE_DEFAULT, RED = RED_DEFAULT;
    static int dp(int value) { return value; }
    static class Color {
        static final int BLACK=0xff000000, WHITE=0xffffffff;
    }
    static class ColorUtils {
        static double linear(int c) {
            double n=c/255.0;
            return n<=.04045?n/12.92:Math.pow((n+.055)/1.055,2.4);
        }
        static double calculateLuminance(int c) {
            return .2126*linear((c>>>16)&255)+.7152*linear((c>>>8)&255)+.0722*linear(c&255);
        }
        static double calculateContrast(int f,int b) {
            if ((b>>>24)!=255) throw new AssertionError("translucent background");
            double x=calculateLuminance(f)+.05,y=calculateLuminance(b)+.05;
            return Math.max(x,y)/Math.min(x,y);
        }
        static int blendARGB(int a,int b,float t) {
            int value=0;
            for(int i=0;i<32;i+=8)
                value|=(int)(((a>>>i)&255)*(1-t)+((b>>>i)&255)*t)<<i;
            return value;
        }
    }
    static class Theme {
        static final int key_windowBackgroundWhiteBlackText=0, key_windowBackgroundWhiteGrayText=1,
            key_windowBackgroundWhiteBlueText=2, key_text_RedRegular=3;
        static class ResourcesProvider {
            int surface, accent;
            int[] roles;
            boolean night;
            ResourcesProvider(int surface,int accent,int text,int gray,int blue,int red, boolean dark) {
                this.surface=surface;this.accent=accent;roles=new int[]{text,gray,blue,red};night=dark;
            }
            boolean isDark(){return night;}
        }
        static int getColor(int key,ResourcesProvider p){return p.roles[key];}
        static boolean isCurrentThemeDark(){return false;}
    }
    static class Drawable {
        int tint, fill, ripple;
        Drawable() {}
        Drawable(int fill){this.fill=fill;}
        Drawable mutate(){return this;}
        void setTint(int value){tint=value;}
        void setBounds(int a,int b,int c,int d){}
        void setDrawBorder(boolean b){}
    }
    static class ExpressiveStyle {
        final int surface, primary, text, secondary;
        final boolean dark;
        final int accent;
        ExpressiveStyle(Theme.ResourcesProvider provider) {
            surface=provider.surface;dark=provider.night;accent=provider.accent;
            primary=dark?0xffa4caff:0xff20518f;text=dark?0xfff0f0f0:0xff181818;
            secondary=dark?0xffb0b0b0:0xff515151;
        }
        int settingsAccent(int seed){return accent;}
        static Drawable settingsBadge(int seed,int accent){return new Drawable(accent);}
        static Drawable shape(int fill,int t,int b){return new Drawable(fill);}
        static Drawable ripple(Drawable d,int color){d.ripple=color;return d;}
        PALETTE
    }
    static class PressMorph {static class Surface {
        static Drawable grouped(View item,int fill,int ink,float pressed,float... radii){
            Drawable d=new Drawable(fill); d.ripple=ink; return d;
        }
    }}
    static class PorterDuff {enum Mode {SRC_IN}}
    static class TypedValue {static final int COMPLEX_UNIT_SP=0;}
    static class Typeface {static final Object DEFAULT_BOLD=new Object();}
    static class Gravity {static final int CENTER_VERTICAL=1,START=2;}
    static class View {
        Drawable background;
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        void setBackground(Drawable d){background=d;}
        Drawable getBackground(){return background;}
        Object getLayoutParams(){return lp;}
        void setLayoutParams(LinearLayout.LayoutParams p){lp=p;}
        void setColorFilter(int value,PorterDuff.Mode mode){}
    }
    static class TextView extends View {
        int ink;
        Drawable artwork;
        TextView(Object context){}
        void setText(CharSequence text){}
        void setTextSize(int unit,int size){}
        void setTypeface(Object face){}
        void setGravity(int g){}
        void setMinHeight(int h){}
        void setPaddingRelative(int a,int b,int c,int d){}
        void setCompoundDrawablePadding(int v){}
        void setTextColor(int c){ink=c;}
        int getCurrentTextColor(){return ink;}
        void setCompoundDrawablesRelative(Drawable first,Object a,Object b,Object c){artwork=first;}
        void setOnClickListener(Consumer<View> callback){}
    }
    static class LinearLayout {
        static class LayoutParams {
            int topMargin;
            LayoutParams(int a,int b){}
        }
        void addView(View child,LayoutParams p){child.setLayoutParams(p);}
    }
    static class LayoutHelper {
        static LinearLayout.LayoutParams createLinear(int w,int h){return new LinearLayout.LayoutParams(w,h);}
    }
    static class Setting {
        final Theme.ResourcesProvider resourcesProvider;
        final TextView titleView=new TextView(null),subtitleView=new TextView(null),valueView=new TextView(null);
        final Drawable iconBackground=new Drawable();
        final View iconView=new View(),iconLayout=new View();
        boolean hasBackground=true,expressiveMode=true,mini=false;
        int groupStyle=1,groupSurface,boundIconTop,boundIconBottom,boundIcon;
        Setting(Theme.ResourcesProvider provider){resourcesProvider=provider;}
        boolean expressiveOn(){return true;}
        boolean isClientTile(int icon){return false;}
        void applyIconColors(View a,Drawable b,int c,int d,Theme.ResourcesProvider p){}
        void applyLightGlyph(View a,Drawable b,int c,int d,Theme.ResourcesProvider p){}
        SETTINGS
    }
    static class Sheet {
        final Theme.ResourcesProvider resourcesProvider;
        final ExpressiveStyle colors;
        final ArrayList<View> actions=new ArrayList<>();
        final ArrayList<Integer> actionStyles=new ArrayList<>();
        final LinearLayout card=new LinearLayout();
        boolean confirmationHandled;
        Sheet(Theme.ResourcesProvider provider){resourcesProvider=provider;colors=new ExpressiveStyle(provider);}
        Object getContext(){return this;}
        boolean isDismissed(){return false;}
        void dismiss(){}
        int getThemedColor(int key){return Theme.getColor(key,resourcesProvider);}
        static class IconResources {Drawable getDrawable(int icon){return new Drawable();}}
        final IconResources iconResources=new IconResources();
        ACTIONS
    }
    static void readable(String label,int color,int fill) {
        double ratio=ColorUtils.calculateContrast(color|0xff000000,fill|0xff000000);
        if(ratio<4.5) throw new AssertionError(label+" contrast "+ratio);
    }
    public static void main(String[] args) {
        Theme.ResourcesProvider[] themes={
            // Representative light and dark generated palettes, with stock and custom text roles.
            new Theme.ResourcesProvider(0xffe6ebf1,0xff98c3f1,0xff181818,GRAY,BLUE,RED,false),
            new Theme.ResourcesProvider(0xffe6ebf1,0xff98c3f1,0xff101010,0xff333333,0xff143c64,0xff501010,false),
            new Theme.ResourcesProvider(0xff28221b,0xffebe097,0xffeeeeee,0xff999999,0xff99bbcc,0xffcc5555,true)
        };
        for(Theme.ResourcesProvider provider:themes) {
            if(args[0].equals("settings")) {
                Setting v=new Setting(provider);v.updateColors();
                for(int i=0;i<3;i++) {
                    int color=new TextView[]{v.titleView,v.subtitleView,v.valueView}[i].ink;
                    readable("setting "+i,color,v.groupSurface);
                    if(ColorUtils.calculateContrast(provider.roles[i],v.groupSurface|0xff000000)>=4.5
                            &&color!=provider.roles[i]) throw new AssertionError("safe theme role changed");
                }
                v.groupStyle=0;v.updateColors();
                if(v.titleView.ink!=provider.roles[0]||v.subtitleView.ink!=provider.roles[1]||v.valueView.ink!=provider.roles[2])
                    throw new AssertionError("plain settings role changed");
            } else {
                Sheet s=new Sheet(provider);
                s.addAction("Delete",1,1,()->{},false);s.addAction("Cancel",1,0,()->{},false);
                TextView red=(TextView)s.actions.get(0);
                readable("destructive",red.ink,red.background.fill);
                if(red.ink!=red.artwork.tint||red.ink!=red.background.ripple)
                    throw new AssertionError("inconsistent action text/icon/ripple");
                if(ColorUtils.calculateContrast(provider.roles[3],red.background.fill|0xff000000)>=4.5
                        &&red.ink!=provider.roles[3]) throw new AssertionError("safe destructive color changed");
            }
        }
    }
}
""".replace("GRAY_DEFAULT", defaults[0]).replace("BLUE_DEFAULT", defaults[1]).replace("RED_DEFAULT", defaults[2])
          .replace("PALETTE", palette).replace("SETTINGS", settings).replace("ACTIONS", methods))
    subprocess.run(["java", str(probe), role], check=True, timeout=30)
