"""Run upstream-adapted pinch and density session against synthetic Android inputs."""
from pathlib import Path
import shutil
import subprocess

import pytest

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"
PICKER = JAVA / "app/exteraless/media/picker"

@pytest.fixture(scope="module")
def classes(tmp_path_factory):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    base = tmp_path_factory.mktemp("media-picker")
    stubs = {
        "android/view/MotionEvent.java": """package android.view;
public class MotionEvent {
    public static final int ACTION_DOWN=0,ACTION_UP=1,ACTION_MOVE=2,ACTION_CANCEL=3,ACTION_POINTER_DOWN=5,ACTION_POINTER_UP=6;
    public final int action; final int[] ids; final float[] xs,ys;
    public MotionEvent(int action,int[] ids,float[] xs,float[] ys){this.action=action;this.ids=ids;this.xs=xs;this.ys=ys;}
    public int getActionMasked(){return action;}public int getPointerCount(){return ids.length;}
    public float getX(){return getX(0);}public float getY(){return getY(0);}
    public float getX(int p){return xs[p];}public float getY(int p){return ys[p];}
    public int getPointerId(int p){return ids[p];}
    public int findPointerIndex(int id){for(int i=0;i<ids.length;i++)if(ids[i]==id)return i;return -1;}
}""",
        "android/view/View.java": """package android.view;
public class View {
    public int x,y,width=360,height=300;public boolean shown=true;public float alpha=1;
    public ViewGroup parent;
    public void getLocationInWindow(int[] out){out[0]=x;out[1]=y;}
    public float getX(){return x;}public float getY(){return y;}
    public int getWidth(){return width;}public int getHeight(){return height;}
    public boolean isShown(){return shown;}public float getAlpha(){return alpha;}
    public View getRootView(){return parent==null?this:parent;}
    public ViewGroup getParent(){return parent;}
    public void requestLayout(){} public void invalidate(){} public boolean isAttachedToWindow(){return true;}
}""",
        "android/view/ViewGroup.java": """package android.view;public class ViewGroup extends View{
    public boolean disallowed; public int requested; public void requestDisallowInterceptTouchEvent(boolean value){disallowed=value;}
    @Override public void requestLayout(){requested++;}
}""",
        "android/view/Gravity.java": "package android.view;public class Gravity {public static final int LEFT=3;}",
        "android/content/SharedPreferences.java": """package android.content;
public class SharedPreferences {
    public final java.util.Map<String,Object> values=new java.util.HashMap<>();
    public int writes;
    public int getInt(String key,int fallback){return values.containsKey(key)?(Integer)values.get(key):fallback;}
    public Editor edit(){return new Editor();}
    public class Editor{
        String key; int value;
        public Editor putInt(String k,int v){key=k;value=v;return this;}
        public void apply(){values.put(key,value);writes++;}
    }
}""",
        "android/content/Context.java": """package android.content; public class Context {
    public static final int MODE_PRIVATE=0;
    public final SharedPreferences prefs=new SharedPreferences();
    public SharedPreferences getSharedPreferences(String name,int mode){return prefs;}
}""",
        "androidx/recyclerview/widget/RecyclerView.java": """package androidx.recyclerview.widget;
import android.view.*;import java.util.*;
public class RecyclerView extends ViewGroup {
    public static final int NO_POSITION=-1;
    public boolean pending,computing;public Adapter<?> adapter;public final List<View> children=new ArrayList<>();
    public Adapter<?> getAdapter(){return adapter;}public boolean hasPendingAdapterUpdates(){return pending;}
    public boolean isComputingLayout(){return computing;}public void stopScroll(){}
    public int getPaddingTop(){return 0;} public int getChildCount(){return children.size();}
    public View getChildAt(int i){return children.get(i);} public int getChildAdapterPosition(View v){return children.indexOf(v);}
    public View findChildViewUnder(float x,float y){for(View v:children)if(x>=v.x&&x<v.x+v.width&&y>=v.y&&y<v.y+v.height)return v;return null;}
    public static class Adapter<T>{
        public int count=5; public final List<AdapterDataObserver> observers=new ArrayList<>();
        public int getItemCount(){return count;} public void registerAdapterDataObserver(AdapterDataObserver o){observers.add(o);}
        public void unregisterAdapterDataObserver(AdapterDataObserver o){if(!observers.remove(o))throw new AssertionError("not registered");}
        public void changed(){for(AdapterDataObserver o:new ArrayList<>(observers))o.onChanged();}
    }
    public static class AdapterDataObserver {
        public void onChanged(){} public void onItemRangeChanged(int start,int count){}
        public void onItemRangeChanged(int start,int count,Object payload){}
        public void onItemRangeInserted(int start,int count){}public void onItemRangeRemoved(int start,int count){}
        public void onItemRangeMoved(int from,int to,int count){}
    }
}""",
        "androidx/recyclerview/widget/GridLayoutManager.java": """package androidx.recyclerview.widget;
import android.view.*;
public class GridLayoutManager {
    public RecyclerView grid;public int pos=-1,offset;
    public GridLayoutManager(RecyclerView grid){this.grid=grid;}
    public int getDecoratedTop(View item){return item.y;}
    public int findFirstVisibleItemPosition(){return 0;}public int findLastVisibleItemPosition(){return grid.getChildCount()-1;}
    public View findViewByPosition(int p){return grid.getChildAt(p);}
    public void scrollToPositionWithOffset(int p,int o){pos=p;offset=o;}
}""",
        "org/telegram/messenger/ApplicationLoader.java": "package org.telegram.messenger;public class ApplicationLoader{public static final android.content.Context applicationContext=new android.content.Context();}",
        "org/telegram/messenger/AndroidUtilities.java": "package org.telegram.messenger; public class AndroidUtilities{public static float density=1;public static boolean tablet;public static int dp(float v){return (int)Math.ceil(v*density);}public static boolean isTablet(){return tablet;}}",
        "org/telegram/messenger/Emoji.java": "package org.telegram.messenger;public class Emoji{public static int bigImgSize=34;}",
        "org/telegram/messenger/SharedConfig.java":"package org.telegram.messenger;public class SharedConfig{public static boolean animations=true;public static boolean animationsEnabled(){return animations;}}",
        "org/telegram/messenger/LocaleController.java":"package org.telegram.messenger;public class LocaleController{public static String getString(int n){return String.valueOf(n);}}",
        "org/telegram/messenger/R.java":"package org.telegram.messenger;public class R{public static class string{public static final int OEStickerSizeSmall=1,Default=2,OEStickerSizeLarge=3;}}",
        "org/telegram/ui/ActionBar/Theme.java":"package org.telegram.ui.ActionBar;public class Theme{public interface ResourcesProvider{}}",
        "org/telegram/ui/Components/RecyclerListView.java":"package org.telegram.ui.Components;public class RecyclerListView extends androidx.recyclerview.widget.RecyclerView{}",
        "org/telegram/ui/Components/ItemOptions.java": """package org.telegram.ui.Components;import android.view.*;import java.util.*;
public class ItemOptions{
    public final List<Runnable> choices=new ArrayList<>();public static ItemOptions makeOptions(ViewGroup v,Object p,View button,boolean a,boolean b){return new ItemOptions();}
    public ItemOptions setGravity(int n){return this;}public ItemOptions forceTop(boolean n){return this;}
    public ItemOptions translate(int x,int y){return this;} public ItemOptions setDimAlpha(int n){return this;}
    public ItemOptions setDrawScrim(boolean b){return this;}public ItemOptions setMinWidth(int n){return this;}
    public void addChecked(boolean checked,String label,Runnable action){choices.add(action);} public void show(){}
}""",
        "android/graphics/Canvas.java": """package android.graphics;import java.util.*;
public class Canvas {
    public final List<String> operations=new ArrayList<>();
    public int saves;public int save(){operations.add("save");return ++saves;}
    public void translate(float x,float y){operations.add("translate:"+x+","+y);}
    public void scale(float x,float y,float a,float b){operations.add("scale:"+x+","+y+","+a+","+b);}
    public void restoreToCount(int count){saves=count-1;}
}""",
        "android/animation/ValueAnimator.java": """package android.animation;import java.util.*;
public class ValueAnimator {
    public interface AnimatorUpdateListener {void onAnimationUpdate(ValueAnimator a);}
    public static ValueAnimator last;
    final float from,to;float value;boolean canceled;
    final List<AnimatorUpdateListener> updates=new ArrayList<>();
    ValueAnimator(float f,float t){from=f;to=t;value=f;}
    public static ValueAnimator ofFloat(float f,float t){return new ValueAnimator(f,t);}
    public void setDuration(int n){}public void setInterpolator(Object i){}
    public void addUpdateListener(AnimatorUpdateListener l){updates.add(l);}
    public Object getAnimatedValue(){return value;}
    public void start(){last=this;tick(0);}public void cancel(){canceled=true;}
    public void tick(float p){if(canceled)return;value=from+(to-from)*p;for(AnimatorUpdateListener l:updates)l.onAnimationUpdate(this);}
}""",
        "android/util/SparseArray.java": """package android.util;import java.util.*;
public class SparseArray<T> {
    final TreeMap<Integer,T> values=new TreeMap<>();
    public void put(int k,T v){values.put(k,v);}public T get(int k){return values.get(k);}
    public int size(){return values.size();}public int keyAt(int index){return new ArrayList<>(values.keySet()).get(index);}
}""",
        "androidx/core/view/OneShotPreDrawListener.java": """package androidx.core.view;import android.view.View;
public class OneShotPreDrawListener {
    public static OneShotPreDrawListener pending;
    final Runnable action; boolean canceled;
    OneShotPreDrawListener(Runnable a){action=a;}
    public static OneShotPreDrawListener add(View v,Runnable r){return pending=new OneShotPreDrawListener(r);}
    public void removeListener(){canceled=true;}
    public static void fire(){OneShotPreDrawListener next=pending;pending=null;if(next!=null&&!next.canceled)next.action.run();}
}""",
        "org/telegram/ui/Components/CubicBezierInterpolator.java": "package org.telegram.ui.Components;public class CubicBezierInterpolator{public static final Object EASE_OUT_QUINT=new Object();}",

    }
    files = []
    for rel, text in stubs.items():
        path = base / rel
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding="utf-8")
        files.append(path)
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(base), *map(str, files),
                    str(PICKER / "MediaGridPinch.java"), str(PICKER / "MediaPickerUiHelper.java"), str(PICKER / "MediaGridTransition.java"),
                    str(ROOT / "tests/media_picker/MediaPickerPinchTest.java")], check=True)
    return base

