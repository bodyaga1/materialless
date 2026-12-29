package app.exteraless.badges;

import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.FrameLayout;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import app.exteraless.premium.SharedLocalPremium;

import java.util.ArrayList;
import java.util.UUID;

import static app.exteraless.appearance.FloatingDockConfig.tr;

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

    private AlertDialog.Builder dialog(String title) {
        return new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider()).setTitle(title);
    }

    private void message(String title, String info) {
        if (active()) fragment.showDialog(dialog(title).setMessage(info).setPositiveButton("OK", null).create());
    }

    private boolean ready() {
        if (BadgesRepository.INSTANCE.transferOwnershipReady()) return true;
        SealTransferLedger.refresh(true);
        message(tr("Проверка владения", "Checking ownership"), tr("Не удалось подтвердить актуальное владение печатями. Повтори попытку после обновления. Выбор в профиле сохранён.",
                "Current seal ownership could not be verified. Try again after refreshing. Your profile choices are preserved."));
        return false;
    }

    private static String label(SupporterBadge seal) {
        return SupporterSheet.kindName(seal.kind) + " " + seal.label();
    }

    private static String compatibilityNotice() {
        return tr("Для получения нужна новая версия materialless. Старые версии могут показывать прежнего владельца. После принятия номер печати и ID текущего владельца будут видны в materialless.",
                "The recipient needs a new version of materialless to accept. Older versions can show the previous owner. After acceptance, the seal number and current owner ID will be visible in materialless.");
    }

    private void withSession(Runnable action) {
        if (!active() || busy) return;
        int account = fragment.getCurrentAccount();
        if (SharedLocalPremium.hasGiftSession(account)) {
            action.run();
            return;
        }
        fragment.showDialog(dialog(tr("Подключить подарки печатей", "Connect seal gifts"))
                .setMessage(tr("materialless подтвердит этот аккаунт через служебного бота. Предложения видны только отправителю и получателю до принятия.",
                        "materialless verifies this account through its service bot. Offers are private to the sender and recipient until acceptance."))
                .setPositiveButton(tr("Подключить", "Connect"), (d,w) -> {
                    if (!active() || busy || fragment.getCurrentAccount() != account) return;
                    busy = true;
                    SharedLocalPremium.linkForGifts(account, ok -> {
                        busy = false;
                        if (!active() || fragment.getCurrentAccount() != account) return;
                        if (ok) action.run(); else failure("unauthorized");
                    });
                }).setNegativeButton(tr("Отмена", "Cancel"), null).create());
    }

    void beginOffer(SupporterBadge seal) {
        if (!active() || busy || seal == null || !SealTransferProof.transferable(seal.kind) || !ready()
                || !seal.equals(BadgesRepository.INSTANCE.collectibleOf(owner, seal.kind.displayId))) return;
        EditText input = new EditText(fragment.getParentActivity());
        input.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, fragment.getResourceProvider()));
        input.setHint(tr("Telegram ID получателя", "Recipient Telegram ID"));
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setSingleLine(true);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(16)});
        FrameLayout holder = new FrameLayout(fragment.getParentActivity());
        holder.addView(input, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                Gravity.CENTER, 24, 0, 24, 0));
        fragment.showDialog(dialog(tr("Кому подарить?", "Gift to whom?"))
                .setMessage(tr("Введи точный числовой Telegram ID другого пользователя, который уже подключил коллекцию materialless.",
                        "Enter the exact numeric Telegram ID of another user who has linked their materialless collection."))
                .setView(holder)
                .setPositiveButton(tr("Далее", "Next"), (d,w) -> {
                    if (!active()) return;
                    long recipient;
                    try { recipient = Long.parseLong(input.getText().toString().trim()); }
                    catch (NumberFormatException ignored) { failure("bad_recipient_or_seal"); return; }
                    if (!BadgesRepository.validClientUserId(recipient) || recipient == owner) {
                        failure("bad_recipient_or_seal"); return;
                    }
                    confirmOffer(seal, recipient);
                }).setNegativeButton(tr("Отмена", "Cancel"), null).create());
    }

    private void confirmOffer(SupporterBadge seal, long recipient) {
        if (!active()) return;
        fragment.showDialog(dialog(tr("Подарить ", "Gift ") + label(seal))
                .setMessage(tr("Получатель: Telegram ID ", "Recipient: Telegram ID ") + recipient + "\n\n"
                        + tr("Это не копия. Печать останется у тебя до принятия предложения. После принятия она перейдёт получателю с прежним номером и датой; ты потеряешь владение. Предложение действует 24 часа.",
                            "This is not a copy. The seal remains yours until the offer is accepted. On acceptance it moves to the recipient with its original number and date; you lose ownership. The offer is valid for 24 hours.")
                        + "\n\n" + compatibilityNotice())
                .setPositiveButton(tr("Предложить подарок", "Send offer"), (d,w) ->
                        withSession(() -> sendOffer(seal, recipient)))
                .setNegativeButton(tr("Отмена", "Cancel"), null).create());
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
                message(tr("Предложение создано", "Offer created"), tr("Печать останется у тебя до принятия. Получатель увидит предложение в разделе подарков коллекции.",
                        "The seal remains yours until accepted. The recipient can find the offer in collection gifts."));
            });
        } catch (Exception ignored) { failure("bad_request"); }
    }

    void openInbox() {
        withSession(() -> request("inbox", null, (data,error) -> {
            JSONArray rows = data == null ? null : data.optJSONArray("offers");
            if (rows == null || rows.length() > 50) { failure(error); return; }
            ArrayList<Offer> offers = new ArrayList<>();
            ArrayList<CharSequence> labels = new ArrayList<>();
            for (int i = 0; i < rows.length(); i++) {
                Offer offer = Offer.parse(rows.optJSONObject(i), owner);
                if (offer == null) continue;
                offers.add(offer);
                labels.add(label(offer.seal) + "\n" + (offer.recipient == owner ? tr("От ", "From ") + offer.sender
                        : tr("Для ", "To ") + offer.recipient) + " · " + offer.status());
            }
            if (offers.isEmpty()) {
                message(tr("Подарки печатей", "Seal gifts"), tr("Нет входящих или исходящих предложений.", "No incoming or outgoing offers."));
                return;
            }
            fragment.showDialog(dialog(tr("Подарки печатей", "Seal gifts"))
                    .setItems(labels.toArray(new CharSequence[0]), (d,i) -> {
                        if (i >= 0 && i < offers.size()) showOffer(offers.get(i));
                    }).setNegativeButton(tr("Закрыть", "Close"), null).create());
        }));
    }

    private void showOffer(Offer offer) {
        if (!active()) return;
        boolean incoming = offer.recipient == owner;
        String subject = (incoming ? tr("От Telegram ID ", "From Telegram ID ") + offer.sender
                : tr("Для Telegram ID ", "To Telegram ID ") + offer.recipient);
        AlertDialog.Builder builder = dialog(label(offer.seal)).setMessage(subject + "\n" + offer.status());
        if (!"pending".equals(offer.state)) {
            fragment.showDialog(builder.setPositiveButton("OK", null).create());
            return;
        }
        if (incoming) {
            builder.setMessage(subject + "\n\n" + tr("Принять оригинальную печать с её номером и датой? После принятия отправитель потеряет владение. Если у тебя уже есть печать этого вида, передача не завершится.",
                    "Accept the original seal with its number and date? On acceptance the sender loses ownership. If you already own this kind of seal, the transfer will not complete.")
                    + "\n\n" + compatibilityNotice());
            builder.setPositiveButton(tr("Принять", "Accept"), (d,w) -> {
                if (ready()) decide("accept", offer);
            });
            builder.setNeutralButton(tr("Отклонить", "Decline"), (d,w) -> decide("decline", offer));
        } else {
            builder.setPositiveButton(tr("Отозвать предложение", "Cancel offer"), (d,w) -> decide("cancel", offer));
        }
        fragment.showDialog(builder.setNegativeButton(tr("Закрыть", "Close"), null).create());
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
                    message(tr("Подарок", "Gift"), updated.status()); return;
                }
                if (!"accepted".equals(updated.state)) { failure(error); return; }
                // The authenticated response is NOT ownership. Verify the
                // independently signed complete ledger and original catalogue.
                busy = true;
                SealTransferLedger.verify(data.optJSONObject("proof"), ok -> {
                    busy = false;
                    if (!active()) return;
                    if (ok && updated.seal.equals(BadgesRepository.INSTANCE.collectibleOf(owner, updated.seal.kind.displayId))) {
                        message(tr("Печать получена!", "Seal received!"), label(updated.seal) + "\n" +
                                tr("Передача подтверждена. Печать появилась в коллекции.", "The transfer is verified. The seal is now in your collection."));
                    } else {
                        SealTransferLedger.refresh(true);
                        message(tr("Проверяем передачу", "Verifying transfer"), tr("Принятие записано. Печать появится только после подтверждения актуального владения.",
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
