"""Round-video camera geometry and preservation of the actual recording entry point."""
from pathlib import Path
import unittest
import re

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'
CAMERA = (ROOT / 'org/telegram/ui/Components/InstantCameraView.java').read_text()
SLIDER = (ROOT / 'app/exteraless/camera/InstantCameraZoomSlider.java').read_text()
CHAT = (ROOT / 'org/telegram/ui/ChatActivity.java').read_text()


class RoundCameraLayoutTest(unittest.TestCase):
    def test_preview_and_zoom_do_not_collide_with_recording_controls(self):
        measure = java_block(CAMERA, 'protected void onMeasure(')
        size = java_block(CAMERA, 'private static int fitPreviewSize(')
        position = java_block(SLIDER, 'private void applyPosition()')
        self.assertIn('width >= dp(540) && available < dp(400)', measure)
        self.assertIn('Math.min(dp(20), available / 8)', measure)
        self.assertIn('width - dp(28)', size)
        reserve_wide, reserve_stack = map(int, re.search(r'dp\(wide \? (\d+) : (\d+)\)', size).groups())
        offset = int(re.search(r'polishedPosition \? (\d+)f :', position)[1])
        # Visible pill/ruler begins 64dp above the bottom of its measured view.
        for w, h in ((360, 630), (393, 688), (600, 900), (800, 295), (540, 230), (420, 290)):
            with self.subTest(width=w, usable_height=h):
                wide = w >= 540 and h < 400
                preview = max(1, min(w - 28, h - (reserve_wide if wide else reserve_stack)))
                center_offset = -min(20, h // 8)
                if not wide:
                    center_offset = min(center_offset, (h - preview) / 2 - 140)
                center = h / 2 + max(center_offset, (preview - h) / 2)
                top, bottom = center - preview / 2, center + preview / 2
                slider_top = h - 64 if wide else bottom + offset - 64
                slider_bottom = slider_top + 64
                self.assertGreaterEqual(top, 6)
                self.assertLessEqual(bottom + 10, slider_top)
                if wide:
                    # Even a fully expanded 304dp ruler fits between the 112dp camera cluster and the pause button.
                    self.assertGreaterEqual((w - 304) / 2, 112)
                    self.assertEqual(slider_top + 24, h - 40)
                    self.assertLessEqual(slider_bottom, h)
                else:
                    self.assertLessEqual(slider_bottom + 8, h - 56)

    def test_native_entry_points_and_theme_are_preserved(self):
        self.assertIn('plateCamera::getPlateButtonsCenterY', CHAT)
        self.assertIn('switchCameraButton.getHeight() / 2f', CAMERA)
        self.assertIn('lp.setMarginStart(on ? dp(8) : 0)', CAMERA)
        self.assertIn('Theme.key_featuredStickers_addButton, resourcesProvider', java_block(CAMERA, 'protected void onDraw(Canvas canvas) {\n        float x = cameraContainer.getX();'))
        self.assertIn('canvas.drawOval(rect, paint)', CAMERA)
        self.assertIn('canvas.drawArc(rect, -90, 360 * progress, false, paint)', CAMERA)
        self.assertIn('zoomSlider.setOnCameraZoomChangeListener(this::onZoomSliderChanged)', CAMERA)
        self.assertIn('switchCameraButton.setOnClickListener', CAMERA)
        self.assertIn('flashButton.setOnClickListener', CAMERA)
        self.assertIn('flashButton.setOnLongClickListener', CAMERA)
        for backend in ('CAMERA_1', 'CAMERA_2', 'CAMERA_X'):
            self.assertIn(backend, SLIDER)
        self.assertIn('super.onTouchEvent(event)', java_block(SLIDER, 'public boolean onTouchEvent('))


if __name__ == '__main__':
    unittest.main()
