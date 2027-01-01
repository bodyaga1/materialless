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
import app.exteraless.settingslist.ExpressiveProfile;
import app.exteraless.appearance.AppearanceConfig;

import java.util.List;

import static org.telegram.messenger.AndroidUtilities.dp;
import static app.exteraless.appearance.FloatingDockConfig.tr;

/** Static artwork with lightweight native particles; full mesh rendering is reserved for the collection. */
public final class ProfileSealCollectionCard extends LinearLayout {
    private static final int MAX_COLUMNS = 4;
    private final LinearLayout card;
    private final SealPreview seals;
    private final TextView subtitle;
    private final Theme.ResourcesProvider resourcesProvider;
    private String confirmedSubtitle;
    private long boundOwner;
    private List<SupporterBadge> boundThumbnails = List.of();
    private final Runnable refreshListener = this::updateStatus;

    public ProfileSealCollectionCard(Context context, Theme.ResourcesProvider provider, boolean material) {
        super(context);
        resourcesProvider = provider;
        setOrientation(VERTICAL);
        int side = dp(material ? 14 : 12);
        // Preceding action/section row contributes the leading gap.
        setPadding(side, 0, side, dp(ExpressiveProfile.CARD_GAP_DP));
        ExpressiveStyle colors = new ExpressiveStyle(provider);
        int fill = material ? colors.hero : Theme.getColor(Theme.key_windowBackgroundWhite, provider);
        int text = material ? colors.text : Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, provider);
        int secondary = material ? colors.secondary : Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, provider);
        int radius = material ? 28 : AppearanceConfig.sectionRadius();
        card = new LinearLayout(context);
        card.setOrientation(VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(fill, radius, radius), text));
        addView(card, new LayoutParams(-1, -2));
        LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = ExpressiveStyle.label(context, SealCollectionActivity.title(), 18, text, true);
        header.addView(title, new LayoutParams(0, -2, 1));
        ImageView arrow = new ImageView(context);
        arrow.setImageResource(org.telegram.messenger.R.drawable.msg_arrowright);
        arrow.setColorFilter(secondary);
        arrow.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        if (LocaleController.isRTL) arrow.setScaleX(-1);
        header.addView(arrow, new LayoutParams(dp(24), dp(24)));
        card.addView(header, new LayoutParams(-1, -2));
        subtitle = ExpressiveStyle.label(context, "", 13, secondary, false);
        card.addView(subtitle, new LayoutParams(-1, -2));
        seals = new SealPreview(context);
        LayoutParams p = new LayoutParams(-1, -2);
        p.topMargin = dp(8);
        card.addView(seals, p);
        MaterialMotion.pressCard(card, false);
    }

    public void bind(long owner, List<SupporterBadge> collection, SupporterBadge main, Runnable open) {
        seals.removeAllViews();
        BadgesRepository repo = BadgesRepository.INSTANCE;
        SealShowcases.Choice choice = SealShowcases.choice(owner);
        List<SupporterBadge> visible = repo.showcaseOf(owner);
        boundOwner = owner;
        boundThumbnails = visible;
        confirmedSubtitle = choice == null ? collection.size() + " / " + SupporterBadge.Kind.availableKinds().length
                    + " · " + (main == null ? tr("Коллекционные печати", "Collectible seals") : SupporterSheet.kindName(main.kind))
                : visible.isEmpty() ? tr("Печати не выбраны", "No seals selected")
                : visible.size() + " · " + tr("Печати на витрине", "Seals on showcase");
        updateStatus();
        for (SupporterBadge badge : visible) {
            View image = SupporterSealView.thumbnail(getContext(), badge.kind, resourcesProvider);
            image.setContentDescription(SupporterSheet.kindName(badge.kind) + " " + badge.label());
            seals.addView(image, new ViewGroup.LayoutParams(-2, -2));
        }
        seals.setVisibility(visible.isEmpty() ? GONE : VISIBLE);
        card.setOnClickListener(v -> open.run());
    }

    public void setOnCardLongClickListener(Runnable listener) {
        card.setOnLongClickListener(listener == null ? null : v -> {
            listener.run();
            return true;
        });
        card.setLongClickable(listener != null);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        SealShowcases.addListener(refreshListener);
        SealTransferLedger.addListener(refreshListener);
        updateStatus();
    }

    @Override protected void onDetachedFromWindow() {
        SealShowcases.removeListener(refreshListener);
        SealTransferLedger.removeListener(refreshListener);
        super.onDetachedFromWindow();
    }

    /** Update only the caption, keeping the previous verified thumbnails in place. */
    private void updateStatus() {
        if (confirmedSubtitle == null) return;
        BadgesRepository repo = BadgesRepository.INSTANCE;
        // The signed catalogue can still confirm non-transferable seals (including
        // serial zero) when transfer proof retrieval is unavailable. Do not claim
        // the complete collection, or disclose counts from a stale/hidden showcase.
        if (!repo.transferOwnershipReady() && repo.showcaseReady()
                && SealShowcases.state() != SealShowcases.State.FAILED
                && !boundThumbnails.isEmpty() && boundThumbnails.equals(repo.showcaseOf(boundOwner))) {
            subtitle.setText(boundThumbnails.size() + " · " + tr("Печати на витрине", "Seals on showcase")
                    + " · " + (SealTransferLedger.readFailed()
                        ? tr("Проверка передач недоступна", "Transfer verification unavailable")
                        : tr("Проверяем передачи…", "Checking transfers…")));
        } else if (!repo.transferOwnershipReady() || !repo.showcaseReady()) {
            subtitle.setText(SealTransferLedger.readFailed() || SealShowcases.state() == SealShowcases.State.FAILED
                    ? tr("Не удалось обновить коллекцию", "Could not refresh collection")
                    : tr("Проверяем коллекцию…", "Checking collection…"));
        } else {
            subtitle.setText(SealShowcases.state() == SealShowcases.State.FAILED
                    ? confirmedSubtitle + " · " + tr("Не обновлено", "Not updated")
                    : confirmedSubtitle);
        }
    }

    /** Keep every thumbnail visible, balancing rows instead of clipping a fixed-width strip. */
    private static final class SealPreview extends ViewGroup {
        private int rows, thumbnail, gap;

        SealPreview(Context context) {
            super(context);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            final int count = getChildCount();
            rows = (count + MAX_COLUMNS - 1) / MAX_COLUMNS;
            final int columns = rows == 0 ? 0 : (count + rows - 1) / rows;
            gap = dp(8);
            final int desiredWidth = getPaddingLeft() + getPaddingRight()
                    + columns * dp(54) + Math.max(0, columns - 1) * gap;
            final int width = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED
                    ? desiredWidth : MeasureSpec.getSize(widthMeasureSpec);
            final int available = Math.max(0, width - getPaddingLeft() - getPaddingRight());
            // Keep at most four columns and two rows on every real viewport.
            // Shrink the gap as well on unusually narrow split-screen widths.
            gap = Math.min(gap, available / Math.max(1, columns * 2));
            thumbnail = Math.min(dp(54), Math.max(0, (available - Math.max(0, columns - 1) * gap) / Math.max(1, columns)));
            final int spec = MeasureSpec.makeMeasureSpec(thumbnail, MeasureSpec.EXACTLY);
            for (int i = 0; i < count; i++) getChildAt(i).measure(spec, spec);
            int height = getPaddingTop() + getPaddingBottom()
                    + rows * thumbnail + Math.max(0, rows - 1) * gap;
            setMeasuredDimension(resolveSize(width, widthMeasureSpec), resolveSize(height, heightMeasureSpec));
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            if (rows == 0) return;
            final int count = getChildCount();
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
