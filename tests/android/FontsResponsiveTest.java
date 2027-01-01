import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static app.materialless.fontsresponsivetest.AndroidUtilities.dp;
import static app.materialless.fontsresponsivetest.ExpressiveStyle.label;
import static app.materialless.fontsresponsivetest.ExpressiveStyle.row;

class AndroidUtilities {
    static float density;
    static Typeface medium, regular;
    static Typeface bold(){return medium;}
    static Typeface regular(){return regular;}
    // EXTRACT_DP
}
class Theme {
    interface ResourcesProvider {}
    static final int key_windowBackgroundGray=0xff19181b,key_featuredStickers_addButton=0xffb36e4d,key_dialogBackground=0xff19181b;
    static int getColor(int key,ResourcesProvider p){return key;}
    static int getColor(int key){return key;}
}
class InterfaceFonts {
    // EXTRACT_FAMILY
    static class Preview {}
    static int selected(){return BundledFont.INTER.id();}
    static int weight(int family){return REGULAR;}
    static Typeface sample(int family,int weight,boolean title,Preview p){
        if(isLocalFamily(family)&&p==null)return null;
        return Typeface.create(Typeface.SANS_SERIF,title||weight!=REGULAR?Typeface.BOLD:Typeface.NORMAL);
    }
}
class R {static class drawable {static final int msg_delete=android.R.drawable.ic_menu_delete;}}
class MaterialMotion {static void applyPress(View v,float a,float b){} static void changed(View v,int n){}}
class TapFeedback {static void perform(View v){}}
// Real Android ScrollView + production content padding; glass/section drawing is omitted.
class SectionsScrollView extends ScrollView {
    SectionsScrollView(Context c,LinearLayout contentView,Theme.ResourcesProvider p){super(c);boolean enableTopPadding=true;
        // EXTRACT_SCROLL_PADDING
    }
    void setDrawBackground(boolean value){} void setDrawSectionSurfaces(boolean value){} void setDrawSectionCorners(boolean value){}
}

