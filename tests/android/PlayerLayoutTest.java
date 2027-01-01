import static app.materialless.playerlayouttest.AndroidUtilities.dp;

import android.app.Instrumentation;
import android.animation.AnimatorSet;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Intent;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Path;
import android.graphics.Paint;
import androidx.core.graphics.ColorUtils;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.widget.ScrollView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Arrays;
import java.util.ArrayList;
import java.util.Locale;

final class AndroidUtilities {
    static float density;
    static Typeface face;
    static Typeface bold() { return face; }
    // DENSITY
}
final class LocaleController {
    static boolean isRTL;
}
final class MaterialMotion {
    static boolean enabled() { return false; }
}
final class ConfigItem {
    Object value;
    ConfigItem(Object value) { this.value = value; }
    int Int() { return (Integer) value; }
    boolean Bool() { return (Boolean) value; }
    String String() { return (String) value; }
}
final class AppearanceConfig {
    static void ensureLoaded() {}
    // CONFIG
}

public class PlayerLayoutTest extends Instrumentation {
    public static class Host extends Activity {}
    private static final int ROOT_COLOR=0xfff0f3f9;
    private int checks, compactCases, matrixCases, matrixCompact, visibleTargets, bandCases, parityCases;
    private final int[] attachedClicks={0,0,0};
    private final StringBuilder evidence = new StringBuilder();
    private void check(boolean yes, String message) {
        if (!yes) throw new AssertionError(message);
        checks++;
    }

    /** Geometry-only stand-in for the artwork, which has no intrinsic lower-row size. */
    static final class FixtureCover extends View {
        private int radius;
        FixtureCover(Context context) {
            super(context);
            setBackgroundColor(0xff9aabc8);
        }
        int getRadius() { return radius; }
        void setRadius(int value) { radius = value; }
    }

    static final class FixtureColors { int surface=0xffe1e9fa, outlineVariant=0xff657892; }

    static final class Probe {
        final FrameLayout root;
        final PlayerLayout layout;
        final PlayerViewport viewport;
        final FixtureCover cover;
        final View coverScrim;
        final LinearLayout lyricsPanel;
        final WavySeekBar seekBar;
        final ControlsRow controls;
        FrameLayout header;
        LinearLayout headerCenter, titleRow, titles, timeRow, group;
        ImageView collapseButton, moreButton;
        TextView headerLabel, headerTitle, titleView, artistView, timeNow, timeLeft, bubble;
        View titleSpacer;
        MorphButton likeButton, speedButton, lyricsButton, queueButton;
        final GradientDrawable bubbleBg = new GradientDrawable();
        final GradientDrawable islandBackground = new GradientDrawable();
        final FixtureColors colors=new FixtureColors();
        float editorFraction;
        boolean islandActions, lyricsMode, landscape, seeking;
        boolean previewMode, editing, coverAnimating, dragTracking, dragActive;
        float dragStartX, dragStartY, completedCoverDx;
        int touchSlop, coverFinishes;
        int coverStyle = PlayerStyle.COVER_CARD, columnLeft;
        int[] blockOrder;
        LinearGradient backgroundGradient;
        int statusInset, bottomInset, leftInset, rightInset;
        final boolean russian;
        // ICONS

