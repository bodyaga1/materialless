"""Conservative font-metric regression for the reset control, not a device render."""
from pathlib import Path
import re

import pytest
from PIL import ImageFont

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'TMessagesProj/src/main/java/app/exteraless/settings/ScrollAnimationSettingsActivity.java'
FONT = ROOT / 'TMessagesProj/src/main/assets/fonts/rmedium.ttf'
SOURCE = JAVA.read_text(encoding='utf-8')
RESET = SOURCE.split('TextView reset =', 1)[1].split('content.addView(reset, resetParams);', 1)[0]
LABEL = re.search(r'ExpressiveStyle.label\(context, tr\("([^"]+)", "([^"]+)"\),\s*(\d+),', RESET)
PADDING = re.search(r'content.setPadding\(dp\((\d+)\), dp\(\d+\), dp\((\d+)\), dp\(\d+\)\);', SOURCE)


def measured_height(text, font, width):
    lines = ['']
    for word in text.split():
        candidate = (lines[-1] + ' ' + word).strip()
        if lines[-1] and font.getlength(candidate) > width:
            lines.append(word)
        else:
            lines[-1] = candidate
    assert all(font.getlength(line) <= width for line in lines)
    asc, desc = font.getmetrics()
    return len(lines) * (asc + desc)


@pytest.mark.parametrize('width', [280, 320, 360])
@pytest.mark.parametrize('scale', [1., 1.15, 1.3, 1.75, 2.])
@pytest.mark.parametrize('label', LABEL.groups()[:2])
def test_reset_label_fits(width, scale, label):
    assert f'"{label}"' in RESET
    font = ImageFont.truetype(str(FONT), round(int(LABEL[3]) * scale))
    # API <= 33 linear SP approximation, body uses 14dp on each side.
    natural = measured_height(label, font, width - int(PADDING[1]) - int(PADDING[2]))
    params = re.search(r'new LinearLayout.LayoutParams\(-1,\s*(dp\(\d+\)|-2)\)', RESET)
    assert params
    minimum = re.search(r'reset.setMinHeight\(dp\((\d+)\)\)', RESET)
    height = max(natural, int(minimum.group(1)) if minimum else 0) if params.group(1) == '-2' else int(re.search(r'\d+', params.group(1)).group())
    assert height >= natural, f'{label} at {width}dp/{scale}x requires {natural}dp, actual {height}dp'
    assert height >= 52
    if scale == 1:
        assert height == 52


def test_reset_retains_action_and_font_policy():
    style = (JAVA.parents[1] / 'settingslist/ExpressiveStyle.java').read_text(encoding='utf-8')
    label = style.split('public static TextView label(', 1)[1].split('return v;', 1)[0]
    assert 'COMPLEX_UNIT_SP' in label and 'setIncludeFontPadding(false)' in label
    assert 'AndroidUtilities.bold()' in label
    assert re.findall(r'BuiltInFeatures.setInt\(BuiltInFeatures\.(\w+), (\d+)\);', RESET) == [
        ('SCROLL_APPEAR_SPEED', '100'), ('SCROLL_APPEAR_DISTANCE', '100'),
        ('SCROLL_APPEAR_SCALE', '100'), ('SCROLL_APPEAR_BOUNCE', '50'), ('SCROLL_BLUR_STRENGTH', '1'),
    ]
    assert 'for (AnimationSlider slider : refreshControls) slider.refresh();' in RESET
    assert 'reset.setGravity(Gravity.CENTER)' in RESET
    assert 'resetParams.topMargin = dp(12)' in RESET
    assert 'scroll.addView(content, new ScrollView.LayoutParams(-1, -2));' in SOURCE
