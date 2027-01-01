"""Conservative font-metric/source regression; not an Android device render."""
from pathlib import Path
import re

import pytest
from PIL import ImageFont

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'TMessagesProj/src/main/java/app/exteraless/settings/ScrollAnimationSettingsActivity.java'
FONT = ROOT / 'TMessagesProj/src/main/assets/fonts/rmedium.ttf'
SOURCE = JAVA.read_text(encoding='utf-8')
PREVIEW = SOURCE.split('private RecyclerListView createPreview(', 1)[1].split('private void addSlider(', 1)[0]
NAMES = re.findall(r'tr\("([^"]+)", "([^"]+)"\)', PREVIEW.split('String[] names =', 1)[1].split(';', 1)[0])
FONT_SIZE = int(re.search(r'ExpressiveStyle\.label\(context, "", (\d+), colors\.text, true\)', PREVIEW)[1])


def padding(owner, text):
    value = r'(?:dp\((\d+)\)|0)'
    match = re.search(rf'{owner}\.setPadding\({value}, {value}, {value}, {value}\);', text)
    assert match, f'padding not found: {owner}'
    return [int(number or 0) for number in match.groups()]


def horizontal_padding(owner, text):
    left, _, right, _ = padding(owner, text)
    return left + right


def natural_height(text, font, width):
    # All words in the shipped RU/EN sample labels fit at the tested sizes.
    # Approximate native wrapping at word boundaries without a device renderer.
    lines = ['']
    for word in text.split():
        candidate = (lines[-1] + ' ' + word).strip()
        if lines[-1] and font.getlength(candidate) > width:
            lines.append(word)
        else:
            lines[-1] = candidate
    assert all(font.getlength(line) <= width for line in lines)
    ascent, descent = font.getmetrics()
    return len(lines) * (ascent + descent)


def row_height(natural):
    params = re.search(r'new RecyclerView\.LayoutParams\(-1,\s*(dp\(\d+\)|-2|RecyclerView\.LayoutParams\.WRAP_CONTENT)\)', PREVIEW)
    assert params
    minimum = re.search(r'label\.setMinHeight\(dp\((\d+)\)\)', PREVIEW)
    if params[1].startswith('dp('):
        return int(re.search(r'\d+', params[1])[0])
    return max(natural, int(minimum[1]) if minimum else 0)


@pytest.mark.parametrize('width', [280, 320, 360])
@pytest.mark.parametrize('scale', [1., 1.3, 1.6, 1.75, 2.])
@pytest.mark.parametrize('label', [label for pair in NAMES for label in pair])
def test_preview_row_contains_label(width, scale, label):
    # Linear SP conversion is applicable on pre-Android 14; on newer versions
    # the OS uses nonlinear scaling. This intentionally models the larger
    # linear case with the app's actual bundled medium font.
    font = ImageFont.truetype(str(FONT), round(FONT_SIZE * scale))
    text_width = width - horizontal_padding('content', SOURCE) - horizontal_padding('preview', PREVIEW) - horizontal_padding('label', PREVIEW)
    _, top, _, bottom = padding("label", PREVIEW)
    natural = natural_height(label, font, text_width) + top + bottom
    height = row_height(natural)
    assert height >= natural, f'{label} at {width}dp/{scale}x needs {natural}dp, row has {height}dp (text width {text_width}dp)'
    assert height >= 54
    if scale == 1:
        assert height == 54, 'stock row geometry must remain 54dp'


def test_preview_retains_scroll_viewport_and_spacing():
    assert len(NAMES) == 12
    assert 'content.addView(createPreview(context), new LinearLayout.LayoutParams(-1, dp(196)));' in SOURCE
    assert 'preview.setLayoutManager(new LinearLayoutManager(context));' in PREVIEW
    assert 'params.topMargin = params.bottomMargin = dp(3);' in PREVIEW
    assert 'label.setGravity(Gravity.CENTER_VERTICAL);' in PREVIEW
    left, top, right, bottom = padding("label", PREVIEW)
    assert left == right == 18 and top == bottom
    assert 'label.setSingleLine' not in PREVIEW and 'label.setMaxLines' not in PREVIEW
    assert 'getParent().requestDisallowInterceptTouchEvent(true);' in PREVIEW
    assert 'getParent().requestDisallowInterceptTouchEvent(false);' in PREVIEW
    style = (JAVA.parents[1] / 'settingslist/ExpressiveStyle.java').read_text(encoding='utf-8')
    label = style.split('public static TextView label(', 1)[1].split('return v;', 1)[0]
    assert 'COMPLEX_UNIT_SP' in label and 'setIncludeFontPadding(false)' in label
