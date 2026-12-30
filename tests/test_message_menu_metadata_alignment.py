"""Special context menu metadata uses the exact action-row columns, not legacy offsets."""
from pathlib import Path
import re

UI = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/org/telegram/ui'


def source(name):
    return (UI / name).read_text()


def test_shared_columns_match_action_rows():
    action = source('ActionBar/ActionBarMenuSubItem.java')
    assert re.search(r'MENU_ICON_INSET_DP\s*=\s*18;', action)
    assert re.search(r'MENU_LABEL_GAP_DP\s*=\s*43;', action)
    assert 'MENU_LABEL_INSET_DP = MENU_ICON_INSET_DP + MENU_LABEL_GAP_DP' in action
    assert 'setPadding(dp(MENU_ICON_INSET_DP), 0, dp(MENU_ICON_INSET_DP), 0)' in action
    assert 'dp(icon != 0 || iconDrawable != null ? MENU_LABEL_GAP_DP : 0)' in action
    for name in ('Components/ReactedHeaderView.java', 'MessageSeenView.java', 'Components/MessagePrivateSeenView.java'):
        row = source(name)
        assert 'createFrameRelatively(24, 24, Gravity.START | Gravity.CENTER_VERTICAL, ActionBarMenuSubItem.MENU_ICON_INSET_DP' in row
        assert 'Gravity.START | Gravity.CENTER_VERTICAL, ActionBarMenuSubItem.MENU_LABEL_INSET_DP' in row
        assert 'Theme.key_actionBarDefaultSubmenuItemIcon, resourcesProvider, PorterDuff.Mode.MULTIPLY' in row


def test_reaction_and_read_avatar_summaries_and_loading_use_trailing_edge():
    for name in ('Components/ReactedHeaderView.java', 'MessageSeenView.java'):
        row = source(name)
        assert 'Gravity.END | Gravity.CENTER_VERTICAL' in row
        assert 'avatarsImageView.commitTransition(false)' in row
        assert 'setAlignMessageMenuColumns(true)' in row
        assert 'new FlickerLoadingView(context, resourcesProvider)' in row
    seen = source('MessageSeenView.java')
    assert 'Math.max(0, getMeasuredWidth() - AndroidUtilities.dp(ActionBarMenuSubItem.MENU_LABEL_INSET_DP) - AndroidUtilities.dp(titleEndInset))' in seen
    loader = source('Components/FlickerLoadingView.java')
    assert 'alignMessageMenuColumns ? ActionBarMenuSubItem.MENU_LABEL_INSET_DP : 40' in loader
    assert 'alignMessageMenuColumns && LocaleController.isRTL' in loader


def test_private_date_width_includes_shifted_columns_without_overflowing_parent():
    row = source('Components/MessagePrivateSeenView.java')
    assert 'dp(ActionBarMenuSubItem.MENU_LABEL_INSET_DP + ActionBarMenuSubItem.MENU_ICON_INSET_DP)' in row
    assert 'Math.min(width, (int) Math.ceil(minWidth))' in row
    assert 'valueLayout.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR)' in row
    assert 'premiumTextView.getPaint().measureText(LocaleController.getString(R.string.PmReadShowWhen))' in row


def test_real_popup_creates_themed_rows():
    chat = source('ChatActivity.java')
    assert 'new ReactedHeaderView(contentView.getContext(), currentAccount, primaryMessage, dialog_id, themeDelegate)' in chat
    assert 'new MessageSeenView(contentView.getContext(), currentAccount, message, currentChat, themeDelegate)' in chat
    for type in ('SEEN', 'PLAYED', 'EDIT', 'FORWARD'):
        assert f'new MessagePrivateSeenView(getContext(), MessagePrivateSeenView.TYPE_{type}' in chat
    for name in ('PollItemMenu.java', 'TodoItemMenu.java'):
        assert 'new MessageSeenView(getContext(), chatActivity.getCurrentAccount(), message, chatActivity.currentChat, resourcesProvider)' in source(name)
