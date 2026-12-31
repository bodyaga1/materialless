"""The hero uses the actual Material loader's drawable, with a transparent container and guarded lifecycle."""
from pathlib import Path
import re
from test_beta7_regressions import run, JAVA


def test_native_morph_used_only_for_hero_cards():
    source = (JAVA / 'app/exteraless/settingslist/MorphingBadgeView.java').read_text()
    launch = (JAVA / 'app/exteraless/appearance/ExpressiveLaunchView.java').read_text()
    about = (JAVA / 'app/exteraless/settingslist/ExpressiveAbout.java').read_text()
    updater = (JAVA / 'app/exteraless/settings/MateriallessUpdateActivity.java').read_text()
    assert "new LoadingIndicator(new ContextThemeWrapper(context," in source and "new LoadingIndicator(new ContextThemeWrapper(context," in launch
    assert "indicator.setContainerColor(Color.TRANSPARENT)" in source
    assert "canvas.rotate(" not in source
    assert "new MorphingBadgeView(context)" in about
    assert "hero ? new app.exteraless.settingslist.MorphingBadgeView(context) : new FrameLayout(context)" in updater
    assert "morph.setColor(background)" in updater
    assert "setStatus(" not in updater and "setAmbient(" not in about
    assert "icon.setColorFilter" in updater and "tint(icon, iconColor)" in about