        Probe(Context context, boolean russian) {
            this.russian = russian;
            touchSlop=ViewConfiguration.get(context).getScaledTouchSlop();
            root = new FrameLayout(context);
            root.setBackgroundColor(ROOT_COLOR);
            root.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            layout = new PlayerLayout(context);
            layout.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            viewport = new PlayerViewport(context);
            root.addView(viewport, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
            cover = new FixtureCover(context);
            coverScrim = new View(context);
            lyricsPanel = new LinearLayout(context);
            lyricsPanel.setVisibility(View.GONE);
            seekBar = new WavySeekBar(context);
            controls = new ControlsRow(context);
            // ROWS
            headerLabel.setText(russian ? "МУЗЫКА" : "MUSIC");
            headerTitle.setText(russian ? "Тестовая очередь" : "Fixture queue");
            titleView.setText(russian ? "Тестовая композиция" : "Fixture song title");
            artistView.setText(russian ? "Исполнитель" : "Fixture artist");
            timeNow.setText("1:23");
            bubble.setText("1:23");
            timeLeft.setText("-2:45");
            seekBar.setProgress(.33f);
            seekBar.setFrozen(true);
            seekBar.setColors(0xff345a98, 0xffc7d4ee);
            collapseIcon.setColor(0xff162033);
            moreIcon.setColor(0xff162033);
            for (MorphButton button : new MorphButton[]{likeButton, controls.prev, controls.play,
                    controls.next, controls.shuffle, controls.repeat, speedButton, lyricsButton, queueButton}) {
                button.setColors(0xffdce6f8, 0xff162033, 0xff345a98, 0xffffffff);
            }
            islandBackground.setColor(0xffdce6f8);
            islandBackground.setCornerRadius(dp(28));
            speedButton.setText("1x");
            applyStyle();
        }

        String localText(String key) {
            switch (key) {
                case "Close": return russian ? "Закрыть" : "Close";
                case "AccDescrMoreOptions": return russian ? "Ещё" : "More";
                case "OEPlayerLyrics": return russian ? "Текст" : "Lyrics";
                case "OEPlayerQueue": return russian ? "Очередь" : "Queue";
                default: throw new AssertionError("Unknown local fixture label: " + key);
            }
        }
        int getStatusBarHeight() { return statusInset; }
        int getBottomInset() { return bottomInset; }
        int getLeftInset() { return leftInset; }
        int getRightInset() { return rightInset; }
        void layoutBubble() { throw new AssertionError("Unexpected seek in layout-only fixture"); }

        void applyStyle() {
            coverStyle = PlayerStyle.coverStyle();
            blockOrder = PlayerStyle.order();
            coverScrim.setVisibility((coverStyle == PlayerStyle.COVER_CARD || coverStyle == PlayerStyle.COVER_DISC)
                    ? View.GONE : View.VISIBLE);
            // APPLY_STYLE
        }
        // ACTION_STYLE
        // PLAYER_LAYOUT
        // PLAYER_VIEWPORT
        // COVER_GESTURE
        // Test endpoint: preserve the real recognizer/drag transforms, but never change a track.
        void finishCoverDrag(float dx) {
            coverFinishes++;
            completedCoverDx=dx;
            setCoverDrag(0);
        }

        void layoutAt(int widthDp, int heightDp, int leftDp, int rightDp) {
            statusInset = dp(24);
            bottomInset = dp(24);
            leftInset = dp(leftDp);
            rightInset = dp(rightDp);
            layout.requestLayout();
            root.requestLayout();
            root.measure(View.MeasureSpec.makeMeasureSpec(dp(widthDp), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(dp(heightDp), View.MeasureSpec.EXACTLY));
            root.layout(0, 0, root.getMeasuredWidth(), root.getMeasuredHeight());
        }
        int[] bounds() {
            int[] out = new int[24]; int p=0;
            for (View v : new View[]{header, titleRow, seekBar, timeRow, controls, group}) {
                out[p++]=v.getLeft(); out[p++]=v.getTop(); out[p++]=v.getRight(); out[p++]=v.getBottom();
            }
            return out;
        }
        int playBottom() { return controls.getTop() + controls.play.getBottom(); }
    }

    private Context context(int dpi, float scale, boolean russian, boolean rtl) {
        Configuration cfg = new Configuration(getTargetContext().getResources().getConfiguration());
        cfg.densityDpi = dpi;
        cfg.fontScale = scale;
        cfg.setLocale(russian ? Locale.forLanguageTag("ru") : Locale.US);
        cfg.setLayoutDirection(rtl ? Locale.forLanguageTag("ar") : Locale.US);
        Context context = new ContextThemeWrapper(getTargetContext().createConfigurationContext(cfg), android.R.style.Theme_Material_Light_NoActionBar);
        check(context.getResources().getDisplayMetrics().densityDpi == dpi, "fixture density mismatch");
        check(Math.abs(context.getResources().getConfiguration().fontScale-scale)<.001f, "fixture font-scale mismatch");
        AndroidUtilities.density = context.getResources().getDisplayMetrics().density;
        AndroidUtilities.face = Typeface.createFromAsset(context.getAssets(), "fonts/rmedium.ttf");
        LocaleController.isRTL = rtl;
        return context;
    }

    private void configure(int style, int controlsSize, boolean showActions, boolean modes, boolean island, String order) {
        AppearanceConfig.playerCoverStyle.value = style;
        AppearanceConfig.playerControlsSize.value = controlsSize;
        AppearanceConfig.playerShowActions.value = showActions;
        AppearanceConfig.playerShowModes.value = modes;
        AppearanceConfig.playerActionsStyle.value = island ? PlayerStyle.ACTIONS_ISLAND : PlayerStyle.ACTIONS_BUTTONS;
        AppearanceConfig.playerOrder.value = order;
        AppearanceConfig.playerShowLike.value = true;
        AppearanceConfig.playerCoverSwipe.value = true;
    }

    private void verifyGeometry(Probe p, int widthDp, int heightDp) {
        check(p.viewport.getWidth() == dp(widthDp) && p.viewport.getHeight() == dp(heightDp), "wrong viewport size");
        check(p.layout.getWidth() == dp(widthDp), "wrong content width");
        if (!p.layout.compact) check(p.layout.getHeight() == dp(heightDp), "normal content extent changed");
        check(p.layout.getLayoutDirection() == (LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR), "wrong layout direction");
        check(p.titleRow.getMeasuredHeight() >= dp(48), "real like/title row too small");
        check(p.seekBar.getHeight() == dp(40), "seekbar layout mismatch");
        check(p.timeRow.getHeight() > 0, "real timestamp row not measured");
        check(p.controls.getHeight() > 0, "actual controls not measured");
        check(p.controls.play.getHeight() == p.controls.getHeight(), "real play button size mismatch");
        for (View child : new View[]{p.titleRow, p.seekBar, p.timeRow, p.controls, p.group}) {
            if (child.getVisibility() == View.GONE) continue;
            check(child.getLeft() >= 0 && child.getRight() <= dp(widthDp), "horizontal column escaped viewport");
            check(child.getMeasuredHeight() == child.getHeight(), "row measured and laid-out heights differ");
        }
    }

    private Bitmap render(Probe p) {
        Bitmap bitmap=Bitmap.createBitmap(p.root.getWidth(),p.root.getHeight(),Bitmap.Config.ARGB_8888);
        p.root.draw(new Canvas(bitmap));
        return bitmap;
    }

    private void checkSafeBands(Probe p) {
        Bitmap bitmap=render(p);
        try {
            int width=bitmap.getWidth(), height=bitmap.getHeight();
            int[] row=new int[width];
            boolean interior=false;
            for(int y=0;y<height;y++) {
                bitmap.getPixels(row,0,width,0,y,width,1);
                boolean outside=y<p.statusInset || y>=height-p.bottomInset;
                for(int pixel:row) {
                    if(outside && pixel!=ROOT_COLOR) throw new AssertionError("compact pixels escaped safe band at y="+y+" color="+Integer.toHexString(pixel));
                    if(!outside && pixel!=ROOT_COLOR) interior=true;
                }
            }
            check(interior,"blank compact frame cannot prove clipping");
            bandCases++;
        } finally {bitmap.recycle();}
    }

    private void compactPixelBands() {
        for(int dpi:new int[]{160,320}) for(int style=0;style<4;style++) {
            Context c=context(dpi,1f,false,false);
            configure(style,1,true,true,false,"");
            Probe p=new Probe(c,false);
            p.layoutAt(480,220,16,24);
            check(p.layout.compact,"pixel fixture must trigger actual compact branch");
            int range=p.layout.getHeight()-p.viewport.scroll.getHeight();
            for(int offset:new int[]{0,range/2,range}) {
                p.viewport.scroll.scrollTo(0,offset);
                checkSafeBands(p);
            }
            // Actual compact viewport preview clip/outline under a transform.
            // The outer editor panel itself is not part of this fixture.
            p.editorFraction=1f;
            transform(p.viewport,.65f,dp(24),dp(10),1f);
            Bitmap bitmap=render(p);
            try {
                int width=bitmap.getWidth(),height=bitmap.getHeight();
                int[] row=new int[width];
                boolean interior=false;
                for(int y=0;y<height;y++) {
                    bitmap.getPixels(row,0,width,0,y,width,1);
                    for(int x=0;x<width;x++) {
                        boolean outside=x<dp(24)-2 || x>dp(24)+width*.65f+2 || y<dp(10)-2 || y>dp(10)+height*.65f+2;
                        if(outside && row[x]!=ROOT_COLOR) throw new AssertionError("compact preview outline/content escaped transformed viewport");
                        if(!outside && row[x]!=ROOT_COLOR) interior=true;
                    }
                }
                check(interior,"blank compact preview");
                bandCases++;
            } finally {bitmap.recycle();}
        }
    }

    private void transform(View view,float scale,float x,float y,float alpha) {
        view.setPivotX(0);view.setPivotY(0);view.setScaleX(scale);view.setScaleY(scale);
        view.setTranslationX(x);view.setTranslationY(y);view.setAlpha(alpha);
    }

    private void normalDirectParentParity() {
        for(boolean rtl:new boolean[]{false,true}) for(int style=0;style<4;style++) {
            Context c=context(160,1f,rtl,rtl);
            configure(style,1,true,true,false,"");
            for(int[] size:new int[][]{{390,780},{800,450}}) {
                Probe candidate=new Probe(c,rtl), reference=new Probe(c,rtl);
                // Recreate pre-change direct FrameLayout parent only in the comparison fixture.
                reference.viewport.scroll.removeView(reference.layout);
                reference.root.removeView(reference.viewport);
                reference.root.addView(reference.layout,LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT,LayoutHelper.MATCH_PARENT));
                candidate.layoutAt(size[0],size[1],0,0);
                reference.layoutAt(size[0],size[1],0,0);
                check(!candidate.layout.compact && !reference.layout.compact,"normal parity accidentally compact");
                check(Arrays.equals(candidate.bounds(),reference.bounds()),"normal wrapper/direct root geometry diverges");
                check(!candidate.viewport.scroll.isFocusable(),"normal ScrollView adds focus stop");
                check(candidate.viewport.scroll.getImportantForAccessibility()==View.IMPORTANT_FOR_ACCESSIBILITY_NO,
                        "normal ScrollView exposes an extra accessibility node");
                ArrayList<View> actual=new ArrayList<>(),expected=new ArrayList<>();
                candidate.root.addFocusables(actual,View.FOCUS_FORWARD,View.FOCUSABLES_ALL);
                reference.root.addFocusables(expected,View.FOCUS_FORWARD,View.FOCUSABLES_ALL);
                check(actual.size()==expected.size(),"normal focus traversal target count changed");
                for(int i=0;i<actual.size();i++) check(actual.get(i).getClass()==expected.get(i).getClass(),"normal focus traversal type changed");
                // Sample fitting animation transforms, including translated/clipped and alpha phases.
                // This directly compares old parent composition to new viewport composition, not post-change self-parity.
                for(float[] t:new float[][]{{1,0,0,1},{.78f,-dp(22),dp(58),.7f},{.58f,dp(48),-dp(32),.42f}}) {
                    transform(candidate.viewport,t[0],t[1],t[2],t[3]);
                    transform(reference.layout,t[0],t[1],t[2],t[3]);
                    Bitmap after=render(candidate),before=render(reference);
                    try {check(before.sameAs(after),"normal viewport/direct parent pixels diverge style="+style+" rtl="+rtl+" size="+Arrays.toString(size)+" transform="+Arrays.toString(t));}
                    finally {before.recycle();after.recycle();}
                    parityCases++;
                }
            }
        }
    }

