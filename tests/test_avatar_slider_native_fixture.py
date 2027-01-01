from java_source import java_block
from run_android_avatar_slider_accessibility import JAVA, ROOT, generate


def test_native_avatar_slider_accessibility_extraction(tmp_path):
    generate(tmp_path)
    native=(tmp_path/'AvatarSliderAccessibilityTest.java').read_text(encoding='utf-8')
    generated_avatar=(tmp_path/'AvatarCornersSeekBar.java').read_text(encoding='utf-8')
    avatar=(JAVA/'app/exteraless/appearance/AvatarCornersSeekBar.java').read_text(encoding='utf-8')
    components=JAVA/'org/telegram/ui/Components'
    seek=(components/'SeekBarView.java').read_text(encoding='utf-8')
    for sig in ('public AvatarCornersSeekBar(Context context, OnDrag onDrag, int min, int max,',
                'private void applyProgress(float progress, boolean fromUser)', 'public CharSequence getTextForHeader()'):
        assert java_block(avatar,sig) in generated_avatar
    for sig in ('public float getProgress()', 'public void setProgress(float progress)', 'public void setProgress(float progress, boolean animated)'):
        assert java_block(seek,sig,'private void setSeekBarDrag(boolean stop, float progress)') in native
    assert java_block(seek,'private void setSeekBarDrag(boolean stop, float progress)') in native
    start=seek.index('setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);',seek.index('public SeekBarView(Context context, boolean inPercents'))
    assert seek[start:seek.index('        });',start)+len('        });')] in native
    assert java_block(seek,'if (progressToSet != -100 && getMeasuredWidth() > selectorWidth)') in native
    assert 'return thumbX / (float) (getMeasuredWidth() - selectorWidth);' in native
    assert 'AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS' in native
    assert 'info.addAction(a.action)' in native and 'info.setRangeInfo(r.range)' in native
    assert native.count('new Case(')==10 and '// EXTRACT_' not in native
    assert generated_avatar.count('setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO)')==2
    for name in ('SeekBarAccessibilityDelegate','FloatSeekBarAccessibilityDelegate'):
        code=(tmp_path/(name+'.java')).read_text(encoding='utf-8')
        assert 'import androidx.' not in code and 'AccessibilityNodeInfo' in code
    assert (tmp_path/'assets/fonts/rmedium.ttf').read_bytes()==(JAVA.parent/'assets/fonts/rmedium.ttf').read_bytes()
    assert all(x not in native for x in ('AppearanceConfig','UtilsConfig','ConnectionsManager','MediaController','ApplicationLoader','android.permission.INTERNET'))
    runner=(ROOT/'tests/run_android_avatar_slider_accessibility.py').read_text(encoding='utf-8')
    assert 'android:exported="false"' in runner and 'permissions=()' in runner