public class FontsResponsiveTest extends Instrumentation {
    public static class Host extends Activity {}
    int checks,clamps,rapid;
    void check(boolean yes,String message){if(!yes)throw new AssertionError(message);checks++;}
    void ui(Runnable task){AtomicReference<Throwable> error=new AtomicReference<>();runOnMainSync(()->{try{task.run();}catch(Throwable e){error.set(e);}});if(error.get()!=null)throw new AssertionError(error.get());}
    void awaitUi(BooleanSupplier predicate,String message){long deadline=SystemClock.uptimeMillis()+3500;while(SystemClock.uptimeMillis()<deadline){AtomicBoolean ready=new AtomicBoolean();ui(()->ready.set(predicate.getAsBoolean()));if(ready.get())return;SystemClock.sleep(16);}throw new AssertionError(message);}
    final class Probe {
        final Host host; final boolean ru; final Context context;
        final Rect mSystemInsets=new Rect();
        boolean isFinished;
        FrameLayout root,frame;
        View fragmentView;
        int requestedW,requestedH,oldY,oldTop,interimY,tallMax,previewDelta;
        Object[] original;
        int[] draftWeights;
        // EXTRACT_FIELDS
        Probe(Host host,boolean ru,int width,int height,float scale,boolean rtl){
            this.host=host;this.ru=ru;
            Configuration cfg=new Configuration(host.getResources().getConfiguration());
            cfg.screenWidthDp=width;cfg.screenHeightDp=height;cfg.fontScale=scale;
            cfg.setLocale(rtl?new Locale("ar"):Locale.ENGLISH);
            context=host.createConfigurationContext(cfg);
            AndroidUtilities.density=context.getResources().getDisplayMetrics().density;
            frame=(FrameLayout)create();
            frame.setLayoutDirection(rtl?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);
            root=new FrameLayout(host);root.setFocusableInTouchMode(true);
            root.addView(frame,new FrameLayout.LayoutParams(dp(width),dp(height)));
            requestedW=width;requestedH=height;
            host.setContentView(root);root.requestFocus();
        }
        Theme.ResourcesProvider getResourceProvider(){return null;}
        String tr(String rus,String en){return ru?rus:en;}
        boolean isFinishing(){return false;}
        void applyStandaloneSettingsHeader(){}
        void openFile(){throw new AssertionError("file picker forbidden");}
        void confirmDelete(int family){throw new AssertionError("delete forbidden");}
        void applySelectedFont(){throw new AssertionError("settings write forbidden");}
        View create(){
            // EXTRACT_CREATE
        }
        // EXTRACT_METHODS
        void resize(int w,int h,boolean immediate){
            requestedW=w;requestedH=h;
            frame.setLayoutParams(new FrameLayout.LayoutParams(dp(w),dp(h)));
            if(immediate) forceLayoutNow();
        }
        void forceLayoutNow(){
            frame.measure(View.MeasureSpec.makeMeasureSpec(dp(requestedW),View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(dp(requestedH),View.MeasureSpec.EXACTLY));
            frame.layout(0,0,dp(requestedW),dp(requestedH));
        }
        boolean ready(){return frame.isAttachedToWindow()&&host.hasWindowFocus()&&screen.getWidth()==dp(requestedW)&&screen.getHeight()==dp(requestedH)&&responsiveLayout.measured&&!responsiveLayout.queued&&responsiveLayout.anchorListener==null&&!frame.isLayoutRequested()&&scroll.getHeight()>0;}
        void checkMode(boolean pinned,boolean narrow){
            ResponsiveFontLayout l=responsiveLayout;
            check(l.previewBlock.getParent()==(pinned?screen:l.column),"preview native parent");
            check(l.weightRow.getOrientation()==(narrow?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL),"weight orientation");
            check(screen.indexOfChild(scroll)==(pinned?1:0)&&screen.indexOfChild(footer)==(pinned?2:1),"real screen order");
            check(pinned?screen.indexOfChild(l.previewBlock)==0:l.column.indexOfChild(l.previewBlock)==0,"preview native first child");
            check(l.previewBlock.getPaddingLeft()==(pinned?dp(12):0)&&l.previewBlock.getPaddingTop()==(pinned?dp(6):0),"preview padding");
            check(scroll.getHeight()>0&&footer.getBottom()<=screen.getHeight()&&apply.getHeight()>=dp(52),"list and footer reachable in viewport");
            for(int w=0;w<weights.length;w++){
                LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)weights[w].getLayoutParams();
                check(lp.width==(narrow?MATCH_PARENT:0)&&lp.height==(narrow?WRAP_CONTENT:MATCH_PARENT)&&lp.weight==(narrow?0f:1f),"weight LP");
                check(lp.topMargin==(narrow&&w>0?dp(4):0)&&lp.getMarginStart()==(!narrow&&w>0?dp(4):0),"weight margins");
                TextView v=weights[w];check(v.getHeight()>=dp(48)&&v.getLayout()!=null&&v.getLayout().getHeight()+v.getCompoundPaddingTop()+v.getCompoundPaddingBottom()<=v.getHeight(),"full native weight label height");
                check(v.getWidth()>0,"weight visible width");
            }
        }
        Object[] identities(){ResponsiveFontLayout l=responsiveLayout;return new Object[]{frame,screen,scroll,l.column,l.previewBlock,l.weightRow,footer,apply,pick,fontTitle,headline,sample,weights[0],weights[1],weights[2],tabs[0],tabs[1],tabs[2],categories[0],categories[1],categories[2],choiceCards[selection],specimens[selection],pendingWeights,preview};}
        void prepareDraft(){preview=new InterfaceFonts.Preview();previewSlot=InterfaceFonts.CUSTOM;check(weights[InterfaceFonts.BOLD].performClick(),"actual weight callback");check(pendingWeights[selection]==InterfaceFonts.BOLD&&weights[InterfaceFonts.BOLD].isSelected(),"local pending weight changed");original=identities();draftWeights=pendingWeights.clone();}
        void checkDraft(){check(Arrays.equals(original,identities())&&Arrays.equals(draftWeights,pendingWeights)&&selection==InterfaceFonts.BundledFont.INTER.id()&&category==LIBRARY&&tabs[LIBRARY].isSelected()&&weights[InterfaceFonts.BOLD].isSelected()&&previewSlot==InterfaceFonts.CUSTOM,"retained native identities/draft");}
        void anchorAt(int y){scroll.scrollTo(0,y);oldY=scroll.getScrollY();oldTop=categories[category].getTop();check(oldY==y,"precondition actual native anchor selected "+y+" vs "+oldY);}
        void anchorWithin(int desired){int max=responsiveLayout.maxScrollY();check(max>0,"actual scrollable range");anchorAt(Math.min(desired,max));}
        int target(int y,int top){return Math.max(0,Math.min(responsiveLayout.maxScrollY(),y+categories[category].getTop()-top));}
        void checkAnchor(String msg){int expected=target(oldY,oldTop);check(scroll.getScrollY()==expected,msg+" expected="+expected+" actual="+scroll.getScrollY());checkDraft();}
    }
    void settle(Probe p){awaitUi(p::ready,"attached native layout did not settle");}
    void normal(Probe p){
        settle(p);ui(()->{p.checkMode(true,false);p.prepareDraft();p.anchorWithin(dp(75));p.resize(360,240,false);});
        settle(p);ui(()->{p.checkMode(false,false);p.checkAnchor("tall->compact");p.anchorWithin(dp(90));p.resize(360,720,false);});
        settle(p);ui(()->{p.checkMode(true,false);p.checkAnchor("compact->tall");p.anchorWithin(dp(75));p.resize(280,720,false);});
        settle(p);ui(()->{p.checkMode(false,true);p.checkAnchor("wide->narrow");p.anchorWithin(dp(100));p.resize(411,720,false);});
        settle(p);ui(()->{p.checkMode(true,false);p.checkAnchor("narrow->wide");p.resize(360,720,false);});
        settle(p);ui(()->{p.anchorWithin(dp(80));p.onInsets(dp(35),0,dp(35),dp(12));});
        settle(p);ui(()->{p.checkMode(false,true);p.checkAnchor("insets->narrow");p.anchorWithin(dp(100));p.onInsets(0,0,0,0);});
        settle(p);ui(()->{p.checkMode(true,false);p.checkAnchor("insets restored");p.tallMax=p.responsiveLayout.maxScrollY();p.oldTop=p.categories[p.category].getTop();p.resize(360,240,false);});
        settle(p);ui(()->{
            p.previewDelta=p.categories[p.category].getTop()-p.oldTop;
            check(p.previewDelta>dp(40)&&p.tallMax>p.previewDelta,"actual compact preview delta/range");
            int y=p.tallMax+p.previewDelta/2;
            check(y<p.responsiveLayout.maxScrollY(),"interim clamp test has enough compact range");
            p.anchorAt(y);p.resize(360,720,true);p.interimY=p.scroll.getScrollY();
            check(p.interimY<p.oldY,"actual framework interim native clamp before posted adapt");
            check(p.responsiveLayout.resizeAnchor!=null&&p.responsiveLayout.resizeAnchor.y==p.oldY,"pre-resize logical anchor captured");
        });
        settle(p);ui(()->{
            p.checkMode(true,false);p.checkAnchor("native clamp preserves original logical anchor");
            int lost=p.target(p.interimY,p.oldTop);
            check(lost!=p.scroll.getScrollY(),"interim-derived target is genuinely different: "+lost);clamps++;
            p.anchorWithin(dp(75));p.resize(360,240,true);p.responsiveLayout.adapt();
            check(p.responsiveLayout.pendingLogicalAnchor!=null&&p.responsiveLayout.anchorListener!=null,"first topology adaptation pending native preDraw");
            p.resize(360,300,true);
            check(p.responsiveLayout.resizeAnchor!=null&&p.responsiveLayout.resizeAnchor.y==p.oldY&&p.responsiveLayout.resizeAnchor.top==p.oldTop,"same-mode second resize carries original logical anchor");
        });
        settle(p);ui(()->{p.checkMode(false,false);p.checkAnchor("rapid compact->compact before first anchor");rapid++;
            p.anchorWithin(dp(90));p.resize(360,720,true);p.responsiveLayout.adapt();
            check(p.responsiveLayout.anchorListener!=null,"pending before native detach");
            p.root.removeView(p.frame);check(!p.frame.isAttachedToWindow()&&!p.responsiveLayout.queued&&p.responsiveLayout.anchorListener==null&&p.responsiveLayout.resizeAnchor==null&&p.responsiveLayout.pendingLogicalAnchor==null,"real detach cancels scheduler and anchors");
            p.root.addView(p.frame,new FrameLayout.LayoutParams(dp(360),dp(720)));p.root.requestFocus();
        });
        settle(p);ui(()->{p.checkMode(true,false);p.checkDraft();p.responsiveLayout.dispose();p.root.removeView(p.frame);});
    }
    void large(Probe p){
        settle(p);ui(()->{p.checkMode(false,true);check(p.frame.getLayoutDirection()==View.LAYOUT_DIRECTION_RTL&&p.context.getResources().getConfiguration().fontScale==2f,"actual RTL + 2x configuration");p.prepareDraft();p.anchorWithin(dp(100));p.resize(720,1200,false);});
        settle(p);ui(()->{p.checkMode(true,false);p.checkAnchor("large RTL narrow->wide");p.anchorWithin(dp(120));p.resize(411,800,false);});
        settle(p);ui(()->{p.checkMode(false,true);p.checkAnchor("large RTL wide->narrow");p.responsiveLayout.dispose();p.root.removeView(p.frame);});
    }
    @Override public void onCreate(Bundle args){start();}
    @Override public void onStart(){Bundle report=new Bundle();Host host=null;Throwable failure=null;
        try{host=(Host)startActivitySync(new Intent(getTargetContext(),Host.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));Host active=host;Probe[] holder={null};
            ui(()->{AndroidUtilities.medium=Typeface.createFromAsset(active.getAssets(),"fonts/rmedium.ttf");AndroidUtilities.regular=Typeface.createFromAsset(active.getAssets(),"fonts/rregular.ttf");holder[0]=new Probe(active,false,360,720,1f,false);});normal(holder[0]);
            ui(()->holder[0]=new Probe(active,true,411,800,2f,true));large(holder[0]);
            check(clamps==1&&rapid==1,"one real clamp and rapid sequence");
        }catch(Throwable e){failure=e;}finally{try{if(host!=null){Host h=host;ui(h::finish);}}catch(Throwable e){if(failure==null)failure=e;}}
        report.putString("stream",failure==null?checks+" Android fonts responsive checks passed; native clamp="+clamps+" rapid="+rapid:android.util.Log.getStackTraceString(failure));finish(failure==null?-1:0,report);
    }
}
