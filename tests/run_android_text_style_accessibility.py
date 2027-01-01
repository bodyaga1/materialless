"""Native node/action probe for extracted TextStyleDialog; synthetic settled RecyclerView positions."""
from pathlib import Path
import json
import sys
import xml.etree.ElementTree as ET
from java_source import java_block
from run_android_formatting import run_instrumentation
ROOT=Path(__file__).resolve().parents[1]
JAVA=ROOT/'TMessagesProj/src/main/java'
RES=ROOT/'TMessagesProj/src/main/res'
PACKAGE='app.materialless.textstyleaccessibilitytest'
def extracted():
    dialog=(JAVA/'app/exteraless/chats/TextStyleDialog.java').read_text(encoding='utf-8')
    cell=(JAVA/'org/telegram/ui/Cells/TextCheckCell.java').read_text(encoding='utf-8')
    start=dialog.index('RecyclerView.Adapter<Holder> adapter = new RecyclerView.Adapter<>() {')
    end=dialog.index('listView.setAdapter(adapter);',start)+len('listView.setAdapter(adapter);')
    adapter=dialog[start:end]
    assert 'return moveItem(ordered, adapter, from, to);' in dialog
    assert 'NaConfig' not in adapter and 'setConfigString' not in adapter
    assert '!isAttachedToWindow()' in adapter
    ids={node.attrib['name'] for node in ET.parse(RES/'values/ids.xml').getroot().findall('item') if node.attrib.get('type')=='id'}
    assert {'acc_action_text_style_up','acc_action_text_style_down'} <= ids
    def strings(path):
        return {el.attrib['name']:''.join(el.itertext()) for el in ET.parse(path).getroot().findall('string')}
    en=strings(RES/'values/strings_oe_player.xml')
    ru=strings(RES/'values-ru-rRU/strings_oe_player.xml')
    labels='\n'.join('case R.string.'+k+' -> russian ? '+json.dumps(ru[k],ensure_ascii=False)+' : '+json.dumps(en[k],ensure_ascii=False)+';'
                     for k in ('OEPlayerMoveUp','OEPlayerMoveDown'))
    return {
        '// ACTUAL_ITEM':java_block(dialog,'private static final class Item'),
        '// ACTUAL_HOLDER':java_block(dialog,'private static final class Holder'),
        '// ACTUAL_MOVE':java_block(dialog,'private static boolean moveItem('),
        '// ACTUAL_ADAPTER':adapter,
        '// ACTUAL_CELL_NODE':java_block(cell,'public void onInitializeAccessibilityNodeInfo('),
        '// ACTUAL_LABELS':labels,
    }
def generate(out):
    template=(ROOT/'tests/android/TextStyleAccessibilityProbe.java').read_text(encoding='utf-8')
    for marker,body in extracted().items():
        assert template.count(marker)==1, marker
        template=template.replace(marker,body)
    (out/'TextStyleAccessibilityProbe.java').write_text('package '+PACKAGE+';\n'+template,encoding='utf-8')
if __name__=='__main__':
    run_instrumentation(sys.argv[1],PACKAGE,'TextStyleAccessibilityProbe','text style accessibility',generate,timeout=60,
        components='<activity android:name=".TextStyleAccessibilityProbe$Host" android:exported="false" android:theme="@android:style/Theme.Material.Light.NoActionBar"/>')
