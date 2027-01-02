"""Exercise linked Expressive settings outline ownership and drawing on a recording host canvas."""
import re
import subprocess
from pathlib import Path

from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
LIST = JAVA / "org/telegram/ui/Components/RecyclerListView.java"
PREF = JAVA / "app/exteraless/settingslist/ExpressivePreference.java"


def test_linked_outline_uses_current_setting_key_and_actual_row_transform(tmp_path):
    source = LIST.read_text()
    methods = "\n".join(java_block(source, sig) for sig in (
        "private void highlightRowInternal(", "public void removeHighlightRow(",
        "public void onChildDetachedFromWindow(", "private void drawSelector(",
        "private void transformScrollAppearance(", "private boolean drawChildWithLinkedHighlight(", "public boolean drawChild(Canvas",
        "protected void onChildPressed(", "private boolean canAnimateSettingsPress(",
        "private void transformSettingsPress(", "private void drawSegmentedSectionBackground(",
    ))
    methods = methods.replace("app.exteraless.settingslist.", "").replace("app.exteraless.appearance.", "")
    preference = PREF.read_text()
    pref_methods = "\n".join(re.findall(r"public (?:void setSettingKey|String getSettingKey)\([^\n]+", preference))
    pref_methods += "\n" + java_block(preference, "public void drawLinkHighlight(").replace("android.graphics.drawable.", "").replace("android.graphics.", "")
    pref_methods += "\n" + java_block(preference, "public void bind(int icon, String label, String description, boolean first, boolean last, boolean checked, int style)")
    pref_methods += "\n" + java_block(preference, "public void setChecked(boolean checked)")
    layout_source = (JAVA / "app/exteraless/settingslist/SettingsCardLayout.java").read_text()
    layout = "class SettingsCardLayout { static final int INNER_RADIUS=6;\n" + java_block(layout_source, "public static int radius(") + "\n}"
    switch_source = (JAVA / "org/telegram/ui/Components/Switch.java").read_text()
    snap_method = java_block(switch_source, "public void setCheckedImmediately(")
    harness = r'''
import java.util.*;
class Canvas {
    final List<String> events = new ArrayList<>(); int depth;
    int save(){events.add("save"); return ++depth;}
    void restore(){events.add("restore"); depth--;}
    void restoreToCount(int count){events.add("restoreTo:"+count); depth=count-1;}
    void translate(float x,float y){events.add("translate:"+x+":"+y);}
    void concat(Object matrix){events.add("matrix:"+matrix);}
    void scale(float x,float y,float a,float b){events.add("scale:"+x+":"+y+":"+a+":"+b);}
    void clipRect(int l,int t,int r,int b){events.add("clip:"+l+":"+t+":"+r+":"+b);}
    void saveLayerAlpha(int l,int t,int r,int b,int a){events.add("layer:"+a); depth++;}
}
class View {
    RecyclerListView parent; int position=5, alphaVisibility=0; float alpha=1f;
    boolean enabled=true,pressed,visualSection=true,forced;
    int drawableJumps;
    Object animator;
    int getLeft(){return 11;} int getTop(){return 31;}
    float getX(){return getLeft();} float getY(){return getTop();}
    int getRight(){return 311;} int getBottom(){return 91;}
    int getWidth(){return 300;} int getHeight(){return 60;}
    int getMeasuredWidth(){return getWidth();} int getMeasuredHeight(){return getHeight();}
    Object getMatrix(){return "translation+scale+RTL-layout";}
    float getAlpha(){return alpha;} int getVisibility(){return alphaVisibility;}
    RecyclerListView getParent(){return parent;}
    boolean isEnabled(){return enabled;} Object getStateListAnimator(){return animator;}
    void setPressed(boolean p){pressed=p;}
    void jumpDrawablesToCurrentState(){drawableJumps++;}
}
class DialogCell extends View {
    boolean isCardStyle(){return true;}
    void drawCardSelector(Canvas c,Drawable d){c.events.add("card-selector");}
}
class Rect {boolean empty; boolean isEmpty(){return empty;}}
class ButtonBounce {
    boolean pressed;
    ButtonBounce(RecyclerListView list,float enter,float release,float overshoot){}
    float getScale(float by){return pressed?1f-by:1f;}
    void setPressed(boolean p){pressed=p;}
    boolean isPressed(){return pressed;}
}
class RectF {}
class Drawable {
    Drawable getCurrent(){return this;}
    void setHotspot(float x,float y){} boolean isStateful(){return false;}
    boolean setState(int[] a){return false;} void draw(Canvas c){c.events.add("ordinary-selector");}
}
class TransitionDrawable extends Drawable { void startTransition(int t){} void resetTransition(){} }
class GradientDrawable extends Drawable {
    int fill,top,bottom,stroke,strokeColor,alpha=255,left,upper,right,lower;
    void setStroke(int n,int c){stroke=n;strokeColor=c;}
    void setAlpha(int a){alpha=a;}
    void setBounds(int l,int t,int r,int b){left=l;upper=t;right=r;lower=b;}
    @Override void draw(Canvas c){c.events.add("outline:"+alpha+":"+stroke+":"+Integer.toHexString(strokeColor)+":"+Integer.toHexString(fill)+":"+top+":"+bottom+":"+left+":"+upper+":"+right+":"+lower);}
}
class ExpressiveStyle {
    static GradientDrawable shape(int color,int top,int bottom){GradientDrawable d=new GradientDrawable();d.fill=color;d.top=top;d.bottom=bottom;return d;}
}
class TextUtils { static boolean equals(CharSequence a,CharSequence b){return Objects.equals(a,b);} static boolean isEmpty(CharSequence c){return c==null||c.length()==0;} }
class MaterialMotion { static boolean active=true; static boolean enabled(){return active;} }
class Label { void setText(String s){} void setVisibility(int v){} void setImageResource(int i){} }
class Switch {
    boolean value,animated; float progress;
    // Legacy Switch only updates/cancels its animator when the target changes.
    void setChecked(boolean v,boolean a){if(value!=v){value=v;animated=a;if(!a)progress=v?1:0;}}
    void cancelCheckAnimator(){animated=false;}
    void setProgress(float p){progress=p;}
    // SNAP_METHOD
}
class AppearanceConfig {static int sectionRadius(){return 26;}}
// CARD_LAYOUT
class ExpressivePreference extends View {
    String settingKey,lastBoundSettingKey; int top=26,bottom=6,style;
    static final int GONE=8,VISIBLE=0;
    Label title=new Label(), detail=new Label(), badge=new Label(); Switch toggle=new Switch();
    boolean attached=true; boolean isAttachedToWindow(){return attached;} void setContentDescription(String c){} void updateColors(){} void refreshPressMotion(){} void applyGeometry(boolean description,boolean first){}
    View body=new View(){ @Override int getLeft(){return 0;} @Override int getTop(){return 2;} @Override int getRight(){return 300;} @Override int getBottom(){return 60;} };
    static int dp(int v){return v;}
    // PREF_METHODS
}
class ScrollMotion { static class Frame {float scale=.9f,offset=7f,alpha=.5f;} void detached(View child){} }
class RecyclerView {
    static class ViewHolder { View itemView; ViewHolder(View v){itemView=v;} int getLayoutPosition(){return itemView.position;} }
    public boolean drawChild(Canvas c,View view,long time){c.events.add("row");return true;}
    public void onChildDetachedFromWindow(View child){child.parent=null;}
}
class RecyclerListView extends RecyclerView {
    static final int NO_POSITION=-1,VISIBLE=0;
    interface IntReturnCallback { int run(); }
    static final class AndroidUtilities { static final RectF rectTmp = new RectF(); static void runOnUIThread(Runnable r,int duration){} static void cancelRunOnUIThread(Runnable r){} }
    static class ViewConfiguration { static int getLongPressTimeout(){return 500;} }
    static class StateSet { static int[] NOTHING = new int[]{}; }
    static class Theme { static int key_windowBackgroundWhiteBlueText4=77; static int getColor(int key,Object provider){if(key!=77||!"local-theme".equals(provider))throw new AssertionError("local palette");return 0xffaa3366;} }
    boolean drawSelection=true,materialSettings,ignoreClipChild,pending,disableHighlightState;
    WeakHashMap<View,Integer> appliedSettingsGroupSeeds;
    WeakHashMap<View,ButtonBounce> settingsPressBounces = new WeakHashMap<>();
    Object drawSectionBackground=new Object();
    static class SettingsPalette {int surface=0x663344;}
    SettingsPalette settingsPalette(){return new SettingsPalette();}
    Drawable selectorDrawable=new Drawable(); Object resourcesProvider="local-theme",sectionsItemDecoration;
    Object onItemLongClickListener,onItemClickListenerExtended; ScrollMotion materialScroll;
    View selectorView; RecyclerView.ViewHolder holder; int highlightPosition=NO_POSITION;
    int selectorPosition=NO_POSITION; final Rect selectorRect=new Rect(); String highlightedSettingKey;
    Runnable removeHighlighSelectionRunnable; IntReturnCallback pendingHighlightPosition; int pendingHighlightDuration;
    ScrollMotion.Frame nextFrame;
    RecyclerView.ViewHolder findViewHolderForAdapterPosition(int pos){return holder!=null&&holder.itemView.position==pos?holder:null;}
    int getChildAdapterPosition(View v){return v.position;}
    int getClickChildPosition(View v){return v.position;}
    int getPaddingTop(){return 0;} int getPaddingBottom(){return 0;} int getHeight(){return 800;}
    void positionSelector(int p,View child,boolean h,float x,float y,boolean link){positionSelector(p,child);}
    void positionSelector(int p,View child){selectorView=child;selectorPosition=p;selectorRect.empty=false;}
    int[] getDrawableStateForSelector(){return new int[]{};} void invalidateDrawable(Drawable d){} void invalidate(){}
    boolean hasPendingAdapterUpdates(){return pending;}
    void invalidateTapBindings(View child){} ScrollMotion.Frame scrollAppearance(View child){return nextFrame;}
    void clipChild(Canvas c,View child){c.events.add("parent-clip");}
    boolean shouldClipChildToSection(View child){return true;}
    boolean isVisualSectionItem(View child){return child.visualSection;}
    boolean isInsideForcedSection(int position){return position==42;}
    boolean setSegmentedSectionRect(View child,RectF rect){return true;}
    int getSettingsRowSurface(View child,int surface){return surface;}
    final float[] segmentRadii=new float[8];
    void resolveSegmentedSectionRadii(View child,RectF rect){segmentRadii[0]=6;segmentRadii[4]=26;}
    void drawSegmentedRowSurface(Canvas c,RectF rect,float top,float bottom,float alpha,int materialColor){c.events.add("surface");}
    // LIST_METHODS
    static void expect(boolean v,String m){if(!v)throw new AssertionError(m);}
    static String outline(Canvas c) { return c.events.stream().filter(s->s.startsWith("outline:")).findFirst().orElse(""); }
    Canvas frame(View v){Canvas c=new Canvas();drawChild(c,v,0);expect(c.depth==0,"balanced canvas");return c;}
    void select(ExpressivePreference v){holder=new RecyclerView.ViewHolder(v);v.parent=this;highlightRowInternal(()->v.position,1400,true);}
    public static void main(String[] args) {
        RecyclerListView list=new RecyclerListView(); ExpressivePreference row=new ExpressivePreference();row.setSettingKey("cloud");list.select(row);
        expect("cloud".equals(list.highlightedSettingKey),"activate captures exact key, not title/position");
        Canvas c=list.frame(row);String expected="outline:255:2:ffaa3366:22aa3366:26:6:0:2:300:60";
        expect(expected.equals(outline(c)),"outline uses actual bound corners, theme and body bounds: "+c.events);
        expect(c.events.indexOf("row")<c.events.indexOf(expected),"outline above card");
        expect(c.events.contains("translate:11.0:31.0") && c.events.contains("matrix:translation+scale+RTL-layout") && c.events.contains("clip:0:0:300:60"),"transform exactly once and clip to actual child bounds");
        list.drawSelector(c);expect(!c.events.contains("ordinary-selector"),"no duplicate stock ripple on Expressive row");
        row.setSettingKey("cloud");expect(!outline(list.frame(row)).isEmpty(),"same-key rebind retains valid highlight");
        row.setSettingKey("other");expect(outline(list.frame(row)).isEmpty(),"same physical holder/index, different setting cannot inherit outline");
        row.setSettingKey("cloud");list.pending=true;expect(outline(list.frame(row)).isEmpty(),"pending adapter change cannot show ambiguous outline");list.pending=false;
        row.position=7;expect(outline(list.frame(row)).isEmpty(),"moved destination not original bound slot");row.position=5;
        row.alpha=0f;expect(outline(list.frame(row)).isEmpty(),"zero-alpha row cannot leave an orphan outline");
        row.alpha=.4f;expect(outline(list.frame(row)).startsWith("outline:102:"),"row alpha applied to outline");row.alpha=1f;
        row.alphaVisibility=4;expect(outline(list.frame(row)).isEmpty(),"invisible row not highlighted");row.alphaVisibility=0;
        list.drawSelection=false;expect(outline(list.frame(row)).isEmpty(),"selection disabled");list.drawSelection=true;
        list.sectionsItemDecoration=new Object();list.nextFrame=new ScrollMotion.Frame();c=list.frame(row);
        expect(c.events.contains("translate:0.0:7.0") && c.events.contains("scale:0.9:0.9:161.0:61.0") && c.events.contains("layer:128") && c.events.contains("parent-clip"),"scroll entrance transforms shared");
        expect(c.events.indexOf("layer:128")<c.events.indexOf("row") && c.events.indexOf("row")<c.events.indexOf(expected),"draw inside same entrance alpha layer");
        list.nextFrame.alpha=0f;expect(outline(list.frame(row)).isEmpty(),"fully hidden entrance does not draw");list.nextFrame=null;
        row.pressed=true;int jumps=row.drawableJumps;
        list.onChildDetachedFromWindow(row);
        expect(!row.pressed&&row.drawableJumps==jumps+1,"detach clears pressed ripple immediately");
        row.parent=list;expect(outline(list.frame(row)).isEmpty(),"recycled/re-attached holder cannot inherit old highlight");
        list.select(row);list.removeHighlighSelectionRunnable.run();expect(outline(list.frame(row)).isEmpty(),"timeout clears key and outline");
        DialogCell dialog=new DialogCell();dialog.parent=list;list.positionSelector(dialog.position,dialog);
        c=list.frame(dialog);expect(c.events.contains("card-selector")&&outline(c).isEmpty(),"dialog card selector remains distinct from setting outline");
        dialog.position++;c=list.frame(dialog);expect(!c.events.contains("card-selector"),"rebound dialog cannot inherit old card selector");
        View ordinary=new View();ordinary.parent=list;list.selectorView=ordinary;c=new Canvas();list.drawSelector(c);expect(c.events.contains("ordinary-selector"),"ordinary list retains selector");
        // Settings cards whose backgrounds are drawn separately must press as one surface + text,
        // never modify hit boxes (no view matrix changes), and not take animation from another row.
        list.materialSettings=true;
        list.onChildPressed(ordinary,0,0,true);expect(ordinary.pressed,"preserve normal pressed state");
        Canvas background=new Canvas();list.drawSegmentedSectionBackground(background,ordinary);
        c=list.frame(ordinary);
        String motion="scale:0.94:0.94:161.0:61.0";
        expect(background.events.contains(motion)&&background.events.indexOf(motion)<background.events.indexOf("surface"),"background scales at same pivot");
        expect(c.events.contains(motion)&&c.events.indexOf(motion)<c.events.indexOf("parent-clip")&&c.events.indexOf(motion)<c.events.indexOf("row"),"whole row clipped after press transform");
        View other=new View();other.parent=list;
        expect(!list.frame(other).events.contains(motion),"only touched row animates");
        list.onChildPressed(ordinary,0,0,false);expect(!list.frame(ordinary).events.contains(motion)&&!ordinary.pressed,"release clears press");
        list.onChildPressed(ordinary,0,0,true);list.onChildDetachedFromWindow(ordinary);ordinary.parent=list;
        expect(!list.frame(ordinary).events.contains(motion),"detached holder cannot inherit old press");
        other.enabled=false;list.onChildPressed(other,0,0,true);
        expect(!list.frame(other).events.contains(motion),"disabled card does not animate");
        other.enabled=true;other.visualSection=false;list.onChildPressed(other,0,0,true);
        expect(!list.frame(other).events.contains(motion),"custom controls out of scope");
        other.visualSection=true;other.position=42;list.onChildPressed(other,0,0,true);
        expect(!list.frame(other).events.contains(motion),"forced shared surface out of scope");
        other.position=8;other.animator=new Object();list.onChildPressed(other,0,0,true);
        expect(!list.frame(other).events.contains(motion),"card with own animator does not double scale");
        other.animator=null;MaterialMotion.active=false;list.onChildPressed(other,0,0,true);
        expect(!list.frame(other).events.contains(motion),"reduced motion");
        MaterialMotion.active=true;list.onChildPressed(row,0,0,true);
        expect(!list.frame(row).events.contains(motion),"Expressive preference retains own animator");
        list.materialSettings=false;list.onChildPressed(other,0,0,true);
        expect(!list.frame(other).events.contains(motion),"ordinary lists unchanged");
        // The real row binding receives its semantic key before binding the checked state.
        row.setSettingKey("materialMotion");row.bind(1,"Motion","",true,false,true,0);
        expect(row.toggle.value&&!row.toggle.animated,"new setting must snap, not animate previous holder state");
        row.setSettingKey("materialMotion");row.bind(1,"Motion","",true,false,false,0);
        expect(!row.toggle.value&&row.toggle.animated,"same-key checked change keeps animation");
        row.setSettingKey("otherToggle");row.bind(1,"Other","",true,false,true,0);
        expect(row.toggle.value&&!row.toggle.animated,"different logical setting snaps when reused while attached");
        row.setChecked(false);expect(!row.toggle.value&&row.toggle.animated,"direct user toggle still animates");
        row.setSettingKey("thirdToggle");row.bind(1,"Third","",true,false,false,0);
        expect(!row.toggle.value&&!row.toggle.animated&&row.toggle.progress==0,"same-target in-flight legacy animator canceled on changed row key");
        row.setSettingKey("thirdToggle");MaterialMotion.active=false;row.bind(1,"Third","",true,false,true,0);
        expect(!row.toggle.animated,"motion-off still snaps");MaterialMotion.active=true;
        row.attached=false;row.setSettingKey("thirdToggle");row.bind(1,"Third","",true,false,false,0);
        expect(!row.toggle.animated,"detached row still snaps");
    }
}
'''
    path = tmp_path / "RecyclerListView.java"
    path.write_text(harness.replace("// LIST_METHODS", methods).replace("// CARD_LAYOUT", layout).replace("// PREF_METHODS", pref_methods).replace("// SNAP_METHOD", snap_method))
    subprocess.run(["javac", str(path)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "RecyclerListView"], check=True)


