"""Actual dock palette uses the current header roles; explicit style preferences still win."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/appearance"


def test_live_dock_and_read_only_studio_share_palette():
    style = (ROOT / "FloatingDockStyle.java").read_text()
    view = (ROOT / "FloatingDockView.java").read_text()
    editor = (ROOT / "FloatingDockEditor.java").read_text()
    studio = (ROOT / "FloatingDockStudio.java").read_text()
    palette = java_block(studio, "public static String paletteJson(String values)")
    assert "FloatingDockConfig.renderPreview(draft" in palette
    assert "FloatingDockStyle.compute(null)" in palette
    assert "FloatingDockConfig.apply(" not in palette
    assert "FloatingDockStyle.compute(resourcesProvider)" in view
    assert "FloatingDockStyle.compute(rp)" in editor
    block = java_block(style, "public static GradientDrawable barBackground(Colors colors)")
    assert '"bar_opacity"' in block and '"bar_gradient"' in block and '"border_width"' in block
    assert "key_glass_tabSelectedText" in style  # explicit accent modes retain their semantic fallback


@pytest.mark.skipif(not shutil.which("java"), reason="Java required")
def test_actual_palette_for_header_styles_and_custom_overrides(tmp_path):
    source = (ROOT / "FloatingDockStyle.java").read_text()
    header = (ROOT / "ChatHeaderUiHelper.java").read_text()
    color_ops = source[source.index("    private static int r("):source.index("    // ---------------------------------------------------------------- фоны")]
    header_methods = "\n".join(java_block(header, name) for name in (
        "public static int getHeaderButtonFillColor(Theme.ResourcesProvider provider, int style)",
        "public static int getHeaderButtonIconColor(Theme.ResourcesProvider provider, int style)",
        "public static int getHeaderPositiveFillColor(Theme.ResourcesProvider provider, int style)",
        "public static int getHeaderPositiveIconColor(Theme.ResourcesProvider provider, int style)",
        "public static int getButtonFillColor(org.telegram.ui.ActionBar.Theme.ResourcesProvider provider)",
        "public static int getButtonIconColor(org.telegram.ui.ActionBar.Theme.ResourcesProvider provider)",
    ))
    convert = lambda s: s.replace("androidx.core.graphics.ColorUtils", "ColorUtils").replace("org.telegram.ui.ActionBar.Theme","Theme").replace("app.exteraless.settingslist.ExpressiveStyle","ExpressiveStyle")
    probe = tmp_path / "DockPaletteProbe.java"
    probe.write_text("""import java.util.*;
