"""The group/private broadcast previews use the same back control as the call itself."""
from pathlib import Path
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui"
CALL = (ROOT / "GroupCallActivity.java").read_text()
STYLE = (ROOT / "Components/voip/MaterialCallStyle.java").read_text()
ACTION_BAR = (ROOT / "ActionBar/ActionBar.java").read_text()


def test_broadcast_header_actual_group_and_private_entrypoints():
    group_camera = java_block(CALL, "cameraButton.setOnClickListener((View) ->")
    assert "parentActivity.checkSelfPermission(Manifest.permission.CAMERA)" in group_camera
    assert "parentActivity.requestPermissions(new String[]{Manifest.permission.CAMERA}, 104)" in group_camera
    assert "new PrivateVideoPreviewDialog(context, true," in group_camera
    assert "service.setupCaptureDevice(screencast, showMicIcon)" in group_camera
    assert "container.addView(previewDialog)" in group_camera
    assert "new PrivateVideoPreviewDialogNew(fragmentView.getContext()," in (ROOT / "VoIPFragment.java").read_text()
    assert "actionBar.setBackButtonImage(R.drawable.ic_ab_back)" in CALL
    assert "MaterialCallStyle.alignGroupHeaderBack(getBackButton(), materialCallPalette)" in CALL

    # Native ActionBar owns accessibility and the back click; the preview keeps both.
    create = java_block(ACTION_BAR, "private void createBackButtonImage(")
    assert "actionBarMenuOnItemClick.onItemClick(-1)" in create
    assert "setContentDescription(LocaleController.getString(R.string.AccDescrGoBack))" in create
    image = java_block(ACTION_BAR, "public void setBackButtonImage(")
    assert "backButtonImageView.setImageResource(resource)" in image
    assert "backButtonImageView.setColorFilter(" in image

    for name in ("PrivateVideoPreviewDialog", "PrivateVideoPreviewDialogNew"):
        src = (ROOT / ("Components/voip/" + name + ".java")).read_text()
        constructor = java_block(src, "public " + name + "(Context context,")
        assert "if (material == null) {\n            actionBar.setBackButtonDrawable(new BackDrawable(false));" in constructor
        assert "actionBar.setBackButtonImage(R.drawable.ic_ab_back)" in constructor
        assert "actionBar.getBackButton().addOnLayoutChangeListener" in constructor
        assert "MaterialCallStyle.alignBroadcastHeaderBack((ImageView) button)" in constructor
        assert "ChatHeaderUiHelper.getHeaderButtonIconColor(null)" in constructor
        assert "MaterialCallStyle.alignBackButton(button, material)" not in constructor
        back = java_block(src, "public void onItemClick(int id)", after="actionBar.setActionBarMenuOnItemClick")
        assert "if (id == -1)" in back and "dismiss(false, false)" in back
        positive = java_block(src, "positiveButton.setOnClickListener(view ->")
        assert "isDismissed" in positive
        assert "mediaProjectionManager.createScreenCaptureIntent()" in positive
        assert "LaunchActivity.SCREEN_CAPTURE_REQUEST_CODE" in positive
        assert "dismiss(false, true)" in positive
        assert "VoIPService.getSharedInstance().switchCamera()" in src
        assert "onDismiss(screencast, apply)" in java_block(src, "public void dismiss(boolean screencast, boolean apply)")
    # Geometry is the same real function, tested across presets/densities by
    # test_group_call_header_style.py; no separate preview offsets or glyph sizes.
    style = java_block(STYLE, "private static void alignHeaderBack(")
    assert "Math.min(dp(46)" in style
    assert "ChatHeaderUiHelper.getEdgeMargin()" in style
    broadcast = java_block(STYLE, "public static void alignBroadcastHeaderBack(")
    assert "ChatHeaderUiHelper.getHeaderButtonFillColor(null)" in broadcast
    assert "ChatHeaderUiHelper.getHeaderButtonIconColor(null)" in broadcast
    assert "alignHeaderBack(button," in broadcast
