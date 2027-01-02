import android.app.Instrumentation;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import static android.view.View.GONE;
import static android.view.View.VISIBLE;
import static app.materialless.materialtest.AndroidUtilities.dp;

class AndroidUtilities {
    static float density = 3;
    static float dpf2(float n) { return n * density; }
    static int dp(float n) { return (int)Math.ceil(n * density); }
    static Typeface bold() { return Typeface.DEFAULT_BOLD; }
    static String TYPEFACE_ROBOTO_MEDIUM="medium";
    static Typeface getTypeface(String key){return Typeface.DEFAULT_BOLD;}
    static void runOnUIThread(Runnable r,long delay){r.run();}
    static void vibrateCursor(View v){throw new AssertionError("tick on unsegmented track");}
    static float lerp(float a,float b,float t){return a+(b-a)*t;}
    static int lerp(int a,int b,float t){return Math.round(lerp((float)a,b,t));}
    static void lerp(RectF a,RectF b,float t,RectF out){out.set(lerp(a.left,b.left,t),lerp(a.top,b.top,t),lerp(a.right,b.right,t),lerp(a.bottom,b.bottom,t));}
    static void setViewLayoutMargins(View v, int l, int t, int r, int b) {
        ((ViewGroup.MarginLayoutParams)v.getLayoutParams()).setMargins(l,t,r,b);
        v.requestLayout();
    }
}
class ApplicationLoader { static Context applicationContext; }
class MaterialMotion { static final int ENTER=240; static boolean motion; static boolean enabled(){return motion;} }
class AppearanceConfig { static boolean wave,center; static boolean centerTitle(){return center;} static boolean newLoadingStyle(){return wave;} static int sectionRadius(){return 18;} }
class SharedConfig { static boolean blur; static boolean chatBlurEnabled(){return blur;} }
class Utilities { static Utilities globalQueue; void postRunnable(Runnable r){} static float clamp01(float n){return Math.min(1,Math.max(0,n));} }
class FileLog { static void e(Throwable t){if(!(t instanceof android.content.ActivityNotFoundException))throw new AssertionError(t);} }
class Theme {
    static int key_windowBackgroundWhiteBlueHeader,key_windowBackgroundWhiteGrayText,key_windowBackgroundWhiteBlueText;
    static int getColor(int key){return 0xff346282;}
    static Drawable createRoundRectDrawable(int radius,int color){return new android.graphics.drawable.ColorDrawable(color);}
    interface ResourcesProvider {}
    interface Colorable {void updateColors();void addColorKeys(java.util.HashSet<Integer> colors);}
    static int key_chat_emojiPanelIcon,key_chat_emojiPanelIconSelected,key_glass_defaultIcon,key_windowBackgroundWhiteBlueIcon;
    static ColorFilter getAnimatedEmojiColorFilter(Object p){return null;}
    static Drawable createRadSelectorDrawable(int c,int a,int b){return null;}
    static Drawable createCircleSelectorDrawable(int c,int a,int b){return null;}
    static void setSelectorDrawableColor(Drawable d,int c,boolean pressed){}
    static int key_windowBackgroundWhite;
    static int getColor(int key,Object provider){return Color.WHITE;}
    static int multAlpha(int color,float f){return color;}
    static Path[] chat_updatePath, chat_filePath;
    static Drawable chat_flameIcon, chat_gifIcon;
    static Theme playPauseAnimator;
    void draw(Canvas c,Paint p,float ms){}
}
class MessageDrawable {
    boolean hasGradient(){return false;} Matrix getMatrix(){return null;}
    Shader getGradientShader(){return null;} void applyMatrixScale(){} int getTopY(){return 0;}
}
class MathUtils { static int clamp(int n,int min,int max){ return Math.max(min, Math.min(max,n)); } }
class CubicBezierInterpolator { static final android.view.animation.Interpolator EASE_OUT_QUINT=x->x, EASE_BOTH=x->x, DEFAULT=x->x; }
class RecyclerListView extends FrameLayout {
    Object resourcesProvider;
    RecyclerListView(Context c){super(c);}
    boolean hasActiveEdgeEffects(){return false;}
    void capture(Canvas c,RectF rect){draw(c);}
    public void drawBackgroundRect(Canvas c,RectF r,float a,float b,float f){}
}
class BaseFragmentSimpleGlass {
    // PRODUCTION_GLASS
}
class BuiltInFeatures {
    static boolean left, ghost;
    static boolean searchLeft(){return left;} static boolean ghostButton(){return ghost;}
}
class FragmentFloatingButton {
    static float lerp(float a,float b,float f){return a+(b-a)*f;}
    // PRODUCTION_VISIBILITY
}
class Factor { float f; float getFloatValue(){return f;} }
class ActionBar {
    int inset; ImageView back;
    boolean getOccupyStatusBar(){return true;} static int getCurrentActionBarHeight(){return dp(56);}
    void setAdditionalTextLeft(int left){inset=left;} ImageView getBackButton(){return back;}
    boolean isActionModeShowed(){return false;}
}
class Strip extends ScrollableHorizontalScrollView {
    static class EdgeButton extends EmojiTabsStrip.EmojiTabButton {
        boolean ready;
        EdgeButton(EmojiTabsStrip owner, Context c){owner.super(c,R.drawable.ayu_ghost,false,false); setBackgroundColor(0xff6279bd);}
        public void updateVisibilityInbounds(boolean visible,boolean ignore){ready=visible;}
    }
    Strip(Context c) {
        super(c);
        setHorizontalScrollBarEnabled(false);
        contentView=new LinearLayout(c){
            protected boolean drawChild(Canvas canvas,View v,long t){
                int save=fitEdgeTab(canvas,v);
                boolean result=super.drawChild(canvas,v,t);
                if(save>=0) canvas.restoreToCount(save);
                return result;
            }
        };
        contentView.setPadding(dp(11),0,dp(11),0);
        EmojiTabsStrip owner=new EmojiTabsStrip(c,null,false,false,false,true,0,null);
        for(int i=0;i<19;i++) contentView.addView(new EdgeButton(owner,c),dp(30),dp(30));
        addView(contentView,-2,dp(30));
    }
}
class Title {
    Layout layout; TextPaint textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    Drawable leftDrawable,replacedDrawable; boolean leftDrawableOutside; String replacedText;
    int gravity,drawablePadding,replacingDrawableTextIndex,offsetX,offsetY,scrollingOffset;
    // PRODUCTION_TITLE
}
public class MaterialTest extends Instrumentation {
    int passed; String error;
    final java.util.Set<String> failures=new java.util.LinkedHashSet<>();
    void check(boolean ok,String label){if(!ok)failures.add(label); else passed++;}
    static void layout(View v,int width,int height){
        v.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
        v.layout(0,0,width,height);
    }
    void save(Bitmap b,String name)throws Exception{
        try(OutputStream file=getTargetContext().openFileOutput(name+".png",0)){b.compress(Bitmap.CompressFormat.PNG,100,file);}
    }
    ActionBar actionBar=new ActionBar(); SectionCardRecyclerView listView;
    boolean material,materialHeader;
    // PRODUCTION_INSETS
    // PRODUCTION_SIDE
    void settings(Context c){
        for(boolean mode:new boolean[]{true,false}) {
            material=materialHeader=mode;
            listView=new SectionCardRecyclerView(c,mode);
            listView.setClipToPadding(false);
            FrameLayout frame=new FrameLayout(c){
                // PRODUCTION_MEASURE
            };
            frame.addView(listView,-1,-1);
            View first=new View(c); listView.addView(first,-1,dp(52));
            for(boolean blur:new boolean[]{true,false,true}) for(int top:new int[]{24,24,0,56,24}) {
                SharedConfig.blur=blur;
                onInsets(dp(6),dp(top),dp(9),dp(17));
                listView.forceLayout();frame.forceLayout();layout(frame,dp(320),dp(540));
                layout(frame,dp(320),dp(540));
                int offset=listView.getTop()+first.getTop();
                check(offset==(mode?dp(top+64):0),"first row y="+offset+" blur="+blur+" material="+mode);
                check(first.getLeft()==(mode?dp(20):0)&&first.getRight()==dp(mode?297:320),"side insets");
                check(listView.getBottom()-listView.getPaddingBottom()==dp(523),"bottom inset: measured="+listView.getBottom()+" padding="+listView.getPaddingBottom()+" top="+listView.getTop()+" blur="+blur+" material="+mode+" status="+top);
                listView.scrollTo(0,dp(35));
                check(listView.getTop()+first.getTop()-listView.getScrollY()==offset-dp(35),"scroll offset");
                listView.scrollTo(0,0);
            }
        }
    }
    float searchFactor; boolean searching;
    boolean isSearchActive(){return searching||searchFactor>0;}
    // PRODUCTION_PLATE
    static class Bottom {
        static final int MESSAGE_SEARCH_CONTAINER=0,BOTTOM_OVERLAY_CHAT_CONTAINER=1,BOTTOM_OVERLAY_TEXT_CONTAINER=2;
        float actionPlateVisibility,selectionPlateVisibility,bubbleInputTranlationY,ime,search;
        final Bottom bottomViewsVisibilityController=this,chatInputViewsContainer=this;
        final Factor animatorPullingDownContainerVisibility=new Factor();
        float getVisibility(int id){return id==MESSAGE_SEARCH_CONTAINER?search:0;}
        float getInputBubbleBottom(){return dp(760)-ime;}
        float getInputBubbleTop(){return getInputBubbleBottom()-dp(48);}
        void invalidate(){}
        // PRODUCTION_ACTIONS
        void update(float actionFactor,float pollAddOptionVisibility){
            float hideFactor=1f-(1f-actionFactor)*(1f-pollAddOptionVisibility);
            bubbleInputTranlationY=dp(54)*hideFactor;
            // PRODUCTION_OVERLAY
        }
    }
    void bottom(){
        Bottom view=new Bottom();
        for(int ime:new int[]{0,280,120,0}){
            view.ime=dp(ime);view.search=1;view.update(0,0);
            check(view.actionPlateVisibility==1&&view.actionPlateTop()==dp(700-ime),"missing search plate with IME "+ime);
            for(float f:new float[]{.1f,.5f,.9f,1f}){
                view.update(f,0);
                check(view.actionPlateVisibility>.99f&&view.actionPlateTop()<view.getInputBubbleBottom(),"search to selection");
            }
            view.update(0,1);check(view.actionPlateVisibility==0f,"plate over poll");
            view.search=0;view.update(0,0);check(view.actionPlateVisibility==0f,"plate after closing");
        }
    }
    interface Callback {void invoke(Intent data);}
    boolean unavailable;int delivered;
    boolean isDestroyed(){return false;} boolean isFinishing(){return false;}
    void startActivityForResult(Intent intent,int request){
        check(request==PICK_ICON_IMAGE&&intent.hasCategory(Intent.CATEGORY_OPENABLE)&&"image/*".equals(intent.getType()),"picker intent");
        if(unavailable)throw new android.content.ActivityNotFoundException();
    }
    // PRODUCTION_PICKER
    void picker(){
        Intent selected=new Intent().setData(Uri.parse("content://test/icon.svg"));
        Callback callback=data->delivered++;
        check(pickIconImage(callback)&&!pickIconImage(callback),"concurrent pick");
        handleIconImage(Activity.RESULT_CANCELED,selected);
        check(delivered==0&&pickIconImage(callback),"cancelled picker");
        handleIconImage(Activity.RESULT_OK,selected);handleIconImage(Activity.RESULT_OK,selected);
        check(delivered==1,"duplicate result");
        unavailable=true;check(!pickIconImage(callback)&&pendingIconImage==null,"missing picker");
        unavailable=false;check(pickIconImage(callback),"retry after failure");
        handleIconImage(Activity.RESULT_OK,null);check(delivered==1&&pendingIconImage==null,"empty result");
    }
    void plate(){
        for(int width:new int[]{320,411,680})for(int buttons:new int[]{1,2,3}){
            int end=dp(width-6),original=end-dp(56*buttons);
            check(searchPlateRight(original,end)==original,"resting width");
            searching=true;
            check(searchPlateRight(end,end)==original,"first frame jumped");
            int old=original;
            for(int i=1;i<=100;i++){
                searchFactor=i/100f;int right=searchPlateRight(end,end);
                check(right>=old&&right-old<=dp(2),"discontinuous expansion");old=right;
            }
            check(old==end,"open extent");searching=false;
            for(float f:new float[]{.62f,.41f,.7f,.41f,.02f}){
                searchFactor=f;
                int a=searchPlateRight(original,end);
                check(a==searchPlateRight(end,end)&&a>original&&a<end,"reversal lost original width");
            }
            searchFactor=0;
            check(searchPlateRight(original,end)==original,"closed extent");
        }
    }
    ImageView searchItem,cornerButton;
    boolean inPreviewMode,drawer,cornerIsSearch;float cornerSpace,progressToActionMode,sliding;
    Factor animatorSearchButtonVisible=new Factor(),animatorSearchVisible=new Factor(),animatorDoneButtonVisible=new Factor(),animatorActionModeVisible=new Factor();
    boolean isSupportSearch(){return true;} boolean shouldUseDrawerActionBarLayout(){return drawer;}
    float getRightSlidingProgress(){return sliding;} void updateCornerTint(){}
    float getDialogStoriesMenuItemsOffset(){return 0;} static class Story {void setMenuItemsOffset(float value){} void invalidate(){} boolean isEditing(){return false;}}
    Story dialogStoriesCell,filterTabsView;
    String getString(int res){return Integer.toString(res);}
    // PRODUCTION_CORNER
    void corners(Context c){
        cornerButton=new ImageView(c);searchItem=new ImageView(c);actionBar.back=new ImageView(c);
        for(boolean busy:new boolean[]{true,false})for(boolean left:new boolean[]{true,false})for(boolean ghost:new boolean[]{true,false})for(boolean collapse:new boolean[]{true,false}){
            drawer=busy;BuiltInFeatures.left=left; BuiltInFeatures.ghost=ghost;animatorSearchButtonVisible.f=collapse?1f:0f;
            checkUi_itemSearchVisibility();
            boolean search=collapse&&left&&!busy,show=search||!busy&&ghost;
            check((searchItem.getVisibility()==View.VISIBLE)==(collapse&&!search),"right search disappeared");
            check((cornerButton.getVisibility()==View.VISIBLE)==show&&cornerButton.isEnabled()==show,"overlapping corner button");
            check(!show||cornerIsSearch==search,"wrong corner action");
            check((actionBar.inset>0)==show,"title inset");
        }
        BuiltInFeatures.left=true;BuiltInFeatures.ghost=true;animatorSearchButtonVisible.f=1;
        for(int mode=0;mode<5;mode++){
            searching=mode==0;sliding=mode==1?1:0;progressToActionMode=mode==2?1:0;animatorDoneButtonVisible.f=mode==3?1:0;
            if(mode==4)actionBar.back.setImageResource(R.drawable.outline_header_search);
            checkUi_itemSearchVisibility();check(!cornerButton.isEnabled()&&cornerButton.getVisibility()==View.GONE,"occupied "+mode);
        }
    }
    void hats(Context c)throws Exception{
        Bitmap b=Bitmap.createBitmap(dp(390),dp(216),Bitmap.Config.ARGB_8888);Canvas cv=new Canvas(b);cv.drawColor(0xffe9edf4);
        Drawable hat=c.getDrawable(R.drawable.ml_title_hat);
        for(int i=0;i<6;i++){
            boolean tilt=i%2==1;NewYearHat.setTilted(tilt);
            Title t=new Title(); t.textPaint.setTextSize(dp(18+3*(i/2)));
            t.textPaint.setTypeface(new Typeface[]{Typeface.DEFAULT_BOLD,Typeface.SERIF,Typeface.MONOSPACE}[i/2]);
            String label=i/2==1?"exteraless":"materialless";
            t.layout=StaticLayout.Builder.obtain(label,0,label.length(),t.textPaint,dp(190)).setAlignment(Layout.Alignment.ALIGN_CENTER).build();
            t.offsetX=dp(2+195*(i%2));t.offsetY=dp(23+68*(i/2));
            int n=cv.save();cv.translate(t.offsetX,t.offsetY);t.layout.draw(cv);cv.restoreToCount(n);
            float[] p=t.getLastTwoLettersSpan();check(p!=null&&p[1]>p[0],"missing ss");
            NewYearHat.draw(cv,hat,p[0],p[1],p[2],1);
            check(Math.abs(hat.getBounds().exactCenterX()-(p[0]+p[1])/2)<dp(2),"off-centre hat");
            check(NewYearHat.tilted()==tilt,"tilt preference");
            t.scrollingOffset=dp(11);check(Math.abs(t.getLastTwoLettersSpan()[0]-p[0]+dp(11))<.01f,"scrolled title");
        }
        save(b,"hats");
    }
    void tabs(Context c)throws Exception{
        for(int dir:new int[]{View.LAYOUT_DIRECTION_LTR,View.LAYOUT_DIRECTION_RTL})for(int width:new int[]{75,190,320}){
            Strip strip=new Strip(c);strip.setLayoutDirection(dir);
            FrameLayout frame=new FrameLayout(c);frame.addView(strip,-1,-1);layout(frame,dp(width),dp(30));
            for(int index:new int[]{0,18,9,17,1,18}){
                View child=strip.contentView.getChildAt(index);strip.revealTab(child,false);
                int x=child.getLeft()-strip.getScrollX();
                check(x>=0&&x+child.getWidth()<=strip.getWidth(),"clipped tab "+index+" width="+width+" x="+x);
                check(((Strip.EdgeButton)child).ready,"visible image detached");
            }
            strip.scrollTo(dp(26),0);
            RectF selected=new RectF(dp(11),0,dp(41),dp(30));
            strip.fitEdgeSelection(selected);
            check(selected.left==dp(26)&&selected.right==dp(41)&&selected.width()==selected.height(),"clipped pack highlight");
            Bitmap b=Bitmap.createBitmap(dp(width),dp(30),Bitmap.Config.ARGB_8888);frame.draw(new Canvas(b));
            check(b.getPixel(dp(3),dp(15))!=0&&b.getPixel(dp(3),0)==0,"edge tab cropped instead of scaled");
            if(width==320)save(b,"edge-"+dir);
            MaterialMotion.motion=true;
            strip.scrollTo(dp(120));check(strip.isScrolling(),"scroll did not start");
            MotionEvent event=MotionEvent.obtain(1,1,MotionEvent.ACTION_DOWN,3,4,0);strip.dispatchTouchEvent(event);
            event.setAction(MotionEvent.ACTION_CANCEL);strip.dispatchTouchEvent(event);event.recycle();
            check(!strip.isScrolling()&&!strip.isTouch(),"drag did not interrupt scroll");
            MaterialMotion.motion=false;strip.scrollTo(dp(120));check(strip.getScrollX()==dp(120),"stale scroll target");
        }
    }
    boolean selected(View v){
        var node=android.view.accessibility.AccessibilityNodeInfo.obtain();
        v.onInitializeAccessibilityNodeInfo(node);
        return node.isSelected();
    }
    void packs(Context c){
        for(boolean glass:new boolean[]{true,false}){
            int[] clicks={-1,0};
            EmojiTabsStrip strip=new EmojiTabsStrip(c,null,true,false,true,true,0,()->clicks[1]++,glass){
                protected boolean onTabClick(int index){clicks[0]=index;return true;}
            };
            strip.animateAppear=false;
            LinearLayout tabs=strip.contentView;
            View settings=tabs.getChildAt(2);
            ArrayList<EmojiView.EmojiPack> data=new ArrayList<>();
            for(int i=1;i<=6;i++)data.add(new EmojiView.EmojiPack(i));
            strip.updateEmojiPacks(data);layout(strip,dp(225),dp(36));
            strip.select(14,false);
            check(selected(tabs.getChildAt(7)),"selected tab while thumbnail loads glass="+glass);
            EmojiView.EmojiPack chosen=data.get(5);
            strip.updateEmojiPacks(new ArrayList<>(List.of(chosen,data.get(1))));
            layout(strip,dp(225),dp(36));
            check(tabs.getChildCount()==5,"six packs reduced to "+(tabs.getChildCount()-3));
            check(tabs.getChildAt(4)==settings,"settings removed during pack update");
            check(selected(tabs.getChildAt(2))&&!selected(tabs.getChildAt(3)),"selection lost on reorder");
            tabs.getChildAt(2).performClick();settings.performClick();
            check(clicks[0]==9&&clicks[1]==1,"nested tab click or settings lost");
            strip.updateEmojiPacks(new ArrayList<>());
            check(tabs.getChildCount()==3&&tabs.getChildAt(2)==settings,"clearing all packs");
            check(!selected(settings),"settings became selected");
        }
        EmojiTabsStrip strip=new EmojiTabsStrip(c,null,false,false,false,true,0,null);
        strip.animateAppear=false;
        EmojiView.EmojiPack glyph=new EmojiView.EmojiPack(50);
        glyph.resId=R.drawable.ayu_ghost;
        EmojiView.EmojiPack pack=new EmojiView.EmojiPack(33);
        strip.updateEmojiPacks(new ArrayList<>(List.of(glyph)));
        strip.updateEmojiPacks(new ArrayList<>(List.of(pack)));
        layout(strip,dp(160),dp(36));
        EmojiTabsStrip.EmojiTabButton b=(EmojiTabsStrip.EmojiTabButton)strip.contentView.getChildAt(0);
        b.onAttachedToWindow();
        check(b.getChildCount()==2 && b.getChildAt(1).getAlpha()==1,"resource reused without premium lock");
        check(b.animatedEmoji!=null,"animated image missing");
        AnimatedEmojiDrawable first=b.animatedEmoji;
        strip.updateEmojiPacks(new ArrayList<>(List.of(pack)));
        check(b.animatedEmoji==first&&first!=null&&first.observers==1,"stable thumbnail detached");
        b.updateVisibilityInbounds(false,false);
        check(first!=null&&first.observers==0,"observer retained out of bounds");
        b.updateVisibilityInbounds(true,false);
        check(b.animatedEmoji!=null&&b.animatedEmoji.observers==1,"thumbnail not restored");
        EmojiView.EmojiPack fallback=new EmojiView.EmojiPack(39);
        fallback.thumbDocumentId=null;
        AnimatedEmojiDrawable previous=b.animatedEmoji;
        strip.updateEmojiPacks(new ArrayList<>(List.of(fallback)));
        check(previous.observers==0&&b.setObject==fallback&&b.animatedEmoji==null,"sticker thumbnail retained old emoji");
        strip.updateEmojiPacks(new ArrayList<>(List.of(pack)));
        check(b.setObject==null&&b.animatedEmoji!=null&&b.animatedEmoji.observers==1,"sticker thumbnail masked new emoji");
        b.onDetachedFromWindow();
        strip.updateEmojiPacks(new ArrayList<>(List.of(glyph)));
        check(((ViewGroup)strip.contentView.getChildAt(0)).getChildCount()==1,"lock retained on static icon");
        strip.updateEmojiPacks(new ArrayList<>(List.of(pack)));
        NekoConfig.hide=true;
        strip.updateEmojiPacks(new ArrayList<>(List.of(pack)));
        check(strip.contentView.getChildCount()==0,"hidden recommendations remained");
        EmojiTabsStrip reactions=new EmojiTabsStrip(c,null,false,false,false,true,SelectAnimatedEmojiDialog.TYPE_REACTIONS,null);
        reactions.updateEmojiPacks(new ArrayList<>(List.of(pack)));
        check(reactions.contentView.getChildCount()==1,"premium pack missing from reaction picker");
        NekoConfig.hide=false;
        EmojiTabsStrip gifts=new EmojiTabsStrip(c,null,true,true,false,true,0,null);
        gifts.showGifts(false);
        gifts.updateEmojiPacks(new ArrayList<>(List.of(pack,new EmojiView.EmojiPack(44))));
        gifts.select(1,false);
        gifts.showGifts(true);
        gifts.updateEmojiPacks(new ArrayList<>(List.of(pack,new EmojiView.EmojiPack(44))));
        gifts.showGifts(false);
        gifts.select(1,false);
        check(selected(gifts.contentView.getChildAt(2))&&!selected(gifts.giftsTab),"hidden gifts stole selection");
        EmojiTabsStrip simple=new EmojiTabsStrip(c,null,true,false,true,false,0,null);
        layout(simple,dp(320),dp(36));
        check(simple.recentTab.getWidth()==dp(30)&&simple.recentTab.getRight()<=simple.contentView.getChildAt(1).getLeft(),"recent tab missing without packs");
        simple.showRecent(false);layout(simple,dp(320),dp(36));
        check(simple.contentView.getChildAt(1).getLeft()==dp(11),"hidden recent tab reserved space");
        EmojiTabsStrip avatar=new EmojiTabsStrip(c,null,false,false,false,true,SelectAnimatedEmojiDialog.TYPE_AVATAR_CONSTRUCTOR,null);
        avatar.updateEmojiPacks(new ArrayList<>(List.of(pack,glyph)));
        avatar.select(1,false);
        avatar.updateEmojiPacks(new ArrayList<>(List.of(pack)));
        check(selected(avatar.contentView.getChildAt(1))&&!selected(avatar.toggleEmojiStickersTab),"avatar toggle selected on removal");
    }
    void transfers()throws Exception{
        AppearanceConfig.wave=true;MaterialMotion.motion=true;
        Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(2));
        check(M3CircularProgress.transferInset(paint,4)==dp(2)/2f,"transfer stroke is inset from the edge");
        for(int rotation:new int[]{-90,0,90,180,270}) {
            Bitmap quarter=Bitmap.createBitmap(dp(60),dp(60),Bitmap.Config.ARGB_8888);
            M3CircularProgress.drawTransfer(new Canvas(quarter),new RectF(dp(6),dp(6),dp(54),dp(54)),rotation,90,paint);
            int visible=0,outside=0;
            // The newly gapped remaining track is intentionally muted.
            // Check the opaque active indicator's placement, not track pixels.
            for(int y=0;y<quarter.getHeight();y++)for(int x=0;x<quarter.getWidth();x++)if((quarter.getPixel(x,y)>>>24)>128){
                visible++;if(x<dp(28)||y>dp(32))outside++;
            }
            check(visible>0&&outside==0,"transfer rotated away from twelve o'clock "+rotation);
            quarter.recycle();
        }
        MaterialMotion.motion=false;
        Bitmap result=Bitmap.createBitmap(dp(360),dp(270),Bitmap.Config.ARGB_8888);Canvas grid=new Canvas(result);grid.drawColor(0xff232a37);
        int row=0;
        for(int icon:new int[]{MediaActionDrawable.ICON_CANCEL,MediaActionDrawable.ICON_CANCEL_FILL,MediaActionDrawable.ICON_EMPTY,MediaActionDrawable.ICON_CANCEL_PERCENT}){
            int col=0;
            for(boolean mini:new boolean[]{false,true})for(float p:new float[]{0,.45f,1f}){
                int size=dp(mini?24:48);MediaActionDrawable d=new MediaActionDrawable();d.setMini(mini);d.setBounds(0,0,size,size);d.setIcon(icon,false);
                AppearanceConfig.wave=true;d.setProgress(p,true);
                Bitmap b=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);int[] frames={0};d.setDelegate(()->frames[0]++);d.draw(new Canvas(b));
                check(frames[0]==0,"static transfer is redrawing");
                Bitmap same=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888); d.draw(new Canvas(same));check(same.sameAs(b),"motion disabled "+icon+" size="+size+" progress="+p);
                grid.drawBitmap(b,dp(30+60*col++)-size/2f,dp(34+66*row)-size/2f,null);
                AppearanceConfig.wave=false;Bitmap classic=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);d.draw(new Canvas(classic));
                if(p>0) check(!b.sameAs(classic),"edge arc identical to inset arc");
                d.setIcon(MediaActionDrawable.ICON_NONE,false);Bitmap empty=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);d.draw(new Canvas(empty));
                check(empty.sameAs(Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888)),"cancelled transfer still drawn");
            }
            row++;
        }
        save(result,"transfers");
    }
    @Override public void onCreate(Bundle args){start();}
    @Override public void onStart(){
        runOnMainSync(()->{try{
            Context c=ApplicationLoader.applicationContext=getTargetContext();
            c.getFilesDir();
            hats(c);transfers();tabs(c);packs(c);plate();corners(c);settings(c);bottom();picker();
            MaterialControls.run(this,c);
            if(!failures.isEmpty())throw new AssertionError(failures.toString());
        }catch(Throwable t){error=android.util.Log.getStackTraceString(t);}});
        Bundle b=new Bundle();b.putString("stream",error==null?passed+" Android material checks passed\n":error);finish(error==null?-1:0,b);
    }
}
