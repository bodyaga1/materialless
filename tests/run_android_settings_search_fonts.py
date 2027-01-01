"""Native TextView test of actual SettingsSearchCell, synthetic parent/style only."""
import re, shutil, sys
from pathlib import Path
from java_source import java_block
ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'TMessagesProj/src/main/java'
PACKAGE = 'app.materialless.searchfonttest'


def generate(out):
    def source(name): return (JAVA / name).read_text(encoding='utf-8')
    cell = source('org/telegram/ui/Cells/SettingsSearchCell.java')
    cell = cell[:cell.index('    public static class Factory')] + '}\n'
    cell = re.sub(r'^(?:package |import (?:static )?org\.telegram\.).*$', '', cell, flags=re.M)
    cell = cell.replace('org.telegram.ui.Components.RecyclerListView.', 'RecyclerListView.')
    cell = cell.replace('R.drawable.settings_arrow', 'getResources().getIdentifier("settings_arrow","drawable",getContext().getPackageName())')
    (out / 'SettingsSearchCell.java').write_text('package '+PACKAGE+';\n'+cell,encoding='utf-8')
    test=(ROOT/'tests/android/SettingsSearchFontTest.java').read_text(encoding='utf-8')
    recycler=source('org/telegram/ui/Components/RecyclerListView.java')
    helper=source('org/telegram/ui/Components/LayoutHelper.java')
    utilities=source('org/telegram/messenger/AndroidUtilities.java')
    for key,body in [('DP',java_block(utilities,'public static int dp(float value)')),
                     ('LAYOUT',java_block(helper,'private static int getSize(float size)')+'\n'+java_block(helper,'public static FrameLayout.LayoutParams createFrame(float width, float height, int gravity, float leftMargin')),
                     ('MATERIAL_ROW',java_block(recycler,'public static boolean isMaterialSettingsRow(View view)'))]:
        marker='// EXTRACT_'+key; assert test.count(marker)==1; test=test.replace(marker,body)
    (out/'SettingsSearchFontTest.java').write_text('package '+PACKAGE+';\n'+test,encoding='utf-8')
    fonts=out/'assets/fonts'; fonts.mkdir(parents=True)
    shutil.copyfile(JAVA.parent/'assets/fonts/rregular.ttf',fonts/'rregular.ttf')
    for density in ('mdpi','hdpi','xhdpi','xxhdpi'):
        folder='drawable-'+density; dest=out/'res'/folder; dest.mkdir(parents=True)
        for name in ('settings_arrow.webp','msg_customize.webp'):
            shutil.copyfile(JAVA.parent/'res'/folder/name,dest/name)


if __name__ == '__main__':
    from run_android_formatting import run_instrumentation
    run_instrumentation(sys.argv[1],PACKAGE,'SettingsSearchFontTest','settings search fonts',generate,timeout=90)
