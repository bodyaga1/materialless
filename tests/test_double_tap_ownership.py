import re
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path
from java_source import java_block

SOURCE = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/org/telegram/ui/ChatActivity.java'

@unittest.skipUnless(shutil.which('java'), 'Java required')
class DoubleTapOwnershipTest(unittest.TestCase):
    def test_own_channel_posts_use_outgoing_action_on_both_paths(self):
        source = SOURCE.read_text(encoding='utf-8')
        signature = 'private static int getDoubleTapAction(MessageObject'
        helper = java_block(source, signature) if signature in source else ''
        has = re.search(r'var doubleTapAction = [^;]+;', java_block(source, 'public boolean hasDoubleTap(')).group()
        act = re.search(r'var doubleTapAction = [^;]+;', java_block(source, 'public void onDoubleTap(')).group()
        harness = '''
class DoubleTapOwnershipTest {
    static class NaConfig {
        static final NaConfig INSTANCE = new NaConfig();
        static class Item {
            final int action;
            Item(int action) {this.action = action;}
            int Int() {return action;}
        }
        Item getDoubleTapAction() {return new Item(1);}
        Item getDoubleTapActionOut() {return new Item(2);}
    }
    static class Message {
        final boolean out, post;
        Message(boolean out, boolean post) {this.out = out; this.post = post;}
    }
    static class MessageObject {
        final Message messageOwner;
        final boolean owner;
        MessageObject(boolean owner, Message message) {
            this.owner = owner;
            messageOwner = message;
        }
        boolean isOutOwner() {return owner;}
    }
    // HELPER
    static int availability(MessageObject message) {
        // AVAILABILITY
        return doubleTapAction;
    }
    static int execution(MessageObject messageObject) {
        // EXECUTION
        return doubleTapAction;
    }
    static void expect(MessageObject message, int action, String name) {
        assert availability(message) == action : "Availability: " + name;
        assert execution(message) == action : "Execution: " + name;
    }
    public static void main(String[] args) {
        expect(new MessageObject(true, new Message(true, false)), 2, "outgoing message");
        expect(new MessageObject(false, new Message(false, false)), 1, "incoming message");
        expect(new MessageObject(false, new Message(true, true)), 2, "own channel post");
        expect(new MessageObject(false, new Message(false, true)), 1, "other channel post");
        expect(new MessageObject(false, new Message(true, false)), 1, "non-owner non-post");
        expect(new MessageObject(false, null), 1, "no underlying message");
    }
}
'''.replace('// HELPER', helper).replace('// AVAILABILITY', has).replace('// EXECUTION', act)
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / 'DoubleTapOwnershipTest.java'
            path.write_text(harness, encoding='utf-8')
            subprocess.run(['java', '-ea', str(path)], check=True)
