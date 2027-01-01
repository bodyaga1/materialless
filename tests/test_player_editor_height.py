"""Run PlayerSheet's real editor sizing and frame placement on compact windows."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "TMessagesProj/src/main/java/app/exteraless/player/PlayerSheet.java"
BOTTOM_SHEET = ROOT / "TMessagesProj/src/main/java/org/telegram/ui/ActionBar/BottomSheet.java"


@pytest.mark.skipif(not shutil.which("javac") or not shutil.which("java"), reason="JDK required")
@pytest.mark.parametrize("scenario", ["rotation", "short_landscape", "portrait", "inset_rotation", "inset_only", "negative_inset"])
def test_editor_toolbar_and_preview_remain_reachable(tmp_path, scenario):
    source = SOURCE.read_text(encoding="utf-8")
    methods = "\n".join(java_block(source, signature) for signature in (
        "private void measureEditor()", "private void setEditorFraction(float f)"))
    callback = "protected void onContainerLayout("
    # BottomSheet's real hook runs after the parent's measurement has updated
    # status/navigation insets, even if the child has unchanged dimensions.
    parent = java_block(BOTTOM_SHEET.read_text(encoding="utf-8"), callback)
    for signature in (callback, "private void scheduleEditorMeasure()", "private int editorBottomInset()"):
        if signature in source:
            methods += "\n" + java_block(source, signature)
    root_resize = java_block(source, "protected void onSizeChanged(")
    build_editor = java_block(source, "private void buildEditor()")
    initial_padding = next(line.strip() for line in build_editor.splitlines()
                           if "editorScroll.setPadding(" in line)
    harness = "class EditorParent { " + parent + " }" + """