@pytest.mark.parametrize("scenario", ["gesture", "anchor", "sizes", "persistence", "stale", "menu", "transition"])
def test_media_picker_pinches_and_sessions(classes, scenario):
    subprocess.run(["java", "-ea", "-cp", str(classes), "app.exteraless.media.picker.MediaPickerPinchTest", scenario], check=True, timeout=15)

def test_real_emoji_picker_wires_all_panels_and_cancels_press():
    source = (JAVA / "org/telegram/ui/Components/EmojiView.java").read_text()
    assert "mediaGridPinch.onTouch(ev" in source and "EmojiView.super.dispatchTouchEvent(cancel)" in source
    for route in ["grid.cancelClickRunnables(true)", "grid.cancelLongPress()", "grid.stopScroll()", "emojiGridView.clearAllTouches()"]:
        assert route in source[source.index("private final MediaGridPinch.Host"):]
    for route in ["emojiAdapter.notifyPickerDensityChanged()", "gifLayoutManager.invalidateFlowLayout()", "stickersGridAdapter.notifyDataSetChanged()"]:
        assert route in source[source.index("private void updateMediaDensityLayout(int tab)"):]
    assert source.count("createStickerPickerCell(context)") == 2  # regular/search
    assert "gifRowHeight(mediaPicker.level(TAB_GIFS))" in source
    assert "mediaPicker.detach();" in source and "endPickerResize();" in source
    assert "mediaSizeOptions = mediaPicker.showSizeOptions" in source
    assert "mediaGridTransition.transform(canvas, imageView" in source  # animated emoji path
    assert "getParent() instanceof EmojiGridView grid" in source
    assert "grid.staticPickerEmojiScale(availableSize)" in source
    assert source.count("protected int getPreferredRowHeight()") == 1
    assert "protected int getPreferredRowSize()" not in source

