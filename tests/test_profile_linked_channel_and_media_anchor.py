from pathlib import Path
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/org/telegram/ui'
CELL = (ROOT / 'Cells/ProfileChannelCell.java').read_text()
PROFILE = (ROOT / 'ProfileActivity.java').read_text()


def test_linked_channel_uses_history_not_message_zero():
    fetch = java_block(CELL, 'public void fetch(long channel_id, int message_id)')
    assert 'if (message_id <= 0)' in fetch
    # Upstream chooses a specific channel post only when a positive id is known.
    specific = java_block(fetch, 'if (message_id > 0) {')
    assert 'TL_channels_getMessages' in specific
    assert 'if (id > 0)' in specific and 'req.id.add(id)' in specific
    assert 'TL_messages_getHistory' in fetch
    assert 'req.peer = MessagesController.getInstance(currentAccount).getInputPeer(-channel_id)' in fetch
    assert 'mid > 0 ORDER BY mid DESC' in fetch
    assert 'if (message_id > 0 && !messages.isEmpty() && messages.get(0).id != message_id)' in fetch
    bind = java_block(CELL, 'private boolean setMessages(')
    assert 'lastMessage.id != message_id' in bind
    assert 'new ArrayList<>(messages)' in bind and 'Collections.sort(sorted,' in bind
    assert 'message instanceof TLRPC.TL_messageEmpty || message.id <= 0' in bind
    assert 'Collections.sort(messages' not in bind and 'messages.removeIf' not in bind
    assert 'setMessages(res.messages);' in fetch
    assert 'done(!setMessages(messages));' in fetch
    linked = java_block(CELL, 'public void fetchChannelMsg(')
    assert 'fetch(chatFull.linked_chat_id, dialog != null ? dialog.top_message : 0)' in linked


def test_preview_shimmer_only_for_active_matching_request_and_recycled_cell_reset():
    bind = PROFILE[PROFILE.index('case VIEW_TYPE_CHANNEL:\n                    long channelId'):PROFILE.index('case VIEW_TYPE_BOT_APP:', PROFILE.index('case VIEW_TYPE_CHANNEL:\n                    long channelId'))]
    assert 'matchingPreview && profileChannelMessageFetcher.loading' in bind
    assert 'profileChannelMessageFetcher.channel_id == channelId' in bind
    # Linked channels may return the dialog's real top id or history (0).
    # Personal channels must still match their requested post, not just the channel.
    assert '(userInfo == null || profileChannelMessageFetcher.message_id == previewId)' in bind
    cell = java_block(CELL, 'public void set(TLRPC.Chat channel, ArrayList<MessageObject> messageObjects, boolean isLoading)')
    assert 'loading = channel != null && isLoading' in cell
    assert 'dialogCell.setDialog(-channel.id, null, null, 0' in cell
    assert 'dialogCell.setDialog(0, null, null, 0' in cell
    assert 'fragment.getCurrentAccount()' in CELL
    assert 'profileChannelMessageFetcher.channel_id != chatInfo.linked_chat_id' in PROFILE


def test_passive_profile_refresh_captures_visible_media_top_and_maps_old_position():
    capture = java_block(PROFILE, 'private void saveScrollPosition()')
    update = java_block(PROFILE, 'private void updateListAnimated(boolean updateOnlineCount, boolean triedInLayout)')
    assert 'scrollToPositionWithOffset' not in capture
    assert 'child.getBottom() <= 0' in capture
    assert 'child.getTop() >= listView.getHeight()' in capture
    assert 'if (childPosition == sharedMediaRow) break;' in capture
    assert 'savedScrollOffset = view.getTop();' in capture
    assert update.index('saveScrollPosition()') < update.index('updateRowsIds()', update.index('saveScrollPosition()'))
    assert update.index('diffResult.convertOldPositionToNew(savedScrollPosition)') < update.index('diffResult.dispatchUpdatesTo(listAdapter)')
    assert 'scrollToPositionWithOffset(savedScrollPosition, savedScrollOffset - listView.getPaddingTop())' in update
    assert 'savedScrollToSharedMedia = false;' in PROFILE
    assert '(actionBar.isSearchFieldVisible() || savedScrollToSharedMedia) && sharedMediaRow >= 0' in PROFILE
    assert 'sharedMediaLayout.getSelectedTab() == SharedMediaLayout.TAB_GROUPUSERS' in PROFILE
