from pathlib import Path
from java_source import java_block
ROOT=Path(__file__).resolve().parents[1]/'TMessagesProj/src/main/java/org/telegram/ui'


def test_story_entry_uses_only_voice_without_mutating_chat_preference():
    peer=(ROOT/'Stories/PeerStoriesView.java').read_text()
    composer=(ROOT/'Components/ChatActivityEnterView.java').read_text()
    assert 'chatActivityEnterView.isStories = true;' in peer
    assert 'chatActivityEnterView.setDialogId(dialogId, currentAccount);' in peer
    set_dialog=java_block(composer,'public void setDialogId(')
    assert 'checkRoundVideo();' in set_dialog
    check=java_block(composer,'public void checkRoundVideo()')
    story=java_block(check,'if (isStories)')
    assert 'hasRecordVideo = false;' in story and 'setRecordVideoButtonVisible(false, false);' in story and 'return;' in story
    assert check.index('if (isStories)') < check.index('if (hasRecordVideo)') < check.index('preferences.getBoolean(isChannel ? "currentModeVideoChannel" : "currentModeVideo", isChannel)')
    mode=java_block(composer,'private void setRecordVideoButtonVisible(')
    assert 'isInVideoMode = !isStories && visible;' in mode
    assert 'if (animated && !isStories)' in mode
    assert 'putBoolean(isChannel ? "currentModeVideoChannel" : "currentModeVideo", visible)' in mode
    assert 'if (hasRecordVideo) {\n                        calledRecordRunnable = false;' in composer
    assert 'AndroidUtilities.runOnUIThread(recordAudioVideoRunnable, 150);\n                    } else {\n                        recordAudioVideoRunnable.run();' in composer
    assert 'isStories && DialogObject.isChatDialog(dialog_id)' in composer
    assert 'parentActivity.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 3);' in composer
    assert 'MediaController.getInstance().startRecording(currentAccount, dialog_id, replyingMessageObject, getThreadMessage(), storyItem, recordingGuid' in composer
