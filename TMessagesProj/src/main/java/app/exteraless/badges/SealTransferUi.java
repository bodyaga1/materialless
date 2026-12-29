package app.exteraless.badges;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;

import app.exteraless.appearance.MaterialMotion;
import app.exteraless.premium.SharedLocalPremium;
import app.exteraless.settingslist.ExpressiveActionSheet;
import app.exteraless.settingslist.ExpressiveStyle;

import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.UUID;

import static app.exteraless.appearance.FloatingDockConfig.tr;
import static org.telegram.messenger.AndroidUtilities.dp;

/** Explicit two-party consent in the collection; private offers never confer ownership. */
final class SealTransferUi {
    private final BaseFragment fragment;
    private final long owner;
    private boolean busy;

    SealTransferUi(BaseFragment fragment, long owner) {
        this.fragment = fragment;
        this.owner = owner;
    }

    private boolean active() {
        TLRPC.User self = UserConfig.getInstance(fragment.getCurrentAccount()).getCurrentUser();
        return SealTransferProof.configured() && !fragment.isFinished && !fragment.isRemovingFromStack()
                && fragment.getParentActivity() != null && self != null && self.id == owner
                && !self.scam && !self.fake && !self.verified;
    }

    private ExpressiveActionSheet sheet(String title) {
        return new ExpressiveActionSheet(fragment.getParentActivity(), fragment.getResourceProvider(), title);
    }

    private void paragraph(ExpressiveActionSheet sheet, CharSequence text) {
        ExpressiveStyle colors = new ExpressiveStyle(fragment.getResourceProvider());
        TextView label = ExpressiveStyle.label(sheet.getContext(), text, 14, colors.secondary, false);
        label.setPadding(dp(4), dp(6), dp(4), dp(6));
        sheet.addContentView(label);
    }