def test_gif_reflow_maps_actual_active_adapter_positions(tmp_path):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    from java_source import java_block
    source = (JAVA / "org/telegram/ui/Components/EmojiView.java").read_text()
    source = source[source.index("private class GifLayoutManager"):]
    methods = "\n".join(java_block(source, signature) for signature in (
        "private GifAdapter activeGifAdapter()", "protected Size getSizeForItem(int i)",
        "protected int getFlowItemCount()"))
    # Execute actual manager routing, synthetic documents identify which cell
    # supplies the aspect ratio. A hidden search spacer must not consume a GIF.
    harness = """
import java.util.*;
public class GifFlow {
    static final class TLRPC {
        static class DocumentAttribute {}
        static class Document {int id; List<DocumentAttribute> attributes=List.of();Document(int id){this.id=id;}}
        static class BotInlineResult {Document document;Web content,thumb;BotInlineResult(int id){document=new Document(id);}}
        static class Web {List<DocumentAttribute> attributes=List.of();}
    }
    static class Size {int id;Size(int id){this.id=id;}}
    static class GifAdapter {
        boolean addSearch,withRecent;int firstResultItem,trendingSectionItem,count;
        List<TLRPC.BotInlineResult> results=new ArrayList<>();
        int getItemCount(){return count;}int getItemViewType(int pos){
            if(addSearch&&pos==0)return 1;
            if(pos==trendingSectionItem)return 2;
            if(!withRecent&&results.isEmpty())return 3;
            return 0;
        }
    }
    static class Grid {GifAdapter active;GifAdapter getAdapter(){return active;}}
    final GifAdapter gifAdapter=new GifAdapter(),gifSearchAdapter=new GifAdapter();
    final Grid gifGridView=new Grid();
    final List<TLRPC.Document> recentGifs=List.of(new TLRPC.Document(100),new TLRPC.Document(200));
    Size getSizeForItem(TLRPC.Document d){return new Size(d.id);}
    Size getSizeForItem(TLRPC.Document d,List<TLRPC.DocumentAttribute> attrs){return new Size(d.id);}
    // METHODS
    void run(){
        gifAdapter.withRecent=true;gifAdapter.addSearch=true;gifAdapter.count=5;
        gifAdapter.firstResultItem=4;gifAdapter.trendingSectionItem=3;
        gifAdapter.results.add(new TLRPC.BotInlineResult(300));
        gifGridView.active=gifAdapter;
        if(getFlowItemCount()!=4 || getSizeForItem(0).id!=100 || getSizeForItem(1).id!=200 || getSizeForItem(2)!=null || getSizeForItem(3).id!=300)
            throw new AssertionError("normal recents, separator and trending layout");
        gifSearchAdapter.addSearch=false;gifSearchAdapter.count=2;
        gifSearchAdapter.firstResultItem=0;gifSearchAdapter.trendingSectionItem=-1;
        gifSearchAdapter.results.add(new TLRPC.BotInlineResult(400));gifSearchAdapter.results.add(new TLRPC.BotInlineResult(500));
        gifGridView.active=gifSearchAdapter;
        if(getFlowItemCount()!=2 || getSizeForItem(0).id!=400 || getSizeForItem(1).id!=500 || getSizeForItem(2)!=null)
            throw new AssertionError("first and last search result must occupy real flow rows");
        gifSearchAdapter.results.clear();gifSearchAdapter.count=1;
        if(getFlowItemCount()!=0 || getSizeForItem(0)!=null)throw new AssertionError("empty search is not a GIF");
    }
    public static void main(String[] args){new GifFlow().run();}
}
"""
    java = tmp_path / "GifFlow.java"
    java.write_text(harness.replace("// METHODS", methods.replace("@Override", "")), encoding="utf-8")
    subprocess.run(["javac", "-d", str(tmp_path), str(java)], check=True)
    subprocess.run(["java", "-ea", "-cp", str(tmp_path), "GifFlow"], check=True, timeout=15)
