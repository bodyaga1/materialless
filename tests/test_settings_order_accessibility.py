"""Reorder controls must be actionable without a drag and preserve card identity."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

SOURCE = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless/settings/MaterialSettingsListActivity.java"


def test_reorder_handle_is_keyboard_and_talkback_actionable():
    source = SOURCE.read_text()
    assert "handle.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES)" in source
    assert "handle.setContentDescription(" in source
    assert "handle.setFocusable(true)" in source
    assert "handle.setOnClickListener(" in source
    assert "v.performClick()" in source
    assert "ViewConfiguration.get(getContext()).getScaledTouchSlop()" in source
    assert "case MotionEvent.ACTION_CANCEL:" in source
    assert "case MotionEvent.ACTION_UP:" in source
    assert "dragEnd(ev.getActionMasked() == MotionEvent.ACTION_UP)" in source
    assert "moveById(itemId, directions.get(which))" in source
    assert "commitMove(from, to);" in java_block(source, "private void dragEnd(")
    assert "next.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)" in source


@pytest.mark.skipif(not shutil.which("javac"), reason="requires JDK")
def test_reorder_shared_commit_preserves_item_and_group_by_stable_id(tmp_path):
    source = SOURCE.read_text()
    methods = "\n".join(java_block(source, s) for s in (
        "private boolean moveById(", "private boolean commitMove(", "private void dragEnd(",
    ))
    java = r'''
import java.util.*;

class AccessibleOrderProbe {
    ArrayList<Integer> knownIds = new ArrayList<>();
    ArrayList<String> knownTitles = new ArrayList<>();
    int saves, drag=-1, target=-1, rebinds;
    void post(Runnable runnable){runnable.run();}
    void bindItems(){rebinds++;}
    static class BuiltInFeatures {
        static boolean expressive;
        static boolean expressiveSettings(){ return expressive; }
    }
    static class SettingsListTweaks {
        static Map<Integer,Integer> groups = new HashMap<>();
        static int groupOf(int id){return groups.getOrDefault(id,-1);}
    }
    static class MslConfig {
        static int writes;
        static void setItemGroup(int id,int group){writes++;SettingsListTweaks.groups.put(id,group);}
    }
    void saveOrder(){saves++;}
    // METHODS
    static void expect(boolean b,String m){if(!b)throw new AssertionError(m);}
    void seed(){
        knownIds=new ArrayList<>(List.of(11,22,33));
        knownTitles=new ArrayList<>(List.of("one","two","three"));
        saves=0; rebinds=0; MslConfig.writes=0;
        SettingsListTweaks.groups.clear();
        SettingsListTweaks.groups.put(11,1);SettingsListTweaks.groups.put(22,2);SettingsListTweaks.groups.put(33,3);
    }
    public static void main(String[] args) {
        AccessibleOrderProbe p=new AccessibleOrderProbe();
        for(boolean expressive:new boolean[]{false,true}){
            BuiltInFeatures.expressive=expressive;p.seed();
            expect(!p.moveById(11,-1)&&!p.moveById(33,1)&&!p.moveById(99,1)&&!p.commitMove(-1,0)&&!p.commitMove(0,0),"invalid/boundary move accepted");
            expect(p.saves==0&&MslConfig.writes==0,"invalid move wrote preferences");
            p.drag=0;p.target=2;p.dragEnd(false);
            expect(p.drag==-1&&p.saves==0&&MslConfig.writes==0&&p.rebinds==1,"cancelled drag wrote preferences");
            expect(p.moveById(22,-1),"move up rejected");
            expect(p.knownIds.equals(List.of(22,11,33))&&p.knownTitles.equals(List.of("two","one","three")),"move up mismatched title");
            expect(p.saves==1&&MslConfig.writes==(expressive?1:0),"commit not shared");
            if(expressive)expect(SettingsListTweaks.groupOf(22)==1,"destination group not adopted");
            expect(p.moveById(22,1),"stable id followed stale index");
            expect(p.knownIds.equals(List.of(11,22,33))&&p.knownTitles.equals(List.of("one","two","three")),"move down mismatched title");
            p.drag=0;p.target=2;p.dragEnd(true);
            expect(p.drag==-1,"drag not retired");
            expect(p.knownIds.equals(List.of(22,33,11))&&p.knownTitles.equals(List.of("two","three","one")),"drag changed identity");
            expect(p.saves==3&&MslConfig.writes==(expressive?3:0),"wrong writes");
            if(expressive)expect(SettingsListTweaks.groupOf(11)==3,"drag lost destination group");
        }
    }
}
'''
    path = tmp_path / "AccessibleOrderProbe.java"
    path.write_text(java.replace("// METHODS", methods))
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(tmp_path), str(path)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "AccessibleOrderProbe"], check=True)

@pytest.mark.skipif(not shutil.which("javac"), reason="requires JDK")
def test_tap_drag_and_cancel_use_distinct_actions(tmp_path):
    source = SOURCE.read_text()
    method = java_block(source, "public boolean onTouch(View v, MotionEvent ev)")
    java = r"""
