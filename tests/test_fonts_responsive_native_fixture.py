from java_source import java_block
from run_android_fonts_responsive import JAVA, ROOT, between, generate, source


def test_native_fonts_responsive_generation(tmp_path):
    generate(tmp_path)
    code=(tmp_path/'FontsResponsiveTest.java').read_text(encoding='utf-8')
    page=source('app/exteraless/settings/MaterialFontsActivity.java')
    create=between(page,'colors = new ExpressiveStyle(getResourceProvider());','\n    }\n\n    private static int categoryForFamily(')
    assert create in code and java_block(page,'private final class ResponsiveFontLayout') in code
    assert java_block(page,'public void onInsets(') in code
    assert 'layout.captureBeforeResize();' in code and 'super.onSizeChanged(w, h, oldw, oldh);' in code
    assert 'actual framework interim native clamp before posted adapt' in code
    assert 'interim-derived target is genuinely different' in code and 'same-mode second resize carries original logical anchor' in code
    assert 'real detach cancels scheduler and anchors' in code
    assert '// EXTRACT_' not in code
    assert all(x not in code for x in ('ApplicationLoader','Utilities.globalQueue','getSharedPreferences','startActivityForResult','prepare(in)','applyChecked('))
    generated_style=(tmp_path/'ExpressiveStyle.java').read_text(encoding='utf-8')
    style=source('app/exteraless/settingslist/ExpressiveStyle.java')
    assert java_block(style,'public static TextView label(') in generated_style
    assert java_block(style,'public static LinearLayout.LayoutParams row(') in generated_style
    assert (tmp_path/'assets/fonts/rmedium.ttf').read_bytes()==(JAVA.parent/'assets/fonts/rmedium.ttf').read_bytes()
    runner=(ROOT/'tests/run_android_fonts_responsive.py').read_text(encoding='utf-8')
    assert 'android:exported="false"' in runner and 'permissions=()' in runner