    private void save(Probe p, String name) {
        Bitmap bitmap=Bitmap.createBitmap(p.root.getWidth(),p.root.getHeight(),Bitmap.Config.ARGB_8888);
        try (var out=getTargetContext().openFileOutput(name+".png",0)) {
            p.root.draw(new Canvas(bitmap));
            if (!bitmap.compress(Bitmap.CompressFormat.PNG,100,out)) throw new AssertionError("PNG encoding failed");
        } catch(Exception error) { throw new AssertionError(error); }
        finally { bitmap.recycle(); }
    }

    private void checkReachable(Probe p, View view) {
        if (view.getVisibility() != View.VISIBLE) return;
        Rect bounds = new Rect(0, 0, view.getWidth(), view.getHeight());
        check(bounds.width()>0 && bounds.height()>0, "visible real target has no bounds");
        p.layout.offsetDescendantRectToMyCoords(view, bounds);
        ScrollView scroll = p.viewport.scroll;
        int height = scroll.getHeight();
        int range = Math.max(0, p.layout.getHeight()-height);
        check(bounds.height()<=height, "target taller than safe viewport: "+view.getClass().getName()+" "+bounds);
        int y = Math.max(0, Math.min(range, bounds.centerY()-height/2));
        scroll.scrollTo(0,y);
        check(scroll.getScrollY()==y, "native scroll range mismatch");
        check(bounds.top>=scroll.getScrollY() && bounds.bottom<=scroll.getScrollY()+height,
                "real target cannot be fully revealed: "+view.getClass().getName()+" "+bounds);
        check(bounds.left>=0 && bounds.right<=p.viewport.getWidth(), "target escapes horizontal viewport");
        visibleTargets++;
    }

