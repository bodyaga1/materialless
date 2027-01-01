"""Execute the production settings scroll controller with deterministic RecyclerView geometry."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
SRC = ROOT / "app/exteraless/settings/utils/SettingsRowScroll.java"


def test_real_settings_link_and_search_entrypoints():
    base = (ROOT / "tw/nekomimi/nekogram/settings/BaseNekoSettingsActivity.java").read_text()
    helper = (ROOT / "tw/nekomimi/nekogram/helpers/SettingsHelper.java").read_text()
    assert "new SettingsRowScroll(list, manager" in java_block(base, "public void scrollToRow(")
    assert "expandGroupFor(key)" in base and "scope.matches(this)" in base
    assert "finalNeko_fragment.scrollToRow(rowFinal, unknown)" in helper
    # Search opens a fresh fragment on each click, then scrolls that exact instance.
    # The companion settings-search JVM probe exercises repeated opens and fresh state.
    for kind in ("BaseNekoSettingsActivity", "BaseNekoXSettingsActivity"):
        route = f"{kind} target = factory.get();"
        start = helper.index(route)
        body = helper[start:helper.index("};", start)]
        assert "callback.presentFragment(target);" in body
        assert "target.scrollToRow(key, null)" in body
    for name in ("OpenExteraAppNavigationActivity", "FloatingDockSettingsActivity", "MaterialSettingsListActivity"):
        source = (ROOT / f"app/exteraless/settings/{name}.java").read_text()
        assert "linkedRow.request(" in source and "linkedRow.resume()" in source and "linkedRow.cancel()" in source
    legacy = (ROOT / "tw/nekomimi/nekogram/settings/BaseNekoXSettingsActivity.java").read_text()
    assert "linkedRow.request(" in java_block(legacy, "public void scrollToRow(")


@pytest.mark.skipif(not shutil.which("javac"), reason="requires JDK")
def test_production_row_center_motion_and_cancellation(tmp_path):
    files = {}
    def add(name, source):
        f = tmp_path / name
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_text(source)
        files[name] = f
    add("androidx/annotation/NonNull.java", "package androidx.annotation; public @interface NonNull {}")
    add("android/graphics/Rect.java", "package android.graphics; public class Rect {public int top,bottom;}")
    add("android/util/DisplayMetrics.java", "package android.util; public class DisplayMetrics {public int densityDpi=160;}")
    add("android/view/MotionEvent.java", "package android.view;public class MotionEvent {public static final int ACTION_DOWN=0;public int getActionMasked(){return 0;}}")
    add("android/view/View.java", """package android.view;
    public class View {
        public int position;
        public interface OnAttachStateChangeListener {void onViewAttachedToWindow(View v);void onViewDetachedFromWindow(View v);}
    }""")
    add("org/telegram/messenger/UserConfig.java","""package org.telegram.messenger;
        public class UserConfig {
        public static int selectedAccount; public static class AccountSession {public long userId=10;}
        public AccountSession session=new AccountSession();public AccountSession getAccountSession(){return session;}
        public boolean matchesAccountSession(AccountSession s){return s==session&&s.userId>0;}
        public long getClientUserId(){return session.userId;}
        }""")
    add("org/telegram/ui/ActionBar/BaseFragment.java","""package org.telegram.ui.ActionBar;
        import org.telegram.messenger.UserConfig;import android.view.View;
        public class BaseFragment {
        public int account;public boolean paused;public View fragment=new View();
        public UserConfig config=new UserConfig();public UserConfig getUserConfig(){return config;}
        public int getCurrentAccount(){return account;}public boolean isPaused(){return paused;}
        public View getFragmentView(){return fragment;}
        }""")
    add("app/exteraless/appearance/MaterialMotion.java","""package app.exteraless.appearance;
        public class MaterialMotion {public static boolean enabled=true;public static boolean enabled(){return enabled;}public static boolean previewAllowed(){return enabled;}}""")
    add("androidx/recyclerview/widget/RecyclerView.java","""package androidx.recyclerview.widget;
        import android.view.*; public class RecyclerView extends View {
            public static final int NO_POSITION=-1,SCROLL_STATE_IDLE=0,SCROLL_STATE_DRAGGING=1,SCROLL_STATE_SETTLING=2;
            public static class Adapter<T>{public int getItemCount(){return 12;}}
            public static class OnScrollListener{
                public void onScrollStateChanged(RecyclerView v,int state){} public void onScrolled(RecyclerView v,int dx,int dy){}
            }
            public interface OnItemTouchListener{boolean onInterceptTouchEvent(RecyclerView v,MotionEvent e);}
            public static class SimpleOnItemTouchListener implements OnItemTouchListener{public boolean onInterceptTouchEvent(RecyclerView v,MotionEvent e){return false;}}
        }""")
    add("androidx/recyclerview/widget/LinearSmoothScroller.java","""package androidx.recyclerview.widget;
        import android.util.DisplayMetrics;
        public class LinearSmoothScroller {
            public int target;public LinearSmoothScroller(Object context){}
            public int calculateDtToFit(int vs,int ve,int bs,int be,int snap){return 0;}
            protected float calculateSpeedPerPixel(DisplayMetrics m){return 1f;}
            protected int calculateTimeForScrolling(int dx){return dx;}
            protected void onStop(){}
            public void stopForTest(){onStop();}
            public void setTargetPosition(int position){target=position;}
        }""")
    add("androidx/recyclerview/widget/LinearLayoutManager.java","""package androidx.recyclerview.widget;
        import android.graphics.Rect;import android.view.View;import org.telegram.ui.Components.RecyclerListView;
        public class LinearLayoutManager {
            final RecyclerListView list;
            public LinearSmoothScroller scroller;
            public int starts,jumps;
            public LinearLayoutManager(RecyclerListView r){list=r;}
            public View findViewByPosition(int p){
                if(p<0||p>=list.count||list.bottom(p)<=list.paddingTop||list.top(p)>=list.height-list.paddingBottom)return null;
                View v=new View();v.position=p;return v;}
            public void getDecoratedBoundsWithMargins(View v, Rect rect){rect.top=list.top(v.position);rect.bottom=list.bottom(v.position);}
            public void scrollToPositionWithOffset(int pos,int offset){jumps++;list.setOffset(list.before(pos)-offset);}
            public void startSmoothScroll(LinearSmoothScroller s){starts++;scroller=s;list.state(RecyclerView.SCROLL_STATE_SETTLING);}
            public void targetFound(){if(scroller!=null)scroller.stopForTest();}
            public void settle(){
                if(scroller==null)return;var s=scroller;scroller=null;
                int offset=-s.calculateDtToFit(list.top(s.target),list.bottom(s.target),list.paddingTop,list.height-list.paddingBottom,0);
                list.setOffset(list.offset+offset);list.state(RecyclerView.SCROLL_STATE_IDLE);
            }
        }""")
    add("org/telegram/ui/Components/RecyclerListView.java","""package org.telegram.ui.Components;
        import java.util.*;import java.util.function.IntSupplier;import android.view.*;import androidx.recyclerview.widget.*;
        public class RecyclerListView extends RecyclerView {
            public int count=12, height=800,paddingTop=110,paddingBottom=95,offset,state,highlight=-1,stops;
            public boolean attached=true,pendingLayout;
            public int[] sizes={94,64,100,72,86,120,59,105,82,99,116,75};
            public LinearLayoutManager manager=new LinearLayoutManager(this);
            final Adapter<?> adapter=new Adapter<>(){@Override public int getItemCount(){return count;}};
            final ArrayList<Runnable> work=new ArrayList<>();
            final ArrayList<OnScrollListener> streams=new ArrayList<>();final ArrayList<OnItemTouchListener> touches=new ArrayList<>();
            public int before(int p){int x=0;for(int i=0;i<p;i++)x+=sizes[i];return x;}
            public int top(int pos){return paddingTop+before(pos)-offset;}public int bottom(int pos){return top(pos)+sizes[pos];}
            public int maxOffset(){return Math.max(0,before(count)-(height-paddingTop-paddingBottom));}
            public void setOffset(int n){int old=offset;offset=Math.max(0,Math.min(maxOffset(),n));for(var l:List.copyOf(streams))l.onScrolled(this,0,offset-old);}
            public void state(int s){state=s;for(var l:List.copyOf(streams))l.onScrollStateChanged(this,s);}
            public void stopScroll(){stops++;manager.scroller=null;state(SCROLL_STATE_IDLE);}
            public void userDown(){for(var l:List.copyOf(touches))if(l.onInterceptTouchEvent(this,new MotionEvent()))throw new AssertionError("touch stolen");}
            public Adapter<?> getAdapter(){return adapter;}public LinearLayoutManager getLayoutManager(){return manager;}
            public boolean isAttachedToWindow(){return attached;}public boolean isLaidOut(){return true;}
            public boolean isLayoutRequested(){return pendingLayout;}public boolean isComputingLayout(){return false;}public boolean hasPendingAdapterUpdates(){return false;}
            public int getHeight(){return height;}public int getPaddingTop(){return paddingTop;}public int getPaddingBottom(){return paddingBottom;}
            public int getScrollState(){return state;}public int getChildAdapterPosition(View v){return v.position;}
            public boolean canScrollVertically(int direction){return direction<0?offset>0:direction>0&&offset<maxOffset();}
            public Object getContext(){return this;}public void scrollBy(int dx,int dy){setOffset(offset+dy);}
            public void post(Runnable r){work.add(r);}public void postOnAnimation(Runnable r){work.add(r);}
            public void removeCallbacks(Runnable r){work.removeIf(x->x==r);}
            public void frame(){var queue=List.copyOf(work);work.clear();for(var r:queue)r.run();}
            public void addOnScrollListener(OnScrollListener l){streams.add(l);}public void removeOnScrollListener(OnScrollListener l){streams.remove(l);}
            public void addOnItemTouchListener(OnItemTouchListener l){touches.add(l);}public void removeOnItemTouchListener(OnItemTouchListener l){touches.remove(l);}
            public void addOnAttachStateChangeListener(View.OnAttachStateChangeListener l){}public void removeOnAttachStateChangeListener(View.OnAttachStateChangeListener l){}
            public void removeHighlightRow(){highlight=-1;}
            public void highlightRow(IntSupplier supplier,int duration){highlight=supplier.getAsInt();}
        }""")
    add("app/exteraless/settings/utils/SettingsRowScroll.java", SRC.read_text())
    add("app/exteraless/settings/utils/Probe.java","""package app.exteraless.settings.utils;
        import app.exteraless.appearance.MaterialMotion;import org.telegram.ui.Components.RecyclerListView;
        import org.telegram.ui.ActionBar.BaseFragment;
        public class Probe {
            static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
            static void centered(RecyclerListView list,int pos) {
                int delta=SettingsRowScroll.centerDelta(list.top(pos),list.bottom(pos),list.paddingTop,list.height-list.paddingBottom);
                check(Math.abs(delta)<=1||!list.canScrollVertically(Integer.signum(delta)),"must center or clamp");
            }
            public static void main(String[] args) {
                RecyclerListView list=new RecyclerListView();int[] row={6};
                var c=new SettingsRowScroll(list,list.manager,()->row[0]);list.frame();
                check(list.manager.starts==1&&list.manager.jumps==0&&list.highlight==-1,"smooth, not jump");
                list.manager.targetFound();list.frame();check(list.highlight==-1,"onStop is NOT idle");
                list.manager.settle();list.frame();centered(list,row[0]);check(list.highlight==row[0],"highlight after settle");
                row[0]=11;list=new RecyclerListView();c=new SettingsRowScroll(list,list.manager,()->row[0]);list.frame();
                list.manager.targetFound();list.manager.settle();list.frame();centered(list,row[0]);check(list.highlight==11&&list.offset==list.maxOffset(),"last item clamped naturally");
                MaterialMotion.enabled=false;row[0]=9;list=new RecyclerListView();c=new SettingsRowScroll(list,list.manager,()->row[0]);
                list.frame();list.frame();list.frame();centered(list,row[0]);check(list.manager.starts==0&&list.highlight==9,"reduced motion exact measurement");
                MaterialMotion.enabled=true;row[0]=7;list=new RecyclerListView();c=new SettingsRowScroll(list,list.manager,()->row[0]);list.frame();
                list.userDown();list.frame();check(list.manager.scroller==null&&list.highlight==-1&&list.stops==1,"touch cancels active scroll without intercept");
                row[0]=7;list=new RecyclerListView();c=new SettingsRowScroll(list,list.manager,()->row[0]);list.frame();
                row[0]=8;list.setOffset(20);list.frame();check(list.manager.scroller.target==8&&list.highlight==-1,"moved row re-resolved");
                list.manager.targetFound();list.manager.settle();list.frame();check(list.highlight==8,"new row only");
                row[0]=5;list=new RecyclerListView();c=new SettingsRowScroll(list,list.manager,()->row[0]);list.frame();
                row[0]=-1;list.setOffset(20);list.frame();check(list.highlight==-1&&list.manager.scroller==null,"removed row aborts");
                BaseFragment owner=new BaseFragment();var other=new RecyclerListView();boolean[] transition={true};
                var route=new SettingsRowScroll.Route(owner,()->other,()->transition[0],()->false);
                route.request(()->4,()->{throw new AssertionError("unknown");});other.frame();check(other.manager.starts==0,"wait for transition");
                owner.config.session=new org.telegram.messenger.UserConfig.AccountSession();transition[0]=false;route.resume();other.frame();check(other.manager.starts==0,"old account authorization rejected");
            }
        }""")
    subprocess.run(["javac", "-d", str(tmp_path), *map(str, files.values())], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "app.exteraless.settings.utils.Probe"], check=True)
