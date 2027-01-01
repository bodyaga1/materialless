"""Exercise Telegram's notification queue and Kotlin state with local, in-memory recipients."""
import os
import re
import sqlite3
import subprocess
from pathlib import Path

import pytest

from java_source import java_block
from kotlin_harness import kotlin_toolchain

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'TMessagesProj/src/main/java'


def between(text, start, end):
    i = text.index(start)
    return text[i:text.index(end, i)]


@pytest.fixture(scope='module')
def notifications(tmp_path_factory):
    _, jars, stdlib = kotlin_toolchain()
    out = tmp_path_factory.mktemp('notifications')
    controller = (JAVA / 'org/telegram/messenger/NotificationsController.java').read_text('utf-8')
    helper = (JAVA / 'app/exteraless/notifications/NotificationsHelper.kt').read_text('utf-8')
    kotlin = (ROOT / 'tests/android/NotificationState.kt').read_text('utf-8')
    src = out / 'NotificationState.kt'
    src.write_text(kotlin.replace('// HELPER', helper[helper.index('object NotificationsHelper'):]), 'utf-8')
    classpath = os.pathsep.join(map(str, [out, stdlib]))
    subprocess.run(['java', '-cp', os.pathsep.join(map(str, jars)), 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
                    '-no-stdlib', '-no-reflect', '-classpath', classpath, '-d', out, src], check=True)

    harness = (ROOT / 'tests/android/SystemNotificationTest.java').read_text('utf-8')
    snippets = {
        'KEYS': between(controller, '    public static String getSharedPrefKey(', '    public void muteUntil('),
        'CLEANUP': between(controller, '    public void cleanup() {', '            setBadge(getTotalAllUnreadCount());') + '        });\n    }',
        'DISMISS': java_block(controller, 'private void dismissNotification()'),
        'LOAD': java_block(controller, 'public void didReceivedNotification('),
        'STORIES': between(controller, '    public void processDeleteStory(', '    public void processIgnoreStories()'),
        'IGNORE': java_block(controller, 'public void processIgnoreStories(long dialogId)'),
        'EXPIRY': between(controller, '    public static class StoryNotification', '    private String getTitle('),
        'DIALOG_KEY': java_block(controller, 'private static class DialogKey'),
        'IDS': between(controller, '            Integer internalId =', '            int maxDate = 0;'),
        'SAVE_ID': next(line for line in controller.splitlines() if 'wearNotificationsIds.put(' in line),
        'SIGNATURE': controller[controller.index('            signatures.put(internalId, NotificationsHelper.computeNotificationSignature('):
                                controller.index(';', controller.index('            signatures.put(internalId, NotificationsHelper.computeNotificationSignature(')) + 1],
        'FLAGS': between(controller, '            boolean isReactionPush = lastMessageObject', '            DialogNotificationSettings s ='),
        'SUMMARY_FLAGS': between(controller, '            int notifyOverride = getNotifyOverride(preferences, override_dialog_id, topicId);', '            String name;'),
        'TYPE': java_block(controller, 'public boolean isGlobalNotificationsEnabled(long dialogId, Boolean'),
        'BADGES': java_block(controller, 'private int getTotalAllUnreadCount()'),
        'TYPES': between(controller, '    public final static int TYPE_GROUP =', '    public void updateServerNotificationsSettings(int type)'),
        'CHECK_STORIES': between(controller, '        final int count = Math.min(3, storyPushMessages.size());', '            TLRPC.User user1 ='),
    }
    for marker, code in snippets.items():
        harness = harness.replace('// ' + marker + '\n', code + '\n')
    java = out / 'SystemNotificationTest.java'
    java.write_text(harness, 'utf-8')
    subprocess.run(['javac', '-encoding', 'UTF-8', '-cp', classpath, '-d', out, java], check=True)
    return classpath


@pytest.mark.parametrize('scenario', [
    'topic-keys', 'dialog-keys', 'reaction-child', 'reaction-summary', 'voice-retry', 'logout',
    'story-key', 'story-reuse', 'story-read', 'story-read-live', 'story-delete-live', 'story-delete',
    'story-ignore', 'story-expiry', 'story-count', 'badge-messages', 'badge-dialogs', 'restart', 'signature', 'rendered-signature',
])
def test_notification_delivery(notifications, scenario):
    subprocess.run(['java', '-ea', '-cp', notifications, 'SystemNotificationTest', scenario], check=True)


def test_story_push_round_trip():
    source = (JAVA / 'org/telegram/messenger/MessagesStorage.java').read_text('utf-8')
    create, put, load = [re.search('"(' + prefix + '[^"]*)"', source)[1] for prefix in
                         ('CREATE TABLE story_pushes ', 'REPLACE INTO story_pushes ', 'SELECT uid, sid, date, expire_date, localName, flags FROM story_pushes')]
    with sqlite3.connect(':memory:') as db:
        db.execute(create)
        db.execute(put, (12, 3, 1700000000000, 'Name', 1, 1700001000000))
        db.execute(put, (12, 3, 1700000000001, 'Name', 0, 1700001000001))
        assert db.execute(load).fetchall() == [(12, 3, 1700000000001, 1700001000001, 'Name', 0)]
