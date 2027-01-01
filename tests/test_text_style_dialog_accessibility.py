"""Text-style order must be editable without a drag, retaining normal switch actions.

The JVM probe compiles the complete dialog implementation and actual TextCheckCell
node initializer from source. Android UI/adapter APIs are low-level stand-ins;
this validates the action routing and order transaction, not TalkBack itself.
"""
from pathlib import Path
import re
import shutil
import subprocess
import xml.etree.ElementTree as ET

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"
RES = ROOT / "TMessagesProj/src/main/res/values"
SOURCE = JAVA / "app/exteraless/chats/TextStyleDialog.java"


@pytest.fixture(scope="module")
def compiled(tmp_path_factory):
    if not shutil.which("javac"):
        pytest.skip("requires JDK")
    source = SOURCE.read_text()
    dialog = source[source.index("public final class TextStyleDialog {"):].replace(
        "public final class TextStyleDialog {", "static final class TextStyleDialog {", 1
    )
    node_init = java_block((JAVA / "org/telegram/ui/Cells/TextCheckCell.java").read_text(),
                           "public void onInitializeAccessibilityNodeInfo(")
    names = sorted(set(re.findall(r"R\.string\.(\w+)", source)) | {"OEPlayerMoveUp", "OEPlayerMoveDown"})
    strings = ",".join(f"{name}={i}" for i, name in enumerate(names, 1))
    label_map = {node.attrib["name"]: node.text for node in ET.parse(RES / "strings_oe_player.xml").getroot() if node.tag == "string"}
    labels = "\n".join(f'if(id==R.string.{name})return "{label_map[name]}";' if name in label_map
                       else f'if(id==R.string.{name})return "{name}";' for name in names)
    getters = "\n".join(f"ConfigItem {name}(){{return items.computeIfAbsent(\"{name}\", ignored->new ConfigItem());}}"
                        for name in sorted(set(re.findall(r"NaConfig\.INSTANCE\.(get\w+)\(\)", source)) - {"getTextStyleOrder"}))
    out = tmp_path_factory.mktemp("text_style_accessibility")
    path = out / "Probe.java"
    path.write_text(PROBE.replace("/* DIALOG */", dialog).replace("/* BASE_NODE */", node_init)
                    .replace("/* STRINGS */", strings).replace("/* LABELS */", labels).replace("/* GETTERS */", getters))
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(out), str(path)], check=True, capture_output=True, text=True)
    return out


def test_action_ids_are_real_distinct_resource_names():
    root = ET.parse(RES / "ids.xml").getroot()
    ids = [node.attrib["name"] for node in root if node.tag == "item" and node.get("type") == "id"]
    for name in ("acc_action_text_style_up", "acc_action_text_style_down"):
        assert ids.count(name) == 1


@pytest.mark.parametrize("case", ["actions", "move", "edge", "stale", "toggle", "cancel", "drag", "reset"])
def test_text_style_node_and_order_transaction(compiled, case):
    r = subprocess.run(["java", "-cp", str(compiled), "Probe", case], capture_output=True, text=True)
    assert r.returncode == 0, r.stderr + r.stdout


