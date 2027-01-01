"""Exercise the Java preset catalog against the production dock schema and palette."""
from pathlib import Path
import re
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/app/exteraless/appearance'
PACKAGE = 'app.exteraless.appearance'


def test_dock_preset_catalog_exists():
    assert (ROOT / 'NativeDockPresets.java').is_file(), 'Native dock preset catalog is missing'


@pytest.fixture(scope='module')
def compiled_presets(tmp_path_factory):
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    build = tmp_path_factory.mktemp('native-dock-presets')
    production = ROOT / 'NativeDockPresets.java'
    if not production.is_file():
        pytest.skip('Tested separately: production catalog not present')
    config = (ROOT / 'FloatingDockConfig.java').read_text()
    state = (ROOT / 'NativeDockStudioState.java').read_text()
    style = (ROOT / 'FloatingDockStyle.java').read_text()
    header = (ROOT / 'ChatHeaderUiHelper.java').read_text()
    # Use the actual schema, sanitizer, and change projection. Only Android preferences,
    # notifications and undo persistence are replaced by an in-memory commit sink.
    schema = config[config.index('    public static final class Button {'):
                    config.index('    // ---------------------------------------------------------------- язык')]
    helpers = '\n'.join(java_block(config, name) for name in (
        'public static Object defaultValue(String key)', 'public static boolean has(String key)',
        'public static int[] limits(String key)', 'private static String limitLabel(String s)',
        'public static int toInt(Object value, int def)', 'public static boolean toBool(Object value, boolean def)',
        'public static List<String> normalizeKeys(List<String> keys)', 'public static List<String> splitKeys(String raw)',
        'private static List<String> orderedKeys(', 'private static List<String> withSearchPlacement(',
        'public static List<String> enabledKeys()', 'static void reconcileButtonGroup(', 'public static String join(List<String> keys)',
        'public static Integer parseHex(String s)', 'public static Map<String, Object> clean(Map<String, Object> values)',
        'private static boolean labelKey(String key)', 'private static boolean appearanceKey(String key)',
        'public static Map<String, Object> merged(Map<String, Object> values)',
        'private static Map<String, Object> changesFor(Map<String, Object> values)',
        'public static void apply(Map<String, Object> values)',
        'static boolean applyWithHistory(Map<String, Object> values)',
    ))
    fixture = '''package app.exteraless.appearance;
import java.util.*;
import java.util.regex.Pattern;
import java.util.function.Predicate;
public final class FloatingDockConfig {
    SCHEMA
    static final Pattern HEX = Pattern.compile("[0-9a-f]{6}|[0-9a-f]{8}");
    static Map<String,Object> live = new LinkedHashMap<>(DEFAULTS);
    static int commits;
    static boolean ru;
    public static String tr(String ru, String en){ return FloatingDockConfig.ru ? ru : en; }
    public static boolean bool(String k){ return (Boolean)read(k); }
    public static int num(String k){ return (Integer)read(k); }
    public static String str(String k){ return (String)read(k); }
    private static Object read(String k){ return live.get(k); }
    public static Map<String,Object> snapshot(boolean appearanceOnly){return new LinkedHashMap<>(live);}
    private static boolean commit(Map<String,Object> values,NativeDockStudioState.History history){
        commits++;live.putAll(values);return true;
    }
    HELPERS
}
class NativeDockStudioState {
    static final Object LOCK=new Object();
    static class History {}
    TRUNCATE
}
class FloatingDockIcons {
    ICONS
    static final Object[] SEARCH_SHAPES = new Object[16];
}
'''.replace('SCHEMA', schema).replace('HELPERS', helpers).replace(
        'TRUNCATE', java_block(state, 'static String truncate(String value, int count)')).replace('ICONS', '\n'.join(
        f'    static final String {name}="";' for name in
        sorted(set(re.findall(r'FloatingDockIcons\.(ICON_\w+)', schema)))))
    (build / 'FloatingDockConfig.java').write_text(fixture)
    shutil.copyfile(production, build / production.name)
    shutil.copyfile(ROOT / 'FloatingDockCatalog.java', build / 'FloatingDockCatalog.java')
    # The real native palette calculation, with deterministic theme resources.
    methods = '\n'.join(java_block(header, name) for name in (
        'public static int getHeaderButtonFillColor(Theme.ResourcesProvider provider, int style)',
        'public static int getHeaderButtonIconColor(Theme.ResourcesProvider provider, int style)',
        'public static int getHeaderPositiveFillColor(Theme.ResourcesProvider provider, int style)',
        'public static int getHeaderPositiveIconColor(Theme.ResourcesProvider provider, int style)',
        'public static int getButtonFillColor(org.telegram.ui.ActionBar.Theme.ResourcesProvider provider)',
        'public static int getButtonIconColor(org.telegram.ui.ActionBar.Theme.ResourcesProvider provider)',
    ))
    convert = lambda s: s.replace('androidx.core.graphics.ColorUtils', 'ColorUtils').replace('org.telegram.ui.ActionBar.Theme', 'Theme').replace('app.exteraless.settingslist.ExpressiveStyle', 'ExpressiveStyle')
    probe = '''package app.exteraless.appearance;
import java.util.*;
class NativeDockPresetProbe {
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
    COLORS_CLASS
    COLOR_OPS
    static void check(boolean b,String message){if(!b)throw new AssertionError(message);}
    static int n(Map<String,Object> values,String key){return (Integer)values.get(key);}
    static void immutable(Runnable mutation){
        try{mutation.run();}catch(UnsupportedOperationException ok){return;}
        throw new AssertionError("Expected immutable catalog");
    }
    static void catalog(){
        List<NativeDockPresets.Preset> presets=NativeDockPresets.ALL;
        check(presets.size()>=10,"Need distinct new presets, not just one or two new colors");
        Set<String> ids=new HashSet<>(),ru=new HashSet<>(),en=new HashSet<>(),shapes=new HashSet<>();
        Set<Integer> indicators=new HashSet<>();
        Set<String> controls=Set.of("width_dp","height_dp","elevation","bar_color","accent_color","tint",
            "bar_color_end","bar_gradient","bar_radius","indicator_radius","bar_opacity","border_width",
            "border_color","indicator_color","inactive_color","auto_contrast","indicator_style","indicator_inset",
            "indicator_weight","indicator_opacity","indicator_length","icon_scale","icon_lift","label_weight",
            "label_font","label_tracking","label_gap","bar_padding","button_gap","style_preset");
        for(var preset:presets){
            String id=preset.id;
            check(id.matches("[a-z][a-z0-9_]*")&&ids.add(id),"Duplicate/unstable id "+id);
            check(!preset.ru.isBlank()&&ru.add(preset.ru)&&!preset.en.isBlank()&&en.add(preset.en),"Missing localized titles "+id);
            check(!preset.descriptionRu.isBlank()&&!preset.descriptionEn.isBlank(),"Missing localized descriptions "+id);
            check(NativeDockPresets.find(id)==preset,"Lookup failed "+id);
            Map<String,Object> v=preset.values;
            check(v.keySet().equals(controls),"Different controlled keys (or reset an unrelated preference) "+id);
            check(FloatingDockConfig.clean(v).equals(v),"Invalid/unknown values in "+id);
            check(v.entrySet().stream().allMatch(e->FloatingDockConfig.defaultValue(e.getKey()).getClass()==e.getValue().getClass()),"Type mismatch "+id);
            check(n(v,"style_preset")==0,"Existing wire indices must not be changed");
            check(n(v,"bar_opacity")==100 && Boolean.TRUE.equals(v.get("auto_contrast")),"Unsafe contrast guard "+id);
            for(String color:List.of("bar_color","bar_color_end","border_color","accent_color","indicator_color","inactive_color"))
                check(v.get(color).equals(""),"Theme-independent override "+color+" in "+id);
            int mode=n(v,"indicator_style"),height=n(v,"height_dp"),inset=n(v,"indicator_inset"),scale=n(v,"icon_scale");
            int lift=n(v,"icon_lift"),weight=n(v,"indicator_weight");
            float icon=32*scale/100f; // maximum existing user-sized icon, do not overwrite it
            int interior=height-2*inset;
            check(n(v,"width_dp")>=300&&n(v,"width_dp")<=400&&height>=56&&height<=76,"Non-adaptive requested geometry "+id);
            check(n(v,"bar_padding")<=8&&n(v,"button_gap")<=4,"Too much wasted space on compact widths "+id);
            check(interior>=icon+2*lift+2,"Icon clips vertically "+id);
            if(mode==1)check(interior>=icon+2*lift+2*weight && 40>=icon+2*weight,"Outline obstructs icon "+id);
            if(mode==2||mode==3)check(height-inset-(mode==3?weight*2:weight)>=height/2f-lift+icon/2+1,"Bottom marker overlaps icon "+id);
            if(mode==4)check(inset+weight<=height/2f-lift-icon/2-1,"Top marker overlaps icon "+id);
            if(mode==5)check(weight<=20f-icon/2,"Side marker obstructs icon "+id);
            if(mode!=0)check(n(v,"indicator_opacity")==100,"Faded selection marker "+id);
            // Difference in geometries only; color, name, elevation are deliberately excluded.
            String geometry=List.of("width_dp","height_dp","bar_radius","indicator_radius","indicator_style",
                "indicator_inset","indicator_weight","indicator_length","bar_padding","button_gap").stream().map(k->v.get(k).toString()).reduce("",(a,b)->a+","+b);
            check(shapes.add(geometry),"Repeated geometry "+id);
            indicators.add(mode);
            immutable(()->v.put("height_dp",12));
            FloatingDockConfig.ru=true;check(preset.title().equals(preset.ru)&&preset.description().equals(preset.descriptionRu),"Russian resource");
            FloatingDockConfig.ru=false;check(preset.title().equals(preset.en)&&preset.description().equals(preset.descriptionEn),"English resource");
        }
        check(indicators.equals(Set.of(0,1,2,3,4,5)),"Not using all genuine indicator treatments");
        check(NativeDockPresets.find(null)==null&&NativeDockPresets.find("unknown")==null,"Unknown preset");
        immutable(()->presets.clear());
    }
    static void state(){
        var controlled=NativeDockPresets.ALL.get(0).values.keySet();
        FloatingDockConfig.live.putAll(Map.ofEntries(Map.entry("order","saved,profile,chats"),Map.entry("btn_saved",true),
            Map.entry("animations",false),Map.entry("animate_search",false),Map.entry("animation_curve",4),
            Map.entry("animation_ms",777),Map.entry("haptic",true),Map.entry("long_press",3),
            Map.entry("search_placement",2),Map.entry("search_shape",2),Map.entry("search_background","#123456"),
            Map.entry("search_size",60),Map.entry("label_chats","Custom"),Map.entry("show_labels",false),
            Map.entry("icon_active_profile",2),Map.entry("button_color_chats","#126C7D"),Map.entry("icon_size",32),
            Map.entry("label_size",16),Map.entry("show_badges",false),Map.entry("badge_style",1),
            Map.entry("bottom_offset",27),Map.entry("label_max_width",170),Map.entry("style_preset",3),
            Map.entry("bar_color","#123456"),Map.entry("bar_gradient",3),Map.entry("indicator_length",63)));
        Map<String,Object> before=FloatingDockConfig.snapshot(false);
        int commits=FloatingDockConfig.commits;
        for(var preset:NativeDockPresets.ALL){
            Map<String,Object> previous=FloatingDockConfig.snapshot(false);
            Map<String,Object> preview=preset.preview();
            check(FloatingDockConfig.live.equals(previous)&&FloatingDockConfig.commits==commits,"Preview persisted values "+preset.id);
            check(preset.matches(preview),"Preview not equal to style "+preset.id);
            check(!preset.matches(Map.of())&&!preset.matches(null),"Absent config matches "+preset.id);
            for(var entry:before.entrySet())if(!controlled.contains(entry.getKey()))
                check(preview.get(entry.getKey()).equals(entry.getValue()),"Lost user preference in preview: "+entry.getKey());
            preset.apply(); commits++;
            check(FloatingDockConfig.commits==commits&&FloatingDockConfig.live.equals(preview),"Partial application or multiple writes "+preset.id);
            check(preset.matches(FloatingDockConfig.live),"Applied preset not recognized "+preset.id);
            for(var entry:before.entrySet())if(!controlled.contains(entry.getKey()))
                check(FloatingDockConfig.live.get(entry.getKey()).equals(entry.getValue()),"Lost user preference on apply: "+entry.getKey());
            for(var other:NativeDockPresets.ALL)if(other!=preset)check(!other.matches(FloatingDockConfig.live),"Ambiguous style identification");
        }
    }
    static void palette(){
        Theme.ResourcesProvider p=new Theme.ResourcesProvider();
        int[][] themes={
            {0xff121215,0xffeeeeee,0xffb5caff,0xffb5caff,0xff404040,0xff999999,0xffa0b8ff,0xff000000,0xff292b36,0xffb1b8c5,0xffc7b5ee},
            {0xfffafafa,0xff111111,0xff315577,0xff315577,0xffbad2dd,0xff333333,0xff338ab2,0xffffffff,0xfff0e5e0,0xff515151,0xff356250},
            {0xfff4e3cc,0xff2e1728,0xffa56b36,0xffa56b36,0xfffad4bb,0xff634c36,0xffd68622,0xff101010,0xfff5dae7,0x990c0611,0xffb688aa},
            {0xff000000,0xffe6e1e5,0xffd0bcff,0xffd0bcff,0xff4f378b,0xffc5bfc9,0xffd0bcff,0xff141218,0xff08080b,0xffcac4d0,0xffd0bcff},
            {0xfff8fcf0,0xff19251b,0xff316a45,0xff316a45,0xffa6ddb6,0xff314c3b,0xff316a45,0xffffffff,0xffdbe8d6,0xff2b5536,0xff496837},
        };
        for(var preset:NativeDockPresets.ALL)for(int[] theme:themes)for(int style:new int[]{0,1,2}){
            preset.apply();p.colors=theme;Theme.dark=lum(theme[0])<128;ChatHeaderUiHelper.style=style;
            Colors colors=compute(p);
            double fill=FloatingDockConfig.num("indicator_style")==0?FloatingDockConfig.num("indicator_opacity")/100f:0f;
            for(int step=0;step<=16;step++){
                int surface=mix(colors.bar,colors.barEnd,step/16f);
                int selectedSurface=mix(surface,colors.indicator,(float)fill);
                check(contrast(colors.unsel,surface)>=4.5,"Inactive text contrast: "+preset.id);
                check(contrast(colors.sel,selectedSurface)>=4.5,"Active text contrast: "+preset.id);
            }
        }
    }
    public static void main(String[] args){
        switch(args[0]){case "catalog"->catalog();case "state"->state();case "palette"->palette();default->throw new AssertionError();}
    }
}
'''.replace('HEADER_METHODS', convert(methods)).replace('COLORS_CLASS', java_block(style, 'public static final class Colors')).replace('COLOR_OPS', convert(style[style.index('    private static int r('):style.index('    // ---------------------------------------------------------------- фоны')]))
    (build / 'NativeDockPresetProbe.java').write_text(probe)
    subprocess.run(['javac', '-encoding', 'UTF-8', '-d', str(build), *map(str, build.glob('*.java'))], check=True, timeout=60)
    return build


@pytest.mark.parametrize('case', ['catalog', 'state', 'palette'])
def test_native_dock_presets(compiled_presets, case):
    subprocess.run(['java', '-cp', str(compiled_presets), PACKAGE + '.NativeDockPresetProbe', case], check=True, timeout=30)