class EditorHeight extends EditorParent {
    float density = 1f;
    int dp(int d) { return (int)Math.ceil(density*d); }
    static class FrameLayout {
        static class LayoutParams { int height = 320; }
        LayoutParams params = new LayoutParams();
        int width, height, bottomPadding, layoutWrites, paddingWrites; float scaleX, scaleY, tx, ty;
        final java.util.ArrayDeque<Runnable> posts=new java.util.ArrayDeque<>();
        boolean post(Runnable action){return posts.offer(action);}
        void runPosts(){while(!posts.isEmpty()) posts.remove().run();}
        int getWidth(){return width;}
        int getHeight(){return height;}
        LayoutParams getLayoutParams(){return params;}
        void setLayoutParams(LayoutParams p){params=p;layoutWrites++;}
        void setPadding(int l,int t,int r,int b){bottomPadding=b;paddingWrites++;}
        int getPaddingBottom(){return bottomPadding;}
        void setPivotX(float v){}
        void setPivotY(float v){}
        void setScaleX(float v){scaleX=v;}
        void setScaleY(float v){scaleY=v;}
        void setTranslationX(float v){tx=v;}
        void setTranslationY(float v){ty=v;}
        void invalidate(){}
        protected void onSizeChanged(int w,int h,int oldw,int oldh){}
    }
    class RootView extends FrameLayout {""" + root_resize + """}
    final RootView root=new RootView();
    final FrameLayout layout=new FrameLayout(),editorPanel=new FrameLayout(),editorScroll=new FrameLayout();
    float editorFraction=1f, editScale=1f, editTop, morphProgress=-1f;
    int top,bottom;
    int editorMeasuredWidth=-1,editorMeasuredHeight=-1,editorMeasuredTopInset=-1,editorMeasuredBottomInset=-1;
    boolean editing=true,detached=false,editorMeasurePosted;
    int getStatusBarHeight(){return top;}
    int getBottomInset(){return bottom;}
    void initScrollPadding(){""" + initial_padding + """}
""" + methods + """
    void resize(int w,int h,int statusInset,int bottomInset){
        int oldWidth=root.width,oldHeight=root.height;
        top=dp(statusInset);bottom=dp(bottomInset);
        // Same order as the BottomSheet container: resolve parent insets,
        // call onContainerLayout, size the child, then run its posted work.
        onContainerLayout(0,0,dp(w),dp(h));
        root.width=dp(w);root.height=dp(h);
        if(root.width!=oldWidth||root.height!=oldHeight){
            root.onSizeChanged(root.width,root.height,oldWidth,oldHeight);
        }
        check(root.posts.size()==1,"Resize must coalesce into one deferred editor geometry update");
        root.runPosts();
        // Applying new LayoutParams is the next Android layout pass.
        editorPanel.height=editorPanel.params.height;
    }
    void check(boolean yes,String reason){if(!yes)throw new AssertionError(reason);}
    void verifyReachable(){
        int panelY=root.height-editorPanel.height;
        check(panelY>=top,"toolbar outside safe window: panel starts at "+panelY+", status inset "+top);
        check(editorPanel.height-dp(68)-Math.max(0,bottom)>=dp(48),"editor's scrolling content has no full touch row");
        check(Float.isFinite(layout.scaleY)&&layout.scaleY>=0f,"invalid preview scale");
        check(layout.ty+layout.scaleY*root.height<=panelY+1f,"preview overlaps editor");
        check(layout.tx>=0f&&layout.tx+layout.scaleX*root.width<=root.width+1f,"preview outside window width");
        check(editorPanel.ty==0f,"open panel still translated");
    }
    void run(String scenario){
        if(scenario.equals("negative_inset")){
            // Legacy BottomSheet may briefly subtract the keyboard height
            // from an already reduced bottom inset before it settles.
            bottom=-dp(20);
            initScrollPadding();
            check(editorScroll.getPaddingBottom()==0,"Initial scroll padding must not be negative");
            resize(480,180,24,-20);
            verifyReachable();
            check(editorPanel.height==dp(68)+dp(48),"Negative inset reduced real touch viewport");
            check(editorScroll.getPaddingBottom()==0,"Measured scroll padding must not be negative");
            int writes=editorPanel.layoutWrites, paddingWrites=editorScroll.paddingWrites;
            bottom=-dp(48);
            onContainerLayout(0,0,root.width,root.height);
            check(root.posts.isEmpty(),"Equivalent negative insets must not schedule another layout");
            check(editorPanel.layoutWrites==writes&&editorScroll.paddingWrites==paddingWrites,
                  "Equivalent negative insets changed the layout");
            bottom=dp(24);
            onContainerLayout(0,0,root.width,root.height);
            check(root.posts.size()==1,"A real positive inset must still trigger one update");
            root.runPosts();
            editorPanel.height=editorPanel.params.height;
            verifyReachable();
            check(editorScroll.getPaddingBottom()==dp(24),"Positive inset not restored");
        }else if(scenario.equals("inset_only")){
            resize(640,280,24,24);
            verifyReachable();
            int original=editorPanel.height;
            int writes=editorPanel.layoutWrites;
            int paddingWrites=editorScroll.paddingWrites;
            // Parent measure updates insets but retains the same root width and
            // height: no child onSizeChanged is emitted.
            bottom=dp(72);
            onContainerLayout(0,0,root.width,root.height);
            onContainerLayout(0,0,root.width,root.height);
            check(root.posts.size()==1,"Changed insets without a root resize must post one remeasurement");
            root.runPosts();
            editorPanel.height=editorPanel.params.height;
            check(editorScroll.getPaddingBottom()==dp(72),"Inset-only change retained old bottom padding");
            check(editorPanel.height>original,"Inset-only change failed to preserve full touch row");
            verifyReachable();
            check(editorPanel.layoutWrites==writes+1&&editorScroll.paddingWrites==paddingWrites+1,
                  "Inset change issued repeated layout/padding writes");
            // Another parent layout caused by the new panel height is not a
            // new inset change and must not schedule an endless layout loop.
            onContainerLayout(0,0,root.width,root.height);
            check(root.posts.isEmpty(),"Unchanged insets must not post another remeasurement");
            float scale=layout.scaleY, translation=layout.ty;
            top=dp(40);
            onContainerLayout(0,0,root.width,root.height);
            root.runPosts();
            editorPanel.height=editorPanel.params.height;
            verifyReachable();
            check(layout.ty>translation&&layout.scaleY<scale,"Status inset-only change did not reposition preview");
            // Closing the editor while an inset callback is pending must not
            // mutate the hidden panel.
            bottom=dp(24);
            onContainerLayout(0,0,root.width,root.height);
            editing=false;
            root.runPosts();
            check(editorScroll.getPaddingBottom()==dp(72),"Closed editor received deferred geometry update");
        }else if(scenario.equals("inset_rotation")){
            resize(393,800,24,24);
            // buildEditor initially recorded the portrait navigation inset.
            editorScroll.bottomPadding=dp(24);
            resize(960,640,24,40);
            verifyReachable();
            check(editorScroll.getPaddingBottom()==dp(40),"navigation inset changed but editor retained the old scroll padding");
        }else if(scenario.equals("portrait")||scenario.equals("rotation")){
            resize(393,800,24,24);
            verifyReachable();
            int original=editorPanel.height;
            check(original==dp(400),"normal portrait editor height changed");
            if(scenario.equals("rotation")){
                resize(640,280,24,24); verifyReachable();
                check(layout.scaleY>=0.19f,"landscape lost usable preview despite available room");
                resize(393,800,24,24); verifyReachable();
                check(editorPanel.height==original,"portrait geometry not restored");
            }
        }else{
            // Small split-screen / landscape safe region can afford settings
            // and controls but cannot also hold a 20% full-window preview.
            resize(480,220,28,40);verifyReachable();
        }
    }
    public static void main(String[] args){
        for(float density:new float[]{1f,1.25f,2.625f,3.5f}){
            EditorHeight probe=new EditorHeight(); probe.density=density;probe.run(args[0]);
        }
    }
}
"""
    java = tmp_path / "EditorHeight.java"
    java.write_text(harness, encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(tmp_path), str(java)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "EditorHeight", scenario], check=True)
