package app.exteraless.badges;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.LocaleController;
import org.telegram.ui.ActionBar.Theme;

import app.exteraless.appearance.MaterialMotion;
import app.exteraless.settingslist.ExpressiveStyle;

import java.util.List;

import static org.telegram.messenger.AndroidUtilities.dp;
import static app.exteraless.appearance.FloatingDockConfig.tr;

/** Unanimated thumbnails in the profile; full mesh rendering is reserved for the collection. */
public final class ProfileSealCollectionCard extends LinearLayout {
    private final LinearLayout card;
    private final SealPreview seals;
    private final TextView subtitle;

    public ProfileSealCollectionCard(Context context, Theme.ResourcesProvider provider) {
        super(context);
        setOrientation(VERTICAL);
        setPadding(dp(16), dp(6), dp(16), dp(6));
        ExpressiveStyle colors = new ExpressiveStyle(provider);
        card = new LinearLayout(context);
        card.setOrientation(VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(colors.hero, 28, 28), colors.text));
        addView(card, new LayoutParams(-1, -2));
        LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = ExpressiveStyle.label(context, SealCollectionActivity.title(), 18, colors.text, true);
        header.addView(title, new LayoutParams(0, -2, 1));
        ImageView arrow = new ImageView(context);
        arrow.setImageResource(org.telegram.messenger.R.drawable.msg_arrowright);
        arrow.setColorFilter(colors.secondary);
        arrow.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        if (LocaleController.isRTL) arrow.setScaleX(-1);
        header.addView(arrow, new LayoutParams(dp(24), dp(24)));
        card.addView(header, new LayoutParams(-1, -2));
        subtitle = ExpressiveStyle.label(context, "", 13, colors.secondary, false);
        card.addView(subtitle, new LayoutParams(-1, -2));
        seals = new SealPreview(context);
        LayoutParams p = new LayoutParams(-1, -2);
        p.topMargin = dp(8);
        card.addView(seals, p);
        MaterialMotion.pressCard(card, false);
    }

    public void bind(List<SupporterBadge> collection, SupporterBadge main, Runnable open) {
        seals.removeAllViews();
        // A missing signed overlay means the complete count is unknown, not that
        // four valid collectibles were revoked. Show only verified thumbnails.
        subtitle.setText(!BadgesRepository.INSTANCE.transferOwnershipReady()
                ? tr("Проверяем коллекцию…", "Checking collection…")
                : collection.size() + " / " + SupporterBadge.Kind.values().length
                + " · " + (main == null ? tr("Коллекционные печати", "Collectible seals") : SupporterSheet.kindName(main.kind)));
        for (SupporterBadge badge : collection) {
            ImageView image = new ImageView(getContext());
            image.setImageBitmap(SupporterSealDrawable.artwork(getContext(), badge.kind));
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            image.setContentDescription(SupporterSheet.kindName(badge.kind) + " " + badge.label());
            seals.addView(image, new ViewGroup.LayoutParams(-2, -2));
        }
        card.setOnClickListener(v -> open.run());
    }

    /** Keep every thumbnail visible, balancing rows instead of clipping a fixed-width strip. */
    private static final class SealPreview extends ViewGroup {
        private int rows, thumbnail;

        SealPreview(Context context) {
            super(context);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            final int count = getChildCount(), gap = dp(8);
            final int desiredWidth = getPaddingLeft() + getPaddingRight()
                    + count * dp(54) + Math.max(0, count - 1) * gap;
            final int width = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED
                    ? desiredWidth : MeasureSpec.getSize(widthMeasureSpec);
            final int available = Math.max(0, width - getPaddingLeft() - getPaddingRight());
            thumbnail = Math.min(dp(54), available);
            final int capacity = Math.max(1, (available + gap) / (Math.max(1, thumbnail + gap)));
            rows = count == 0 ? 0 : (count + capacity - 1) / capacity;
            final int spec = MeasureSpec.makeMeasureSpec(thumbnail, MeasureSpec.EXACTLY);
            for (int i = 0; i < count; i++) getChildAt(i).measure(spec, spec);
            int height = getPaddingTop() + getPaddingBottom()
                    + rows * thumbnail + Math.max(0, rows - 1) * gap;
            setMeasuredDimension(resolveSize(width, widthMeasureSpec), resolveSize(height, heightMeasureSpec));
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            if (rows == 0) return;
            final int count = getChildCount(), gap = dp(8);
            final int available = Math.max(0, right - left - getPaddingLeft() - getPaddingRight());
            final boolean rtl = LocaleController.isRTL || getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            int index = 0;
            for (int row = 0; row < rows; row++) {
                // For seven on a phone, use 4+3 rather than leaving a nearly empty last row.
                final int items = count / rows + (row < count % rows ? 1 : 0);
                final int rowWidth = items * thumbnail + (items - 1) * gap;
                final int x = getPaddingLeft() + (available - rowWidth) / 2;
                final int y = getPaddingTop() + row * (thumbnail + gap);
                for (int i = 0; i < items; i++) {
                    final int column = rtl ? items - i - 1 : i;
                    final int childLeft = x + column * (thumbnail + gap);
                    View child = getChildAt(index++);
                    child.layout(childLeft, y, childLeft + thumbnail, y + thumbnail);
                }
            }
        }
    }
}
