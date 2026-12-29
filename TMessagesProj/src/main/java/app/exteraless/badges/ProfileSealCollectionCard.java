package app.exteraless.badges;

import android.content.Context;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.ui.ActionBar.Theme;

import app.exteraless.appearance.MaterialMotion;
import app.exteraless.settingslist.ExpressiveStyle;

import java.util.List;

import static org.telegram.messenger.AndroidUtilities.dp;
import static app.exteraless.appearance.FloatingDockConfig.tr;

/** Unanimated thumbnails in the profile; full mesh rendering is reserved for the collection. */
public final class ProfileSealCollectionCard extends LinearLayout {
    private final LinearLayout card, seals;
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
        if (org.telegram.messenger.LocaleController.isRTL) arrow.setScaleX(-1);
        header.addView(arrow, new LayoutParams(dp(24), dp(24)));
        card.addView(header, new LayoutParams(-1, -2));
        subtitle = ExpressiveStyle.label(context, "", 13, colors.secondary, false);
        card.addView(subtitle, new LayoutParams(-1, -2));
        seals = new LinearLayout(context);
        seals.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        LayoutParams p = new LayoutParams(-1, -2);
        p.topMargin = dp(8);
        card.addView(seals, p);
        MaterialMotion.pressCard(card, false);
    }

    public void bind(List<SupporterBadge> collection, SupporterBadge main, Runnable open) {
        seals.removeAllViews();
        subtitle.setText(collection.size() + " / " + SupporterBadge.Kind.values().length
                + " · " + (main == null ? tr("Коллекционные печати", "Collectible seals") : SupporterSheet.kindName(main.kind)));
        for (SupporterBadge badge : collection) {
            ImageView image = new ImageView(getContext());
            image.setImageBitmap(SupporterSealDrawable.artwork(getContext(), badge.kind));
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            image.setContentDescription(SupporterSheet.kindName(badge.kind) + " " + badge.label());
            LayoutParams params = new LayoutParams(dp(54), dp(54));
            params.setMarginEnd(dp(8));
            seals.addView(image, params);
        }
        card.setOnClickListener(v -> open.run());
    }
}