    private void compactReachability(Probe p) {
        check(p.layout.compact, "expected compact viewport");
        ScrollView scroll=p.viewport.scroll;
        int height=scroll.getHeight();
        check(scroll.getTop()==p.statusInset && scroll.getBottom()==p.viewport.getHeight()-p.bottomInset,
                "viewport fails to clip to the actual insets");
        check(p.layout.getHeight()>height, "compact content needs a genuine scroll range");
        check(scroll.canScrollVertically(1), "native scroll cannot reveal lower content");
        for (View target : new View[]{p.collapseButton,p.moreButton,p.titleView,p.artistView,p.likeButton,
                p.seekBar,p.timeNow,p.timeLeft,p.controls.prev,p.controls.play,p.controls.next,p.controls.shuffle,p.controls.repeat}) {
            checkReachable(p,target);
        }
        if(p.group.getVisibility()==View.VISIBLE) {
            for(View target:new View[]{p.speedButton,p.lyricsButton,p.queueButton}) checkReachable(p,target);
        }
        scroll.scrollTo(0,p.layout.getHeight());
        check(scroll.getScrollY()==p.layout.getHeight()-height && !scroll.canScrollVertically(1), "bottom not reachable");
        scroll.scrollTo(0,0);
        check(!scroll.canScrollVertically(-1), "top not restored");
        check(p.controls.getWidth()==p.viewport.getWidth()-p.layout.padLeft-p.layout.padRight,
                "compact lower blocks still use narrow landscape column");
    }

    private void targetedReachability() {
        // The portrait viewport is an explicit passing control: keep the
        // exact same views and configuration on rotation, then rotate back.
        for (int dpi : new int[]{160,320}) for (float scale : new float[]{1f,2f})
            for(boolean rtl : new boolean[]{false,true}) for(int controlsSize=0;controlsSize<3;controlsSize++) {
                Context context = context(dpi,scale,rtl,rtl);
                configure(PlayerStyle.COVER_CARD,controlsSize,false,false,false,"");
                Probe p = new Probe(context,rtl);
                p.layoutAt(390,780,0,0);
                verifyGeometry(p,390,780);
                check(!p.landscape,"portrait unexpectedly landscape");
                check(p.playBottom()<=dp(780)-p.bottomInset,"portrait play target clipped");
                int[] before=p.bounds();
                if(dpi==160&&scale==1f&&!rtl&&controlsSize==1) save(p,"player-fixture-portrait-control");

                p.layoutAt(480,220,0,0);
                verifyGeometry(p,480,220);
                compactReachability(p);
                check(p.controls.getHeight()>=dp(73),"compact controls reduced rather than reflowed");
                evidence.append("reachable-compact (px) dpi=").append(dpi).append(" font=").append(scale)
                        .append(" rtl=").append(rtl).append(" size=").append(controlsSize)
                        .append(" title=").append(p.titleRow.getMeasuredHeight())
                        .append(" controls=").append(p.controls.getMeasuredHeight())
                        .append(" safeViewport=").append(p.viewport.scroll.getHeight())
                        .append(" scrollRange=").append(p.layout.getHeight()-p.viewport.scroll.getHeight()).append('\n');
                compactCases++;
                if(dpi==160&&scale==1f&&!rtl&&controlsSize==1) {
                    save(p,"player-fixture-compact-top");
                    p.viewport.scroll.scrollTo(0,p.layout.getHeight());
                    save(p,"player-fixture-compact-bottom");
                }

                p.layoutAt(390,780,0,0);
                verifyGeometry(p,390,780);
                check(Arrays.equals(before,p.bounds()),"portrait geometry drift after rotation");
                check(!p.landscape && !p.layout.compact,"portrait not restored");
                check(p.viewport.scroll.getScrollY()==0 && !p.viewport.scroll.canScrollVertically(1),"portrait retained compact scroll");
            }
    }

