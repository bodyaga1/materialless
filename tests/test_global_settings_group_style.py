"""Main settings section palettes follow live grouping and preserve row identity."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'


def test_shared_settings_palette_is_bound_and_recycled_safely():
    src = (JAVA / 'org/telegram/ui/SettingsActivity.java').read_text()
    cell = java_block(src, 'public static class SettingCell extends LinearLayout')
    binding = java_block(cell, 'public void bindView(')
    palette = java_block(cell, 'public void updateColors()')
    tint = java_block(cell, 'private int tintSurface(')
    assert binding.index('cell.groupStyle = item.intValue;') < binding.index('cell.set(')
    assert 'expressiveOn() && expressiveMode && groupStyle > 0' in palette
    assert 'palette.settingsAccent(seed)' in palette
    assert 'ExpressiveStyle.settingsBadge(seed, accent)' in palette
    assert 'ExpressiveStyle.ink(accent)' in palette
    assert 'palette.dark ? .21f : .34f' in palette
    assert 'iconLayout.setBackground(iconBackground)' in palette
    assert 'applyIconColors(iconView, iconBackground, boundIconTop, boundIconBottom, resourcesProvider)' in palette
    assert 'a.intValue == b.intValue && super.contentsEquals(a, b)' in cell
    assert 'if (groupStyle > 0) return groupSurface;' in tint
    assert 'if (!expressiveOn() || !expressiveMode) return surface;' in tint
    # Group style is never written by the shared SettingCell factory, so other screens retain their appearance.
    construction = java_block(cell, 'public static UItem of(int id, int iconColorTop, int iconColorBottom, int icon, CharSequence title, CharSequence subtitle, CharSequence value)')
    assert 'intValue' not in construction


@pytest.mark.skipif(not shutil.which('javac'), reason='JDK required')
def test_actual_grouping_assigns_theme_styles_after_custom_order_and_hiding(tmp_path):
    source = (JAVA / 'app/exteraless/settingslist/SettingsListTweaks.java').read_text()
    methods = '\n'.join(java_block(source, marker) for marker in (
        'private static List<UItem> applyRegroup(', 'private static boolean containsId(',
        'private static void applyCustomOrder(', 'public static int groupOf(',
        'private static int expressiveSectionStyle(', 'private static List<UItem> applyExpressiveSections(',
    ))
    arrays = source[source.index('private static final int[][] GROUPS_EXPRESSIVE'):source.index('private static boolean expressiveOn()')]
    path = tmp_path / 'GlobalGroupsProbe.java'
    path.write_text('''import java.util.*;
class GlobalGroupsProbe {
    static class UItem {
        final int id, kind; final String text; int intValue;
        UItem(int id,int kind,String text){this.id=id;this.kind=kind;this.text=text;}
        static UItem asShadow(Object unused){return new UItem(-1,1,null);}
        static UItem asHeader(String title){return new UItem(-1,2,title);}
    }
    static final int ID_CHANGELOG=-10, ID_PLUGINS=-4, ID_PREMIUM=11, ID_STARS=12, ID_TON=13, ID_WALLET=25, ID_BUSINESS=15, ID_GIFT=16;
    static class R {static class string {static int SettingsHelp=5,SettingsDebug=6;}}
    static class LocaleController {static String getString(int n){return "group"+n;}}
    static class MslConfig {
        static HashMap<Integer,Integer> custom=new HashMap<>();
        static int itemGroup(int id,int fallback){return custom.getOrDefault(id,fallback);}
    }
    static boolean expressiveOn(){return true;}
    static boolean isOption(UItem i){return i.kind==0;}
    static boolean isAccount(UItem i){return i.kind==4;}
    static boolean isVersionShadow(UItem i){return i.kind==3;}
    static String groupTitle(int group){return "group"+group;}
    static int[] order=new int[]{8,1,7,2};
    static int[] readOrder(){return order;}
    ''' + arrays + '''
    static int[][] groups(){return GROUPS_EXPRESSIVE;}
    ''' + methods + '''
    static void expect(boolean b){if(!b)throw new AssertionError();}
    static void verify(List<UItem> original, List<UItem> result){
        List<UItem> actual=new ArrayList<>();
        int group=-1; HashSet<Integer> visibleStyles=new HashSet<>();
        for(UItem row:result){
            if(row.kind==2)group=Integer.parseInt(row.text.substring(5));
            if(row.kind!=0)continue;
            actual.add(row);
            expect(group>=0); expect(row.intValue==expressiveSectionStyle(group));
            visibleStyles.add(row.intValue);
            if(groupOf(row.id)>=0)expect(groupOf(row.id)==group);
        }
        expect(visibleStyles.size()==7);
        expect(actual.size()==original.stream().filter(GlobalGroupsProbe::isOption).count());
        expect(new HashSet<>(actual).containsAll(original.stream().filter(GlobalGroupsProbe::isOption).toList()));
    }
    public static void main(String[] args){
        List<UItem> before=new ArrayList<>(); before.add(new UItem(-1,3,"header"));
        int[] ids={1,2,3,5,6,7,8,9,10,11,12,17,18,20,-10,101,12345};
        for(int id:ids)before.add(new UItem(id,0,"row"+id));
        before.add(new UItem(-1,3,"footer"));
        // Every section gets a distinct accent hue and distinct shape, matching root seeds.
        HashSet<Integer> hues=new HashSet<>(),shapes=new HashSet<>();
        for(int i=0;i<7;i++){int seed=expressiveSectionStyle(i)-1;expect(hues.add(Math.floorMod(seed^(seed>>>11),12)));expect(shapes.add(Math.floorMod(seed^(seed>>>17),30)));}
        verify(before,applyExpressiveSections(applyRegroup(before)));
        // A hidden row is absent before section styling; movers take their destination style.
        before.removeIf(item->item.id==3);
        MslConfig.custom.put(8,1); MslConfig.custom.put(2,0);
        List<UItem> after=applyExpressiveSections(applyRegroup(before)); verify(before,after);
        List<Integer> group0=new ArrayList<>(),group1=new ArrayList<>();
        for(UItem row:after)if(row.kind==0){if(groupOf(row.id)==0)group0.add(row.id);if(groupOf(row.id)==1)group1.add(row.id);}
        expect(group0.equals(List.of(1,2))); expect(group1.indexOf(8)<group1.indexOf(7));
        expect(after.get(0)==before.get(0)&&after.get(after.size()-1)==before.get(before.size()-1));
    }
}''')
    subprocess.run(['javac', '-d', str(tmp_path), str(path)], check=True, timeout=30)
    subprocess.run(['java', '-cp', str(tmp_path), 'GlobalGroupsProbe'], check=True, timeout=30)
