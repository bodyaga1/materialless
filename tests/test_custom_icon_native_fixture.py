from pathlib import Path
from java_source import java_block
from run_android_custom_icon_preview import generate, JAVA, ROOT


def test_custom_icon_native_fixture_generation(tmp_path):
    generate(tmp_path)
    generated = (tmp_path / 'CustomIconPreviewNativeTest.java').read_text(encoding='utf-8')
    assert '// EXTRACT_' not in generated
    screen = (JAVA / 'app/exteraless/appicons/AppIconsActivity.java').read_text(encoding='utf-8')
    custom = (JAVA / 'app/exteraless/appicons/CustomAppIcon.java').read_text(encoding='utf-8')
    assert java_block(screen, 'private class CustomCell extends FrameLayout') in generated
    for sig in ('private static File file(', 'static long imageRevision(', 'public static Bitmap load(', 'public static boolean exists('):
        assert java_block(custom, sig) in generated
    assert 'android.graphics.BitmapFactory.decodeFile(path)' in generated
    assert 'Bitmap.createBitmap(SIZE,SIZE,Bitmap.Config.ARGB_8888)' in generated
    assert 'file(c).exists()' in generated and 'outside synthetic file' in generated
    assert 'getContentResolver' not in generated and 'ShortcutManager' not in generated
    runner = (ROOT / 'tests/run_android_custom_icon_preview.py').read_text(encoding='utf-8')
    assert 'android:exported="false"' in runner and 'permissions=()' in runner
