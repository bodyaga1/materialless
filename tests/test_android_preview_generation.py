"""Keep the isolated native preview generator in sync with production row detection."""
from pathlib import Path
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


def test_native_choice_gesture_uses_actual_adaptive_policy_and_visible_options(tmp_path):
    from run_android_choice_sheet_scroll import generate, JAVA
    generate(tmp_path)
    screen = (JAVA / "app/exteraless/settingslist/ExpressiveActionSheet.java").read_text(encoding="utf-8")
    choice = (JAVA / "app/exteraless/settingslist/ExpressiveChoiceSheet.java").read_text(encoding="utf-8")
    generated = (tmp_path / "ChoiceSheetScrollTest.java").read_text(encoding="utf-8")
    for key in ("void prioritizeContentScrollingWhenOverflowing()", "private void updateAdaptiveContentScrolling()", "public boolean dispatchTouchEvent(MotionEvent event)"):
        assert java_block(screen, key) in generated
    assert java_block(choice, "public static ExpressiveActionSheet create(") in generated
    assert "isClickable()" in generated and "performClick()" in generated
    assert "MotionEvent.ACTION_DOWN" in generated and "dispatchTouchEvent" in generated
    for font in ("rmedium.ttf", "rregular.ttf"):
        assert (tmp_path / "assets/fonts" / font).is_file()


def test_native_settings_fonts_use_full_cell_and_platform_conversion(tmp_path):
    from run_android_settings_search_fonts import generate, JAVA
    generate(tmp_path)
    screen=(JAVA / "org/telegram/ui/Cells/SettingsSearchCell.java").read_text(encoding="utf-8")
    generated=(tmp_path / "SettingsSearchCell.java").read_text(encoding="utf-8")
    assert java_block(screen,"protected void onMeasure(") in generated
    assert java_block(screen,"private void setLocalSetting(") in generated
    assert "setLocalSetting(true);" in generated and "setLocalSetting(!faq);" in generated
    assert "public static class Factory" not in generated
    fixture=(tmp_path / "SettingsSearchFontTest.java").read_text(encoding="utf-8")
    assert "TypedValue.applyDimension" in fixture and "getEllipsisCount" in fixture
    assert (tmp_path / "assets/fonts/rregular.ttf").is_file()
    assert (tmp_path / "res/drawable-xhdpi/settings_arrow.webp").is_file()


def test_native_accent_presets_use_actual_layout_and_historical_control(tmp_path,monkeypatch):
    monkeypatch.setenv("ANDROID_HOME",str(tmp_path / "unused-sdk"))
    from run_android_accent_presets import generate,JAVA
    generate(tmp_path)
    screen=(JAVA / "app/exteraless/settings/MaterialAccentActivity.java").read_text(encoding="utf-8")
    fixture=(tmp_path / "AccentPresetTest.java").read_text(encoding="utf-8")
    assert java_block(screen,"private void addPresetButton(") in fixture
    assert "private void oldAddPresetButton(" in fixture and "actual swatch pixel" in fixture
    assert "presetButtons.setGravity(Gravity.CENTER_VERTICAL);" in fixture
    assert (tmp_path / "assets/fonts/rmedium.ttf").is_file()


def test_native_pill_release_fixture_has_reversal_and_blocked_scale(tmp_path,monkeypatch):
    monkeypatch.setenv("ANDROID_HOME",str(tmp_path / "unused-sdk"))
    from run_android_pills import generate
    generate(tmp_path)
    fixture=(tmp_path / "PillStackTest.java").read_text(encoding="utf-8")
    assert "MotionEvent.ACTION_UP" in fixture
    assert "getScaleX()" in fixture and "getScaleY()" in fixture


def test_native_typing_fixture_uses_actual_core_and_native_editable(tmp_path, monkeypatch):
    monkeypatch.setenv("ANDROID_HOME", str(tmp_path / "unused-sdk"))
    from run_android_text_motion import generate, JAVA
    generate(tmp_path)
    actual = (tmp_path / "CharAnimator.java").read_text(encoding="utf-8")
    production = (JAVA / "app/exteraless/textanimation/CharAnimator.java").read_text(encoding="utf-8")
    assert java_block(production, "void shiftExistingAnimations(") in actual
    assert java_block(production, "void updateHiddenSpans(") in actual
    fixture = (tmp_path / "TypingTest.java").read_text(encoding="utf-8")
    assert "field.getText().replace(editStart,editEnd,replacement)" in fixture
    assert "field.getText().getSpanStart(oldMask)==-1" in fixture
    assert "graphemeEdits(core);" in fixture
    assert "TextAnimationCore.onDrawBefore(field,canvas);" in fixture
    runner = (Path(__file__).with_name("run_android_text_motion.py")).read_text(encoding="utf-8")
    assert "permissions=" not in runner and "INTERNET" not in runner
    # Fixture lifecycle must not bypass the production visibility/focus guard.
    cursor = (tmp_path / "CursorRenderer.java").read_text(encoding="utf-8")
    production_cursor = (JAVA / "app/exteraless/textanimation/CursorRenderer.java").read_text(encoding="utf-8")
    assert java_block(production_cursor, "private boolean wantsCursor(") in cursor
    ready = java_block(fixture, "boolean cursorReady()")
    for flag in ("field.isAttachedToWindow()", "field.isFocused()", "field.hasWindowFocus()",
                 "field.isShown()", "settings.cursorEnabled", "field.isCursorVisible()", "field.allowed",
                 "layout.getText().length()"):
        assert flag in ready
    assert fixture.count("field.requestFocus()") == 1
    wait = java_block(fixture, "void awaitReadyAndRun(")
    assert "runOnMainSync(" in wait and "if(!cursorReady()) return;" in wait and "run(host);" in wait
    assert wait.index("});") < wait.index("SystemClock.sleep(READY_POLL_MS)")
    assert "SystemClock.uptimeMillis()<deadline" in wait and "failures.add(" in wait
    assert "layoutField();" in wait and "typing cursor not ready after fixture layout" in wait
    assert "field.setSelection(field.length());" in wait
    assert "initialReadinessProbe=readinessProbe" in wait and "readinessPolls++" in wait
    assert "readinessWaitMs=SystemClock.uptimeMillis()-started" in wait
    assert "getTargetContext().getFilesDir();" in fixture
    assert "ready" in fixture.lower() and "cursor preflight:" in fixture
    assert "bitmap.getPixels(pixels" in fixture and "stride2 alpha=" in fixture
