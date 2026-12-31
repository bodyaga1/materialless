"""Compile the native preview wrapper against a small view lifecycle fixture.

This exercises the actual wrapper (not duplicated algorithms). Android layout and
pixel rendering are left to device instrumentation; the fixture records the real
renderer entry point, snapshot values, and lifecycle calls.
"""
from pathlib import Path
import re
import shutil
import subprocess
import pytest

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/app/exteraless/appearance'
SOURCE = ROOT / 'NativeDockPreview.java'


def test_native_preview_wrapper_lifecycle_and_draft_isolation(tmp_path):
    assert SOURCE.exists(), 'native renderer wrapper not implemented'
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    # Compile the actual wrapper methods against a deterministic lifecycle/renderer
    # fixture. No configuration write API exists in this fixture.
    source = re.sub(r'^package .*;\n|^import (?:android|org\.telegram)\..*;\n', '', SOURCE.read_text(), flags=re.M)
    fixture = r'''
class Context {
    Resources getResources() { return new Resources(); }
}
class Resources { DisplayMetrics getDisplayMetrics() { return new DisplayMetrics(); } }
class DisplayMetrics { float density=1f; }
class Theme {
    interface ResourcesProvider {}
    static final int key_windowBackgroundWhite=1,key_windowBackgroundWhiteBlackText=2,key_windowBackgroundGray=3,key_listSelector=4;
    static int getColor(int key, ResourcesProvider provider) { return key==2 ? 0xff222222 : 0xffeeeeee; }
    static Object createSelectorDrawable(int color) { return color; }
}
class FloatingDockStyle {
    static int opaque(int c) { return c | 0xff000000; }
    static int readable(int c, int bg) { return c; }
    static Object pill(int c, int r) { return c; }
}
class Gravity { static final int CENTER=17,CENTER_VERTICAL=16; }
class View {
    static final int VISIBLE=0,GONE=8,IMPORTANT_FOR_ACCESSIBILITY_AUTO=0,IMPORTANT_FOR_ACCESSIBILITY_YES=1;
    final Context context;
    boolean attached=false,enabled=true;
    int width=0,visibility=VISIBLE,importance;
    CharSequence desc;
    ViewGroup.LayoutParams lp;
    OnClickListener click;
    OnLayoutChangeListener layout;
    final java.util.List<Runnable> queued=new java.util.ArrayList<>();
    View(Context c){context=c;}
    Context getContext(){return context;}
    Resources getResources(){return context.getResources();}
    void setLayoutParams(ViewGroup.LayoutParams lp){this.lp=lp;}
    ViewGroup.LayoutParams getLayoutParams(){return lp;}
    void setContentDescription(CharSequence s){desc=s;}
    CharSequence getContentDescription(){return desc;}
    void setImportantForAccessibility(int v){importance=v;}
    void setVisibility(int v){visibility=v;}
    int getVisibility(){return visibility;}
    void setEnabled(boolean v){enabled=v;}
    boolean isEnabled(){return enabled;}
    void setBackground(Object o){}
    void setPadding(int l,int t,int r,int b){}
    void setMinHeight(int h){}
    void setFocusable(boolean b){}
    void setOnClickListener(OnClickListener c){click=c;}
    boolean performClick(){if(click==null || !enabled)return false;click.onClick(this);return true;}
    interface OnClickListener{void onClick(View v);}
    interface OnLayoutChangeListener{void onLayoutChange(View v,int l,int t,int r,int b,int ol,int ot,int or,int ob);}
    void addOnLayoutChangeListener(OnLayoutChangeListener l){layout=l;}
    void resize(int w){int old=width;width=w;if(layout!=null)layout.onLayoutChange(this,0,0,w,64,0,0,old,64);}
    int getWidth(){return width;}
    boolean isAttachedToWindow(){return attached;}
    protected void onAttachedToWindow(){attached=true;}
    protected void onDetachedFromWindow(){attached=false;}
    void postOnAnimation(Runnable task){queued.add(task);}
    boolean post(Runnable task){queued.add(task);return true;}
    boolean removeCallbacks(Runnable task){return queued.removeIf(r->r==task);}
    void drain(){while(!queued.isEmpty()){Runnable r=queued.remove(0);r.run();}}
}
class ViewGroup extends View {
    static class LayoutParams {static final int MATCH_PARENT=-1,WRAP_CONTENT=-2;int width,height;LayoutParams(int w,int h){width=w;height=h;}}
    final java.util.List<View> children=new java.util.ArrayList<>();
    ViewGroup(Context c){super(c);}
    void setClipChildren(boolean b){} void setClipToPadding(boolean b){}
    void addView(View v,ViewGroup.LayoutParams p){v.setLayoutParams(p);children.add(v);if(attached)v.onAttachedToWindow();}
    void addView(View v,int w,int h){addView(v,new LayoutParams(w,h));}
    void removeAllViews(){for(View v:children)if(v.attached)v.onDetachedFromWindow();children.clear();}
    int getChildCount(){return children.size();}
    View getChildAt(int i){return children.get(i);}
    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();for(View v:children)if(!v.attached)v.onAttachedToWindow();}
    @Override protected void onDetachedFromWindow(){for(View v:children)if(v.attached)v.onDetachedFromWindow();super.onDetachedFromWindow();}
}
class LinearLayout extends ViewGroup {
    static final int VERTICAL=1;
    static class LayoutParams extends ViewGroup.LayoutParams {LayoutParams(int w,int h){super(w,h);}}
    LinearLayout(Context c){super(c);}void setOrientation(int o){}
}
class FrameLayout extends ViewGroup {
    static class LayoutParams extends ViewGroup.LayoutParams {LayoutParams(int w,int h,int g){super(w,h);}}
    FrameLayout(Context c){super(c);}
}
class TextView extends View {
    CharSequence text;
    TextView(Context c){super(c);}void setText(CharSequence t){text=t;}CharSequence getText(){return text;}
    void setTextSize(float size){}void setTextColor(int c){}void setGravity(int g){}
}
class FloatingDockConfig {
    static final int DEF_H=66;
    static java.util.Map<String,Object> live = new java.util.LinkedHashMap<>(java.util.Map.of("height_dp",66,"elevation",6,"search_elevation",-1,"search_placement",1,"order","chats,settings","bar_color","#123456"));
    static java.util.Map<String,Object> rendering;
    static final java.util.List<Runnable> listeners=new java.util.ArrayList<>();
    static java.util.Map<String,Object> merged(java.util.Map<String,Object> changes){
        var all=new java.util.LinkedHashMap<String,Object>(live);all.putAll(changes);return all;
    }
    static void renderPreview(java.util.Map<String,Object> settings,Runnable render){
        var old=rendering;rendering=settings;try{render.run();}finally{rendering=old;}
    }
    static int num(String key){return (Integer)(rendering==null?live:rendering).get(key);}
    static java.util.List<String> enabledKeys(){return java.util.Arrays.asList(((String)(rendering==null?live:rendering).get("order")).split(","));}
    static String label(String key){return key;}
    static String tr(String ru,String en){return en;}
    static void addChangeListener(Runnable r){listeners.add(r);}
    static void removeChangeListener(Runnable r){listeners.remove(r);}
    static void signal(){for(Runnable r:java.util.List.copyOf(listeners))r.run();}
    static void change(String key,Object value){live.put(key,value);signal();}
}
class FloatingDockView extends View {
    static int thumbnails=0,interactive=0,themeChanges=0,toggles=0;
    boolean separated;
    java.util.Map<String,Object> snapshot;
    FloatingDockView(Context c){super(c);}
    static FloatingDockView thumbnail(Context c,Theme.ResourcesProvider rp,java.util.Map<String,Object> changes){
        var v=new FloatingDockView(c);v.snapshot=new java.util.LinkedHashMap<>(changes);thumbnails++;return v;
    }
    static FloatingDockView preview(TextView feedback,Theme.ResourcesProvider rp){
        var v=new FloatingDockView(feedback.getContext());v.separated=true;interactive++;return v;
    }
    boolean canTogglePreviewSearch(){return separated;}
    void togglePreviewSearch(){if(separated)toggles++;}
    void onThemeChanged(){themeChanges++;}
}
class PreviewProbe {
    static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
    static FloatingDockView dock(NativeDockPreview p){
        for (View v:p.children) if(v instanceof FrameLayout host) return (FloatingDockView)host.getChildAt(0);
        throw new AssertionError("no native dock in its frame host");
    }
    static FrameLayout host(NativeDockPreview p){return (FrameLayout)dockParent(p);}
    static TextView searchToggle(NativeDockPreview p){return (TextView)p.getChildAt(p.getChildCount()-1);}
    static View dockParent(NativeDockPreview p){for(View v:p.children) if(v instanceof FrameLayout)return v;throw new AssertionError();}
    public static void main(String[] args){
        var liveBefore=new java.util.LinkedHashMap<>(FloatingDockConfig.live);
        NativeDockPreview p=new NativeDockPreview(new Context(),null);
        check(dock(p).snapshot.equals(liveBefore),"current snapshot must use actual renderer");
        check(!p.hasDraft(),"current has no draft");
        check(searchToggle(p).getVisibility()==View.GONE,"read-only current has no deceptive demo controls");
        var changes=new java.util.HashMap<String,Object>(java.util.Map.of("bar_color","#fedcba","height_dp",160,"order","chats,calls"));
        p.setDraft(changes);
        changes.put("bar_color","#broken");
        check(p.hasDraft(),"draft retained");
        check(dock(p).snapshot.get("bar_color").equals("#fedcba"),"draft is defensively copied");
        check(host(p).getLayoutParams().height>=184,"tall dock needs unclipped preview area");
        check(host(p).getContentDescription().toString().contains("calls"),"accessible static sample describes draft buttons");
        p.showCurrent();check(dock(p).snapshot.equals(liveBefore),"return to current without applying draft");
        p.showDraft();check(dock(p).snapshot.get("bar_color").equals("#fedcba"),"draft can be redisplayed");
        check(FloatingDockConfig.live.equals(liveBefore),"preview must not write live settings");
        p.onAttachedToWindow();p.drain();
        check(FloatingDockConfig.listeners.size()==1,"listen while attached");
        int prior=FloatingDockView.thumbnails;
        p.setDraft(java.util.Map.of("bar_color","#111111"));
        p.setDraft(java.util.Map.of("bar_color","#222222"));
        p.setDraft(java.util.Map.of("bar_color","#333333"));p.drain();
        check(FloatingDockView.thumbnails==prior+1,"coalesce slider-like edits into one frame");
        check(dock(p).snapshot.get("bar_color").equals("#333333"),"last draft wins");
        prior=FloatingDockView.thumbnails;FloatingDockConfig.signal();p.drain();
        check(FloatingDockView.thumbnails==prior+1,"explicit native rebuild signal refreshes even unchanged snapshot (icon pack/theme)");
        host(p).resize(340);p.drain();var broad=dock(p);
        host(p).resize(220);p.drain();check(dock(p)!=broad,"static sample rebuilds on actual host width change");
        p.showInteractiveCurrent();p.drain();var interactive=dock(p);
        check(interactive.snapshot==null,"interactive current uses real preview host");
        check(searchToggle(p).getVisibility()==View.VISIBLE&&searchToggle(p).performClick(),"actual separate search can be toggled");
        check(FloatingDockView.toggles==1,"toggle delegates to native renderer");
        interactive.separated=false;interactive.resize(200);
        check(searchToggle(p).getVisibility()==View.GONE&&!searchToggle(p).performClick(),"no separate search: no false action");
        check(FloatingDockView.toggles==1,"hidden control cannot call stale search action");
        p.refresh();p.drain();check(dock(p)==interactive,"refresh must retain interactive selection state");
        FloatingDockConfig.change("height_dp",120);p.drain();
        check(dock(p)==interactive && host(p).getLayoutParams().height>=144,"live view stays interactive and adapts height");
        p.setDraft(null);p.drain();check(!p.hasDraft()&&dock(p).snapshot.get("height_dp").equals(120),"null draft restores latest current");
        p.setDraft(java.util.Map.of("bar_color","#00aa00"));p.onDetachedFromWindow();
        prior=FloatingDockView.thumbnails;p.drain();
        check(FloatingDockView.thumbnails==prior&&FloatingDockConfig.listeners.isEmpty(),"no queued renderer or listener after detach");
        p.onAttachedToWindow();p.drain();
        check(dock(p).snapshot.get("bar_color").equals("#00aa00"),"reattach renders latest state, not stale draft");
        p.onDetachedFromWindow();check(FloatingDockConfig.listeners.isEmpty(),"detach removes listener each time");
        check(FloatingDockConfig.rendering==null,"preview always restores scoped config");
    }
}
'''
    path = tmp_path / 'NativeDockPreview.java'
    path.write_text(source + '\n' + fixture, encoding='utf-8')
    subprocess.run(['javac', '-d', str(tmp_path), str(path)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'PreviewProbe'], check=True)
