"""Keep the isolated native preview generator in sync with production row detection."""
from java_source import java_block


def test_fab_row_predicate_is_extracted_and_referenced(tmp_path, monkeypatch):
    # Generator only; SDK is needed by instrumentation, not extraction.
    monkeypatch.setenv("ANDROID_HOME", str(tmp_path / "unused-sdk"))
    from run_android_formatting import source
    from run_android_previews import generate
    generate(tmp_path)
    recycler = source('org/telegram/ui/Components/RecyclerListView.java')
    preview = (tmp_path / 'PreviewTest.java').read_text(encoding='utf-8')
    fab = (tmp_path / 'FabShapeCell.java').read_text(encoding='utf-8')
    assert 'org.telegram.ui.Components.RecyclerListView.' not in fab
    assert fab.count('RecyclerListView.isMaterialSettingsRow(this)') == 2
    for signature in ('public static boolean isMaterialSettingsRow(', 'public boolean hasMaterialSettings()'):
        assert java_block(recycler, signature) in preview
    assert '// MATERIAL_SETTINGS_ROW' not in preview
    assert 'materialFabRow();' in preview


def test_native_autocheck_fixture_uses_actual_layout_and_local_selection(tmp_path, monkeypatch):
    monkeypatch.setenv("ANDROID_HOME", str(tmp_path / "unused-sdk"))
    from run_android_formatting import source
    from run_android_autocheck_chips import generate
    generate(tmp_path)
    screen = source("app/exteraless/settings/MateriallessUpdateActivity.java")
    actual = (tmp_path / "AutoCheckChipsTest.java").read_text(encoding="utf-8")
    assert java_block(screen, "private static final class AutoCheckChips") in actual
    assert "GitHubUpdater.setAutoHours(hours);" in actual
    assert "static void setAutoHours(int hours) { value=hours; writes++; }" in actual
    assert "GitHubUpdater.betaUpdates()" not in actual
    assert "GitHubUpdater.check" not in actual
    assert "import app.exteraless.updater" not in actual
    for font in ("rmedium.ttf", "rregular.ttf"):
        assert (tmp_path / "assets/fonts" / font).is_file()


def test_native_section_fixture_retains_actual_layout_and_motion(tmp_path):
    from run_android_section_animation import generate, JAVA
    generate(tmp_path)
    screen = (JAVA / "app/exteraless/settings/SectionAnimationSettingsActivity.java").read_text(encoding="utf-8")
    source = (tmp_path / "SectionAnimationTest.java").read_text(encoding="utf-8")
    scroll = (JAVA / "org/telegram/ui/Components/SectionsScrollView.java").read_text(encoding="utf-8")
    assert java_block(screen, "private static final class PresetRow") in source
    assert java_block(scroll, "private void gatherChildren(") in source
    assert "FrameLayout stage = new FrameLayout(context);" in source
    assert "content.addView(stage," in source
    for font in ("rmedium.ttf", "rregular.ttf"):
        assert (tmp_path / "assets/fonts" / font).is_file()


def test_native_dock_cadence_uses_real_throttle_watchers_and_validation(tmp_path):
    from run_android_dock_preview_cadence import generate, JAVA
    generate(tmp_path)
    screen = (JAVA / "settings/FloatingDockSettingsActivity.java").read_text(encoding="utf-8")
    generated = (tmp_path / "DockPreviewCadenceTest.java").read_text(encoding="utf-8")
    assert java_block(screen, "private static final class PreviewUpdateThrottle") in generated
    assert java_block(screen, "private static boolean validNumber(") in generated
    assert java_block(screen, "private static int sliderNumber(") in generated
    assert "preview.isAttachedToWindow()" in generated
    assert "dialog.setOnDismissListener" in generated
    assert "static class NativeDockPreview extends View" in generated
    assert "void setDraft(Map<String, Object> values)" in generated
    assert "import app.exteraless" not in generated
