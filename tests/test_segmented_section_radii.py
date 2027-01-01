"""Host-side production layout/clip probe; counts adjacency queries, not Android FPS."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

SOURCE = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui/Components/RecyclerListView.java"


@pytest.fixture
def radii_probe(tmp_path):
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK required")
    source = SOURCE.read_text(encoding="utf-8")
    signatures = (
        "private boolean hasSegmentedSectionNeighbor(",
        "private boolean setSegmentedSectionRect(",
        "private float segmentInnerRadius()",
        "private float getSingleSectionRadius(",
        "public static boolean isRoundSectionView(",
        "private void drawSegmentedSectionBackground(",
        "private void drawSegmentedSectionsBackgrounds(",
        "private void clipChildWithSegmentedSection(",
        "private boolean isVisualSectionItem(",
        "private static Pair<Utilities.CallbackReturn<View, Boolean>, Utilities.CallbackReturn<Integer, Boolean>> cachedIsViewTypeShadow(",
    )
    methods = "\n".join(java_block(source, sig) for sig in signatures)
    # Exercise the original two helpers on RED and the combined one on GREEN.
    for sig in ("private float getSegmentedSectionTopRadius(", "private float getSegmentedSectionBottomRadius(",
                "private void resolveSegmentedSectionRadii("):
        if sig in source:
            methods += "\n" + java_block(source, sig)
    methods = methods.replace("app.exteraless.appearance.", "").replace("RecyclerListView listView", "SegmentedRadiiProbe listView")
    harness = r'''
import java.util.*;
public class SegmentedRadiiProbe {
    static final int NO_POSITION=-1,TAG_ROUND_SECTION=-33025,TAG_NOT_SECTION=-33024;
    static final class RectF {
        float left,top,right,bottom;
        void set(float l,float t,float r,float b){left=l;top=t;right=r;bottom=b;}
        float height(){return bottom-top;}
    }
    static final class AndroidUtilities {static final RectF rectTmp=new RectF();}
    static final class Path {
        enum Direction {CW}
        float[] radii;
        void rewind(){radii=null;}
        void addRoundRect(RectF rect,float[] value,Direction dir){radii=value.clone();}
    }
    static final class Canvas {
        int depth,surfaces;
        float top,bottom,alpha;
        float[] clip;
        int color;
        int save(){return ++depth;}
        void restoreToCount(int count){depth=count-1;}
        void clipPath(Path path){clip=path.radii.clone();}
    }
    static class View {
        static final int VISIBLE=0;
        int position,visibility,itemType=1;
        SegmentedRadiiProbe parent;
        boolean round,visual=true,forced;
        float alpha=.75f,y=31.25f,height=60.5f;
        View(int position){this.position=position;}
        float getX(){return 10.25f;}
        int getWidth(){return 300;}
        float getAlpha(){return alpha;}
        int getVisibility(){return visibility;}
        Object getTag(int which){return which==TAG_ROUND_SECTION&&round?Boolean.TRUE:null;}
        Object getTag(){return visual?null:TAG_NOT_SECTION;}
        Object getParent(){return parent;}
    }
    static class JoinToSendSettingsView extends View {
        JoinToSendSettingsView(int p){super(p);}
        float getBottomInfoMargin(){return 4.5f;}
    }
    static class Adapter {
        final boolean[] visual;
        int typeCalls;
        Adapter(int count){visual=new boolean[count];Arrays.fill(visual,true);}
        int getItemCount(){return visual.length;}
        int getItemViewType(int pos){typeCalls++;return visual[pos]?1:0;}
    }
    static class LayoutManager {
        final Map<Integer,View> attached=new HashMap<>();
        int lookups;
        View findViewByPosition(int pos){lookups++;return attached.get(pos);}
    }
    interface TypeClassifier {boolean run(int type);}
    static class Utilities {interface CallbackReturn<T,R>{R run(T value);}}
    static class Pair<F,S> {
        final F first;final S second;
        Pair(F f,S s){first=f;second=s;}
    }
    static class SparseIntArray {
        final Map<Integer,Integer> map=new HashMap<>();
        void put(int key,int value){map.put(key,value);}
        int get(int key,int defaultValue){return map.getOrDefault(key,defaultValue);}
    }
    static class ViewHolder {
        final View view;
        ViewHolder(View v){view=v;}
        int getItemViewType(){return view.itemType;}
    }
    static class SectionDecoration {
        final Utilities.CallbackReturn<View,Boolean> isSectionItem;
        SectionDecoration(Utilities.CallbackReturn<View,Boolean> callback){isSectionItem=callback;}
        boolean isSectionItem(View v){return isSectionItem.run(v);}
    }
    static class ScrollMotion {static class Frame {float alpha=.5f;}}
    static class Palette {int surface=0x44aa88;}

    Adapter adapter=new Adapter(5);
    LayoutManager manager=new LayoutManager();
    TypeClassifier isViewTypeSection=type->type==1;
    SectionDecoration bitmapSectionsItemDecoration;
    SectionDecoration sectionsItemDecoration=new SectionDecoration(v->v.visual);
    boolean materialSettings=true;
    float sectionRadius=26f;
    int positionProbes,sectionPadding=12;
    final float[] segmentRadii=new float[8];
    final Path clipPath=new Path();
    Object drawSectionBackground=new Object();
    final Map<View,Object> settingsPressBounces=new IdentityHashMap<>();
    final List<View> children=new ArrayList<>();
    View emptyView;
    ScrollMotion.Frame frame;
    Adapter getAdapter(){return adapter;}
    LayoutManager getLayoutManager(){return manager;}
    int getChildAdapterPosition(View v){positionProbes++;return v.position;}
    ViewHolder getChildViewHolder(View v){return new ViewHolder(v);}
    boolean isInsideForcedSection(int p){return children.stream().anyMatch(v->v.position==p&&v.forced);}
    int getChildCount(){return children.size();}
    View getChildAt(int i){return children.get(i);}
    boolean hasSections(){return true;}
    static float top(View v){return v.y;}
    static float bottom(View v){return v.y+v.height;}
    float sectionsEdgeTop(){return 45.5f;}
    float sectionsEdgeBottom(){return 80.5f;}
    int getPaddingLeft(){return 4;}
    int getPaddingRight(){return 8;}
    int getWidth(){return 320;}
    int dp(int d){return d;}
    Palette settingsPalette(){return new Palette();}
    int getSettingsRowSurface(View child,int surface){return surface;}
    ScrollMotion.Frame scrollAppearance(View child){return frame;}
    void transformScrollAppearance(Canvas c,View v,ScrollMotion.Frame f){}
    void transformSettingsPress(Canvas c,View v){}
    void drawSegmentedRowSurface(Canvas c,RectF rect,float top,float bottom,float alpha,int color){
        c.surfaces++;c.top=top;c.bottom=bottom;c.alpha=alpha;c.color=color;
    }
    // METHODS
    void assertThat(boolean yes,String message){if(!yes)throw new AssertionError(message);}
    void same(float want,float actual,String why){
        assertThat(Float.floatToRawIntBits(want)==Float.floatToRawIntBits(actual),
            why+": expected "+want+" actual "+actual);
    }
    void resetCounts(){positionProbes=adapter.typeCalls=manager.lookups=0;}
    // Expected state is defined independently from the production helper.
    boolean neighbor(int row,int delta,boolean attachedVisual,int attachedState,boolean adapterVisual){
        int p=row+delta;
        return row!=NO_POSITION&&p>=0&&p<5&&(materialSettings&&attachedState!=0
                    ?attachedVisual:adapterVisual);
    }
    void attach(int pos,int state){
        if(state==0||pos<0||pos>=adapter.getItemCount())return;
        View neighbor=new View(pos);neighbor.visual=state==1;
        neighbor.parent=this;neighbor.itemType=adapter.visual[pos]?1:0;
        manager.attached.put(pos,neighbor);
    }
    void matrix(){
        int cases=0;
        for(boolean material:new boolean[]{false,true})
        for(int p:new int[]{NO_POSITION,0,2,4})
        for(boolean round:new boolean[]{false,true})
        for(boolean aboveType:new boolean[]{false,true})
        for(boolean belowType:new boolean[]{false,true})
        for(int aboveState=0;aboveState<3;aboveState++)
        for(int belowState=0;belowState<3;belowState++)
        for(float outer:new float[]{0f,2.5f,26f})
        for(int motion=0;motion<3;motion++){
            materialSettings=material;sectionRadius=outer;
            adapter=new Adapter(5);manager=new LayoutManager();
            View row=new View(p);row.round=round;
            if(p-1>=0&&p-1<5)adapter.visual[p-1]=aboveType;
            if(p+1>=0&&p+1<5)adapter.visual[p+1]=belowType;
            attach(p-1,aboveState);attach(p+1,belowState);
            settingsPressBounces.clear();
            frame=motion==1?new ScrollMotion.Frame():null;
            if(motion==2)settingsPressBounces.put(row,new Object());
            boolean above=neighbor(p,-1,aboveState==1,aboveState,aboveType);
            boolean below=neighbor(p,1,belowState==1,belowState,belowType);
            float inner=Math.min(outer,material?6f:4f);
            float wantedTop=!above&&!below&&round?17.5f:above?inner:outer;
            float wantedBottom=!above&&!below&&round?17.5f:below?inner:outer;
            int adjacent=(p>0?1:0)+(p>=0&&p<4?1:0);
            int typeQueries=(p>0&&(!material||aboveState==0)?1:0)
                         +(p>=0&&p<4&&(!material||belowState==0)?1:0);
            resetCounts();
            Canvas c=new Canvas();
            drawSegmentedSectionBackground(c,row);
            assertThat(c.surfaces==1&&c.depth==0,"Background or save/restore changed");
            same(wantedTop,c.top,"background top");same(wantedBottom,c.bottom,"background bottom");
            same(row.alpha*(motion==1?.5f:1f),c.alpha,"animated alpha");
            assertThat(c.color==(material?0x44aa88:0),"Palette changed");
            assertThat(positionProbes==2&&manager.lookups==(material?adjacent:0)
                &&adapter.typeCalls==typeQueries,"Background repeated adjacency queries: "+positionProbes);
            resetCounts();
            clipChildWithSegmentedSection(c,row);
            assertThat(c.clip!=null&&c.clip.length==8,"Missing clip geometry");
            for(int i=0;i<8;i++)same(i<4?wantedTop:wantedBottom,c.clip[i],"clip radius "+i);
            assertThat(positionProbes==2&&manager.lookups==(material?adjacent:0)
                &&adapter.typeCalls==typeQueries,"Clip repeated adjacency queries: "+positionProbes);
            cases++;
        }
        // No cache across a draw and its clip: a still-attached neighbor may
        // change its transparent/custom state before the next operation.
        materialSettings=true;sectionRadius=26f;adapter=new Adapter(5);manager=new LayoutManager();
        attach(1,1);attach(3,1);frame=null;settingsPressBounces.clear();
        View sameRow=new View(2);Canvas updated=new Canvas();
        drawSegmentedSectionBackground(updated,sameRow);
        same(6f,updated.top,"attached above");same(6f,updated.bottom,"attached below");
        manager.attached.get(3).visual=false;
        clipChildWithSegmentedSection(updated,sameRow);
        same(6f,updated.clip[0],"unchanged above");
        same(26f,updated.clip[4],"neighbor changed before clipping");
        // JoinToSend's bottom margin is applied before computing a single pill.
        manager.attached.get(1).visual=false;
        JoinToSendSettingsView join=new JoinToSendSettingsView(2);
        join.round=true;join.y=45.5f;join.height=30f;
        Canvas pill=new Canvas();drawSegmentedSectionBackground(pill,join);clipChildWithSegmentedSection(pill,join);
        same(12.75f,pill.top,"pill includes bottom margin");same(12.75f,pill.clip[4],"pill clip includes bottom margin");
        // Entirely clipped rows or an invisible entrance must not calculate neighbors.
        resetCounts();frame=null;View clipped=new View(2);clipped.y=100;
        Canvas c=new Canvas();drawSegmentedSectionBackground(c,clipped);clipChildWithSegmentedSection(c,clipped);
        assertThat(positionProbes==0&&c.surfaces==0&&c.clip==null,"Excluded geometry probed");
        View row=new View(2);frame=new ScrollMotion.Frame();frame.alpha=0;
        drawSegmentedSectionBackground(c,row);
        assertThat(positionProbes==0&&c.surfaces==0,"Invisible entrance probed");
        // Dispatcher must continue excluding forced, custom transparent, empty, hidden and zero-alpha rows.
        adapter=new Adapter(8);manager=new LayoutManager();frame=null;children.clear();
        for(int i=0;i<6;i++)children.add(new View(i));
        children.get(0).forced=true;children.get(1).visual=false;emptyView=children.get(2);
        children.get(3).visibility=8;children.get(4).alpha=0;
        c=new Canvas();drawSegmentedSectionsBackgrounds(c);
        assertThat(c.surfaces==1,"Dispatcher included excluded rows");
        System.out.println("geometry cases="+cases);
    }
    void coherent(){
        // Real section-type callback caches the most recently attached view's
        // classification for that view type. An offscreen neighbor may use
        // the cached value; an attached custom row of the same type can then
        // update it while resolving the other neighbor.
        materialSettings=true;sectionRadius=26f;adapter=new Adapter(5);manager=new LayoutManager();
        attach(3,2); // same type as p1, but TAG_NOT_SECTION and attached
        Pair<Utilities.CallbackReturn<View,Boolean>,Utilities.CallbackReturn<Integer,Boolean>> callbacks=
                cachedIsViewTypeShadow(this, v->!Objects.equals(v.getTag(),TAG_NOT_SECTION));
        isViewTypeSection=callbacks.second::run;
        sectionsItemDecoration=new SectionDecoration(callbacks.first);
        View row=new View(2);row.round=true;
        Canvas c=new Canvas();
        drawSegmentedSectionBackground(c,row);
        // Above was queried before the attached below updated the type cache.
        // Both radii must use this ONE pair (above=true, below=false).
        same(6f,c.top,"coherent first top");
        same(26f,c.bottom,"coherent first bottom cannot be single-pill radius");
        // The next operation must see the updated offscreen type cache.
        clipChildWithSegmentedSection(c,row);
        for(float r:c.clip)same(17.5f,r,"new operation observes updated classifier");
    }
    void count(){
        adapter=new Adapter(10);manager=new LayoutManager();
        for(int p=0;p<10;p++)attach(p,1);
        resetCounts();
        for(int p=1;p<=8;p++){
            View row=manager.attached.get(p);Canvas c=new Canvas();
            drawSegmentedSectionBackground(c,row);clipChildWithSegmentedSection(c,row);
            same(6f,c.top,"top");same(6f,c.bottom,"bottom");
        }
        assertThat(positionProbes==32&&manager.lookups==32&&adapter.typeCalls==0,
            "8 rows' background+clip: position="+positionProbes+", attached lookups="+manager.lookups+
            ", type="+adapter.typeCalls+"; expected 32/32/0");
        System.out.println("8-row frame: "+positionProbes+" position probes, "+manager.lookups+" attached lookups");
    }
    public static void main(String[] args){
        SegmentedRadiiProbe probe=new SegmentedRadiiProbe();
        if(args[0].equals("count"))probe.count();else if(args[0].equals("coherent"))probe.coherent();else probe.matrix();
    }
}
'''
    java = tmp_path / "SegmentedRadiiProbe.java"
    java.write_text(harness.replace("// METHODS", methods), encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", str(java)], check=True)
    return tmp_path


@pytest.mark.parametrize("scenario", ["count", "matrix", "coherent"])
def test_segmented_radii_geometry_and_probe_budget(radii_probe, scenario):
    subprocess.run(["java", "-cp", str(radii_probe), "SegmentedRadiiProbe", scenario], check=True)