    private void geometryMatrix() {
        // Cover every compact/fitting variant, and require repeatable native bounds.
        for (boolean rtl : new boolean[]{false,true}) {
            Context context = context(160,2f,rtl,rtl);
            for(int style=0;style<4;style++) for(boolean modes:new boolean[]{false,true})
                for(int actions=0;actions<3;actions++) for(String order:new String[]{"0,1,2","2,1,0"}) {
                    configure(style,1,actions!=0,modes,actions==2,order);
                    Probe p=new Probe(context,rtl);
                    for(int[] size:new int[][]{{560,260},{640,360},{800,450}}) {
                        p.layoutAt(size[0],size[1],rtl?32:0,24);
                        verifyGeometry(p,size[0],size[1]);
                        int[] before=p.bounds();
                        p.layoutAt(size[0],size[1],rtl?32:0,24);
                        check(Arrays.equals(before,p.bounds()),"repeat layout drift");
                        matrixCases++;
                        if(p.layout.compact) {
                            compactReachability(p);
                            matrixCompact++;
                        } else {
                            check(p.viewport.scroll.getScrollY()==0, "fitting viewport retained scroll offset");
                            check(p.playBottom()<=p.layout.getHeight()-p.bottomInset, "fitting viewport still clips play");
                        }
                    }
                }
        }
    }

    private void event(Probe p, long down, long when, int action, float x, float y) {
        MotionEvent e=MotionEvent.obtain(down,when,action,x,y,0);
        try { p.root.dispatchTouchEvent(e); } finally { e.recycle(); }
    }

    private void swipe(Probe p,int x,int from,int to) {
        long down=SystemClock.uptimeMillis()-1100;
        event(p,down,down,MotionEvent.ACTION_DOWN,x,from);
        for(int i=1;i<=5;i++) event(p,down,down+i*100,MotionEvent.ACTION_MOVE,x,from+(to-from)*i/5f);
        event(p,down,down+800,MotionEvent.ACTION_MOVE,x,to);
        event(p,down,down+1100,MotionEvent.ACTION_UP,x,to);
    }

    private void horizontalCover(Probe p,int from,int to,int y) {
        long down=SystemClock.uptimeMillis()-300;
        event(p,down,down,MotionEvent.ACTION_DOWN,from,y);
        for(int i=1;i<=5;i++) event(p,down,down+i*50,MotionEvent.ACTION_MOVE,from+(to-from)*i/5f,y);
        event(p,down,down+300,MotionEvent.ACTION_UP,to,y);
    }

    private void tap(Probe p,View target) {
        Rect bounds=rootBounds(p,target);
        long down=SystemClock.uptimeMillis()-100;
        event(p,down,down,MotionEvent.ACTION_DOWN,bounds.centerX(),bounds.centerY());
        event(p,down,down+100,MotionEvent.ACTION_UP,bounds.centerX(),bounds.centerY());
    }

    private Rect rootBounds(Probe p, View view) {
        Rect bounds=new Rect(0,0,view.getWidth(),view.getHeight());
        p.layout.offsetDescendantRectToMyCoords(view,bounds);
        bounds.offset(0,p.viewport.scroll.getTop()-p.viewport.scroll.getScrollY());
        return bounds;
    }

    // Exact extracted callbacks on real native nested View state. Dismiss and
    // animation endpoints are counters, not a full BottomSheet/LyricsView runtime.
    static class NestedGateBase extends FrameLayout {
        protected boolean allowNestedScroll=true;
        NestedGateBase(Context c){super(c);}
        // BOTTOMSHEET_GATE
    }

    static final class NestedGate extends NestedGateBase {
        final Probe.PlayerLayout layout;
        final View containerView;
        final View container=this;
        final androidx.core.view.NestedScrollingParentHelper nestedScrollingParentHelper;
        View nestedScrollChild,nestedSessionTarget;
        boolean dismissed,startedTracking,closing,nestedSessionSuppressed;
        float nestedOwnedTranslation=Float.NaN,morphProgress=-1f;
        AnimatorSet currentAnimation,currentSheetAnimation;
        ValueAnimator keyboardContentAnimator;
        Runnable startAnimationRunnable;
        int cancelCalls,dismissChecks,translationCalls;
        NestedGate(Context c,Probe p) {
            super(c);layout=p.layout;containerView=p.root;
            nestedScrollingParentHelper=new androidx.core.view.NestedScrollingParentHelper(this);
        }
        boolean canDismissWithSwipe(){return false;}
        void cancelCurrentAnimation(){if(currentAnimation!=null){currentAnimation.cancel();currentAnimation=null;}cancelCalls++;}
        void checkDismiss(float x,float y){dismissChecks++;}
        void onContainerViewTranslation(){translationCalls++;}
        // PLAYER_GATE
        // BOTTOMSHEET_NESTED
    }

    private void resizeNested(Probe p,int w,int h) {
        p.root.setLayoutParams(new FrameLayout.LayoutParams(dp(w),dp(h)));
        p.layoutAt(w,h,0,0);
    }

