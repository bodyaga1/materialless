"""Behavioral probes for the swipe wheel and its native ChatActivity entry point."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

SRC = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'


def test_swipe_action_route_preserves_stock_and_revalidates_rights():
    src = (SRC / 'org/telegram/ui/ChatActivity.java').read_text()
    touch = java_block(src, 'private void processTouchEvent(MotionEvent e)')
    dispatch = java_block(src, 'private void performMessageSwipeAction(')
    availability = java_block(src, 'private boolean canUseMessageSwipeAction(')
    repeat = java_block(src, 'private void confirmSwipeRepeat(')
    assert 'isTopicsSidebarEnabled() && slidingView == null && processTopicsPanelSwipe(e)' in touch
    assert 'view instanceof ChatActionCell' in touch and 'canSwipeGramTransferReply' in touch
    assert '!configured.isEmpty()' in touch
    assert 'else if (!canSwipeReply(message))' in touch
    assert 'e.getPointerCount() != 1' in touch and 'cancelMessageSwipeActions()' in touch
    assert 'messageSwipeGroup.messages.equals(messageSwipeGroupMembers)' in touch
    assert 'e.getActionMasked() == MotionEvent.ACTION_UP' in touch
    assert 'messageSwipeActions.selected(e.getX() - startedTrackingX)' in touch
    assert 'performSlidingReply(message)' in touch
    # Candidate capture is cheap: rights and reaction resolution happen only after a horizontal claim.
    assert touch.index('maybeStartTrackingSlidingView && !startedTrackingSlidingView && dx <=') < touch.index('canUseMessageSwipeAction(action, cell,')
    assert 'cell.getMessageObject() != message' in dispatch
    assert '!canUseMessageSwipeActions(message)' in dispatch
    assert '!MessageSwipeAction.enabled().contains(action)' in dispatch
    assert 'selectedObject =' not in availability and 'selectedObjectGroup =' not in availability
    assert 'case DELETE -> processSelectedOption(OPTION_DELETE)' in dispatch
    assert 'createDeleteMessagesAlert(selectedObject, selectedObjectGroup, true)' in src
    assert 'confirmSwipeRepeat(message)' in dispatch
    assert 'messagesDict[0].get(messageId) != message' in repeat and 'getClientUserId() != owner' in repeat
    assert repeat.index('setPositiveButton') < repeat.index('forwardMessages(single,')
    # Preserve the existing double-tap route, including incoming and outgoing config.
    assert 'private static int getDoubleTapAction(MessageObject message)' in src
    assert 'getDoubleTapActionOut().Int()' in src


@pytest.mark.skipif(not shutil.which('java'), reason='JDK required')
def test_vertical_steps_bounds_wrap_reverse_cancel_and_rearm(tmp_path):
    helper = (SRC / 'app/exteraless/chats/MessageSwipeActionsHelper.java').read_text()
    selection = java_block(helper, 'static final class Selection {')
    probe = tmp_path / 'SwipeGestureProbe.java'
    probe.write_text('''
    class SwipeGestureProbe {
    ''' + selection + '''
        static void check(boolean yes) { if (!yes) throw new AssertionError(); }
        static Selection wheel(int count, boolean loop, boolean reverse, int direction) {
            Selection s = new Selection(); s.start(count, loop, reverse, direction, 50, 44, 36); return s;
        }
        public static void main(String[] args) {
            Selection s=wheel(3,false,false,1);
            check(!s.update(-49,100,100) && !s.canCommit(-49));
            check(s.update(-50,100,100)); check(s.index()==0 && s.canCommit(-50));
            check(!s.update(-75,75,115)); // horizontal continuation is not a step
            check(!s.update(-75,75,143)); check(s.index()==0);
            check(s.update(-75,75,144)); check(s.index()==1);
            check(s.update(-75,75,180)); check(s.index()==2);
            check(!s.update(-75,75,216)); check(s.index()==2);
            check(s.update(-75,75,180)); check(s.index()==1);
            check(!s.canCommit(-40)); // final UP moved back even without a MOVE callback
            check(!s.update(-40,120,180)); check(s.index()==0 && !s.canCommit(-75));
            check(s.update(-50,100,200)); check(s.index()==0 && s.canCommit(-50));
            s.start(0,true,false,1,50,44,36); // cancelled / reused
            check(!s.update(-80,100,300)); check(!s.canCommit(-80));

            s=wheel(3,true,false,1);
            s.update(-60,100,100); s.update(-60,100,144); s.update(-60,100,180);
            check(s.update(-60,100,216)); check(s.index()==0);
            check(s.update(-60,100,180)); check(s.index()==2);
            for (int i=0;i<1000;i++) s.update(-60,100,180+36*(i+1));
            check(Math.abs(s.slot)<=s.count*64 && s.index()>=0 && s.index()<3);

            s=wheel(3,false,true,1);
            s.update(-50,100,160); check(s.update(-50,100,116)); check(s.index()==1);
            check(s.update(-50,100,80)); check(s.index()==2);
            s=wheel(3,false,false,-1);
            s.update(-50,100,160); check(s.update(-50,100,116)); check(s.index()==1);

            s=wheel(1,true,true,1);
            check(s.update(-60,100,100));
            check(!s.update(-60,100,600)); check(s.index()==0 && s.canCommit(-60));
            s=wheel(9,false,true,1);
            s.bounds(0,200); // cramped viewport, finger at its extreme edge
            s.update(-60,100,190);
            float destination=190+s.visualDirection()*(s.first+7*s.step);
            check(destination>=0 && destination<=200);
            s.update(-60,100,destination+s.visualDirection()*.05f);
            check(s.index()==8); // all actions remain reachable in one gesture
        }
    }
    ''')
    subprocess.run([shutil.which('java'), str(probe)], check=True, timeout=30)


@pytest.mark.skipif(not shutil.which('java'), reason='JDK required')
def test_protected_group_forward_copy_translation_gate(tmp_path):
    src = (SRC / 'org/telegram/ui/ChatActivity.java').read_text()
    methods = '\n'.join(java_block(src, name) for name in (
        'private boolean swipeContentProtected(', 'private boolean swipeGroupProtected(',
        'private boolean canSwipeForward(', 'private boolean canSwipeForwardItem('))
    probe = tmp_path / 'SwipeProtectionProbe.java'
    probe.write_text('''
    import java.util.*;
    class SwipeProtectionProbe {
        static class UserObject {
            static final long VERIFY=999;
            static boolean isUserSelf(Object user) { return false; }
        }
        static class Owner { boolean noforwards; }
        static class MessageObject {
            static final int TYPE_PAID_MEDIA=21,TYPE_STORY_MENTION=22,TYPE_GIFT_STARS=23;
            int type,currentAccount;
            long dialog=123;
            Owner messageOwner=new Owner();
            boolean paid,deleted,secret,secretMedia,ephemeral,voiceOnce,roundOnce,expired,blur,forward=true;
            long getDialogId(){return dialog;}
            boolean isPaidSuggestedPostProtected(){return paid;}
            boolean isAyuDeleted(){return deleted;}
            boolean isSecret(){return secret;}
            boolean isSecretMedia(){return secretMedia;}
            boolean isEphemeral(){return ephemeral;}
            boolean isVoiceOnce(){return voiceOnce;}
            boolean isRoundOnce(){return roundOnce;}
            boolean isExpiredStory(){return expired;}
            boolean needDrawBluredPreview(){return blur;}
            boolean canForwardMessage(){return forward;}
            static class GroupedMessages {List<MessageObject> messages=new ArrayList<>();}
        }
        boolean protectedPeer;
        Object currentUser=new Object(), userInfo=new Object(), currentChat;
        int currentAccount=0;
        long dialog_id=123;
        boolean isPeerNoForwards(){return protectedPeer;}
        long getDialogId(){return dialog_id;}
    ''' + methods + '''
        static void check(boolean yes){if(!yes)throw new AssertionError();}
        public static void main(String[] args) {
            SwipeProtectionProbe p=new SwipeProtectionProbe();
            MessageObject a=new MessageObject(), b=new MessageObject();
            MessageObject.GroupedMessages g=new MessageObject.GroupedMessages();
            g.messages.add(a);g.messages.add(b);
            check(p.canSwipeForward(a,g));
            p.protectedPeer=true;check(!p.canSwipeForward(a,g));p.protectedPeer=false;
            b.messageOwner.noforwards=true;check(p.swipeGroupProtected(a,g));b.messageOwner.noforwards=false;
            b.type=MessageObject.TYPE_PAID_MEDIA;check(!p.canSwipeForward(a,g));b.type=0;
            b.voiceOnce=true;check(p.swipeGroupProtected(a,g));b.voiceOnce=false;
            b.ephemeral=true;check(p.swipeGroupProtected(a,g));b.ephemeral=false;
            b.secretMedia=true;check(p.swipeGroupProtected(a,g));b.secretMedia=false;
            b.currentAccount=1;check(p.swipeGroupProtected(a,g));b.currentAccount=0;
            b.dialog=456;check(p.swipeGroupProtected(a,g));b.dialog=123;
            a.dialog=456;check(p.swipeGroupProtected(a,null));a.dialog=123;
            p.userInfo=null;check(p.swipeGroupProtected(a,g));p.userInfo=new Object();
            b.forward=false;check(!p.canSwipeForward(a,g));b.forward=true;
            b.expired=true;check(!p.canSwipeForward(a,g));b.expired=false;
            check(p.canSwipeForward(a,g));
        }
    }
    ''')
    subprocess.run([shutil.which('java'), str(probe)], check=True, timeout=30)
