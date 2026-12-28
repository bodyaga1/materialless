"""The real chat attachment gallery's right circle and glyph share the header transition."""
from pathlib import Path
from java_source import java_block

SOURCE = (Path(__file__).resolve().parents[1]
          / "TMessagesProj/src/main/java/org/telegram/ui/Components/ChatAttachAlert.java").read_text()


def test_gallery_menu_fill_is_never_delayed_until_end_of_header_animation():
    style = java_block(SOURCE, "private void styleGalleryMenu()")
    constructor = java_block(SOURCE, "public void setAlpha(float alpha)", after="actionBar = new ActionBar(context, resourcesProvider)")
    assert "galleryMenuFill" not in SOURCE
    assert ".setAlpha(" not in style
    assert "alignGalleryMenuToHeader();" in constructor
    assert "final int size = dp(46);" in style and "dp(48) - size" in style
    assert style.count("new InsetDrawable(Theme.createCircleDrawable(size,") == 2
    assert "setIconColor(ink)" in style
    # Actual show/collapse route, not a detached view mock.
    layout = java_block(SOURCE, "public void updateLayout(AttachAlertLayout layout, boolean animated, int dy)")
    assert "updateActionBarVisibility(show, true)" in layout
    transition = java_block(SOURCE, "private void updateActionBarVisibility(boolean show, boolean animated)")
    assert "selectedMenuItem.setAlpha(actionBar.getAlpha());" in transition
    assert "final boolean materialGalleryMenu = needMoreItem" in transition
    assert "selectedMenuItem.setScaleX(1f);" in transition
    assert "selectedMenuItem.setScaleY(1f);" in transition
    assert "animators.add(actionBarAlphaAnimator);" in transition
    assert "animators.add(ObjectAnimator.ofFloat(selectedMenuItem, View.ALPHA" in transition
    assert "if (!materialGalleryMenu) {" in transition
    assert transition.index("animators.add(actionBarAlphaAnimator);") < transition.index("actionBarAnimation.playTogether(animators);")
    assert transition.index("animators.add(ObjectAnimator.ofFloat(selectedMenuItem, View.ALPHA") < transition.index("actionBarAnimation.playTogether(animators);")
    assert "show || materialGalleryMenu ? 1.0f : 0.6f" in transition


def test_relayout_and_selection_keep_menu_in_correct_surface():
    on_layout = java_block(SOURCE, "protected void onLayout(boolean changed, int l, int t, int r, int b)")
    pan = java_block(SOURCE, "protected void onPanTranslationUpdate(float y, float progress, boolean keyboardVisible)")
    assert on_layout.index("child.layout(childLeft, childTop") < on_layout.index("alignGalleryMenuToHeader()")
    assert pan.index("actionBar.setTranslationY(currentPanTranslationY)") < pan.index("alignGalleryMenuToHeader()")
    selection = java_block(SOURCE, "private void updateSelectedPosition(int idx)")
    assert selection.index("galleryMenuSheetTranslationY =") < selection.index("alignGalleryMenuToHeader()")
    align = java_block(SOURCE, "private boolean alignGalleryMenuToHeader()")
    assert "menuShowed && avatarPicker == 0 && !storyMediaPicker" in align
    assert "AndroidUtilities.lerp(galleryMenuSheetTranslationY, headerTranslation, headerFactor)" in align
    assert "actionBar.getX() + actionBar.getMeasuredWidth()" in align
    assert "selectedMenuItem.getLeft()" in align
