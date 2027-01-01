import static app.materialless.playerlayouttest.AndroidUtilities.dp;

import android.app.Instrumentation;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Arrays;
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
    private int checks, reproduced, matrixCases, matrixOverflow;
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

    static final class Probe {
        final FrameLayout root;
        final PlayerLayout layout;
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
        boolean islandActions, lyricsMode, landscape, seeking;
        int coverStyle = PlayerStyle.COVER_CARD, columnLeft;
        int[] blockOrder;
        LinearGradient backgroundGradient;
        int statusInset, bottomInset, leftInset, rightInset;
        final boolean russian;
        // ICONS

        Probe(Context context, boolean russian) {
            this.russian = russian;
            root = new FrameLayout(context);
            root.setBackgroundColor(0xfff0f3f9);
            root.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            layout = new PlayerLayout(context);
            layout.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            root.addView(layout, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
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

        void layoutAt(int widthDp, int heightDp, int leftDp, int rightDp) {
            statusInset = dp(24);
            bottomInset = dp(24);
            leftInset = dp(leftDp);
            rightInset = dp(rightDp);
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
    }

    private void verifyGeometry(Probe p, int widthDp, int heightDp) {
        check(p.layout.getWidth() == dp(widthDp) && p.layout.getHeight() == dp(heightDp), "wrong viewport size");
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

    private void save(Probe p, String name) {
        Bitmap bitmap=Bitmap.createBitmap(p.root.getWidth(),p.root.getHeight(),Bitmap.Config.ARGB_8888);
        try (var out=getTargetContext().openFileOutput(name+".png",0)) {
            p.root.draw(new Canvas(bitmap));
            if (!bitmap.compress(Bitmap.CompressFormat.PNG,100,out)) throw new AssertionError("PNG encoding failed");
        } catch(Exception error) { throw new AssertionError(error); }
        finally { bitmap.recycle(); }
    }

    private void targetedReproduction() {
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
                check(p.landscape,"short landscape not selected");
                check(p.controls.getHeight()>=dp(70),"expected real controls scale, not a stand-in height");
                check(p.controls.getBottom()>=dp(246),"known source lower bound unexpectedly absent");
                // A fixed-size Canvas/window cannot show the pixels past its
                // viewport even though PlayerLayout sets clipChildren(false).
                check(p.playBottom()>p.layout.getHeight(),"known short-landscape playback clipping was not reproduced");
                evidence.append("known-clipping (px) dpi=").append(dpi).append(" font=").append(scale)
                        .append(" rtl=").append(rtl).append(" size=").append(controlsSize)
                        .append(" title=").append(p.titleRow.getMeasuredHeight())
                        .append(" timestamps=").append(p.timeRow.getMeasuredHeight())
                        .append(" controls=").append(p.controls.getMeasuredHeight())
                        .append(" playBottom=").append(p.playBottom())
                        .append(" viewport=").append(p.layout.getHeight()).append('\n');
                reproduced++;
                if(dpi==160&&scale==1f&&!rtl&&controlsSize==1) save(p,"player-fixture-known-short-landscape-clipping");

                p.layoutAt(390,780,0,0);
                verifyGeometry(p,390,780);
                check(Arrays.equals(before,p.bounds()),"portrait geometry drift after rotation");
                check(!p.landscape,"portrait not restored");
            }
    }

    private void geometryMatrix() {
        // Additional comparisons are observations, not proof that every
        // variant fits. Record overflows and require repeatable native bounds.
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
                        if(p.playBottom()>p.layout.getHeight()-p.bottomInset) matrixOverflow++;
                    }
                }
        }
    }

    @Override public void onCreate(Bundle args) { start(); }
    @Override public void onStart() {
        Bundle report = new Bundle();
        final Throwable[] error={null};
        runOnMainSync(()->{try {targetedReproduction(); geometryMatrix();} catch(Throwable e) {error[0]=e;}});
        report.putString("stream", error[0]==null ? evidence + "KNOWN BUG reproduced (not fixed): " + reproduced
                + " native short-landscape cases; " + matrixCases + " matrix observations (" + matrixOverflow
                + " below safe bottom); " + checks + " Android player layout reproduction checks passed\n"
                : evidence + android.util.Log.getStackTraceString(error[0]));
        finish(error[0]==null ? -1 : 0, report);
    }
}