def test_outline_replaces_dispatch_overlay_without_touching_tap_or_accessibility():
    source = LIST.read_text()
    dispatch = java_block(source, "protected void dispatchDraw(")
    assert "drawLinkHighlight" not in dispatch
    assert "!(selectorView instanceof app.exteraless.settingslist.ExpressivePreference)" in dispatch
    assert "invalidateTapBindings(child)" in java_block(source, "public void onChildDetachedFromWindow(")
    screen = (JAVA / "app/exteraless/settings/MateriallessSettingsActivity.java").read_text()
    bind = java_block(screen, "public void onBindViewHolder(")
    assert bind.index("cell.setSettingKey(row.key == null ?") < bind.index("cell.bind(row.icon")
    click = java_block(screen, "protected void onItemClick(")
    assert click.index("row.action.run()") < click.index("row.key.equals(cell.getSettingKey())") < click.index("cell.setChecked(row.checked.getAsBoolean())")
    assert "highlightedSettingKey = null" in java_block(source, "private void positionSelector(int position, View sel, boolean")
    pref = PREF.read_text()
    accessibility = java_block(pref, "public void onInitializeAccessibilityNodeInfo(")
    assert '"android.widget.Switch"' in accessibility and "toggle.isChecked()" in accessibility
    assert "arrow.setScaleX(LocaleController.isRTL ? -1 : 1)" in pref