PROBE = r'''
import java.util.*;

public class Probe {
    @interface NonNull {}
    @interface SuppressLint { String value(); }
    static class Context {}
    static class Bundle {}
    static class Typeface {}
    static class R {
        static class string {static final int /* STRINGS */;}
        static class id {static final int acc_action_text_style_up=0x7f010001, acc_action_text_style_down=0x7f010002;}
    }
    static String getString(int id) { /* LABELS */ throw new AssertionError("unknown string"); }
    static class AccessibilityNodeInfo {
        static final int ACTION_CLICK=16;
        static class AccessibilityAction {
            final int id; final CharSequence label;
            AccessibilityAction(int id, CharSequence label){this.id=id;this.label=label;}
        }
        Map<Integer,CharSequence> actions=new HashMap<>();
        CharSequence className, description; boolean checkable, checked;
        void addAction(AccessibilityAction action){actions.put(action.id,action.label);}
        void setClassName(CharSequence n){className=n;}
        void setCheckable(boolean c){checkable=c;}
        void setChecked(boolean c){checked=c;}
        void setContentDescription(CharSequence s){description=s;}
    }
    interface Click {void run(View v);}
    static class View {
        ViewGroup parent; boolean enabled=true,attached=true; Click click;
        void setBackground(Object bg){}
        void setOnClickListener(Click l){click=l;}
        boolean isEnabled(){return enabled;}
        boolean isAttachedToWindow(){return attached;}
        ViewGroup getParent(){return parent;}
        public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info){
            if(click!=null && enabled)info.addAction(new AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK,"Click"));
        }
        public boolean performAccessibilityAction(int action,Bundle args){
            if(action==AccessibilityNodeInfo.ACTION_CLICK && click!=null && enabled){click.run(this);return true;} return false;
        }
    }
    static class ViewGroup extends View {}
    static class TextView {
        CharSequence text="";CharSequence getText(){return text;}
    }
    static class TextCheckCell extends View {
        final TextView textView=new TextView(), valueTextView=new TextView(); boolean checked;
        TextCheckCell(Context c){}
        void setTextAndCheck(CharSequence t,boolean b,boolean d){textView.text=t;checked=b;}
        void setChecked(boolean b){checked=b;}
        boolean isChecked(){return checked;}
        /* BASE_NODE */
    }
    static class RecyclerView extends ViewGroup {
        static final int NO_POSITION=-1;
        static class ViewHolder {
            final View itemView; int position=NO_POSITION;
            ViewHolder(View v){itemView=v;}
            int getAdapterPosition(){return position;}
        }
        abstract static class Adapter<H extends ViewHolder> {
            RecyclerView host;
            public abstract H onCreateViewHolder(ViewGroup parent,int type);
            public abstract void onBindViewHolder(H holder,int position);
            public abstract int getItemCount();
            void notifyItemMoved(int from,int to){host.moves++;host.rows.add(to,host.rows.remove(from));host.updatePositions();}
            void notifyDataSetChanged(){host.rebind();}
        }
        final ArrayList<ViewHolder> rows=new ArrayList<>();
        Adapter adapter; ItemTouchHelper helper; int moves; boolean computing;
        RecyclerView(Context c){}
        void setLayoutManager(Object m){}
        void setAdapter(Adapter value){adapter=value;value.host=this;rebind();}
        void rebind(){
            for(ViewHolder row:rows){row.position=NO_POSITION;row.itemView.parent=null;}
            rows.clear();
            for(int i=0;i<adapter.getItemCount();i++){
                ViewHolder row=adapter.onCreateViewHolder(this,0);row.itemView.parent=this;row.position=i;
                rows.add(row);adapter.onBindViewHolder(row,i);
            }
        }
        void updatePositions(){for(int i=0;i<rows.size();i++)rows.get(i).position=i;}
        int getChildAdapterPosition(View v){for(ViewHolder row:rows)if(row.itemView==v)return row.position;return NO_POSITION;}
        boolean isComputingLayout(){return computing;}
        Adapter getAdapter(){return adapter;}
    }
    static class LinearLayoutManager {static final int VERTICAL=1;LinearLayoutManager(Context c,int d,boolean r){}}
    static class ItemTouchHelper {
        static final int UP=1, DOWN=2;
        abstract static class Callback {
            int makeMovementFlags(int drag,int swipe){return drag;}
            public abstract int getMovementFlags(RecyclerView r, RecyclerView.ViewHolder v);
            public abstract boolean onMove(RecyclerView r,RecyclerView.ViewHolder v,RecyclerView.ViewHolder t);
            public abstract void onSwiped(RecyclerView.ViewHolder v,int dir);
        }
        final Callback callback;
        ItemTouchHelper(Callback c){callback=c;}
        void attachToRecyclerView(RecyclerView r){r.helper=this;}
    }
    static class ConfigItem {
        String s="translate,bold,italic,mono,code,strike,underline,quote,spoiler,link,mention,date,regular";
        boolean checked;int writes,toggles;
        String String(){return s;}
        boolean Bool(){return checked;}
        void toggleConfigBool(){checked=!checked;toggles++;}
        void setConfigString(String x){s=x;writes++;}
    }
    static class NaConfig {
        static final NaConfig INSTANCE=new NaConfig();
        final ConfigItem order=new ConfigItem();final Map<String,ConfigItem> items=new HashMap<>();
        ConfigItem getTextStyleOrder(){return order;}
        /* GETTERS */
    }
    static class NotificationCenter {
        static final int reloadInterface=1;
        static final NotificationCenter GLOBAL=new NotificationCenter();int reloads;
        static NotificationCenter getGlobalInstance(){return GLOBAL;}
        void postNotificationName(int id){if(id==reloadInterface)reloads++;}
    }
    static class AlertDialog {
        interface Action {void click(AlertDialog dialog,int which);}
        RecyclerView list;Action positive,negative,neutral;
        static class Builder {
            final AlertDialog result=new AlertDialog();
            Builder(Context c){}
            void setTitle(String s){}
            void setView(RecyclerView v){result.list=v;}
            void setPositiveButton(String s,Action a){result.positive=a;}
            void setNegativeButton(String s,Action a){result.negative=a;}
            void setNeutralButton(String s,Action a){result.neutral=a;}
            AlertDialog create(){return result;}
        }
    }
    static class TextUtils {
        static boolean isEmpty(CharSequence c){return c==null || c.length()==0;}
        static String join(String delimiter,ArrayList<String> values){return String.join(delimiter,values);}
    }
    static class SpannableStringBuilder implements CharSequence {
        final String text;SpannableStringBuilder(String t){text=t;}
        void setSpan(Object s,int from,int to,int flags){}
        public int length(){return text.length();}public char charAt(int p){return text.charAt(p);}
        public CharSequence subSequence(int s,int e){return text.subSequence(s,e);}
        public String toString(){return text;}
    }
    static class Spanned {static final int SPAN_EXCLUSIVE_EXCLUSIVE=0;}
    static class Theme {static Object getSelectorDrawable(boolean b){return null;}}
    static class AndroidUtilities {
        static Typeface bold(){return null;}static Typeface mono(){return null;}static Typeface getTypeface(String p){return null;}
    }
    static class TypefaceSpan {TypefaceSpan(Typeface t){}}
    static class TextStyleSpan {
        static final int FLAG_STYLE_STRIKE=1,FLAG_STYLE_UNDERLINE=2;
        static class TextStyleRun {int flags;}
        TextStyleSpan(TextStyleRun r){}
    }
    /* DIALOG */
    static int UP=R.id.acc_action_text_style_up,DOWN=R.id.acc_action_text_style_down;
    static final String DEFAULT="translate,bold,italic,mono,code,strike,underline,quote,spoiler,link,mention,date,regular";
    static AccessibilityNodeInfo node(View v){AccessibilityNodeInfo n=new AccessibilityNodeInfo();v.onInitializeAccessibilityNodeInfo(n);return n;}
    static void expect(boolean b,String m){if(!b)throw new AssertionError(m);}
    static TextCheckCell row(RecyclerView list,int index){return (TextCheckCell)list.rows.get(index).itemView;}
    public static void main(String[] args){
        AlertDialog d=TextStyleDialog.create(new Context());RecyclerView list=d.list;
        TextCheckCell first=row(list,0), bold=row(list,1), last=row(list,list.rows.size()-1);
        ConfigItem order=NaConfig.INSTANCE.order, boldConfig=NaConfig.INSTANCE.getShowTextBold();
        int click=AccessibilityNodeInfo.ACTION_CLICK;
        switch(args[0]){
            case "actions":
                expect(node(first).actions.containsKey(DOWN) && !node(first).actions.containsKey(UP),"first row cannot move down only");
                expect("Move up".equals(node(bold).actions.get(UP)) && "Move down".equals(node(bold).actions.get(DOWN)),"middle row lacks localized actions");
                expect(node(last).actions.containsKey(UP) && !node(last).actions.containsKey(DOWN),"last row cannot move up only");
                expect(node(bold).actions.containsKey(click) && node(bold).checkable && "android.widget.Switch".contentEquals(node(bold).className),"normal Switch semantics lost");break;
            case "move":
                expect(bold.performAccessibilityAction(UP,null),"Move up action was not handled");
                expect(row(list,0)==bold && row(list,1)==first && list.moves==1,"move didn't preserve row identity");
                expect(!node(bold).actions.containsKey(UP) && node(bold).actions.containsKey(DOWN),"old position's actions remained");
                expect(!bold.performAccessibilityAction(UP,null),"stale boundary action moved wrong row");
                expect(order.writes==0 && NotificationCenter.GLOBAL.reloads==0 && boldConfig.toggles==0,"reorder changed settings before OK or toggled row");
                d.positive.click(d,0);
                expect(order.s.equals("bold,translate,italic,mono,code,strike,underline,quote,spoiler,link,mention,date,regular")&&order.writes==1,"OK did not persist actual new order");
                expect(bold.performAccessibilityAction(DOWN,null) && row(list,1)==bold && list.moves==2,"live position did not update for move down");break;
            case "edge":
                expect(!first.performAccessibilityAction(UP,null)&&!last.performAccessibilityAction(DOWN,null),"invalid edge action executed");
                expect(list.moves==0 && order.writes==0,"edge action moved data");break;
            case "stale":
                bold.enabled=false;
                expect(!node(bold).actions.containsKey(UP)&&!node(bold).actions.containsKey(DOWN)&&!bold.performAccessibilityAction(UP,null),"disabled row can move");
                bold.enabled=true;list.rows.get(1).position=RecyclerView.NO_POSITION;
                expect(!node(bold).actions.containsKey(UP)&&!bold.performAccessibilityAction(UP,null),"NO_POSITION row can move");
                list.rows.get(1).position=1;bold.parent=null;
                expect(!node(bold).actions.containsKey(DOWN)&&!bold.performAccessibilityAction(DOWN,null),"detached row can move");
                bold.parent=list;bold.attached=false;
                expect(!node(bold).actions.containsKey(UP)&&!bold.performAccessibilityAction(UP,null),"window-detached parented row can move");
                bold.attached=true;list.computing=true;
                expect(!node(bold).actions.containsKey(UP)&&!bold.performAccessibilityAction(UP,null),"mutated adapter during layout");
                list.computing=false;list.rows.get(1).position=list.rows.size();
                expect(!node(bold).actions.containsKey(UP)&&!bold.performAccessibilityAction(UP,null),"invalid high position moved data");
                list.rows.get(1).position=1;RecyclerView.Adapter current=list.adapter;list.adapter=null;
                expect(!node(bold).actions.containsKey(UP)&&!bold.performAccessibilityAction(UP,null),"stale adapter row can move");
                list.adapter=current;
                expect(list.moves==0 && order.writes==0 && boldConfig.toggles==0,"stale move changed data");break;
            case "toggle":
                expect(bold.performAccessibilityAction(click,null),"normal toggle no longer handled");
                expect(boldConfig.toggles==1 && node(bold).checked && NotificationCenter.GLOBAL.reloads==1,"toggle sent wrong callbacks");
                expect(bold.performAccessibilityAction(DOWN,null),"move down not handled");
                expect(boldConfig.toggles==1&&node(bold).checked&&row(list,2)==bold,"move also toggled moved row");
                expect(bold.performAccessibilityAction(click,null)&&boldConfig.toggles==2&&!node(bold).checked,"toggle after move affected stale row");break;
            case "cancel":
                expect(bold.performAccessibilityAction(DOWN,null),"move down not handled");
                if(d.negative!=null)d.negative.click(d,0);
                expect(order.s.equals(DEFAULT)&&order.writes==0,"cancel persisted draft order");
                expect(row(TextStyleDialog.create(new Context()).list,1).textView.getText().toString().equals("Bold"),"new dialog retained cancelled draft");break;
            case "drag":
                expect(list.helper.callback.onMove(list,list.rows.get(1),list.rows.get(3)),"touch drag no longer moves");
                expect(row(list,3)==bold && list.moves==1,"touch drag changed identity");
                expect(bold.performAccessibilityAction(UP,null) && row(list,2)==bold,"a11y position did not follow drag");
                d.positive.click(d,0);
                expect(order.s.startsWith("translate,italic,bold,mono,"),"shared order lost touch move");break;
            case "reset":
                expect(bold.performAccessibilityAction(UP,null),"move up not handled");
                d.neutral.click(d,0);
                expect(order.s.equals(DEFAULT)&&order.writes==1,"Reset no longer persists default");
                expect(row(list,1).textView.getText().toString().equals("Bold"),"Reset did not rebind default order");
                expect(!bold.performAccessibilityAction(DOWN,null),"old row acted on reset rebind");break;
            default:throw new AssertionError(args[0]);
        }
    }
}
'''
