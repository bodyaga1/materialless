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