def test_settings_press_tracks_recycler_ripple_and_drops_stale_bindings():
    source = LIST.read_text()
    selector = java_block(source, "private void drawSelectors2(")
    assert selector.index("transformSettingsPress(canvas, selectorView)") < selector.index("drawSelector(canvas)")
    for signature in ("public void applySettingsStyle(", "public void onChildDetachedFromWindow("):
        assert "settingsPressBounces.remove(child)" in java_block(source, signature)
    assert "settingsPressBounces.clear()" in java_block(source, "public void setSettingsSections(boolean topPadding)")


def test_expressive_settings_uses_shared_premium_name_visibility_and_independent_supporter_badge():
    header = (JAVA / "app/exteraless/settingslist/ExpressiveSettings.java").read_text()
    profile = java_block(header, "public void setProfile(")
    assert "SharedLocalPremium.nameStatus(user)" in profile
    assert "SharedLocalPremium.showNameStar(user)" in profile
    assert "MessagesController.getInstance(account).isPremiumUser(user)" not in profile
    assert "nameView.setRightDrawable(statusEmoji.isEmpty() ? null : statusEmoji)" in profile
    # Visual NFT decorations were retired; the real emoji status still
    # takes precedence over the shared premium star and the supporter seal
    # continues to occupy the independent second drawable.
    assert "MateriallessGifts" not in profile
    assert profile.index("if (status != 0)") < profile.index("else if (SharedLocalPremium.showNameStar(user))")
    assert "statusEmoji.set(status, false)" in profile
    assert "nameView.setRightDrawable2(null)" in profile
    assert profile.index("nameView.setRightDrawable(statusEmoji.isEmpty() ? null : statusEmoji)") < profile.index("nameView.setRightDrawable2(supporterSeal)")


