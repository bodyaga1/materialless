"""Native timestamp checkbox row, extracted from ShareAlert; no real share action."""
from pathlib import Path
import json
import re
import sys
from java_source import java_block

ROOT=Path(__file__).resolve().parents[1]
JAVA=ROOT/'TMessagesProj/src/main/java'
PACKAGE='app.materialless.sharetimestamptest'


def generate(out):
    components=JAVA/'org/telegram/ui/Components'
    share=(components/'ShareAlert.java').read_text(encoding='utf-8')
    start=share.index('timestampFrameLayout = new FrameLayout(context);',share.index('if (video_timestamp != null) {'))
    row=share[start:share.index('            if (pickerBottom == null)',start)]
    assert row.count('updateLinkTextView();')==1
    assert 'sendInternal(' not in row and 'copyLink(' not in row
    cb=(components/'CheckBox2.java').read_text(encoding='utf-8')
    checkbox='\n'.join(java_block(cb,sig) for sig in (
        'public CheckBox2(Context context, int sz, Theme.ResourcesProvider resourcesProvider)',
        'public void setChecked(boolean checked, boolean animated)', 'public boolean isChecked()',
        'public void setColor(int background, int background2, int check)', 'public void setDrawUnchecked(boolean value)',
        'public void setDrawBackgroundAsArc(int type)', 'protected void onAttachedToWindow()',
        'protected void onDetachedFromWindow()', 'public void onInitializeAccessibilityNodeInfo('))
    base=(components/'CheckBoxBase.java').read_text(encoding='utf-8')
    base_state='\n'.join(java_block(base,sig) for sig in ('public void setChecked(boolean checked, boolean animated)',
        'public void setChecked(int num, boolean checked, boolean animated)', 'public boolean isChecked()',
        'public void onAttachedToWindow()', 'public void onDetachedFromWindow()'))
    layout=(components/'LayoutHelper.java').read_text(encoding='utf-8')
    layout_api='\n'.join(java_block(layout,sig) for sig in ('private static int getSize(float size)',
        'public static LinearLayout.LayoutParams createLinear(int width, int height, int gravity, int leftMargin, int topMargin, int rightMargin, int bottomMargin)',
        'public static FrameLayout.LayoutParams createFrame(int width, int height, int gravity)'))
    util=(JAVA/'org/telegram/messenger/AndroidUtilities.java').read_text(encoding='utf-8')
    util_api='\n'.join(java_block(util,sig) for sig in ('public static int dp(float value)', 'public static String formatShortDuration(int duration)',
        'public static String formatDuration(int duration, boolean isLong)', 'public static String formatDuration(int duration, boolean isLong, boolean noSecondsIfHours)'))
    strings=(JAVA.parent/'res/values/strings.xml').read_text(encoding='utf-8')
    label=re.search(r'<string name="VideoShareAddTimestamp">([^<]+)</string>',strings).group(1)
    fixture=(ROOT/'tests/android/ShareTimestampAccessibilityTest.java').read_text(encoding='utf-8')
    for key,code in [('ROW',row),('CHECKBOX',checkbox),('BASE_STATE',base_state),('LAYOUT',layout_api),('UTIL',util_api)]:
        marker='// EXTRACT_'+key;assert fixture.count(marker)==1,marker;fixture=fixture.replace(marker,code)
    assert fixture.count('/* EXTRACT_LABEL */')==1
    fixture=fixture.replace('/* EXTRACT_LABEL */',json.dumps(label))
    (out/'ShareTimestampAccessibilityTest.java').write_text('package '+PACKAGE+';\n'+fixture,encoding='utf-8')
    scale=(components/'ScaleStateListAnimator.java').read_text(encoding='utf-8')
    assert scale.count('package org.telegram.ui.Components;')==1
    (out/'ScaleStateListAnimator.java').write_text(scale.replace('package org.telegram.ui.Components;','package '+PACKAGE+';'),encoding='utf-8')


if __name__=='__main__':
    from run_android_formatting import run_instrumentation
    run_instrumentation(sys.argv[1],PACKAGE,'ShareTimestampAccessibilityTest','share timestamp accessibility',generate,timeout=60,permissions=(),
        components='<activity android:name=".ShareTimestampAccessibilityTest$Host" android:exported="false" android:theme="@android:style/Theme.Material.Light.NoActionBar"/>')
