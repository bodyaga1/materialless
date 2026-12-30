package org.telegram.ui.Components.Premium.boosts.cells.selector;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.ui.ActionBar.BackDrawable;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.voip.MaterialCallStyle;

@SuppressLint("ViewConstructor")
public class SelectorHeaderCell extends FrameLayout implements Theme.Colorable {

    private int themedBackColor;

    @Override
    public void updateColors() {
        try {
            if (backDrawable == null) {
                return;
            }
            final int color = Theme.getColor(Theme.key_dialogTextBlack, resourcesProvider);
            if (color != themedBackColor) {
                themedBackColor = color;
                backDrawable.setColor(color);
                backDrawable.setRotatedColor(color);
                if (closeView != null) {
                    closeView.invalidate();
                }
            }
        } catch (Exception e) {
            org.telegram.messenger.FileLog.e(e);
        }
    }

    private final Theme.ResourcesProvider resourcesProvider;

    private final ImageView closeView;
    private final TextView textView;
    private Runnable onCloseClickListener;
    public BackDrawable backDrawable;

    private final Paint dividerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public SelectorHeaderCell(Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.resourcesProvider = resourcesProvider;

        textView = new TextView(context);
        textView.setTypeface(AndroidUtilities.bold());
        textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
        textView.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
        ThemeBind.textColor(textView, Theme.key_dialogTextBlack, resourcesProvider);
        addView(textView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL | Gravity.FILL_HORIZONTAL, LocaleController.isRTL ? 16 : 53, 0, LocaleController.isRTL ? 53 : 16, 0));

        closeView = new ImageView(context);
        closeView.setImageDrawable(backDrawable = new BackDrawable(false));
        backDrawable.setColor(themedBackColor = Theme.getColor(Theme.key_dialogTextBlack, resourcesProvider));
        backDrawable.setRotatedColor(Theme.getColor(Theme.key_dialogTextBlack, resourcesProvider));
        backDrawable.setAnimationTime(220);
        addView(closeView, LayoutHelper.createFrame(24, 24, Gravity.CENTER_VERTICAL | (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT), 16, 0, 16, 0));
        closeView.setOnClickListener(e -> {
            if (onCloseClickListener != null) {
                onCloseClickListener.run();
            }
        });
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (!callHeader) {
            dividerPaint.setColor(Theme.getColor(Theme.key_divider, resourcesProvider));
            canvas.drawRect(0, getHeight() - AndroidUtilities.getShadowHeight(), getWidth(), getHeight(), dividerPaint);
        }
    }

    public void setText(CharSequence text) {
        textView.setText(text);
    }

    public void setCloseImageVisible(boolean visible) {
        closeView.setVisibility(visible ? View.VISIBLE : View.GONE);
        textView.setLayoutParams(LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL | Gravity.FILL_HORIZONTAL, LocaleController.isRTL || !visible ? 22 : 53, 0, LocaleController.isRTL && visible ? 53 : 22, 0));
    }

    private boolean callHeader;

    /** Keep one header geometry while the sheet expands, scrolls and collapses. */
    public int callHeaderHeightPx() {
        return dp(46) + 2 * app.exteraless.appearance.ChatHeaderUiHelper.getEdgeMargin();
    }

    public void configureCallHeader(MaterialCallStyle.Palette palette) {
        callHeader = true;
        closeView.setVisibility(View.VISIBLE);
        closeView.setImageResource(org.telegram.messenger.R.drawable.ic_ab_back);
        closeView.setColorFilter(palette.foreground());
        closeView.setContentDescription(LocaleController.getString(org.telegram.messenger.R.string.AccDescrGoBack));
        closeView.setPadding(0, 0, 0, 0);
        closeView.setScaleType(ImageView.ScaleType.CENTER);
        closeView.setBackground(MaterialCallStyle.control(23, palette.control(), palette.foreground()));
        int edge = app.exteraless.appearance.ChatHeaderUiHelper.getEdgeMargin();
        int gap = app.exteraless.appearance.ChatHeaderUiHelper.getLeftGap();
        FrameLayout.LayoutParams backParams = new FrameLayout.LayoutParams(dp(46), dp(46), Gravity.CENTER_VERTICAL | Gravity.START);
        backParams.setMarginStart(edge);
        closeView.setLayoutParams(backParams);
        FrameLayout.LayoutParams titleParams = new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(46), Gravity.CENTER_VERTICAL | Gravity.START);
        titleParams.setMarginStart(edge + dp(46) + gap);
        titleParams.setMarginEnd(edge);
        textView.setLayoutParams(titleParams);
        textView.setGravity(Gravity.CENTER);
        textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        textView.setSingleLine(true);
        textView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        textView.setIncludeFontPadding(false);
        textView.setTextColor(palette.foreground());
        textView.setPadding(dp(8), 0, dp(8), 0);
        textView.setBackground(Theme.createRoundRectDrawable(dp(23), palette.control()));
        setBackground(app.exteraless.settingslist.ExpressiveStyle.shape(palette.surface() | 0xff000000, 28, 0));
        setClickable(true);
    }

    public void setBackImage(int resId) {
        closeView.setImageResource(resId);
    }

    public void setOnCloseClickListener(Runnable onCloseClickListener) {
        this.onCloseClickListener = onCloseClickListener;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(
                MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(getHeaderHeight(), MeasureSpec.EXACTLY)
        );
    }

    protected int getHeaderHeight() {
        return dp(56);
    }
}
