"""Execute the actual post-layout group-seed refresh and its traversal budget."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"


@pytest.fixture
def cursor_probe(tmp_path):
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK required")
    source = (JAVA / "org/telegram/ui/Components/RecyclerListView.java").read_text(encoding="utf-8")
    layout = java_block(source, "protected void onLayout(boolean changed, int l, int t, int r, int b)")
    refresh = java_block(layout, "if (materialSettings && appliedSettingsGroupSeeds != null)")
    methods = java_block(source, "public int getSettingsGroupSeed(")
    private = "private int getSettingsGroupSeed("
    if private in source:
        methods += "\n" + java_block(source, private)
    methods += "\n" + java_block(source, "public void setSettingsGroupTypes(")
    harness = r'''
import java.util.*;
import app.exteraless.settingslist.SettingsSectionStyle;
public class GroupSeedCursorProbe {
    static final int HEADER=4,ROW=6,CHECK=3,INFO=1,TAG_NOT_SECTION=-33024;
    static final int[] PALETTE={0,5,10,3,2,1,4,6,7,8,9,11};
    static class Adapter {
        int[] types;
        int reads;
        Adapter(int... types){this.types=types;}
        int getItemCount(){return types.length;}
        int getItemViewType(int pos){
            if(pos<0||pos>=types.length)throw new AssertionError("Invalid adapter lookup "+pos);
            reads++;return types[pos];
        }
    }
    static class View {
        int position;
        Object parent,tag;
        View(int position,Object parent){this.position=position;this.parent=parent;}
        Object getParent(){return parent;}
        Object getTag(){return tag;}
    }
    Adapter adapter;
    boolean materialSettings=true;
    int settingsGroupHeaderType;
    int[] settingsGroupRowTypes;
    WeakHashMap<View,Integer> appliedSettingsGroupSeeds;
    final List<View> children=new ArrayList<>();
    Runnable onStyle;
    int styleCalls;
    Adapter getAdapter(){return adapter;}
    int getChildCount(){return children.size();}
    View getChildAt(int i){return children.get(i);}
    int getChildAdapterPosition(View v){return v.position;}
    // Only the visual side effects are replaced; the binding consumes the
    // real public seed lookup just as applySettingsStyle and MaterialRowStyle do.
    void applySettingsStyle(View child){
        styleCalls++;appliedSettingsGroupSeeds.put(child,getSettingsGroupSeed(child));
        if(onStyle!=null){Runnable callback=onStyle;onStyle=null;callback.run();}
    }
    // METHODS
    void refreshAttachedRows(){
        // REFRESH
    }
    void attach(int... positions){
        children.clear();appliedSettingsGroupSeeds.clear();
        for(int p:positions)children.add(new View(p,this));
    }
    // Independent naive oracle (does not exercise the production traversal).
    int expected(View child){
        if(!materialSettings||adapter==null||settingsGroupRowTypes==null
            ||child.parent!=this||Objects.equals(child.tag,TAG_NOT_SECTION))return -1;
        int p=child.position;
        if(p<0||p>=adapter.types.length)return -1;
        boolean eligible=false;
        for(int t:settingsGroupRowTypes)eligible|=t==adapter.types[p];
        if(!eligible)return -1;
        int g=-1;
        for(int i=0;i<p;i++)if(adapter.types[i]==settingsGroupHeaderType)g++;
        return g<0?-1:PALETTE[g%PALETTE.length];
    }
    void setApplied(){
        for(View child:children)appliedSettingsGroupSeeds.put(child,expected(child));
    }
    static void check(boolean yes,String reason){if(!yes)throw new AssertionError(reason);}
    void verify(){
        for(View child:children){
            int want=expected(child);
            Integer got=appliedSettingsGroupSeeds.get(child);
            check(got!=null&&got==want,"Wrong live group at "+child.position+": expected "+want+" actual "+got);
            check(getSettingsGroupSeed(child)==want,"Direct rebind diverged from live data");
        }
    }
    void count(){
        int[] types=new int[1000];
        Arrays.fill(types,ROW);
        for(int i=0;i<types.length;i+=100)types[i]=HEADER;
        adapter=new Adapter(types);
        setSettingsGroupTypes(HEADER,ROW,CHECK);
        attach(990,991,992,993,994,995,996,997);
        setApplied();
        int reads=0;
        for(int pass=0;pass<100;pass++){
            adapter.reads=0;
            refreshAttachedRows();
            reads+=adapter.reads;
        }
        check(styleCalls==0,"Unchanged rows were rebound");
        check(reads==100500,"100 layouts, 8 eligible rows p990..997: "+reads+" type reads, wanted 100500");
        System.out.println("100 layouts: "+reads+" type reads");
    }
    void freshness(){
        adapter=new Adapter(HEADER,ROW,CHECK,HEADER,ROW,ROW,INFO,HEADER,ROW,CHECK);
        setSettingsGroupTypes(HEADER,ROW,CHECK);
        attach(1,2,4,5,6,8,9,-1,50);
        children.get(4).tag=TAG_NOT_SECTION;
        setApplied();
        // Changes at the same item count, including an adapter changing types
        // before any notification. Each layout must rebuild its local traversal.
        adapter.types[0]=ROW;refreshAttachedRows();verify();
        adapter.types[3]=INFO;adapter.types[2]=HEADER;refreshAttachedRows();verify();
        // Payload-changing the role of an existing row; no identity/count change.
        adapter.types[5]=HEADER;refreshAttachedRows();verify();
        // Reorder with unchanged row count and children not visited in ascending order.
        adapter.types=new int[]{ROW,HEADER,ROW,INFO,HEADER,ROW,CHECK,ROW,HEADER,ROW};
        attach(9,2,7,5,6,8,0);setApplied();
        adapter.types[1]=INFO;refreshAttachedRows();verify();
        // Insert/delete update the positional mapping and group numbering.
        adapter.types=new int[]{HEADER,ROW,HEADER,ROW,ROW,HEADER,ROW,ROW,CHECK,INFO,ROW};
        attach(2,3,4,6,8,10);refreshAttachedRows();verify();
        adapter.types=new int[]{ROW,HEADER,ROW,CHECK,HEADER,ROW};
        attach(1,2,3,4,5,10);refreshAttachedRows();verify();
        // Adapter identity changes at same count.
        adapter=new Adapter(HEADER,ROW,INFO,HEADER,ROW,CHECK);
        refreshAttachedRows();verify();
        // Fresh, immediate ordinary binding outside of layout.
        adapter.types[0]=INFO;
        check(getSettingsGroupSeed(children.get(4))==expected(children.get(4)),
              "Direct lookup used an old layout cursor");
        refreshAttachedRows();verify();
        // A style callback inserts a different header at the same count
        // while walking already-visible rows. Subsequent comparisons must
        // see it rather than the prefix read before that callback.
        adapter=new Adapter(HEADER,ROW,ROW,HEADER,ROW,ROW,ROW,ROW,ROW);
        attach(4,5,6,7);setApplied();
        appliedSettingsGroupSeeds.put(children.get(0),-1);
        onStyle=()->adapter.types[3]=ROW;
        refreshAttachedRows();
        for(int i=1;i<children.size();i++)check(appliedSettingsGroupSeeds.get(children.get(i))==expected(children.get(i)),
                "Style callback changed header but later row retained old group");
        refreshAttachedRows();verify();
        // A callback replaces the adapter or grouping configuration.
        appliedSettingsGroupSeeds.put(children.get(0),-1);
        onStyle=()->adapter=new Adapter(ROW,ROW,HEADER,HEADER,ROW,ROW,ROW,ROW,ROW);
        refreshAttachedRows();for(int i=1;i<children.size();i++)check(appliedSettingsGroupSeeds.get(children.get(i))==expected(children.get(i)), "Adapter swap retained old group");
        setSettingsGroupTypes(INFO,CHECK,ROW);refreshAttachedRows();verify();
        // Transparent and detached rows keep the original guard. Non opt-in
        // screens don't traverse at all.
        children.get(0).tag=TAG_NOT_SECTION;children.get(1).parent=new Object();
        refreshAttachedRows();verify();
        materialSettings=false;adapter.reads=0;
        refreshAttachedRows();
        check(adapter.reads==0,"Non-material list queried adapter types");
        System.out.println("Dynamic group seeds: verified");
    }
    public static void main(String[] args){
        GroupSeedCursorProbe probe=new GroupSeedCursorProbe();
        if(args[0].equals("count"))probe.count();else probe.freshness();
    }
}
'''
    probe = tmp_path / "GroupSeedCursorProbe.java"
    probe.write_text(harness.replace("// METHODS", methods).replace("// REFRESH", refresh), encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(tmp_path),
                    str(JAVA / "app/exteraless/settingslist/SettingsSectionStyle.java"), str(probe)], check=True)
    return tmp_path


@pytest.mark.parametrize("scenario", ["count", "freshness"])
def test_settings_group_seed_layout_budget_and_freshness(cursor_probe, scenario):
    subprocess.run(["java", "-cp", str(cursor_probe), "GroupSeedCursorProbe", scenario], check=True)