def test_clicked_setting_cannot_update_a_different_rebound_switch(tmp_path):
    screen = (JAVA / "app/exteraless/settings/MateriallessSettingsActivity.java").read_text()
    method = java_block(screen, "protected void onItemClick(")
    harness = r'''
import java.util.*;
import java.util.function.BooleanSupplier;
class MateriallessSettingsActivity {
    static class View {}
    static class TextCheckCell extends View { void setChecked(boolean value){} }
    static class ExpressivePreference extends View {
        String key="motion";int writes;boolean checked;
        String getSettingKey(){return key;}
        void setChecked(boolean value){writes++;checked=value;}
    }
    static class Row { String key="motion";Runnable action;BooleanSupplier checked=()->true; }
    ArrayList<Row> rows=new ArrayList<>();
    // CLICK
    public static void main(String[] args) {
        MateriallessSettingsActivity screen=new MateriallessSettingsActivity(); Row r=new Row();screen.rows.add(r);
        ExpressivePreference holder=new ExpressivePreference();
        r.action=()->holder.key="other";screen.onItemClick(holder,0,0,0);
        if(holder.writes!=0)throw new AssertionError("old checked getter updated recycled row");
        holder.key="motion";r.action=()->{};screen.onItemClick(holder,0,0,0);
        if(holder.writes!=1||!holder.checked)throw new AssertionError("same-bound switch lost actual action feedback");
    }
}
'''
    path = tmp_path / "MateriallessSettingsActivity.java"
    path.write_text(harness.replace("// CLICK", method))
    subprocess.run(["javac", str(path)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "MateriallessSettingsActivity"], check=True)