    private void nestedChain(Probe p,NestedGate gate,View child) {
        check(child.isAttachedToWindow(),"nested chain not attached");
        final int axes=View.SCROLL_AXIS_VERTICAL;
        NestedGateBase defaultGate=new NestedGateBase(p.root.getContext());
        check(defaultGate.isNestedScrollAllowed() && !defaultGate.tracksNestedTranslationOwnership()
                && !defaultGate.isolatesNestedScrollSessions(),"other-sheet default changed");
        defaultGate.allowNestedScroll=false;
        check(!defaultGate.isNestedScrollAllowed(),"other-sheet disabled flag changed");
        check(!p.layout.compact && child.startNestedScroll(axes),"normal native nested chain not accepted");
        check(gate.getNestedScrollAxes()==axes && p.viewport.scroll.getNestedScrollAxes()==0,"normal ScrollView stole old BottomSheet route");
        child.dispatchNestedScroll(0,0,0,-dp(24),null);
        check(p.root.getTranslationY()==dp(24),"normal real BottomSheet callback did not translate");
        int[] consumed={0,0};
        child.dispatchNestedPreScroll(0,dp(24),consumed,null);
        check(consumed[1]==dp(24) && p.root.getTranslationY()==0,"normal real BottomSheet pre-scroll changed");
        child.stopNestedScroll();
        check(gate.getNestedScrollAxes()==0 && gate.dismissChecks==1,"normal nested stop bookkeeping changed");

        check(child.startNestedScroll(axes),"normal nested parent lost before resize");
        child.dispatchNestedScroll(0,0,0,-dp(24),null);
        check(p.root.getTranslationY()==dp(24),"owned drag did not translate before resize");
        resizeNested(p,480,220);
        check(p.layout.compact && !gate.isNestedScrollAllowed(),"compact gate did not update");
        int cancelBefore=gate.cancelCalls, dismissBefore=gate.dismissChecks;
        gate.suppressOwnedNestedSession();
        check(p.root.getTranslationY()==0,"owned pre-compact drag translation stranded");
        child.dispatchNestedScroll(0,0,0,-dp(24),null);
        consumed[0]=consumed[1]=0;
        child.dispatchNestedPreScroll(0,dp(24),consumed,null);
        check(p.root.getTranslationY()==0 && consumed[1]==0 && gate.cancelCalls==cancelBefore,"stale sheet nested parent consumed compact gesture");
        child.stopNestedScroll();
        check(gate.getNestedScrollAxes()==0 && gate.dismissChecks==dismissBefore,"stale nested stop dismissed sheet or lost bookkeeping");

        check(child.startNestedScroll(axes),"compact native nested chain not accepted");
        check(gate.getNestedScrollAxes()==0 && p.viewport.scroll.getNestedScrollAxes()==axes,"compact unconsumed route escaped viewport");
        int offset=p.viewport.scroll.getScrollY();
        child.dispatchNestedScroll(0,0,0,dp(48),null);
        check(p.viewport.scroll.getScrollY()>offset && p.root.getTranslationY()==0,"compact native handoff did not scroll viewport independently");
        child.dispatchNestedScroll(0,0,0,-dp(48),null);
        check(p.viewport.scroll.getScrollY()==offset && p.root.getTranslationY()==0,"reverse compact nested handoff failed");
        resizeNested(p,390,780);
        check(!p.layout.compact && gate.isNestedScrollAllowed(),"fitting gate not restored");
        child.dispatchNestedScroll(0,0,0,dp(48),null);
        check(p.viewport.scroll.getScrollY()==0 && p.root.getTranslationY()==0,"stale viewport consumed fitting nested event");
        child.stopNestedScroll();
        check(p.viewport.scroll.getNestedScrollAxes()==0,"viewport nested stop bookkeeping lost");
        check(child.startNestedScroll(axes) && gate.getNestedScrollAxes()==axes,"normal nested parent not restored after resize");
        child.dispatchNestedScroll(0,0,0,-dp(20),null);
        resizeNested(p,480,220);
        dismissBefore=gate.dismissChecks;
        child.stopNestedScroll();
        check(p.root.getTranslationY()==0 && gate.dismissChecks==dismissBefore,"suppressed stop failed owned settlement fallback");

        // Negative controls: translation not owned by nested drag must survive.
        for(int variant=0;variant<4;variant++) {
            resizeNested(p,390,780);
            p.root.setTranslationY(variant==0?dp(12):0);
            check(child.startNestedScroll(axes),"normal negative-control chain not accepted");
            child.dispatchNestedScroll(0,0,0,-dp(24),null);
            if(variant==1) p.root.setTranslationY(dp(37));
            if(variant==2) gate.currentSheetAnimation=new AnimatorSet();
            if(variant==3) gate.morphProgress=.5f;
            float untouched=p.root.getTranslationY();
            resizeNested(p,480,220);
            dismissBefore=gate.dismissChecks;
            gate.suppressOwnedNestedSession();
            child.stopNestedScroll();
            check(p.root.getTranslationY()==untouched && gate.dismissChecks==dismissBefore,"non-owned/competing animation translation reset variant="+variant);
            gate.currentSheetAnimation=null;
            gate.morphProgress=-1f;
            p.root.setTranslationY(0);
        }
        // Fitting -> compact -> fitting while the original native nested parent is
        // still accepted: reopening the global gate must not revive that sequence.
        resizeNested(p,390,780);
        check(child.startNestedScroll(axes),"roundtrip normal chain not accepted");
        child.dispatchNestedScroll(0,0,0,-dp(24),null);
        check(p.root.getTranslationY()==dp(24),"roundtrip initial owned translation missing");
        resizeNested(p,480,220);
        gate.suppressOwnedNestedSession();
        resizeNested(p,390,780);
        check(gate.isNestedScrollAllowed() && child.hasNestedScrollingParent() && gate.getNestedScrollAxes()==axes,
                "roundtrip incorrectly ended original native session");
        check(!gate.onStartNestedScroll(child,child,axes),"same suppressed target accepted before matching stop");
        cancelBefore=gate.cancelCalls;dismissBefore=gate.dismissChecks;
        child.dispatchNestedScroll(0,0,0,-dp(24),null);
        consumed[0]=consumed[1]=0;
        child.dispatchNestedPreScroll(0,dp(24),consumed,null);
        check(p.root.getTranslationY()==0 && consumed[1]==0 && gate.cancelCalls==cancelBefore,"roundtrip reopened stale nested translation");
        child.stopNestedScroll();
        check(gate.getNestedScrollAxes()==0 && gate.dismissChecks==dismissBefore,"roundtrip stale stop dismissed or lost bookkeeping");
        check(child.startNestedScroll(axes),"fresh same-target session rejected after matching stop");
        child.dispatchNestedScroll(0,0,0,-dp(20),null);
        check(p.root.getTranslationY()==dp(20),"fresh same-target nested translation blocked");
        child.dispatchNestedPreScroll(0,dp(20),consumed,null);
        child.stopNestedScroll();
        check(p.root.getTranslationY()==0 && gate.dismissChecks==dismissBefore+1,"fresh session did not finish normally");

        // A different actual native child may start a fresh accepted session before
        // the suppressed child's stop. The stale child's callbacks must not clear it.
        View fresh=new View(p.root.getContext());
        fresh.setNestedScrollingEnabled(true);
        p.lyricsPanel.addView(fresh,new LinearLayout.LayoutParams(1,1));
        check(fresh.isAttachedToWindow() && child.startNestedScroll(axes),"replacement-child roundtrip not attached/accepted");
        child.dispatchNestedScroll(0,0,0,-dp(20),null);
        resizeNested(p,480,220);
        gate.suppressOwnedNestedSession();
        resizeNested(p,390,780);
        check(fresh.startNestedScroll(axes) && gate.getNestedScrollAxes()==axes,"legitimate new target not accepted");
        cancelBefore=gate.cancelCalls;dismissBefore=gate.dismissChecks;
        child.dispatchNestedScroll(0,0,0,-dp(20),null);
        child.stopNestedScroll();
        check(p.root.getTranslationY()==0 && gate.cancelCalls==cancelBefore && gate.dismissChecks==dismissBefore
                && gate.getNestedScrollAxes()==axes,"superseded old target consumed or cleared fresh accepted session");
        fresh.dispatchNestedScroll(0,0,0,-dp(20),null);
        check(p.root.getTranslationY()==dp(20),"legitimate new target translation blocked");
        fresh.dispatchNestedPreScroll(0,dp(20),consumed,null);
        fresh.stopNestedScroll();
        check(p.root.getTranslationY()==0 && gate.getNestedScrollAxes()==0 && gate.dismissChecks==dismissBefore+1,"fresh replacement target did not finish normally");
        p.lyricsPanel.removeView(fresh);
        evidence.append("native nested parent chain + exact BottomSheet callback gates and ownership (synthetic child/counter endpoints, not full LyricsView/BottomSheet)\n");
    }

