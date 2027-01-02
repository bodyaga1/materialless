"""Late UserFull data expands the material profile using one measured header height."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'
PROFILE = (ROOT / 'org/telegram/ui/ProfileActivity.java').read_text()
EXPRESSIVE = (ROOT / 'app/exteraless/settingslist/ExpressiveProfile.java').read_text()


def test_late_music_and_call_bind_to_real_profile_and_keep_anchor():
    rows = java_block(PROFILE, 'public void updateRowsIds()')
    assert rows.index('final int previousHeaderPillHeight = getHeaderPillHeight()') < rows.index('hasMusic = false')
    assert rows.index('animateMaterialPillHeight(previousHeaderPillHeight)') < rows.index('musicView.setVisibility(hasMusic')
    update = java_block(PROFILE, 'private void updateListAnimated(boolean updateOnlineCount, boolean triedInLayout)')
    assert 'if (keepHeaderAnchor && headerFullyOpen) savedScrollOffset = getHeaderExtraHeight()' in update
    assert 'layoutManager.scrollToPositionWithOffset(savedScrollPosition, savedScrollOffset - listView.getPaddingTop())' in update
    assert 'Math.abs(top - laidOutHeaderExtraHeight) <= 1' in PROFILE
    assert 'layoutManager.scrollToPositionWithOffset(0, getHeaderExtraHeight() - paddingTop)' in PROFILE
    assert 'materialPillHeight = height;' in PROFILE
    assert 'if (fragmentView != null) fragmentView.requestLayout();' in java_block(PROFILE, 'private void animateMaterialPillHeight(')
    bind = java_block(PROFILE, 'private void bindExpressiveActions()')
    assert 'final boolean animateActions = canAnimateLateProfileHeader();' in bind
    expressive = java_block(EXPRESSIVE, 'public boolean bind(int mask, boolean notifications, boolean inCall, boolean animateActions)')
    assert expressive.index('if (animateActions && actions != -1 && mask != actions) beginActionReflow();') < expressive.index('syncPrimaryActions();')
    assert 'primary.removeAllViews()' not in EXPRESSIVE
    transition = java_block(EXPRESSIVE, 'private void beginActionReflow()')
    assert 'TransitionManager.endTransitions(primary)' not in transition
    action = java_block(EXPRESSIVE, 'private LinearLayout bindActionButton(')
    assert 'button.setTransitionName(name)' in action and 'name = actionTransitionName(key)' in action
    assert 'new ChangeBounds()).addTransition(new Fade(Fade.IN))' in transition
    assert 'ORDERING_SEQUENTIAL' in transition and 'MaterialMotion.ENTER / 2' in transition
    opening = java_block(PROFILE[PROFILE.index('public float getInternalVisibility()'):], 'public void onTransitionAnimationEnd(boolean isOpen, boolean backward)')
    assert 'final boolean openMaterialHero' in opening
    assert '!(openCommonChats && profileCommonGroupsCount() > 0)' in opening
    assert 'savedScrollOffset = getHeaderExtraHeight()' in opening
    assert 'if (!openMaterialHero) checkListViewScroll()' in opening
    title = java_block(PROFILE, 'private void needLayoutText(float diff, int startWidth, boolean invalidate)')
    assert '(invalidate || materialColumn) && layoutParams.width != prevWidth' in title
    assert 'Math.min(nameWidth, params.width)' in PROFILE
    assert 'userInfo != null && userInfo.phone_calls_available' in PROFILE # never predict availability
    assert 'hasSavedMusic && !hasMusic' in rows # don't hide real music to stabilize geometry
    assert 'updateListAnimated(false);' in PROFILE[PROFILE.index('} else if (id == NotificationCenter.profileMusicUpdated)'):PROFILE.index('} else if (id == NotificationCenter.updatedChatRanks)')]


@pytest.mark.skipif(not shutil.which('java'), reason='JDK required')
def test_actual_header_animator_reverse_duplicate_and_no_motion_paths(tmp_path):
    methods = '\n'.join(java_block(PROFILE, marker) for marker in (
        'private int getActionRowSpace()', 'private int getActionsExtraHeight(boolean withPills)',
        'private int getHeaderPillHeight()', 'private boolean canAnimateLateProfileHeader()',
        'private void cancelMaterialPillHeightAnimation()', 'private void animateMaterialPillHeight(',
    ))
    probe = tmp_path / 'HeaderHeightProbe.java'
    probe.write_text('''import java.util.function.Consumer;
class HeaderHeightProbe {
    static int dp(int d){return d*3;}
    static class Animator {}
    static class AnimatorListenerAdapter {public void onAnimationEnd(Animator a){}}
    static class ValueAnimator extends Animator {
        final int from,to; int value; Consumer<ValueAnimator> update; AnimatorListenerAdapter listener;
        ValueAnimator(int a,int b){from=a;to=b;value=a;}
        static ValueAnimator ofInt(int a,int b){return new ValueAnimator(a,b);}
        void setDuration(int i){} void setInterpolator(Object i){}
        void addUpdateListener(Consumer<ValueAnimator> l){update=l;}
        void addListener(AnimatorListenerAdapter l){listener=l;}
        void start(){update.accept(this);} int getAnimatedValue(){return value;}
        void tick(int v){value=v;update.accept(this);} void cancel(){listener.onAnimationEnd(this);}
        void finish(){tick(to);listener.onAnimationEnd(this);}
    }
    static class MaterialMotion {
        static final int ENTER=240; static final Object ROUTE_EASING=new Object(); static boolean on=true;
        static boolean enabled(){return on;} static int duration(int d){return d;} static Object easing(Object o){return o;}
    }
    static class View {int top; int requests; int getTop(){return top;} void requestLayout(){requests++;}}
    static class RecyclerView {
        static final int SCROLL_STATE_IDLE=0; int state; boolean attached=true;
        boolean isLaidOut(){return true;} boolean isAttachedToWindow(){return attached;} int getScrollState(){return state;}
    }
    static class LayoutManager {View row; View findViewByPosition(int p){return row;}}
    Object expressiveProfile=new Object(), imageUpdater;
    int userId=101,laidOutHeaderExtraHeight=dp(266), materialPillHeight=-1,materialPillTargetHeight;
    ValueAnimator materialPillHeightAnimator;
    boolean myProfile,hasMusic,hasBalance,hasSealPill,isFinished,openAnimationInProgress,
        transitionAnimationInProress,isPulledDown,searchMode,savedScrollToSharedMedia,paused;
    boolean fragmentOpened=true; boolean isPaused(){return paused;}
    View fragmentView=new View(); RecyclerView listView=new RecyclerView(); LayoutManager layoutManager=new LayoutManager();
    HeaderHeightProbe(){layoutManager.row=new View();layoutManager.row.top=laidOutHeaderExtraHeight;}
    ''' + methods + '''
    static void ck(boolean b){if(!b)throw new AssertionError();}
    void arrival(boolean music){int old=getHeaderPillHeight();hasMusic=music;animateMaterialPillHeight(old);}
    public static void main(String[] args) {
        HeaderHeightProbe h=new HeaderHeightProbe();
        int action=h.getActionsExtraHeight(true);
        h.arrival(true);ValueAnimator a=h.materialPillHeightAnimator;
        ck(a!=null && h.getActionsExtraHeight(true)==action);
        for(int i=1;i<=12;i++){
            a.tick(dp(4*i));ck(h.getActionsExtraHeight(true)==action+dp(4*i));
            // Same music notification from a second source must not restart the transition.
            h.arrival(true);ck(h.materialPillHeightAnimator==a);
        }
        a.finish();ck(h.materialPillHeightAnimator==null && h.getHeaderPillHeight()==dp(48));
        h.arrival(false);ValueAnimator b=h.materialPillHeightAnimator;ck(b.from==dp(48)&&b.to==0);
        b.tick(dp(20));h.arrival(true);ValueAnimator c=h.materialPillHeightAnimator;ck(c!=b&&c.from==dp(20));
        b.tick(0);ck(h.getHeaderPillHeight()==dp(20)); // canceled old update can't steal the reserve
        c.finish();ck(h.getHeaderPillHeight()==dp(48));
        MaterialMotion.on=false;h.arrival(false);ck(h.materialPillHeightAnimator==null && h.getHeaderPillHeight()==0);
        MaterialMotion.on=true;h.layoutManager.row.top=0;h.arrival(true); // scrolled profile
        ck(h.materialPillHeightAnimator==null && h.getHeaderPillHeight()==dp(48));
        h.myProfile=true;h.layoutManager.row.top=h.laidOutHeaderExtraHeight;h.arrival(false);
        ck(h.materialPillHeightAnimator==null && h.getHeaderPillHeight()==0);
    }
}''')
    subprocess.run(['java', str(probe)], check=True, timeout=30)
