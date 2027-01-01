"""Native AvatarCornersSeekBar accessibility with real node/action APIs and local callback."""
from pathlib import Path
import json, re, shutil, sys, tempfile
import xml.etree.ElementTree as ET
from java_source import java_block

ROOT=Path(__file__).resolve().parents[1]
JAVA=ROOT/'TMessagesProj/src/main/java'
PACKAGE='app.materialless.avatarslidera11ytest'


def generate(out):
    def write(name,code):
        (out/(name+'.java')).write_text('package '+PACKAGE+';\n'+code,encoding='utf-8')
    components=JAVA/'org/telegram/ui/Components'
    avatar=(JAVA/'app/exteraless/appearance/AvatarCornersSeekBar.java').read_text(encoding='utf-8')
    avatar=re.sub(r'^(?:package |import (?:static )?org\.telegram\.).*$', '',avatar,flags=re.M)
    write('AvatarCornersSeekBar','import static '+PACKAGE+'.AndroidUtilities.dp;\n'+avatar)
    for name in ('SeekBarAccessibilityDelegate','FloatSeekBarAccessibilityDelegate'):
        code=(components/(name+'.java')).read_text(encoding='utf-8')
        code=re.sub(r'^(?:package |import androidx\.).*$', '',code,flags=re.M)
        code=code.replace('@NonNull ','').replace('@Nullable ','')
        write(name,code)
    bezier=(components/'CubicBezierInterpolator.java').read_text(encoding='utf-8')
    bezier=bezier[bezier.index('public class CubicBezierInterpolator'):bezier.index('    public static final Interpolator Emphasized =')]+bezier[bezier.index('    protected PointF start;'):]
    write('CubicBezierInterpolator','import android.graphics.PointF;\nimport android.view.animation.Interpolator;\n'+bezier)
    seek=(components/'SeekBarView.java').read_text(encoding='utf-8')
    start=seek.index('setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);',seek.index('public SeekBarView(Context context, boolean inPercents'))
    delegate=seek[start:seek.index('        });',start)+len('        });')]
    state='\n'.join(java_block(seek,sig) for sig in ('public interface SeekBarViewDelegate','public void setReportChanges(boolean value)','public void setDelegate(SeekBarViewDelegate seekBarViewDelegate)',
        'private int minThumbX()','private void setSeekBarDrag(boolean stop, float progress)'))
    state+='\n'+'\n'.join(java_block(seek,sig,'private void setSeekBarDrag(boolean stop, float progress)') for sig in ('public float getProgress()', 'public void setProgress(float progress)', 'public void setProgress(float progress, boolean animated)'))
    assert 'return thumbX / (float) (getMeasuredWidth() - selectorWidth);' in state
    assert 'SeekBarView.this.getProgress()' not in state and 'pressed = true;' not in state
    pending=java_block(seek,'if (progressToSet != -100 && getMeasuredWidth() > selectorWidth)')
    layout=(components/'LayoutHelper.java').read_text(encoding='utf-8')
    layout_api='\n'.join(java_block(layout,sig) for sig in ('private static int getSize(float size)','public static LinearLayout.LayoutParams createLinear(int width, int height, int gravity)',
      'public static LinearLayout.LayoutParams createLinear(int width, int height, int gravity, int leftMargin, int topMargin, int rightMargin, int bottomMargin)',
      'public static FrameLayout.LayoutParams createFrame(int width, int height, int gravity)',
      'public static FrameLayout.LayoutParams createFrame(int width, float height, int gravity, float leftMargin, float topMargin, float rightMargin, float bottomMargin)'))
    util=(JAVA/'org/telegram/messenger/AndroidUtilities.java').read_text(encoding='utf-8')
    cases=[]
    for lang in ('ru','en'):
        strings=JAVA.parent/'res'/('values-ru-rRU' if lang=='ru' else 'values')/'strings_oe_appearance.xml'
        labels={e.attrib['name']:''.join(e.itertext()) for e in ET.parse(strings).getroot().findall('string')}
        defs=[('count',labels['OESnowCount'],'20','300',20,300,''),('opacity',labels['OESnowAlpha'],'10%','100%',10,100,'%'),
              ('radius',labels['OEAppearanceSectionRadius'],labels['OEAppearanceSectionRadiusOff'],labels['OEAppearanceSectionRadiusMax'],0,28,'dp'),
              ('intensity',labels['OEPredictiveBackIntensity'],labels['OEPredictiveBackOff'],labels['OEPredictiveBackMax'],0,200,'%'),
              ('avatar',labels['OEAppearanceAvatarCorners'],labels['OEAppearanceAvatarCornersLeft'],labels['OEAppearanceAvatarCornersRight'],0,28,'')]
        for case in defs:
            cases.append('new Case('+','.join(json.dumps(v,ensure_ascii=False) if isinstance(v,str) else str(v) for v in (lang,*case))+'),')
    fixture=(ROOT/'tests/android/AvatarSliderAccessibilityTest.java').read_text(encoding='utf-8')
    for key,code in [('DELEGATE',delegate),('STATE',state),('PENDING',pending),('LAYOUT',layout_api),('DP',java_block(util,'public static int dp(float value)')),('CASES','\n'.join(cases))]:
        marker='// EXTRACT_'+key;assert fixture.count(marker)==1,marker;fixture=fixture.replace(marker,code)
    write('AvatarSliderAccessibilityTest',fixture)
    fonts=out/'assets/fonts';fonts.mkdir(parents=True)
    shutil.copyfile(JAVA.parent/'assets/fonts/rmedium.ttf',fonts/'rmedium.ttf')


if __name__=='__main__':
    from run_android_formatting import run_instrumentation
    from run_android_expressive import graphics_jar
    with tempfile.TemporaryDirectory() as temp:
        run_instrumentation(sys.argv[1],PACKAGE,'AvatarSliderAccessibilityTest','avatar slider accessibility',generate,[graphics_jar(temp)],timeout=90,permissions=(),
          components='<activity android:name=".AvatarSliderAccessibilityTest$Host" android:exported="false" android:theme="@android:style/Theme.Material.Light.NoActionBar"/>')