class DockPaletteProbe {
    static class Theme {
        static final int key_windowBackgroundWhite=0,key_windowBackgroundWhiteBlackText=1,key_windowBackgroundWhiteBlueText=2,
                         key_glass_tabSelectedText=3,key_glass_tabSelected=4,key_glass_tabUnselected=5,
                         key_chats_unreadCounter=6,key_chats_unreadCounterText=7,key_chat_messagePanelBackground=8,
                         key_chat_messagePanelIcons=9,key_featuredStickers_addButton=10;
        static boolean dark;
        static class ResourcesProvider {int[] colors;}
        static int getColor(int key,ResourcesProvider p){return p.colors[key];}
        static boolean isCurrentThemeDark(){return dark;}
    }
    static class ColorUtils {
        static int blendARGB(int a,int b,float f){return mix(a,b,f);}
        static double calculateContrast(int a,int b){return contrast(compositeColors(a,b),b);}
        static int compositeColors(int a,int b){return mix(b,a,(a>>>24)/255f);}
    }
    static class ExpressiveStyle {
        static int ink(int color){return contrast(0xff211812,color)>=4.5?0xff211812:contrast(0xffffffff,color)>=4.5?0xffffffff:0xff000000;}
    }
    static class ChatHeaderUiHelper {
        static int style;
        static int getHeaderStyle(){return style;}
        HEADER_METHODS
    }
    static class FloatingDockConfig {
        static Map<String,String> colors=new HashMap<>();
        static Map<String,Integer> numbers=new HashMap<>();
        static boolean auto=true;
        static String str(String key){return colors.getOrDefault(key,"");}
        static Integer parseHex(String s){return s.isEmpty()?null:0xff000000|Integer.parseInt(s.substring(1),16);}
        static int num(String key){return numbers.getOrDefault(key,key.equals("indicator_opacity")?100:0);}
        static boolean bool(String key){return auto;}
        static void reset(){colors.clear();numbers.clear();auto=true;}
    }
    COLORS_CLASS
    COLOR_OPS
    SEARCH_PALETTE
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args) {
        Theme.ResourcesProvider p=new Theme.ResourcesProvider();
        // Page and header surfaces intentionally differ; theme accents vary.
        int[][] themes={
            {0xff121215,0xffeeeeee,0xffb5caff,0xffb5caff,0xff404040,0xff999999,0xffa0b8ff,0xff000000,0xff292b36,0xffb1b8c5,0xffc7b5ee},
            {0xfffafafa,0xff111111,0xff315577,0xff315577,0xffbad2dd,0xff333333,0xff338ab2,0xffffffff,0xfff0e5e0,0xff515151,0xff356250},
            {0xfff4e3cc,0xff2e1728,0xffa56b36,0xffa56b36,0xfffad4bb,0xff634c36,0xffd68622,0xff101010,0xfff5dae7,0x990c0611,0xffb688aa},
        };
        for(int[] theme:themes)for(int style:new int[]{0,1,2}){
            p.colors=theme;Theme.dark=lum(theme[0])<128;ChatHeaderUiHelper.style=style;
            FloatingDockConfig.reset();
            int header=ChatHeaderUiHelper.getHeaderButtonFillColor(p,style);
            int headerInk=ColorUtils.compositeColors(ChatHeaderUiHelper.getHeaderButtonIconColor(p,style),header);
            int positive=ChatHeaderUiHelper.getHeaderPositiveFillColor(p,style);
            FloatingDockConfig.auto=false;
            Colors c=compute(p);
            check(c.bar==header && c.barEnd==header && c.unsel==headerInk);
            if(style==1 && positive!=header)check(c.indicator==positive);
            else check(c.indicator==mix(header,headerInk,Theme.dark?.23f:.14f));
            check(c.indicator!=c.bar && Arrays.equals(searchPalette(c),new int[]{header,headerInk}));
            FloatingDockConfig.auto=true;
            for(int opacity:new int[]{20,65,100}){
                FloatingDockConfig.numbers.put("indicator_opacity",opacity);
                c=compute(p);
                check(c.bar==header && contrast(c.unsel,header)>=4.5);
                check(contrast(c.sel,mix(header,c.indicator,opacity/100f))>=4.5);
            }
            FloatingDockConfig.numbers.put("indicator_style",1);
            c=compute(p);
            check(contrast(c.sel,c.bar)>=4.5 && c.bar==header);
            // Explicit custom values and modes remain intact if contrast adjustment is disabled.
            FloatingDockConfig.reset();FloatingDockConfig.auto=false;
            FloatingDockConfig.colors.put("bar_color","#123456");FloatingDockConfig.colors.put("accent_color","#eeccaa");
            FloatingDockConfig.colors.put("indicator_color","#ab9876");FloatingDockConfig.colors.put("inactive_color","#bbaacc");
            FloatingDockConfig.colors.put("border_color","#101010");FloatingDockConfig.colors.put("bar_color_end","#010203");
            FloatingDockConfig.numbers.put("bar_gradient",1);
            c=compute(p);
            check(c.bar==0xff123456&&c.barEnd==0xff010203&&c.sel==0xffeeccaa&&c.indicator==0xffab9876);
            check(c.unsel==0xffbbaacc && c.border==0xff101010);
            FloatingDockConfig.numbers.put("search_color_mode",1);
            check(searchPalette(c)[0]==c.sel);
            FloatingDockConfig.numbers.put("search_color_mode",2);
            FloatingDockConfig.colors.put("search_background","#223344");FloatingDockConfig.colors.put("search_icon_color","#aabbcc");
            check(Arrays.equals(searchPalette(c),new int[]{0xff223344,0xffaabbcc}));
        }
    }
}
""".replace("HEADER_METHODS", convert(header_methods))
                 .replace("COLORS_CLASS", java_block(source, "public static final class Colors"))
                 .replace("COLOR_OPS", convert(color_ops))
                 .replace("SEARCH_PALETTE", java_block(source, "public static int[] searchPalette(Colors colors)")))
    subprocess.run(["java", str(probe)], check=True, timeout=30)
