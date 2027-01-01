from pathlib import Path
import subprocess
import pytest

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / 'TMessagesProj/src/main/java/org/telegram/ui/Components/ShareAlert.java'


@pytest.fixture(scope='module')
def compiled(tmp_path_factory):
    src = SOURCE.read_text(encoding='utf-8')
    start = src.index('            timestampLayout = new LinearLayout(context)')
    end = src.index('            timestampFrameLayout.addView(timestampLayout,', start)
    body = src[start:end]
    assert body.count('updateLinkTextView();') == 1
    assert 'timestampCheckbox.setChecked(!timestampCheckbox.isChecked(), true);' in body
    assert 'sendInternal(' not in body and 'copy' not in body
    out = tmp_path_factory.mktemp('timestamp_accessibility')
    package = out / 'android/widget'
    package.mkdir(parents=True)
    (package / 'CheckBox.java').write_text('package android.widget; public class CheckBox {}')
    (out / 'Probe.java').write_text(PROBE.replace('/* ACTUAL_ROW */', body), encoding='utf-8')
    subprocess.run(['javac', '-d', str(out), str(out/'Probe.java'),
                    str(package/'CheckBox.java')], check=True, capture_output=True, text=True)
    return out


@pytest.mark.parametrize('case', ['role','children','checkable','text','event','focus','callback'])
def test_actual_timestamp_row(compiled, case):
    run = subprocess.run(['java','-cp',str(compiled),'Probe',case], capture_output=True,text=True)
    assert run.returncode == 0, run.stderr + run.stdout


PROBE = r'''
public class Probe {
 static class AccessibilityEvent {
  boolean checked; CharSequence className;
  public void setChecked(boolean value) { checked=value; }
 }
 static class AccessibilityNodeInfo {
  CharSequence className, text; boolean checkable, checked, clickable;
  public void setCheckable(boolean c) { checkable=c; }
  public void setChecked(boolean c) { checked=c; }
  public void setText(CharSequence t) { text=t; }
 }
 interface Click { void run(View v); }
 static class View {
  static final int IMPORTANT_FOR_ACCESSIBILITY_AUTO=0, IMPORTANT_FOR_ACCESSIBILITY_YES=1, IMPORTANT_FOR_ACCESSIBILITY_NO=2;
  int important=0; boolean focusable, inTouchMode; Click click;
  public CharSequence getAccessibilityClassName(){ return "android.view.View"; }
  public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info){
   info.className=getAccessibilityClassName(); info.clickable=click!=null;
  }
  public void onInitializeAccessibilityEvent(AccessibilityEvent e){ e.className=getAccessibilityClassName(); }
  public void setImportantForAccessibility(int v){ important=v; }
  public void setFocusableInTouchMode(boolean v){ inTouchMode=v; if(v) focusable=true; }
  public void setFocusable(boolean v){ focusable=v; }
  public void setOnClickListener(Click l){ click=l; }
  public void performClick(){ if(click != null) click.run(this); }
  public void setPadding(int... v){}
  public void setClipToPadding(boolean v){}
 }
 static class LinearLayout extends View {
  static final int HORIZONTAL=0;
  LinearLayout(Object c){}
  public CharSequence getAccessibilityClassName(){ return "android.widget.LinearLayout"; }
  public void setOrientation(int v){}
  public void addView(View child,Object params){}
 }
 static class TextView extends View {
  CharSequence label; TextView(Object c){}
  public void setTextSize(int unit,int size){}
  public void setText(CharSequence t){ label=t; }
  public CharSequence getText(){ return label; }
 }
 static class CheckBox2 extends View {
  boolean checked; CheckBox2(Object c,int s,Object p){}
  public void setColor(int... c){}
  public void setDrawUnchecked(boolean v){}
  public void setDrawBackgroundAsArc(int v){}
  public void setChecked(boolean v, boolean animation){ checked=v; }
  public boolean isChecked(){ return checked; }
 }
 static class Theme {
  static final int key_listSelector=1,key_radioBackgroundChecked=2,key_checkboxDisabled=3,key_checkboxCheck=4,key_dialogTextBlack=5;
  static Object createRadSelectorDrawable(int... v){ return null; }
 }
 static class ThemeBind {
  static void selectorBackground(Object... v){}
  static Object of(int v){ return null; }
  static void textColor(Object... v){}
 }
 static class LayoutHelper {
  static final int WRAP_CONTENT=-2;
  static Object createLinear(int... v){ return null; }
 }
 static class Gravity { static final int CENTER_VERTICAL=16; }
 static class TypedValue { static final int COMPLEX_UNIT_DIP=1; }
 static class R { static class string { static final int VideoShareAddTimestamp=1; } }
 static class LocaleController { static String formatString(int id,String duration){ return "Start at "+duration; } }
 static class AndroidUtilities { static String formatShortDuration(int seconds){ return "0:"+seconds; } }
 static class ScaleStateListAnimator { static void apply(Object... v){} }
 final Object context=new Object(), resourcesProvider=new Object();
 LinearLayout timestampLayout; CheckBox2 timestampCheckbox; TextView timestampTextView;
 int calls, video_timestamp=42;
 static int dp(int v){return v;} static int getThemedColor(int v){return v;}
 void updateLinkTextView(){calls++;}
 void create(){ /* ACTUAL_ROW */ }
 AccessibilityNodeInfo node(){ AccessibilityNodeInfo n=new AccessibilityNodeInfo();timestampLayout.onInitializeAccessibilityNodeInfo(n);return n; }
 AccessibilityEvent event(){ AccessibilityEvent e=new AccessibilityEvent();timestampLayout.onInitializeAccessibilityEvent(e);return e; }
 static void require(boolean value,String what){if(!value)throw new AssertionError(what);}
 public static void main(String[] args){
  Probe p=new Probe(); p.create();
  switch(args[0]){
   case "role": require("android.widget.CheckBox".contentEquals(p.node().className)&&p.node().clickable,"role/action owner"); break;
   case "children": require(p.timestampLayout.important==1 && p.timestampCheckbox.important==2 && p.timestampTextView.important==2 && p.timestampCheckbox.click==null && p.timestampTextView.click==null,"one semantic action owner");break;
   case "checkable": require(p.node().checkable&&!p.node().checked,"initial unchecked");p.timestampLayout.performClick();require(p.node().checked,"checked after click");p.timestampLayout.performClick();require(!p.node().checked,"unchecked after second click");break;
   case "text": require("Start at 0:42".contentEquals(p.node().text==null?"":p.node().text),"initial real child label");p.timestampTextView.setText("Начать с 1:15");require("Начать с 1:15".contentEquals(p.node().text),"dynamic localized label");break;
   case "event": p.timestampLayout.performClick();require("android.widget.CheckBox".contentEquals(p.event().className)&&p.event().checked,"checked event");p.timestampLayout.performClick();require(!p.event().checked,"unchecked event");break;
   case "focus": require(p.timestampLayout.focusable&&!p.timestampLayout.inTouchMode,"explicit normal keyboard focus only");break;
   case "callback": require(!p.timestampCheckbox.isChecked()&&p.calls==0,"initial");p.timestampLayout.performClick();require(p.timestampCheckbox.isChecked()&&p.calls==1,"one real click callback");p.timestampLayout.performClick();require(!p.timestampCheckbox.isChecked()&&p.calls==2,"one repeat callback");break;
   default:throw new AssertionError(args[0]);
  }
 }
}
'''
