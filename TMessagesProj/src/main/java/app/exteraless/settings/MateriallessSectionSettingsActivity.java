package app.exteraless.settings;

import tw.nekomimi.nekogram.settings.BaseNekoSettingsActivity;

/** Standard preference screens using materialless subsection colors. */
abstract class MateriallessSectionSettingsActivity extends BaseNekoSettingsActivity {
    @Override protected boolean usesMateriallessSectionColors() { return true; }

    private boolean legacySearchRows;

    protected boolean useLegacySearchOrder() { return false; }
    protected final boolean legacySearchOrder() { return legacySearchRows; }

    /** Keep persisted search result offsets independent of the visible menu order. */
    @Override public void buildRowsForSearch() {
        if (!useLegacySearchOrder()) {
            super.buildRowsForSearch();
            return;
        }
        legacySearchRows = true;
        try {
            super.buildRowsForSearch();
        } finally {
            legacySearchRows = false;
            updateRows();
        }
    }
}
