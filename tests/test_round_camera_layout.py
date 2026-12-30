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
    def test_original_preview_and_zoom_layout_restored(self):
        self.assertNotIn('private static int fitPreviewSize(', CAMERA)
        self.assertNotIn('polishedPosition', SLIDER)
        self.assertIn('protected void onMeasure(', CAMERA)

    def test_native_entry_points_and_theme_are_preserved(self):
        self.assertIn('plateCamera::getPlateButtonsCenterY', CHAT)
        self.assertIn('zoomSlider.setOnCameraZoomChangeListener(this::onZoomSliderChanged)', CAMERA)
        self.assertIn('switchCameraButton.setOnClickListener', CAMERA)
        self.assertIn('flashButton.setOnClickListener', CAMERA)
        self.assertIn('flashButton.setOnLongClickListener', CAMERA)
        for backend in ('CAMERA_1', 'CAMERA_2', 'CAMERA_X'):
            self.assertIn(backend, SLIDER)
        self.assertIn('super.onTouchEvent(event)', java_block(SLIDER, 'public boolean onTouchEvent('))


if __name__ == '__main__':
    unittest.main()
