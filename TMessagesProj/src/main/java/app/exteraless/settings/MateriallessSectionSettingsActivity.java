package app.exteraless.settings;

import tw.nekomimi.nekogram.settings.BaseNekoSettingsActivity;

/** Standard preference screens using materialless subsection colors. */
abstract class MateriallessSectionSettingsActivity extends BaseNekoSettingsActivity {
    @Override protected boolean usesMateriallessSectionColors() { return true; }
}
