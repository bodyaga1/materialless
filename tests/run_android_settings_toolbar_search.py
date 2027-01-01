"""Native settings toolbar search action owner with reduced actual toolbar source."""
from pathlib import Path
import json, re, sys
from java_source import java_block

ROOT=Path(__file__).resolve().parents[1]
JAVA=ROOT/'TMessagesProj/src/main/java'
PACKAGE='app.materialless.settingssearcha11ytest'


def generate(out):
    a=JAVA/'org/telegram/ui/ActionBar'
    bar=(a/'ActionBar.java').read_text(encoding='utf-8')
    menu=(a/'ActionBarMenu.java').read_text(encoding='utf-8')
    item=(a/'ActionBarMenuItem.java').read_text(encoding='utf-8')
    bar_api='\n'.join(java_block(bar,sig) for sig in ('public static class ActionBarMenuOnItemClick','public ActionBarMenu createMenu()',
        'public void setActionBarMenuOnItemClick(', 'private void createBackButtonImage()'))
    menu_api='\n'.join(java_block(menu,sig) for sig in ('public ActionBarMenu(Context context, ActionBar layer)',
        'public ActionBarMenuItem addItem(int id, int icon, Theme.ResourcesProvider resourcesProvider)',
        'public ActionBarMenuItem addItem(int id, int icon, int backgroundColor, Theme.ResourcesProvider resourcesProvider)',
        'public ActionBarMenuItem addItem(int id, int icon, CharSequence text, int backgroundColor, Drawable drawable, int width, CharSequence title, Theme.ResourcesProvider resourcesProvider)',
        'public ActionBarMenuItem addItemAt(', 'public void onItemClick(int id)', 'public boolean searchFieldVisible()'))
    item_api='\n'.join(java_block(item,sig) for sig in ('public ActionBarMenuItem(Context context, ActionBarMenu menu, int backgroundColor, int iconColor, boolean text, Theme.ResourcesProvider resourcesProvider)',
        'public void onInitializeAccessibilityNodeInfo(', 'public void setOnClickListener(@Nullable OnClickListener l)',
        'public boolean isSearchField()', 'public boolean hasSubMenu()', 'public FrameLayout getSearchContainer()')).replace('@Nullable ','')
    layout=(JAVA/'org/telegram/ui/Components/LayoutHelper.java').read_text(encoding='utf-8')
    layout_api='\n'.join(java_block(layout,sig) for sig in ('private static int getSize(float size)','public static FrameLayout.LayoutParams createFrame(int width, int height, int gravity)', 'public static FrameLayout.LayoutParams createFrame(int width, float height)'))
    util=(JAVA/'org/telegram/messenger/AndroidUtilities.java').read_text(encoding='utf-8')
    settings=JAVA/'app/exteraless/settings'
    m=(settings/'MateriallessSettingsActivity.java').read_text(encoding='utf-8');e=(settings/'OpenExteraSettingsActivity.java').read_text(encoding='utf-8')
    def extract(src,marker):
        start=src.index(marker);end=src.index('});',start)+len('});')
        return (src[start:end].replace('org.telegram.ui.ActionBar.ActionBar.ActionBarMenuOnItemClick','ActionBar.ActionBarMenuOnItemClick')
                .replace('org.telegram.ui.ActionBar.ActionBarMenu','ActionBarMenu').replace('org.telegram.ui.SettingsActivity','SettingsActivity').replace('org.telegram.messenger.LocaleController','LocaleController'))
    material=extract(m,'actionBar.createMenu().addItem(MENU_SEARCH,')
    extera=extract(e,'final org.telegram.ui.ActionBar.ActionBarMenu menu = actionBar.createMenu();')
    strings=(JAVA.parent/'res/values/strings.xml').read_text(encoding='utf-8')
    fixture=(ROOT/'tests/android/SettingsToolbarSearchNativeTest.java').read_text(encoding='utf-8')
    for key,code in [('BAR',bar_api),('MENU',menu_api),('ITEM',item_api),('LAYOUT',layout_api),('DP',java_block(util,'public static int dp(float value)')),('MATERIAL',material),('EXTERA',extera)]:
        marker='// EXTRACT_'+key;assert fixture.count(marker)==1,marker;fixture=fixture.replace(marker,code)
    for key,name in [('SEARCH','Search'),('BACK','AccDescrGoBack')]:
        marker='/* EXTRACT_'+key+' */';assert fixture.count(marker)==1
        fixture=fixture.replace(marker,json.dumps(re.search(r'<string name="'+name+r'">([^<]+)</string>',strings).group(1)))
    (out/'SettingsToolbarSearchNativeTest.java').write_text('package '+PACKAGE+';\n'+fixture,encoding='utf-8')


if __name__=='__main__':
    from run_android_formatting import run_instrumentation
    run_instrumentation(sys.argv[1],PACKAGE,'SettingsToolbarSearchNativeTest','settings toolbar search',generate,timeout=60,permissions=(),
        components='<activity android:name=".SettingsToolbarSearchNativeTest$Host" android:exported="false" android:theme="@android:style/Theme.Material.Light.NoActionBar"/>')
