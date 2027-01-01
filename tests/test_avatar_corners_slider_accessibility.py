from pathlib import Path
import subprocess
import xml.etree.ElementTree as ET
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'TMessagesProj/src/main/java'
SRC = JAVA / 'app/exteraless/appearance/AvatarCornersSeekBar.java'
SEEK = JAVA / 'org/telegram/ui/Components/SeekBarView.java'
A11Y = JAVA / 'org/telegram/ui/Components/SeekBarAccessibilityDelegate.java'
RES = ROOT / 'TMessagesProj/src/main/res'


@pytest.fixture(scope='module')
def compiled(tmp_path_factory):
    src = SRC.read_text(encoding='utf-8')
    start = src.index('seekBarView.setDelegate(new SeekBarView.SeekBarViewDelegate() {')
    finish = src.index('});', start) + len('});')
    delegate = src[start:finish]
    actual = '\n'.join(java_block(src, s) for s in (
        'public void setValue(int value)', 'public void setProgress(float progress)',
        'private void applyProgress(float progress, boolean fromUser)',
        'public void setValueSuffix(String suffix)', 'public CharSequence getTextForHeader()'))
    interface = java_block(SEEK.read_text(encoding='utf-8'), 'public interface SeekBarViewDelegate')
    out = tmp_path_factory.mktemp('avatar-slider-a11y')
    (out/'Probe.java').write_text(PROBE.replace('/* INTERFACE */',interface)
                                           .replace('/* DELEGATE */',delegate)
                                           .replace('/* METHODS */',actual), encoding='utf-8')
    subprocess.run(['javac','-encoding','UTF-8','-d',str(out),str(out/'Probe.java')],
                   check=True,capture_output=True,text=True)
    return out


def strings(locale):
    path = RES / ('values-ru-rRU' if locale=='ru' else 'values') / 'strings_oe_appearance.xml'
    return {el.attrib['name']: ''.join(el.itertext()) for el in ET.parse(path).getroot().findall('string')}


@pytest.mark.parametrize('locale', ['ru','en'])
@pytest.mark.parametrize('kind', ['count','opacity','radius','intensity','avatar','null','empty','empty_value'])
def test_named_slider(compiled, locale, kind):
    r = strings(locale)
    if kind=='count':
        args=(r['OESnowCount'],'20','300','20','300','')
    elif kind=='opacity':
        args=(r['OESnowAlpha'],'10%','100%','10','100','%')
    elif kind=='radius':
        args=(r['OEAppearanceSectionRadius'],r['OEAppearanceSectionRadiusOff'],r['OEAppearanceSectionRadiusMax'],'0','28','dp')
    elif kind=='intensity':
        args=(r['OEPredictiveBackIntensity'],r['OEPredictiveBackOff'],r['OEPredictiveBackMax'],'0','200','%')
    elif kind=='avatar':
        args=(r['OEAppearanceAvatarCorners'],r['OEAppearanceAvatarCornersLeft'],r['OEAppearanceAvatarCornersRight'],'0','28','')
    elif kind=='null':
        args=('__NULL__','20','300','20','300','')
    elif kind=='empty':
        args=('','20','300','20','300','')
    else:
        args=(r['OESnowCount'],'','','20','300','')
    result = subprocess.run(['java','-cp',str(compiled),'Probe',locale,*args],capture_output=True,text=True)
    assert result.returncode==0, result.stderr+result.stdout


def test_single_semantic_title_and_current_value():
    src = SRC.read_text(encoding='utf-8')
    assert 'headerTextView.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);' in src
    assert 'headerValue.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);' in src
    assert 'leftTextView.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);' not in src
    assert 'rightTextView.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);' not in src
    assert 'new SeekBarView(context, true, null)' in src
    assert 'return delegate != null ? delegate.getContentDescription() : null;' in SEEK.read_text(encoding='utf-8')
    assert 'info.setText(contentDescription);' in A11Y.read_text(encoding='utf-8')


PROBE=r'''
import java.util.Locale;
public class Probe {
 interface OnDrag{void run(int v);}
 static class SeekBarView {
   /* INTERFACE */
   SeekBarViewDelegate delegate;
   float progress;
   void setDelegate(SeekBarViewDelegate d){delegate=d;}
   void setProgress(float p){progress=p;}
 }
 static class TextView {
   CharSequence label;
   TextView(CharSequence s){label=s;}
   CharSequence getText(){return label;}
 }
 static class AnimatedTextView extends TextView {
   AnimatedTextView(){super("");}
   void cancelAnimation(){}
   void setText(CharSequence s,boolean animate){label=s;}
 }
 static class HapticFeedbackConstants{static final int CLOCK_TICK=4;}
 static class MaterialMotion{static boolean enabled(){return false;}}
 final int min,max;
 float currentValue;
 int roundedValue,calls,lastValue;
 String valueSuffix="";
 final TextView leftTextView,rightTextView;
 final AnimatedTextView headerValue=new AnimatedTextView();
 final SeekBarView seekBarView=new SeekBarView();
 Probe(String title,String left,String right,int min,int max){
   this.min=min;this.max=max;
   leftTextView=new TextView(left);rightTextView=new TextView(right);
   OnDrag onDrag = v -> {calls++;lastValue=v;};
   /* DELEGATE */
 }
 void updateValues(){} // colors are not involved in semantics
 void performHapticFeedback(int type){}
 /* METHODS */
 static void require(boolean value,String what){if(!value)throw new AssertionError(what);}
 String description(){CharSequence s=seekBarView.delegate.getContentDescription();return s==null?null:s.toString();}
 static String expected(String title,String value){
   if(title==null||title.isEmpty())return value;
   return value.isEmpty()?title:title+", "+value;
 }
 void check(String title,String value){require(expected(title,value).equals(description()),"expected="+expected(title,value)+" got="+description());}
 public static void main(String[] args){
   Locale.setDefault(Locale.forLanguageTag(args[0]));
   String title=args[1].equals("__NULL__")?null:args[1], left=args[2],right=args[3],suffix=args[6];
   int min=Integer.parseInt(args[4]),max=Integer.parseInt(args[5]);
   Probe p=new Probe(title,left,right,min,max);
   p.setValueSuffix(suffix);
   p.setValue(min);
   String begin=suffix.isEmpty()?left.toUpperCase():left;
   String end=suffix.isEmpty()?right.toUpperCase():right;
   p.check(title,begin);
   require(p.calls==0&&p.seekBarView.progress==0f,"initial binding does not write");
   p.seekBarView.delegate.onSeekBarDrag(true,.5f);
   int half=Math.round(min+(max-min)*.5f);
   String value=suffix.isEmpty()?String.valueOf(half):half+" "+suffix;
   p.check(title,value);
   require(p.calls==1&&p.lastValue==half,"one actual callback");
   p.headerValue.label="stale animation";
   p.check(title,value); // model text, never stale animated header
   p.seekBarView.delegate.onSeekBarDrag(true,.5f);
   require(p.calls==1,"same rounded progress does not write twice");
   p.seekBarView.delegate.onSeekBarDrag(true,1f);
   p.check(title,end);
   require(p.calls==2&&p.lastValue==max,"one endpoint callback");
   p.setValue(min);
   p.check(title,begin);
   require(p.calls==2&&p.seekBarView.progress==0f&&begin.contentEquals(p.headerValue.getText()),"reset changes semantic and displayed label without writing");
 }
}
'''