class OrderGestureProbe {
    static class Parent {
        boolean disallowed;
        void requestDisallowInterceptTouchEvent(boolean disallowed){this.disallowed=disallowed;}
    }
    static class View {
        Parent parent=new Parent(); int clicks;
        Parent getParent(){return parent;}
        boolean performClick(){clicks++;return true;}
    }
    static class MotionEvent {
        static final int ACTION_DOWN=0,ACTION_UP=1,ACTION_MOVE=2,ACTION_CANCEL=3;
        final int action; final float x,y;
        MotionEvent(int a,float x,float y){action=a;this.x=x;this.y=y;}
        int getActionMasked(){return action;}float getRawX(){return x;}float getRawY(){return y;}
    }
    int starts,moves,ends,drag=-1;boolean committed;
    float startY;
    final int index=2,slop=8;
    float downX,downY;
    boolean dragStarted,tap;
    void dragStart(int i,float y){starts++;drag=i;startY=y;}
    void dragMove(float y){moves++;}
    void dragEnd(boolean commit){ends++;committed=commit;drag=-1;}
    // TOUCH
    static void send(OrderGestureProbe p, View v,int a,float x,float y){
        if(!p.onTouch(v,new MotionEvent(a,x,y)))throw new AssertionError("event escaped");
    }
    static void expect(boolean b,String m){if(!b)throw new AssertionError(m);}
    public static void main(String[] args){
        var p=new OrderGestureProbe();var v=new View();
        send(p,v,0,20,20);
        expect(v.parent.disallowed,"parent intercepted handle");
        send(p,v,2,23,25);send(p,v,1,24,24);
        expect(v.clicks==1&&p.starts==0&&p.ends==0&&!v.parent.disallowed,"tap did not click exactly once");
        send(p,v,0,20,20);send(p,v,2,23,35);send(p,v,1,23,38);
        expect(v.clicks==1&&p.starts==1&&p.moves==1&&p.ends==1&&p.committed&&p.startY==20&&!v.parent.disallowed,"drag clicked or lost its initial anchor");
        send(p,v,0,20,20);send(p,v,2,20,32);send(p,v,3,20,33);
        expect(v.clicks==1&&p.ends==2&&!p.committed&&!v.parent.disallowed,"cancelled drag committed or clicked");
        send(p,v,0,20,20);send(p,v,3,20,20);
        expect(v.clicks==1&&p.ends==2&&!v.parent.disallowed,"cancelled tap clicked");
        send(p,v,0,20,20);send(p,v,2,35,20);send(p,v,1,20,21);
        expect(v.clicks==1&&p.starts==2&&!v.parent.disallowed,"horizontal move opened menu");
        send(p,v,0,20,20);send(p,v,1,20,40);
        expect(v.clicks==1,"large jump on up opened menu");
        send(p,v,0,20,20);send(p,v,1,20,20);
        expect(v.clicks==2&&p.starts==2,"previous drag prevented tap");
    }
}
"""
    path = tmp_path / "OrderGestureProbe.java"
    path.write_text(java.replace("// TOUCH", method))
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(tmp_path), str(path)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "OrderGestureProbe"], check=True)
