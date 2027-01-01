from java_source import java_block
from run_android_share_timestamp_accessibility import JAVA, ROOT, generate


def test_native_share_timestamp_fixture_extraction(tmp_path):
    generate(tmp_path)
    code=(tmp_path/'ShareTimestampAccessibilityTest.java').read_text(encoding='utf-8')
    components=JAVA/'org/telegram/ui/Components'
    share=(components/'ShareAlert.java').read_text(encoding='utf-8')
    start=share.index('timestampFrameLayout = new FrameLayout(context);',share.index('if (video_timestamp != null) {'))
    row=share[start:share.index('            if (pickerBottom == null)',start)]
    assert row in code and row.count('updateLinkTextView();')==1
    cb=(components/'CheckBox2.java').read_text(encoding='utf-8')
    base=(components/'CheckBoxBase.java').read_text(encoding='utf-8')
    assert java_block(cb,'public void onInitializeAccessibilityNodeInfo(') in code
    assert java_block(cb,'public void setChecked(boolean checked, boolean animated)') in code
    assert java_block(base,'public void setChecked(int num, boolean checked, boolean animated)') in code
    assert 'root.dispatchTouchEvent(down)' in code and 'KEYCODE_DPAD_CENTER' in code and 'ACTION_CLICK' in code
    assert 'onInitializeAccessibilityEvent(event)' in code and '// EXTRACT_' not in code
    assert all(x not in code for x in ('sendInternal(', 'copyLink(', 'ClipboardManager','MessagesController','ConnectionsManager','ApplicationLoader','android.permission.INTERNET'))
    runner=(ROOT/'tests/run_android_share_timestamp_accessibility.py').read_text(encoding='utf-8')
    assert 'android:exported="false"' in runner and 'permissions=()' in runner
