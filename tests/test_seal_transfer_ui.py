"""Gift confirmations and receipts use themed, explicit and ownership-safe actions."""
from pathlib import Path
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
SOURCE = (ROOT / "app/exteraless/badges/SealTransferUi.java").read_text()


def test_gift_dialogs_and_recipient_follow_materialless_sheet():
    assert "AlertDialog" not in SOURCE
    assert "new ExpressiveActionSheet(" in SOURCE
    begin = java_block(SOURCE, "void beginOffer(")
    assert 'tr("Кому подарить?", "Gift to whom?"), true' in begin
    assert "input.setTextColor(colors.text)" in begin
    assert "input.setHintTextColor(colors.secondary)" in begin
    assert "input.setCursorColor(colors.primary)" in begin
    assert "InputFilter.LengthFilter(16)" in begin
    assert "BadgesRepository.validClientUserId(recipient) || recipient == owner" in begin
    assert begin.index("recipient == owner") < begin.index("confirmOffer(seal, recipient)")
    confirm = java_block(SOURCE, "private void confirmOffer(")
    assert "sealCard(sheet, seal" in confirm and "compatibilityNotice()" in confirm
    assert "The offer is valid for 24 hours" in confirm and "you lose ownership" in confirm
    assert "sheet.addConfirmationButtons(" in confirm
    assert "() -> withSession(() -> sendOffer(seal, recipient))" in confirm


def test_inbox_and_acceptance_require_the_explicit_choice():
    inbox = java_block(SOURCE, "void openInbox()")
    assert "rows.length() > 50" in inbox and "Offer.parse(rows.optJSONObject(i), owner)" in inbox
    assert "(offer.recipient == owner ? incoming : outgoing).add(offer)" in inbox
    assert "addOffers(sheet, incoming, true)" in inbox and "addOffers(sheet, outgoing, false)" in inbox
    cards = java_block(SOURCE, "private void addOffers(")
    assert 'tr("Входящие", "Incoming")' in cards and 'tr("Исходящие", "Outgoing")' in cards
    assert "subject(offer)" in cards and "offer.status()" in cards and "() -> showOffer(offer)" in cards
    card = java_block(SOURCE, "private void sealCard(")
    assert "SupporterSealDrawable.artwork(context, seal.kind)" in card
    assert "seal.label()" in card and "seal.since.format" in card
    assert "sheet.isDismissed() || !active()" in card
    details = java_block(SOURCE, "private void showOffer(")
    assert 'if (!"pending".equals(offer.state))' in details
    assert 'addCenteredChoice(tr("Принять", "Accept"), true, false' in details
    assert 'if (active() && ready()) decide("accept", offer)' in details
    assert 'addDestructiveChoice(tr("Отклонить", "Decline"), () -> decide("decline", offer))' in details
    assert '() -> decide("cancel", offer)' in details
    assert "sender loses ownership" in details and "compatibilityNotice()" in details


def test_receipt_only_after_verified_ownership_and_view_rechecks_it():
    decide = java_block(SOURCE, "private void decide(")
    assert 'if (!"accepted".equals(updated.state))' in decide
    assert 'SealTransferLedger.verify(data.optJSONObject("proof")' in decide
    assert "if (ok && updated.seal.equals(BadgesRepository.INSTANCE.collectibleOf(owner, updated.seal.kind.displayId)))" in decide
    assert decide.index("SealTransferLedger.verify(") < decide.index("received(updated.seal)")
    assert "SealTransferLedger.refresh(true)" in decide
    receipt = java_block(SOURCE, "private void received(")
    assert 'tr("Рассмотреть", "View seal")' in receipt
    assert "!active() || !ready() || !seal.equals(BadgesRepository.INSTANCE.collectibleOf(owner, seal.kind.displayId))" in receipt
    assert receipt.index("!seal.equals(") < receipt.index("SupporterSheet.showOwned(fragment, seal.kind.displayId)")
