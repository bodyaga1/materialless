package app.exteraless.gifts;

import android.content.Context;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stars;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Gifts.GiftSheet;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.Stars.StarGiftSheet;
import org.telegram.ui.Stars.StarsController;

import java.util.ArrayList;
import java.util.UUID;

import app.exteraless.appearance.FloatingDockConfig;
import app.exteraless.premium.SharedLocalPremium;
import app.exteraless.settingslist.ExpressiveStyle;
import app.exteraless.settingslist.ExpressiveActionSheet;

import static org.telegram.messenger.AndroidUtilities.dp;
import static android.view.View.GONE;
import static android.view.View.VISIBLE;

public final class VisualGiftSheet extends BottomSheet implements NotificationCenter.NotificationCenterDelegate {
    private final int account;
    private final long sender;
    private final TLRPC.User recipient;
    private final Runnable onSent;
    private final Theme.ResourcesProvider colors;
    private final StarsController catalog;
    private final ArrayList<Choice> choices = new ArrayList<>();
    private final RecyclerView grid;
    private final TextView status;
    private JSONArray editions;
    private boolean closed;
    private boolean busy;
    private boolean limitedOnly;

    private record Choice(TL_stars.StarGift artwork, JSONObject edition, String title) {}

    public static void choose(Context context, int account, TLRPC.User recipient, Theme.ResourcesProvider colors,
                              Runnable openTelegram, Runnable onSent) {
        choose(context, account, recipient, colors, openTelegram, onSent, () -> true);
    }

    public static void choose(Context context, int account, TLRPC.User recipient, Theme.ResourcesProvider colors,
                              Runnable openTelegram, Runnable onSent, java.util.function.BooleanSupplier stillCurrent) {
        if (context == null || recipient == null) return;
        final long sender = UserConfig.getInstance(account).getClientUserId();
        final boolean[] handled = {false};
        java.util.function.IntConsumer open = which -> {
            if (handled[0] || sender == 0 || UserConfig.getInstance(account).getClientUserId() != sender
                    || !stillCurrent.getAsBoolean() || !AndroidUtilities.isSafeToShow(context)) return;
            handled[0] = true;
            if (which == 0) openTelegram.run();
            else new VisualGiftSheet(context, account, recipient, colors, onSent).show();
        };
        if (app.exteraless.features.BuiltInFeatures.expressiveSettings()) {
            ExpressiveActionSheet sheet = new ExpressiveActionSheet(context, colors, tr("Выбрать подарок", "Choose a gift"));
            sheet.addAction(tr("Подарки Telegram", "Telegram gifts"), org.telegram.messenger.R.drawable.msg_gift_premium, false, () -> open.accept(0));
            sheet.addAction(tr("Визуальные подарки materialless", "materialless gift decorations"), org.telegram.messenger.R.drawable.msg_palette, false, () -> open.accept(1));
            sheet.show();
            return;
        }
        new AlertDialog.Builder(context, colors)
                .setTitle(tr("Выбрать подарок", "Choose a gift"))
                .setItems(new CharSequence[]{
                        tr("Подарки Telegram", "Telegram gifts"),
                        tr("Визуальные подарки materialless", "materialless gift decorations")
                }, (dialog, which) -> open.accept(which)).show();
    }