    private void attachedScrollAndTouch(Probe p) {
        check(p.root.isAttachedToWindow(), "touch host not attached");
        compactReachability(p);
        ScrollView scroll=p.viewport.scroll;
        int x=dp(240), y1=scroll.getBottom()-dp(18), y2=scroll.getTop()+dp(12);
        swipe(p,x,y1,y2);
        int forward=scroll.getScrollY();
        check(forward>0, "attached native vertical swipe did not move content");
        swipe(p,x,y2,y1);
        check(scroll.getScrollY()<forward, "reverse native swipe did not reveal earlier content");
        scroll.scrollTo(0,0);
        p.collapseButton.setOnClickListener(v -> attachedClicks[1]++);
        p.moreButton.setOnClickListener(v -> attachedClicks[2]++);
        tap(p,p.collapseButton);
        tap(p,p.moreButton);
        p.controls.play.setOnClickListener(v -> attachedClicks[0]++);
        checkReachable(p,p.controls.play);
        Rect play=rootBounds(p,p.controls.play);
        long down=SystemClock.uptimeMillis()-100;
        event(p,down,down,MotionEvent.ACTION_DOWN,play.centerX(),play.centerY());
        event(p,down,down+100,MotionEvent.ACTION_UP,play.centerX(),play.centerY());
        // View posts performClick on UP; assert in a subsequent main-loop turn.

        scroll.scrollTo(0,0);
        p.controls.next.requestRectangleOnScreen(new Rect(0,0,p.controls.next.getWidth(),p.controls.next.getHeight()), true);
        Rect focus=rootBounds(p,p.controls.next);
        check(focus.top>=scroll.getTop() && focus.bottom<=scroll.getBottom(), "native rectangle reveal did not expose next button");
        checkReachable(p,p.seekBar);
        int[] seeks={0,0};
        float[] committedProgress={-1f};
        p.seekBar.setDelegate(new WavySeekBar.Delegate() {
            public void onSeekStart(){seeks[0]++;p.bubble.setVisibility(View.VISIBLE);p.layout.revealSeekBubble();}
            public void onSeekMove(float progress){}
            public void onSeekEnd(float progress,boolean commit){if(commit){seeks[1]++;committedProgress[0]=progress;}p.bubble.setVisibility(View.GONE);}
        });
        Rect seek=rootBounds(p,p.seekBar);
        down=SystemClock.uptimeMillis()-200;
        event(p,down,down,MotionEvent.ACTION_DOWN,seek.left+seek.width()*.2f,seek.centerY());
        int afterStart=scroll.getScrollY();
        Rect bubble=rootBounds(p,p.bubble);
        check(bubble.top>=scroll.getTop() && bubble.bottom<=scroll.getBottom(), "seek bubble outside safe viewport");
        event(p,down,down+100,MotionEvent.ACTION_MOVE,seek.left+seek.width()*.8f,seek.centerY());
        event(p,down,down+200,MotionEvent.ACTION_UP,seek.left+seek.width()*.8f,seek.centerY());
        check(seeks[0]==1 && seeks[1]==1 && committedProgress[0]>.7f && scroll.getScrollY()==afterStart, "real forward seek gesture not isolated from vertical scroll");
        seek=rootBounds(p,p.seekBar);
        down=SystemClock.uptimeMillis()-200;
        event(p,down,down,MotionEvent.ACTION_DOWN,seek.left+seek.width()*.8f,seek.centerY());
        event(p,down,down+100,MotionEvent.ACTION_MOVE,seek.left+seek.width()*.2f,seek.centerY());
        event(p,down,down+200,MotionEvent.ACTION_UP,seek.left+seek.width()*.2f,seek.centerY());
        check(seeks[0]==2 && seeks[1]==2 && committedProgress[0]<.3f,"reverse seek gesture not committed");
        p.cover.setOnTouchListener(p::onCoverTouch);
        checkReachable(p,p.cover);
        Rect art=rootBounds(p,p.cover);
        int beforeCoverScroll=scroll.getScrollY();
        horizontalCover(p,art.centerX()-dp(48),art.centerX()+dp(48),art.centerY());
        check(p.coverFinishes==1 && p.completedCoverDx>0 && scroll.getScrollY()==beforeCoverScroll,"real horizontal cover recognizer lost to scroll");
        art=rootBounds(p,p.cover);
        horizontalCover(p,art.centerX()+dp(48),art.centerX()-dp(48),art.centerY());
        check(p.coverFinishes==2 && p.completedCoverDx<0 && scroll.getScrollY()==beforeCoverScroll,"real reverse cover recognizer lost to scroll");
        swipe(p,art.centerX(),art.centerY(),art.centerY()-dp(48));
        check(scroll.getScrollY()>beforeCoverScroll && p.coverFinishes==2,"vertical drag on art consumed by cover recognizer");
        scroll.scrollTo(0,0);
        AccessibilityNodeInfo info=scroll.createAccessibilityNodeInfo();
        check(info.isScrollable(), "compact native viewport not exposed as scrollable");
        check(info.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD), "no forward accessibility scroll action");
        info.recycle();
        check(scroll.performAccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD,null), "native accessibility scroll request rejected");
        evidence.append("attached scroll/header/seek/cover recognizer/reveal smoke (isolated host, synthetic cover endpoint, no BottomSheet, lyrics or playback)\n");
    }

    @Override public void onCreate(Bundle args) { start(); }
    @Override public void onStart() {
        Bundle report = new Bundle();
        final Throwable[] error={null};
        runOnMainSync(()->{try {targetedReachability(); geometryMatrix(); compactPixelBands(); normalDirectParentParity();} catch(Throwable e) {error[0]=e;}});
        if(error[0]==null) {
            Host host=null;
            try {
                host=(Host)startActivitySync(new Intent(getTargetContext(),Host.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                Probe[] attached={null};
                Host activity=host;
                runOnMainSync(()->{
                    Context context=context(160,1f,false,false);
                    configure(PlayerStyle.COVER_CARD,1,true,true,false,"");
                    Probe p=new Probe(context,false);
                    attached[0]=p;
                    FrameLayout container=new FrameLayout(activity);
                    activity.setContentView(container);
                    container.addView(p.root,new FrameLayout.LayoutParams(dp(480),dp(220)));
                    p.layoutAt(480,220,0,0);
                });
                waitForIdleSync();
                runOnMainSync(()->{try{attachedScrollAndTouch(attached[0]);}catch(Throwable e){error[0]=e;}});
                if(error[0]==null) {
                    SystemClock.sleep(400);
                    waitForIdleSync();
                    runOnMainSync(()->{try {
                        check(attachedClicks[0]==1 && attachedClicks[1]==1 && attachedClicks[2]==1,"attached play/header targets not clicked exactly once");
                        check(attached[0].viewport.scroll.getScrollY()>0,"native accessibility scroll did not advance");
                    }catch(Throwable e){error[0]=e;}});
                }
                if(error[0]==null) {
                    Probe[] nestedProbe={null};
                    NestedGate[] nestedGate={null};
                    View[] nestedChild={null};
                    runOnMainSync(()->{
                        Context context=context(160,1f,false,false);
                        configure(PlayerStyle.COVER_CARD,1,true,true,false,"");
                        Probe p=new Probe(context,false);
                        NestedGate gate=new NestedGate(activity,p);
                        View child=new View(context);
                        child.setNestedScrollingEnabled(true);
                        p.lyricsPanel.setVisibility(View.VISIBLE);
                        p.lyricsPanel.addView(child,new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT));
                        activity.setContentView(gate);
                        gate.addView(p.root,new FrameLayout.LayoutParams(dp(390),dp(780)));
                        p.layoutAt(390,780,0,0);
                        nestedProbe[0]=p;nestedGate[0]=gate;nestedChild[0]=child;
                    });
                    waitForIdleSync();
                    runOnMainSync(()->{try {nestedChain(nestedProbe[0],nestedGate[0],nestedChild[0]);}catch(Throwable e){error[0]=e;}});
                }
            }catch(Throwable e){error[0]=e;}
            finally { if(host!=null) { Host activity=host;runOnMainSync(activity::finish); } }
        }
        report.putString("stream", error[0]==null ? evidence + "COMPACT REACHABILITY PROTOTYPE: " + compactCases
                + " targeted native compact cases; " + matrixCases + " matrix observations (" + matrixCompact
                + " compact); " + visibleTargets + " real view rectangles; " + bandCases + " clipped band/preview frames; " + parityCases + " normal direct-parent transformed comparisons; " + checks + " Android player viewport reachability prototype checks passed (no full sheet runtime claim)\n"
                : evidence + android.util.Log.getStackTraceString(error[0]));
        finish(error[0]==null ? -1 : 0, report);
    }
}
