from pathlib import Path
import re
from java_source import java_block
ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'TMessagesProj/src/main/java/org/telegram/ui'
CASES = ('PhotoAlbumPickerActivity', 'PhotoPickerActivity', 'Components/ChatAttachAlert')


def declarations(source, prefix):
    start = source.index(prefix)
    line = source[start:source.index('\n', start)].strip()
    return line if line.endswith(';') else java_block(source, prefix) + ';'


def extract(case):
    source = (JAVA / (case + '.java')).read_text(encoding='utf-8')
    attach = case.startswith('Components/')
    wrapper = declarations(source, 'writeButtonContainer = new FrameLayout(context)')
    child = declarations(source, 'writeButton = new ChatActivityEnterView.SendButton(' if attach else 'writeButton = new ImageView(context)')
    props = '\n'.join(re.findall(r'^\s*writeButton(?:Container)?\.set(?:ImportantForAccessibility|FocusableInTouchMode|Focusable)\([^\n]+\);$', source, re.M))
    assert source.count('writeButton.setOnClickListener(') == 1 and source.count('writeButton.setOnLongClickListener(') == 1
    assert 'writeButtonContainer.setOnClickListener(' not in source and 'writeButtonContainer.setOnLongClickListener(' not in source
    assert 'writeButtonContainer.addView(writeButton, LayoutHelper.createFrame(' in source
    assert 'setLayoutViews(' not in source or 'writeButtonContainer = button;' in source
    return (wrapper + '\n' + child + '\n' + props).replace('app.exteraless.features.BuiltInFeatures.', 'BuiltInFeatures.').replace('app.exteraless.settingslist.ExpressiveStyle.', 'ExpressiveStyle.')