    private VisualGiftSheet(Context context, int account, TLRPC.User recipient, Theme.ResourcesProvider colors, Runnable onSent) {
        super(context, false, colors);
        this.account = account;
        this.sender = UserConfig.getInstance(account).getClientUserId();
        this.recipient = recipient;
        this.colors = colors;
        this.onSent = onSent;
        catalog = StarsController.getInstance(account);

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(12), dp(12), dp(12), dp(12));
        ExpressiveStyle style = new ExpressiveStyle(colors);
        TextView header = ExpressiveStyle.label(context, tr("Подарки materialless", "materialless gifts"), 22, style.text, true);
        content.addView(header, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 42, 8, 0, 8, 0));
        TextView subtitle = ExpressiveStyle.label(context, UserObject.getUserName(recipient), 15, style.secondary, false);
        content.addView(subtitle, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 32, 8, 0, 8, 0));
        GiftSheet.Tabs tabs = new GiftSheet.Tabs(context, true, colors);
        ArrayList<CharSequence> labels = new ArrayList<>();
        labels.add(tr("Все подарки", "All gifts"));
        labels.add(tr("Лимитированные", "Limited editions"));
        content.addView(tabs, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 44));
        status = ExpressiveStyle.label(context, tr("Загрузка…", "Loading…"), 15, style.secondary, false);
        content.addView(status, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 42, 8, 0, 8, 0));
        grid = new RecyclerView(context);
        grid.setLayoutManager(new GridLayoutManager(context, 3));
        grid.setAdapter(new GiftAdapter());
        grid.setItemAnimator(null);
        tabs.set(1, labels, 0, tab -> {
            limitedOnly = tab == 1;
            tabs.setSelected(tab, true);
            refresh();
            grid.scrollToPosition(0);
        });
        int gridHeight = Math.min(350, (int) (AndroidUtilities.displaySize.y * .55f / AndroidUtilities.density));
        content.addView(grid, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, gridHeight));
        setCustomView(content);

        NotificationCenter.getInstance(account).addObserver(this, NotificationCenter.starGiftsLoaded);
        catalog.loadStarGifts();
        SharedLocalPremium.requestGifts(account, "/v1/gifts/catalog", null, false, (result, error) -> {
            if (closed) return;
            editions = result == null ? null : result.optJSONArray("models");
            if (result == null && choices.isEmpty()) status.setText(tr("Каталог недоступен", "Catalog unavailable"));
            refresh();
        });
        refresh();
    }

    @Override public void dismiss() {
        closed = true;
        NotificationCenter.getInstance(account).removeObserver(this, NotificationCenter.starGiftsLoaded);
        super.dismiss();
    }

    @Override public void didReceivedNotification(int id, int account, Object... args) {
        if (!closed && id == NotificationCenter.starGiftsLoaded && account == this.account) refresh();
    }

    private void refresh() {
        choices.clear();
        if (editions != null) {
            for (int i = 0; i < editions.length(); i++) {
                JSONObject edition = editions.optJSONObject(i);
                if (MateriallessGifts.sourceSlug(edition).isEmpty() || limitedOnly && edition.optLong("edition_size") <= 0) continue;
                choices.add(new Choice(null, edition, edition.optString("title")));
            }
        }
        if (!limitedOnly) {
            for (TL_stars.StarGift artwork : catalog.gifts) {
                if (artwork.getDocument() != null) choices.add(new Choice(artwork, null, StarGiftSheet.getGiftName(artwork)));
            }
        } else if (choices.isEmpty() && editions != null) {
            status.setText(tr("Лимитированных оформлений пока нет", "No limited decorations yet"));
        }
        status.setVisibility(choices.isEmpty() ? VISIBLE : GONE);
        grid.getAdapter().notifyDataSetChanged();
    }

    private final class GiftHolder extends RecyclerView.ViewHolder {
        final GiftSheet.GiftCell card;
        Choice choice;

        GiftHolder(GiftSheet.GiftCell card) {
            super(card);
            this.card = card;
        }
    }

    private final class GiftAdapter extends RecyclerView.Adapter<GiftHolder> {
        @Override public GiftHolder onCreateViewHolder(ViewGroup parent, int type) {
            GiftSheet.GiftCell card = new GiftSheet.GiftCell(parent.getContext(), account, colors);
            RecyclerView.LayoutParams params = new RecyclerView.LayoutParams(LayoutHelper.MATCH_PARENT, dp(135));
            params.setMargins(dp(3), dp(3), dp(3), dp(3));
            card.setLayoutParams(params);
            return new GiftHolder(card);
        }

        @Override public int getItemCount() {
            return choices.size();
        }

        @Override public void onBindViewHolder(GiftHolder holder, int position) {
            Choice choice = choices.get(position);
            holder.choice = choice;
            JSONObject edition = choice.edition();
            boolean soldOut = edition != null && edition.optLong("edition_size") > 0 &&
                    edition.optLong("issued") >= edition.optLong("edition_size");
            String price = soldOut ? tr("Распродано", "Sold out") : tr("Бесплатно", "Free");
            holder.card.setDecorationArtwork(choice.artwork(), MateriallessGifts.icon("🎁", dp(42)), price);
            holder.card.setContentDescription(choice.title() + " · " + price);
            if (edition != null) {
                MateriallessGifts.loadOriginal(account, MateriallessGifts.sourceSlug(edition), art -> {
                    if (!closed && holder.choice == choice && art != null) holder.card.setDecorationArtwork(art, null, price);
                });
            }
            holder.card.setEnabled(!soldOut);
            holder.card.setAlpha(soldOut ? .6f : 1f);
            holder.card.setOnClickListener(v -> {
                if (!soldOut) confirm(choice);
            });
        }
    }

    private void confirm(Choice choice) {
        if (busy || closed) return;
        new AlertDialog.Builder(getContext(), colors)
                .setTitle(tr("Отправить бесплатно?", "Send for free?"))
                .setMessage(choice.title() + " · " + UserObject.getUserName(recipient))
                .setNegativeButton(tr("Отмена", "Cancel"), null)
                .setPositiveButton(tr("Подарить", "Send gift"), (dialog, which) -> {
                    if (busy || closed) return;
                    JSONObject body = new JSONObject();
                    GiftCollectionActivity.put(body, "operation_id", UUID.randomUUID().toString());
                    GiftCollectionActivity.put(body, "target", recipient.id);
                    if (choice.edition() != null) {
                        GiftCollectionActivity.put(body, "model", choice.edition().optString("id"));
                        busy = true;
                        MateriallessGifts.loadOriginal(account, MateriallessGifts.sourceSlug(choice.edition()), artwork -> {
                            busy = false;
                            if (closed) return;
                            if (artwork == null) showError(tr("Оформление пока недоступно.", "The artwork is currently unavailable."), null);
                            else sendWithSession(body);
                        });
                    } else {
                        GiftCollectionActivity.put(body, "telegram_gift_id", Long.toString(choice.artwork().id));
                        String title = choice.title();
                        if (title.length() <= 48) GiftCollectionActivity.put(body, "title", title);
                        sendWithSession(body);
                    }
                }).show();
    }

    private void sendWithSession(JSONObject body) {
        if (SharedLocalPremium.hasGiftSession(account)) {
            send(body);
            return;
        }
        busy = true;
        SharedLocalPremium.linkForGifts(account, ok -> {
            busy = false;
            if (closed) return;
            if (ok) send(body);
            else showError(tr("Не удалось подключить подарки.", "Could not connect gifts."), null);
        });
    }

    private void send(JSONObject body) {
        if (UserConfig.getInstance(account).getClientUserId() != sender) {
            showError(tr("Аккаунт изменился. Открой меню подарков заново.", "The account changed. Open the gift menu again."), null);
            return;
        }
        busy = true;
        SharedLocalPremium.requestGifts(account, "/v1/gifts/give", body, true, (result, error) -> {
            busy = false;
            if (result != null) MateriallessGifts.invalidate(recipient.id);
            if (closed) return;
            if (result == null) {
                showError(GiftCollectionActivity.message(error), "network".equals(error) ? () -> send(body) : null);
                return;
            }
            dismiss();
            if (onSent != null) onSent.run();
            BaseFragment current = LaunchActivity.getLastFragment();
            if (current instanceof ChatActivity chat && chat.getDialogId() == recipient.id && chat.getCurrentAccount() == account) {
                chat.refreshMateriallessGiftHistory();
            } else if (current != null && current.getCurrentAccount() == account) {
                Bundle args = new Bundle();
                args.putLong("user_id", recipient.id);
                current.presentFragment(new ChatActivity(args));
            }
        });
    }

    private void showError(String message, Runnable retry) {
        AlertDialog.Builder dialog = new AlertDialog.Builder(getContext(), colors)
                .setTitle(tr("Подарки materialless", "materialless gifts")).setMessage(message);
        if (retry == null) dialog.setPositiveButton("OK", null);
        else dialog.setPositiveButton(tr("Повторить", "Retry"), (d, which) -> retry.run());
        dialog.show();
    }

    static String tr(String ru, String en) {
        return FloatingDockConfig.tr(ru, en);
    }
}
