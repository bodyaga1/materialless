"""The first-run redesign keeps real actions and does not add persistent decoration or state."""
from pathlib import Path
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/onboarding"
HOST = (ROOT / "MateriallessOnboardingActivity.java").read_text()
HERO = (ROOT / "OnboardingHeroView.java").read_text()
STUDIO = (ROOT / "OnboardingPersonalization.java").read_text()


def test_welcome_artwork_and_motion_are_theme_bound_and_finite():
    welcome = java_block(HERO, "private void drawWelcome(")
    assert welcome.count("seal(c,") == 3
    assert welcome.count("bubble(c,") == 2
    assert "flower(c, logicalStart" in welcome
    assert welcome.index("c.restoreToCount(save)") < welcome.index("flower(c,")
    entrance = java_block(HOST, "public void onTransitionAnimationEnd(")
    assert "!welcomeIntroduced" in entrance and "welcomeIntroduced = true" in entrance
    assert "MaterialMotion.enabled()" in entrance and "getAnimatorDurationScale()" in entrance
    assert "welcomeArt.isAttachedToWindow()" in entrance
    cancel = java_block(HOST, "private void cancelPageMotion()")
    assert "welcomeArt.animate().cancel()" in cancel and "welcomeArt.setAlpha(1f)" in cancel
    assert "postInvalidate" not in HERO and "ValueAnimator" not in HERO


def test_native_actions_and_rtl_back_icon_are_preserved():
    create = java_block(HOST, "public View createView(")
    assert "back.setScaleX(LocaleController.isRTL ? -1f : 1f)" in create
    assert "pressCard(back" not in create  # scaling would erase the negative RTL scale
    assert "if (page == WELCOME && !fromSettings) requestExit(false)" in create
    assert "utilityIcon(cloudSettings, R.drawable.cloud_sync)" in create
    assert "utilityIcon(bringPlugins, R.drawable.msg_plugins)" in create
    icons = java_block(HOST, "private void utilityIcon(")
    assert "IconsResources" in icons and "setCompoundDrawablesRelative" in icons
    assert "catch (RuntimeException error)" in icons


def test_studio_retains_real_presets_and_native_only_press_feedback():
    layout = java_block(STUDIO, "private void layoutCard(")
    assert "dp(58)" in layout and "draft.chooseLayoutPreset(preset)" in layout
    assert "MaterialMotion.pressCard(card, false)" in layout
    assert "info.setChecked(host.isSelected())" in layout
    assert "setOnTouchListener" not in layout


def test_new_shape_choices_reuse_native_picker_but_stage_until_save():
    source = STUDIO
    picker = java_block(source, "private TextView shapeChoice(")
    assert "AvatarShapePicker.createStaged" in picker and "ComposerButtonShape.createStaged" in picker
    assert "host.showDialog" in picker and "root.isAttachedToWindow()" in picker
    assert "draft.avatarShape = shape" in picker and "draft.composerShape = shape" in picker
    assert "commitOnboardingShapes" not in picker
    apply = java_block(source, "public boolean apply()")
    assert "checkedBooleanWrite(() -> BuiltInFeatures.commitOnboardingShapes(" in apply
    assert "CHANGE_AVATAR_POSITION" in apply
    assert "previewComposerShape" in java_block(source, "private void drawConversation(")
    assert "ProfileAvatarShape.write(shapePath, previewAvatarShape" in java_block(source, "private void drawProfile(")
    assert "PlayerColors.fromTheme(provider)" in java_block(source, "void refreshDrawing()")
    assert "PlayerColors.fromSeed(PlayerColors.noCoverSeed(provider), dark)" in source
    assert "0xff33458a" not in source


def test_native_picker_preview_callback_has_no_global_write():
    for path in (ROOT.parent / "settingslist/AvatarShapePicker.java", ROOT.parent / "appearance/ComposerButtonShape.java"):
        code = path.read_text()
        staged = java_block(code, "public static AlertDialog createStaged(")
        assert "onSelected.accept(selected[0])" in staged
        assert "BuiltInFeatures.set" not in staged


def test_motion_studio_previews_and_apply_are_separate():
    motion = (ROOT / "OnboardingMotionPanel.java").read_text()
    chosen = java_block(motion, "private void choose(")
    assert "draft.animations.set(key, value)" in chosen and "save(" not in chosen
    save = java_block(motion, "static boolean save(")
    assert "settings.changed(i)" in save and "commitOnboardingMotion(changes)" in save
    assert "setConfigBoolChecked" in save and "setConfigIntChecked" in save
    preview = java_block(motion, "private void play(")
    assert "MaterialMotion.previewAllowed()" in preview and "!draft.motion" in preview
    assert "MessageMotion.playPreview" in preview and "typingAnimator" in preview
    assert "commit" not in preview and "setConfig" not in preview
    detached = java_block(motion, "protected void onDetachedFromWindow()")
    assert "stop()" in detached
    apply = java_block(STUDIO, "public boolean apply()")
    assert "CHANGE_ANIMATIONS" in apply and "checkedBooleanWrite(() -> OnboardingMotionPanel.save" in apply
