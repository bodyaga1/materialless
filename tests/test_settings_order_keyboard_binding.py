"""Exercise the actual move-menu and handle binding without API26 auto-focus."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

SOURCE = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/settings/MaterialSettingsListActivity.java"


@pytest.mark.skipif(not shutil.which("javac") or not shutil.which("java"), reason="requires JDK")
@pytest.mark.parametrize("scenario", ["keyboard", "handle", "dismissed"])
def test_move_controls_are_focusable_and_large_enough(tmp_path, scenario):
    source = SOURCE.read_text(encoding="utf-8")
    binding_start = source.index("FrameLayout handle = new FrameLayout(getContext());")
    binding_end = source.index("LinearLayout bars =", binding_start)
    binding = source[binding_start:binding_end]
    methods = "\n".join(java_block(source, method) for method in (
        "private void showMoveOptions(", "private boolean moveById(", "private boolean commitMove("))
    harness = """
import java.util.*;

class KeyboardOrder {
    static final int IMPORTANT_FOR_ACCESSIBILITY_YES=1;
    static class Context {}
    final Context context=new Context();
    Context getContext(){return context;}
    Context getParentActivity(){return context;}
    Theme.ResourcesProvider getResourceProvider(){return null;}
    static String tr(String ru,String en){return en;}
    int dp(float d){return (int)Math.ceil(d);}
    interface Click { void accept(View v); }
    static class AccessibilityNodeInfo {
        static final int ACTION_ACCESSIBILITY_FOCUS=64;
        boolean isAccessibilityFocused(){return true;}
        void recycle(){}
    }
    static class View {
        boolean focusable,focused,accessibilityFocused;
        int minimumHeight,important;
        String description;
        Object tag,background;
        Click click;
        void setFocusable(boolean b){focusable=b;}
        void setImportantForAccessibility(int i){important=i;}
        void setMinimumHeight(int h){minimumHeight=h;}
        void setTag(Object t){tag=t;}
        void setContentDescription(CharSequence text){description=text.toString();}
        void setBackground(Object drawable){background=drawable;}
        // Android API24/25: clicking a view does NOT implicitly make it focusable.
        void setOnClickListener(Click c){click=c;}
        boolean isFocused(){return focused;}
        AccessibilityNodeInfo createAccessibilityNodeInfo(){return new AccessibilityNodeInfo();}
        boolean isAttachedToWindow(){return true;}
        void post(Runnable runnable){runnable.run();}
        boolean requestFocus(){focused=focusable;return focused;}
        boolean performAccessibilityAction(int action,Object bundle){accessibilityFocused=true;return true;}
        void keyboardClick(){if(focusable&&click!=null)click.accept(this);}
    }
    static class ViewGroup extends View {}
    static class FrameLayout extends ViewGroup { FrameLayout(Context c){} }
    static class LinearLayout extends ViewGroup {
        static final int VERTICAL=1;
        static class LayoutParams {LayoutParams(int w,int h){}}
        ArrayList<View> children=new ArrayList<>();
        LinearLayout(Context c){}
        void setOrientation(int n){}
        void addView(View v,LayoutParams lp){children.add(v);}
        View findViewWithTag(Object t){for(View v:children)if(Objects.equals(v.tag,t))return v;return null;}
    }
    static class Theme {
        static class ResourcesProvider {}
        static final int key_listSelector=1, RIPPLE_MASK_ALL=2;
        static int getColor(int n){return n;}
        static Object createSelectorDrawable(int c,int mask){return new Object();}
    }
    static class SettingsListTweaks {
        static final Map<Integer,Integer> groups=new HashMap<>();
        static int groupOf(int id){return groups.getOrDefault(id,-1);}
    }
    static class BuiltInFeatures {static boolean expressiveSettings(){return true;}}
    static class MslConfig {static void setItemGroup(int id,int group){SettingsListTweaks.groups.put(id,group);}}
    static class AlertDialog {
        interface Selection {void select(AlertDialog dialog,int which);}
        static class AlertDialogCell extends FrameLayout {
            String title;
            AlertDialogCell(Context c,Object resources){super(c);}
            void setTextAndIcon(CharSequence t,int icon){title=t.toString();}
        }
        static class Builder {
            final AlertDialog dialog=new AlertDialog();
            final Context context;
            Builder(Context c){context=c;}
            Builder(Context c,Object resources){context=c;}
            Builder setTitle(CharSequence title){return this;}
            Builder setItems(CharSequence[] items,Selection callback){
                // Match AlertDialog.java: creates a cell, sets only click listener,
                // and dismisses after the callback.
                dialog.content=new LinearLayout(context);
                for(int i=0;i<items.length;i++){
                    int which=i;AlertDialogCell cell=new AlertDialogCell(context,null);
                    cell.setTextAndIcon(items[i],0);
                    cell.setOnClickListener(v->{callback.select(dialog,which);dialog.dismiss();});
                    dialog.content.addView(cell,new LinearLayout.LayoutParams(-1,48));
                }
                return this;
            }
            Builder setView(View view){dialog.content=(LinearLayout)view;return this;}
            Builder setNegativeButton(CharSequence text,Selection callback){return this;}
            AlertDialog create(){return dialog;}
        }
        LinearLayout content;
        boolean dismissed;
        void dismiss(){dismissed=true;}
        boolean isDismissed(){return dismissed;}
    }
    final ArrayList<Integer> knownIds=new ArrayList<>(List.of(11,22,33));
    final ArrayList<String> knownTitles=new ArrayList<>(List.of("one","two","three"));
    LinearLayout list=new LinearLayout(context);
    int drag=-1,saves=0,rebinds=0;
    AlertDialog shown;
    boolean isAttachedToWindow(){return true;}
    void saveOrder(){saves++;}
    void bindItems(){
        rebinds++;
        list.children.clear();
        for(Integer id:knownIds){
            View next=new View();next.setTag(id);next.setFocusable(true);
            list.addView(next,new LinearLayout.LayoutParams(-1,48));
        }
    }
    void showDialog(AlertDialog dialog){shown=dialog;}
    FrameLayout handleBinding(){
        int itemId=22;String itemTitle="two";
        // HANDLE
        return handle;
    }
    // METHODS
    void check(boolean yes,String reason){if(!yes)throw new AssertionError(reason);}
    void verifyKeyboard(){
        View source=new View();source.setFocusable(true);source.requestFocus();
        SettingsListTweaks.groups.put(11,1);SettingsListTweaks.groups.put(22,2);
        showMoveOptions(22,"two",source);
        check(shown!=null&&shown.content.children.size()==2,"missing choices");
        for(View option:shown.content.children){
            check(option.focusable,"Move Up/Down inaccessible to keyboard on API24");
            check(option.important==IMPORTANT_FOR_ACCESSIBILITY_YES&&option.description!=null,"missing accessibility label");
        }
        shown.content.children.get(0).keyboardClick();
        check(shown.dismissed&&knownIds.equals(List.of(22,11,33)),"keyboard choice failed to move card");
        check(saves==1&&rebinds==1&&SettingsListTweaks.groupOf(22)==1,"incorrect reorder/group persistence");
        View moved=list.findViewWithTag(22);
        check(moved.focused&&moved.accessibilityFocused,"stable-id focus not restored");
        showMoveOptions(22,"two",moved);
        check(shown.content.children.size()==1,"boundary move-up offered");
        shown.content.children.get(0).keyboardClick();
        check(knownIds.equals(List.of(11,22,33)),"move down lost stable identity");
    }
    void verifyDismissed(){
        View source=new View();source.setFocusable(true);source.requestFocus();
        SettingsListTweaks.groups.put(11,1);SettingsListTweaks.groups.put(22,2);
        showMoveOptions(22,"two",source);
        AlertDialog initial=shown;
        initial.content.children.get(0).keyboardClick();
        check(knownIds.equals(List.of(22,11,33))&&saves==1,"first choice not committed");
        // A second click already queued on a different row in the same dialog
        // must never undo the first selection after the window is dismissed.
        initial.content.children.get(1).keyboardClick();
        check(knownIds.equals(List.of(22,11,33))&&saves==1&&rebinds==1,"dismissed dialog committed another move");
        showMoveOptions(22,"two",list.findViewWithTag(22));
        shown.dismiss();
        shown.content.children.get(0).keyboardClick();
        check(knownIds.equals(List.of(22,11,33))&&saves==1&&rebinds==1,"cancelled dialog committed a move");
    }
    void verifyHandle(){
        FrameLayout handle=handleBinding();
        check(handle.focusable&&handle.click!=null,"handle cannot be activated by keyboard");
        check(handle.minimumHeight>=48,"narrow legacy row's drag handle is below 48dp");
        check(handle.background!=null,"no visible keyboard focus selector");
    }
    public static void main(String[] args){
        KeyboardOrder probe=new KeyboardOrder();
        if(args[0].equals("keyboard"))probe.verifyKeyboard(); else if(args[0].equals("dismissed"))probe.verifyDismissed(); else probe.verifyHandle();
    }
}
"""
    java = tmp_path / "KeyboardOrder.java"
    java.write_text(harness.replace("// HANDLE", binding).replace("// METHODS", methods), encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(tmp_path), str(java)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "KeyboardOrder", scenario], check=True)
