"""Source-derived preset height budget with the bundled default font (linear SP on API<=33)."""
from pathlib import Path
import math
import re
from PIL import ImageFont
from java_source import java_block

MAIN = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main'


def test_saved_preset_swatches_fit_large_font_without_changing_normal_height():
    source = (MAIN / 'java/app/exteraless/settings/MaterialAccentActivity.java').read_text()
    method = java_block(source, 'private void addPresetButton(')
    create = java_block(source, 'public View createView(')
    style = java_block((MAIN / 'java/app/exteraless/settingslist/ExpressiveStyle.java').read_text(), 'public static TextView label(')
    assert 'COMPLEX_UNIT_SP' in style and 'setIncludeFontPadding(false)' in style and 'AndroidUtilities.bold()' in style
    pad = re.search(r'button.setPadding\(dp\((\d+)\), dp\((\d+)\), dp\((\d+)\), dp\((\d+)\)\)', method)
    form = re.search(r'form.setPadding\(dp\((\d+)\), dp\((\d+)\), dp\((\d+)\), dp\((\d+)\)\)', create)
    vertical, horizontal = int(pad[2])+int(pad[4]), int(pad[1])+int(pad[3])
    outer = int(form[1])+int(form[3])
    size = int(re.search(r'ExpressiveStyle.label\(button.getContext\(\), title, (\d+),', method)[1])
    lp = re.search(r'new LinearLayout.LayoutParams\(0, (dp\((\d+)\)|LinearLayout.LayoutParams.WRAP_CONTENT), 1\)', method)
    fixed = int(lp[2]) if lp[2] else None
    minimum = int(re.search(r'button.setMinimumHeight\(dp\((\d+)\)\)', method)[1])
    min_width = int(re.search(r'button.setMinimumWidth\(dp\((\d+)\)\)', method)[1])
    dot = re.search(r'new LinearLayout.LayoutParams\(dp\((\d+)\), dp\((\d+)\)\)', method)
    dot_w, dot_h = int(dot[1]), int(dot[2])
    gap = int(re.search(r'button.addView\(dots, ExpressiveStyle.row\(-1, -2, 0, (\d+)\)\)', method)[1])
    dot_gap = int(re.search(r'if \(dots.getChildCount\(\) > 0\) params.setMarginStart\(dp\((\d+)\)\)', method)[1])
    card_gap = int(re.search(r'if \(presetButtons.getChildCount\(\) > 0\) params.setMarginStart\(dp\((\d+)\)\)', method)[1])
    cap = int(re.search(r'MAX_PRESETS = (\d+)', source)[1])
    assert 'button.setSelected(selected)' in method and 'button.setOnClickListener(v -> action.run())' in method
    assert 'button.setContentDescription(title.equals("+")' in method
    failures=[]; ordinary=[]; cases=0
    for width in (320,360,393):
        for scale in (1,1.3,1.5,1.7,2):
            font=ImageFont.truetype(str(MAIN/'assets/fonts/rmedium.ttf'), round(size*scale))
            line=sum(font.getmetrics())
            for saved in range(1,cap+1):
                labels=[str(i+1) for i in range(saved)]+(['+'] if saved<cap else [])
                available=max(min_width,(width-outer-(len(labels)-1)*card_gap)//len(labels))-horizontal
                for label in labels:
                    for dots in (0,1,2,3) if label!='+' else (0,):
                        assert max(math.ceil(font.getlength(label)),dots*dot_w+max(0,dots-1)*dot_gap)<=available
                        required=vertical+line+(gap+dot_h if dots else 0)
                        height=fixed if fixed is not None else max(minimum,required)
                        for rtl in (False,True):
                            cases+=1
                            if height<required: failures.append((width,scale,saved,label,dots,rtl,required,height))
                            if scale==1: ordinary.append(height)
    assert cases==1920
    assert set(ordinary)=={54}, 'ordinary 1x height changed'
    assert not failures, f'{len(failures)} clipped preset states: e.g. {failures[-1]}'
    assert 'presetButtons.setGravity(Gravity.CENTER_VERTICAL)' in create


def test_preset_strip_fits_without_horizontal_scroll_and_centers_mixed_cards():
    from itertools import product
    source=(MAIN/'java/app/exteraless/settings/MaterialAccentActivity.java').read_text()
    create=java_block(source,'public View createView(')
    outer=(MAIN/'java/org/telegram/ui/Components/SectionsScrollView.java').read_text()
    assert 'class SectionsScrollView extends ScrollView' in outer and 'onMeasure(' not in outer
    assert 'scroll.addView(form, -1, -2);' in create
    assert 'HorizontalScrollView' not in source
    assert 'form.addView(presetButtons, ExpressiveStyle.row(-1, -2, 0, 0));' in create
    assert 'presetButtons.setGravity(Gravity.CENTER_VERTICAL);' in create
    method=java_block(source,'private void addPresetButton(')
    assert 'button.setMinimumHeight(dp(54));' in method
    assert 'new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1)' in method
    cases=0
    for scale in (1,1.3,1.5,1.7,2):
        font=ImageFont.truetype(str(MAIN/'assets/fonts/rmedium.ttf'),round(16*scale))
        line=sum(font.getmetrics())
        for saved in range(1,6):
            for dotcounts in product(range(4),repeat=saved):
                content=[10+line+(12 if d else 0) for d in dotcounts]+([10+line] if saved<5 else [])
                heights=[max(54,h) for h in content]
                row=max(heights)
                for height,required in zip(heights,content):
                    top=(row-height)//2
                    assert height>=required and top>=0 and top+height<=row
                    assert abs((row-top-height)-top)<=1
                    if scale==1: assert (row,height,top)==(54,54,0)
                cases+=1
    assert cases==6820