def test_native_morph_visibility_color_and_bounds(tmp_path):
    source = (JAVA / 'app/exteraless/settingslist/MorphingBadgeView.java').read_text()
    source = re.sub(r'^(?:package|import) .*?;\n', '', source, flags=re.M)
    source = source.replace('public final class MorphingBadgeView','final class MorphingBadgeView').replace(
        'com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar','1')
    stubs = '''
class Context{} class ContextThemeWrapper extends Context {ContextThemeWrapper(Context a,int b){}}
class Canvas {int nativeDraws,staticDraws;void drawPath(Path p,Paint c){staticDraws++;}}
class Color {static final int TRANSPARENT=0;}
class Paint {static final int ANTI_ALIAS_FLAG=1;int color;Paint(int f){}void setColor(int c){color=c;}}
class Path {} class Rect {}
class Drawable {} class LoadingIndicatorDrawable extends Drawable {
    boolean visible,active;int starts,stops,w,h;Object callback;
    void setVisible(boolean visible,boolean restart,boolean animate){this.visible=visible;active=animate;if(active)starts++;else stops++;}
    void setBounds(int l,int t,int r,int b){w=r-l;h=b-t;}
    void setCallback(Object x){callback=x;}void draw(Canvas c){if(active)c.nativeDraws++;}
}
class LoadingIndicator {
    int containerColor=1,ink,size,width,height,colorCalls;
    LoadingIndicatorDrawable drawable=new LoadingIndicatorDrawable();
    LoadingIndicator(Context c){}void setContainerColor(int c){containerColor=c;}
    LoadingIndicatorDrawable getDrawable(){return drawable;}
    void setIndicatorColor(int c){ink=c;colorCalls++;}
    void setIndicatorSize(int n){size=n;}void setContainerWidth(int n){width=n;}void setContainerHeight(int n){height=n;}
}
class ViewTreeObserver {
    interface OnScrollChangedListener {void onScrollChanged();}
    OnScrollChangedListener listener;
    boolean isAlive(){return true;}
    void addOnScrollChangedListener(OnScrollChangedListener l){listener=l;}
    void removeOnScrollChangedListener(OnScrollChangedListener l){if(listener==l)listener=null;}
}
class FrameLayout {
    static final int VISIBLE=0,IMPORTANT_FOR_ACCESSIBILITY_NO=2;
    boolean attached,shown=true,focused=true,onScreen=true;int visibility;
    ViewTreeObserver tree = new ViewTreeObserver();
    FrameLayout(Context c){}void setWillNotDraw(boolean b){}void setImportantForAccessibility(int v){}
    void invalidate(){}boolean isAttachedToWindow(){return attached;}boolean isShown(){return shown;}
    int getWindowVisibility(){return visibility;}boolean hasWindowFocus(){return focused;}
    boolean getLocalVisibleRect(Rect r){return onScreen;}ViewTreeObserver getViewTreeObserver(){return tree;}
    protected void onSizeChanged(int w,int h,int ow,int oh){}
    protected void onAttachedToWindow(){attached=true;}protected void onDetachedFromWindow(){attached=false;}
    protected void onWindowVisibilityChanged(int v){visibility=v;}
    public void onWindowFocusChanged(boolean f){focused=f;}public void onVisibilityAggregated(boolean v){shown=v;}
    protected boolean verifyDrawable(Drawable d){return false;}protected void onDraw(Canvas c){}
}
class ProfileAvatarShape {static void write(Path p,int id,float x,float y,float w,float h,float a,float b){if(id!=48)throw new AssertionError();}}
class MaterialMotion {static boolean enabled=true;static boolean enabled(){return enabled;}}
'''
    test = '''
public class MorphLifecycle {
    static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    public static void main(String[] args)throws Exception {
        MorphingBadgeView v=new MorphingBadgeView(new Context());
        var field=MorphingBadgeView.class.getDeclaredField("indicator");field.setAccessible(true);
        LoadingIndicator i=(LoadingIndicator)field.get(v);LoadingIndicatorDrawable d=i.drawable;
        check(i.containerColor==0&&!d.active,"no circle, no initial animation");
        v.setColor(0x00112233);check(i.ink==0xff112233,"theme color applied before attachment");
        v.onSizeChanged(72,90,0,0);
        check(i.size==69&&i.width==69&&i.height==69&&d.w==69&&d.h==69,"centered equal square without extra plate");
        v.onAttachedToWindow();check(d.active&&d.callback==v&&v.tree.listener!=null,"attached animates");
        Canvas c=new Canvas();v.onDraw(c);check(c.nativeDraws==1&&c.staticDraws==0,"native shape draws");
        int starts=d.starts;v.setColor(0xff112233);v.onDraw(c);check(d.starts==starts&&i.colorCalls==1,"refresh does not restart morph");
        v.onScreen=false;v.tree.listener.onScrollChanged();check(!d.active,"offscreen stops");
        v.onScreen=true;v.tree.listener.onScrollChanged();check(d.active,"scroll back resumes");
        v.onWindowFocusChanged(false);check(!d.active,"window unfocused stops");
        c=new Canvas();v.onDraw(c);check(c.staticDraws==1&&c.nativeDraws==0,"fallback remains legible");
        v.onWindowFocusChanged(true);check(d.active,"focus resumes");
        v.onVisibilityAggregated(false);check(!d.active,"hidden ancestor stops");
        v.onVisibilityAggregated(true);check(d.active,"visible ancestor resumes");
        v.onWindowVisibilityChanged(8);check(!d.active,"hidden window stops");
        v.onWindowVisibilityChanged(0);check(d.active,"visible window resumes");
        MaterialMotion.enabled=false;c=new Canvas();v.onDraw(c);check(!d.active&&c.staticDraws==1,"reduced motion is static");
        MaterialMotion.enabled=true;v.onDraw(c);check(d.active,"preference restore resumes");
        v.onDetachedFromWindow();check(!d.active&&d.callback==null&&v.tree.listener==null,"detached animation and listener released");
    }
}
'''
    run(tmp_path,'MorphLifecycle',stubs+source+test)


def test_access_restriction_lock_keeps_stationary_icon_and_morphing_plate():
    from java_source import java_block
    launch = (JAVA / "org/telegram/ui/LaunchActivity.java").read_text()
    access = java_block(launch, "private void updateClientAccess()")
    assert "MorphingBadgeView lockBadge = new MorphingBadgeView(this)" in access
    assert "lockBadge.setColor(badgeColor)" in access
    assert "lock.setImageResource(R.drawable.baseline_lock_24)" in access
    assert "lockBadge.addView(lock, LayoutHelper.createFrame(92, 92, Gravity.CENTER))" in access
    assert "content.addView(lockBadge, LayoutHelper.createLinear(190, 190))" in access
    assert "lock.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO)" in access
    assert "ExpressiveStyle.badge(this, R.drawable.baseline_lock_24" not in access
    # The existing guard hides the entire view, stopping the same shared morph
    # lifecycle when access resumes, without touching permission decisions.
    assert "if (!ClientAccess.isDenied(currentAccount))" in access
    assert "clientAccessScreen.setVisibility(View.GONE)" in access
    assert "clientAccessScreen.setVisibility(View.VISIBLE)" in access
    assert "if (next != -1) switchToAccount(next, true)" in access
