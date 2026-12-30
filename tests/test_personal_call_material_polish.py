"""Recorded personal-call regressions: actual entry points and Material-only routes."""
from pathlib import Path
from java_source import java_block

UI = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui"
VOIP = UI / "Components/voip"
FRAGMENT = (UI / "VoIPFragment.java").read_text()
GROUP = (UI / "GroupCallActivity.java").read_text()
STYLE = (VOIP / "MaterialCallStyle.java").read_text()
STATUS = (VOIP / "VoIPStatusTextView.java").read_text()
TIMER = (VOIP / "VoIPTimerView.java").read_text()
SWITCH = (VOIP / "VoIpSwitchLayout.java").read_text()
NOTICE = (VOIP / "VoIPNotificationsLayout.java").read_text()


def test_personal_invite_uses_existing_material_group_picker_and_conversion():
    click = java_block(FRAGMENT, "addIcon.setOnClickListener(v ->")
    assert "UserSelectorBottomSheet.TYPE_CALL" in click
    assert "new MaterialCallStyle.CallResources()" in click
    assert "new DarkBlueThemeResourcesProvider()" in click
    assert "voip.convertToConferenceCall(video, users)" in click
    assert "exceptUsers(currentUser" in click
    assert "addPeopleSheet.dismiss()" in click


def test_status_pill_size_tracks_text_and_actual_timer_signal_width():
    assert "statusTextView.setBackground(" not in FRAGMENT
    assert "materialPalette == null ? LayoutHelper.WRAP_CONTENT : LayoutHelper.MATCH_PARENT" in FRAGMENT
    assert "Layout.getDesiredWidth" in java_block(STATUS, "private float contentWidth(")
    assert "getContentWidth()" in java_block(STATUS, "private float contentWidth(")
    assert "AndroidUtilities.dp(21)" in java_block(TIMER, "public int getContentWidth(")
    assert "resolveSize(getContentWidth(), spec)" in TIMER
    assert "LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL" in STATUS
    draw = java_block(STATUS, "protected void onDraw(Canvas canvas)")
    assert "AndroidUtilities.lerp(pillWidth(pillOut), pillWidth(pillIn), pillProgress)" in draw
    assert "AndroidUtilities.lerp(pillHeight(pillOut), pillHeight(pillIn), pillProgress)" in draw
    assert "canvas.drawRoundRect(pillBounds" in draw
    assert "timerShowing = false;" in java_block(STATUS, "private void setTextInternal(")
    assert "TextUtils.equals" in java_block(STATUS, "private void setTextInternal(")
    assert "pillProgress = v" in java_block(STATUS, "private void replaceViews(")


def test_packed_icons_and_one_video_cross_without_lottie_overlap():
    set_type = java_block(SWITCH, "public void setType(Type newType, boolean isSelected, boolean fast)")
    assert "if (materialPalette != null)" in set_type
    assert "voIpButtonView.setMaterialType(" in set_type
    pack = java_block(SWITCH, "private void setMaterialType(")
    for res in ("calls_mute_mini", "calls_unmute", "calls_video", "calls_speaker", "calls_bluetooth"):
        assert "R.drawable." + res in pack
    assert "getResources().getDrawable(iconRes, getContext().getTheme())" in pack
    draw = java_block(SWITCH, "private void drawMaterialButton(")
    assert "RLottieDrawable" not in draw
    assert "materialIcon.draw(canvas)" in draw
    assert "materialType == Type.VIDEO" in draw
    assert draw.count("canvas.drawLine(cx - extent, cy - extent, cx + extent, cy + extent, cameraStroke)") == 2  # same path, first pass is fill cutout
    assert "cameraStroke.setColor(fill)" in draw
    assert "contrastControlInk(fill, materialPalette)" in draw
    assert "R.raw.video_stop" in set_type  # classic path unchanged


def test_notification_uses_solid_theme_surface_instead_of_live_call_shader():
    assert '"self-muted", animated' in FRAGMENT
    draw = java_block(NOTICE, "protected void dispatchDraw(Canvas canvas)")
    themed = draw.split("if (material != null)", 1)[1].split("return;", 1)[0]
    assert "material.surface() | 0xff000000" in themed
    assert "canvas.drawRoundRect" in themed
    assert "backgroundProvider.getDarkPaint" not in themed
    assert "backgroundProvider.getDarkPaint" in draw


def test_both_broadcast_previews_use_real_button_reveal_and_centered_single_backdrop():
    assert "previewDialog.setPreviewOrigin(bottomVideoBtn)" in FRAGMENT
    assert "previewDialog.setPreviewOrigin(cameraButton)" in GROUP
    geometry = java_block(STYLE, "void clip(View host, Canvas canvas, float progress)")
    assert "origin.getLocationOnScreen(originOnScreen)" in geometry
    assert "host.getLocationOnScreen(hostOnScreen)" in geometry
    assert "origin.getWidth()" in geometry and "origin.getHeight()" in geometry
    assert "host.getWidth()" in geometry and "host.getHeight()" in geometry
    draw = java_block(STYLE, "public void drawBackground(")
    assert "centeredBroadcast ? .5f : .35f" in draw
    for name in ("PrivateVideoPreviewDialog", "PrivateVideoPreviewDialogNew"):
        src = (VOIP / (name + ".java")).read_text()
        assert "MaterialCallStyle.backdrop(context, material, true)" in src
        assert "materialReveal.clip(this, canvas," in src
        dismiss = java_block(src, "public void dismiss(boolean screencast, boolean apply)")
        assert "if (material != null && !apply)" in dismiss
        assert "onDismiss(screencast, apply)" in dismiss
        assert "saveLastCameraBitmap()" in dismiss