    private void sealCard(ExpressiveActionSheet sheet, SupporterBadge seal, CharSequence detail, Runnable action) {
        Context context = sheet.getContext();
        ExpressiveStyle colors = new ExpressiveStyle(fragment.getResourceProvider());
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPaddingRelative(dp(12), dp(12), dp(12), dp(12));
        int fill = ExpressiveStyle.mix(colors.surface, colors.primary, .09f);
        row.setBackground(action == null ? ExpressiveStyle.shape(fill, 24, 24)
                : ExpressiveStyle.ripple(ExpressiveStyle.shape(fill, 24, 24), colors.text));

        // Cached static artwork, not one particle renderer per inbox row.
        ImageView art = new ImageView(context);
        art.setImageBitmap(SupporterSealDrawable.artwork(context, seal.kind));
        art.setScaleType(ImageView.ScaleType.FIT_CENTER);
        art.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(art, LayoutHelper.createLinear(action == null ? 88 : 64, action == null ? 88 : 64));

        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPaddingRelative(dp(12), 0, 0, 0);
        labels.addView(ExpressiveStyle.label(context, SupporterSheet.kindName(seal.kind), 17, colors.text, true));
        String numberDate = seal.label() + " · " + seal.since.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM));
        TextView serial = ExpressiveStyle.label(context, numberDate, 13, colors.primary, true);
        labels.addView(serial, LayoutHelper.createLinear(-1, -2, 0, 5, 0, 0));
        if (detail != null) {
            labels.addView(ExpressiveStyle.label(context, detail, 14, colors.secondary, false),
                    LayoutHelper.createLinear(-1, -2, 0, 6, 0, 0));
        }
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        if (action != null) {
            row.setFocusable(true);
            row.setOnClickListener(v -> {
                if (sheet.isDismissed() || !active()) return;
                sheet.dismiss();
                action.run();
            });
            MaterialMotion.pressCard(row, false);
        }
        sheet.addContentView(row);
    }

    private void section(ExpressiveActionSheet sheet, String title) {
        ExpressiveStyle colors = new ExpressiveStyle(fragment.getResourceProvider());
        TextView text = ExpressiveStyle.label(sheet.getContext(), title, 14, colors.primary, true);
        text.setPaddingRelative(dp(4), dp(8), dp(4), 0);
        sheet.addContentView(text);
    }

    private void message(String title, String info) {
        message(title, null, info);
    }

    private void message(String title, SupporterBadge seal, String info) {
        if (!active()) return;
        ExpressiveActionSheet sheet = sheet(title);
        if (seal != null) sealCard(sheet, seal, null, null);
        paragraph(sheet, info);
        sheet.addCenteredChoice(tr("Понятно", "Got it"), true, false, null);
        fragment.showDialog(sheet);
    }

    private void received(SupporterBadge seal) {
        if (!active()) return;
        ExpressiveActionSheet sheet = sheet(tr("Печать получена!", "Seal received!"));
        sealCard(sheet, seal, null, null);
        paragraph(sheet, tr("Передача подтверждена. Печать появилась в коллекции.",
                "The transfer is verified. The seal is now in your collection."));
        sheet.addConfirmationButtons(tr("Закрыть", "Close"), tr("Рассмотреть", "View seal"), false, () -> {
            // Ownership may have changed while the receipt was on the screen.
            if (!active() || !ready() || !seal.equals(BadgesRepository.INSTANCE.collectibleOf(owner, seal.kind.displayId))) return;
            SupporterSheet.showOwned(fragment, seal.kind.displayId);
        });
        fragment.showDialog(sheet);
    }

    private boolean ready() {
        if (BadgesRepository.INSTANCE.transferOwnershipReady()) return true;
        SealTransferLedger.refresh(true);
        message(tr("Проверка владения", "Checking ownership"), tr("Не удалось подтвердить актуальное владение печатями. Повтори попытку после обновления. Выбор в профиле сохранён.",
                "Current seal ownership could not be verified. Try again after refreshing. Your profile choices are preserved."));
        return false;
    }

    private static String compatibilityNotice() {
        return tr("Получателю нужна актуальная версия materialless. Старые версии могут показывать прежнего владельца. После принятия номер печати и ID нового владельца видны в materialless.",
                "The recipient needs the current version of materialless. Older versions can show the previous owner. After acceptance, the seal number and new owner ID are visible in materialless.");
    }

    private void withSession(Runnable action) {
        if (!active() || busy) return;
        int account = fragment.getCurrentAccount();
        if (SharedLocalPremium.hasGiftSession(account)) {
            action.run();
            return;
        }
        ExpressiveActionSheet sheet = sheet(tr("Подключить подарки печатей", "Connect seal gifts"));
        paragraph(sheet, tr("materialless подтвердит этот аккаунт через служебного бота. Предложения видны только отправителю и получателю до принятия.",
                "materialless verifies this account through its service bot. Offers are private to the sender and recipient until acceptance."));
        sheet.addConfirmationButtons(tr("Отмена", "Cancel"), tr("Подключить", "Connect"), false, () -> {
            if (!active() || busy || fragment.getCurrentAccount() != account) return;
            busy = true;
            SharedLocalPremium.linkForGifts(account, ok -> {
                busy = false;
                if (!active() || fragment.getCurrentAccount() != account) return;
                if (ok) action.run(); else failure("unauthorized");
            });
        });
        fragment.showDialog(sheet);
    }

    void beginOffer(SupporterBadge seal) {
        if (!active() || busy || seal == null || !SealTransferProof.transferable(seal.kind) || !ready()
                || !seal.equals(BadgesRepository.INSTANCE.collectibleOf(owner, seal.kind.displayId))) return;
        ExpressiveActionSheet sheet = new ExpressiveActionSheet(fragment.getParentActivity(),
                fragment.getResourceProvider(), tr("Кому подарить?", "Gift to whom?"), true);
        sealCard(sheet, seal, null, null);
        paragraph(sheet, tr("Введи точный числовой Telegram ID пользователя, который уже подключил коллекцию materialless.",
                "Enter the exact numeric Telegram ID of a user who has linked their materialless collection."));
        ExpressiveStyle colors = new ExpressiveStyle(fragment.getResourceProvider());
        EditTextBoldCursor input = new EditTextBoldCursor(sheet.getContext());
        input.setTextColor(colors.text);
        input.setHintTextColor(colors.secondary);
        input.setCursorColor(colors.primary);
        input.setTextSize(17);
        input.setHint(tr("Telegram ID получателя", "Recipient Telegram ID"));
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setSingleLine(true);
        input.setTextDirection(View.TEXT_DIRECTION_LTR);
        input.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(16)});
        input.setContentDescription(tr("Telegram ID получателя", "Recipient Telegram ID"));
        input.setMinHeight(dp(56));
        input.setPaddingRelative(dp(16), dp(12), dp(16), dp(12));
        GradientDrawable field = ExpressiveStyle.shape(ExpressiveStyle.mix(colors.surface, colors.primary, .05f), 20, 20);
        field.setStroke(dp(1), colors.outline);
        input.setBackground(field);
        input.setOnFocusChangeListener((v, focused) -> field.setStroke(dp(focused ? 2 : 1), focused ? colors.primary : colors.outline));
        sheet.addContentView(input);
        sheet.addConfirmationButtons(tr("Отмена", "Cancel"), tr("Далее", "Next"), false, () -> {
            if (!active()) return;
            long recipient;
            try { recipient = Long.parseLong(input.getText().toString().trim()); }
            catch (NumberFormatException ignored) { failure("bad_recipient_or_seal"); return; }
            if (!BadgesRepository.validClientUserId(recipient) || recipient == owner) {
                failure("bad_recipient_or_seal"); return;
            }
            AndroidUtilities.hideKeyboard(input);
            confirmOffer(seal, recipient);
        });
        fragment.showDialog(sheet);
    }

    private void confirmOffer(SupporterBadge seal, long recipient) {
        if (!active()) return;
        ExpressiveActionSheet sheet = sheet(tr("Подарить печать", "Gift seal"));
        sealCard(sheet, seal, tr("Получатель · Telegram ID ", "Recipient · Telegram ID ") + recipient, null);
        paragraph(sheet, tr("Это оригинал, не копия. Печать останется у тебя до принятия. После принятия получатель получит её с прежним номером и датой; ты потеряешь владение.",
                "This is the original, not a copy. The seal remains yours until accepted. On acceptance the recipient gets its original number and date; you lose ownership."));
        paragraph(sheet, tr("Предложение действует 24 часа.", "The offer is valid for 24 hours."));
        paragraph(sheet, compatibilityNotice());
        sheet.addConfirmationButtons(tr("Отмена", "Cancel"), tr("Предложить подарок", "Send offer"), false,
                () -> withSession(() -> sendOffer(seal, recipient)));
        fragment.showDialog(sheet);
    }

    private void sendOffer(SupporterBadge seal, long recipient) {
        if (!active() || busy || !ready() || !seal.equals(BadgesRepository.INSTANCE.collectibleOf(owner, seal.kind.displayId))) return;
        final String id = UUID.randomUUID().toString();
        try {
            JSONObject body = new JSONObject().put("id", id).put("caption", seal.caption()).put("recipient", recipient);
            request("offer", body, (data,error) -> {
                Offer offer = Offer.parse(data == null ? null : data.optJSONObject("offer"), owner);
                if (offer == null || !id.equals(offer.id) || offer.sender != owner || offer.recipient != recipient || !seal.equals(offer.seal)) {
                    failure(error); return;
                }
                message(tr("Предложение создано", "Offer created"), offer.seal, tr("Печать останется у тебя до принятия. Получатель увидит предложение в разделе подарков коллекции.",
                        "The seal remains yours until accepted. The recipient can find the offer in collection gifts."));
            });
        } catch (Exception ignored) { failure("bad_request"); }
    }

    void openInbox() {
        withSession(() -> request("inbox", null, (data,error) -> {
            JSONArray rows = data == null ? null : data.optJSONArray("offers");
            if (rows == null || rows.length() > 50) { failure(error); return; }
            ArrayList<Offer> incoming = new ArrayList<>();
            ArrayList<Offer> outgoing = new ArrayList<>();
            for (int i = 0; i < rows.length(); i++) {
                Offer offer = Offer.parse(rows.optJSONObject(i), owner);
                if (offer == null) continue;
                (offer.recipient == owner ? incoming : outgoing).add(offer);
            }
            ExpressiveActionSheet sheet = sheet(tr("Подарки печатей", "Seal gifts"));
            if (incoming.isEmpty() && outgoing.isEmpty()) {
                paragraph(sheet, tr("Нет входящих или исходящих предложений.", "No incoming or outgoing offers."));
            } else {
                addOffers(sheet, incoming, true);
                addOffers(sheet, outgoing, false);
            }
            sheet.addCenteredChoice(tr("Закрыть", "Close"), true, false, null);
            fragment.showDialog(sheet);
        }));
    }

    private void addOffers(ExpressiveActionSheet sheet, ArrayList<Offer> offers, boolean incoming) {
        if (offers.isEmpty()) return;
        section(sheet, incoming ? tr("Входящие", "Incoming") : tr("Исходящие", "Outgoing"));
        // Pending offers first; retain the service order within each state group.
        offers.sort((a, b) -> Boolean.compare(!"pending".equals(a.state), !"pending".equals(b.state)));
        for (Offer offer : offers) {
            sealCard(sheet, offer.seal, subject(offer) + "\n" + offer.status(), () -> showOffer(offer));
        }
    }

    private String subject(Offer offer) {
        return offer.recipient == owner ? tr("От Telegram ID ", "From Telegram ID ") + offer.sender
                : tr("Для Telegram ID ", "To Telegram ID ") + offer.recipient;
    }

    private void showOffer(Offer offer) {
        if (!active()) return;
        boolean incoming = offer.recipient == owner;
        ExpressiveActionSheet sheet = sheet(incoming ? tr("Входящий подарок", "Incoming gift")
                : tr("Исходящий подарок", "Outgoing gift"));
        sealCard(sheet, offer.seal, subject(offer) + "\n" + offer.status(), null);
        if (!"pending".equals(offer.state)) {
            sheet.addCenteredChoice(tr("Понятно", "Got it"), true, false, null);
        } else if (incoming) {
            paragraph(sheet, tr("Ты получишь оригинал с его номером и датой. Отправитель потеряет владение. Если у тебя уже есть такая печать, передача не завершится.",
                    "You receive the original with its number and date. The sender loses ownership. If you already own this kind of seal, the transfer will not complete."));
            paragraph(sheet, compatibilityNotice());
            sheet.addCenteredChoice(tr("Принять", "Accept"), true, false, () -> {
                if (active() && ready()) decide("accept", offer);
            });
            sheet.addDestructiveChoice(tr("Отклонить", "Decline"), () -> decide("decline", offer));
            sheet.addCenteredChoice(tr("Закрыть", "Close"), false, true, null);
        } else {
            paragraph(sheet, tr("Печать остаётся у тебя до принятия предложения.", "The seal remains yours until the offer is accepted."));
            sheet.addConfirmationButtons(tr("Закрыть", "Close"), tr("Отозвать предложение", "Cancel offer"), true,
                    () -> decide("cancel", offer));
        }
        fragment.showDialog(sheet);
    }

    private void decide(String action, Offer offer) {
        if (!active() || busy || !"pending".equals(offer.state)
                || ("cancel".equals(action) ? offer.sender != owner : offer.recipient != owner)) return;
        try {
            request(action, new JSONObject().put("id", offer.id), (data,error) -> {
                Offer updated = Offer.parse(data == null ? null : data.optJSONObject("offer"), owner);
                if (updated == null || !updated.id.equals(offer.id) || !updated.seal.equals(offer.seal)
                        || updated.sender != offer.sender || updated.recipient != offer.recipient) { failure(error); return; }
                if (!"accept".equals(action)) {
                    message(tr("Подарок", "Gift"), updated.seal, updated.status()); return;
                }
                if (!"accepted".equals(updated.state)) { failure(error); return; }
                // The authenticated response is NOT ownership. Verify the
                // independently signed complete ledger and original catalogue.
                busy = true;
                SealTransferLedger.verify(data.optJSONObject("proof"), ok -> {
                    busy = false;
                    if (!active()) return;
                    if (ok && updated.seal.equals(BadgesRepository.INSTANCE.collectibleOf(owner, updated.seal.kind.displayId))) {
                        received(updated.seal);
                    } else {
                        SealTransferLedger.refresh(true);
                        message(tr("Проверяем передачу", "Verifying transfer"), updated.seal, tr("Принятие записано. Печать появится только после подтверждения актуального владения.",
                                "Acceptance is recorded. The seal appears only after current ownership is verified."));
                    }
                });
            });
        } catch (Exception ignored) { failure("bad_request"); }
    }

    private void request(String action, JSONObject body, SharedLocalPremium.GiftResult result) {
        if (!active() || busy) return;
        busy = true;
        int account = fragment.getCurrentAccount();
        SharedLocalPremium.requestSealTransfers(account, action, body, (data,error) -> {
            busy = false;
            if (active() && account == fragment.getCurrentAccount()) result.done(data,error);
        });
    }

    private void failure(String error) {
        String explanation = switch (error == null ? "" : error) {
            case "recipient_unlinked" -> tr("Получатель должен подключить коллекцию в новой версии materialless.", "The recipient must link their collection in a new version of materialless.");
            case "bad_recipient_or_seal" -> tr("Проверь Telegram ID и вид печати.", "Check the Telegram ID and seal kind.");
            case "offer_unavailable" -> tr("Предложение недоступно: печать уже передана, отозвана, истёк срок, получатель уже владеет этим видом или аккаунт отвязался.",
                    "The offer is unavailable: the seal was transferred or revoked, it expired, the recipient owns this kind, or an account was unlinked.");
            case "unauthorized" -> tr("Подключи аккаунт повторно и попробуй снова.", "Reconnect your account and try again.");
            case "rate_limited" -> tr("Слишком много попыток. Подожди минуту.", "Too many attempts. Wait a minute.");
            default -> tr("Не удалось подтвердить действие. Проверь подключение и актуальное владение. Проверь список подарков перед повторной отправкой.",
                    "The action could not be verified. Check your connection and current ownership. Check your gift inbox before retrying.");
        };
        message(tr("Подарки печатей", "Seal gifts"), explanation);
    }

    private static final class Offer {
        final String id, state;
        final long sender, recipient;
        final SupporterBadge seal;
        Offer(String id, String state, long sender, long recipient, SupporterBadge seal) {
            this.id=id; this.state=state; this.sender=sender; this.recipient=recipient; this.seal=seal;
        }
        static Offer parse(JSONObject row, long owner) {
            if (row == null) return null;
            String id=row.optString("id"), state=row.optString("state");
            long sender=row.optLong("sender"), recipient=row.optLong("recipient");
            SupporterBadge seal=SupporterBadge.parse(0,row.optString("caption"));
            if (!id.matches("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")
                    || !BadgesRepository.validClientUserId(sender) || !BadgesRepository.validClientUserId(recipient)
                    || sender==recipient || owner!=sender && owner!=recipient || seal==null || !SealTransferProof.transferable(seal.kind)
                    || !java.util.Set.of("pending","accepted","declined","cancelled","expired").contains(state)) return null;
            return new Offer(id,state,sender,recipient,seal);
        }
        String status() {
            return switch(state) {
                case "pending" -> tr("Ожидает принятия", "Awaiting acceptance");
                case "accepted" -> tr("Принято", "Accepted");
                case "declined" -> tr("Отклонено", "Declined");
                case "cancelled" -> tr("Отозвано", "Cancelled");
                default -> tr("Истёк срок", "Expired");
            };
        }
    }
}
