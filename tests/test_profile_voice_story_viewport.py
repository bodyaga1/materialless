"""Profile speech layout and independently measured story-grid viewport."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/org/telegram/ui'
LAYOUT = (ROOT / 'Components/SharedMediaLayout.java').read_text()
VOICE = (ROOT / 'Components/FragmentContextView.java').read_text()
HELPER = (ROOT.parents[2] / 'app/exteraless/appearance/ChatHeaderUiHelper.java').read_text()
STACK = (ROOT / 'Components/AnimatedLinearLayout.java').read_text()


def test_profile_reuses_only_common_speech_controls_and_actual_height():
    controls = java_block(VOICE, 'private void applySpeechControls(')
    assert 'ensureSpeechControls()' in controls
    assert 'speechAvatar.setVisibility(VISIBLE)' in controls
    assert 'speechTitle.setVisibility(VISIBLE)' in controls
    assert 'speechSubtitle.setVisibility(VISIBLE)' in controls
    assert 'playButton.setLayoutParams(LayoutHelper.createFrame(40, 36, Gravity.TOP | Gravity.RIGHT' in controls
    assert 'speechPlaybackProgress.drawProgress(canvas, playButton, fraction' in VOICE
    measure = java_block(VOICE, 'protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {\n        final int height')
    assert 'hasChatVoicePill()' in measure and 'MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)' in measure
    assert 'hasChatVoicePill()) return app.exteraless.appearance.ChatHeaderUiHelper.getTopPanelRowHeightDp()' in java_block(VOICE, 'public int getStyleHeight()')
    assert 'return 48;' in java_block(HELPER, 'public static int getTopPanelRowHeightDp()')
    assert 'chatSpeech && fragment instanceof ProfileActivity' in java_block(VOICE, 'private boolean hasChatVoicePill()')
    assert 'hasChatSpeechBar()' in java_block(VOICE, 'private void checkPlayer(')
    assert LAYOUT.count('fragmentContextView = new FragmentContextView(context, parent, this, false, resourcesProvider)') == 1
    assert 'getMetadata().getTotalHeight()' in java_block(STACK, 'public float getAnimatedHeightWithPadding(float padding)')
    assert 'topLayoutPadding = (int) topPanelLayout.getAnimatedHeightWithPadding(PILLS_GAP)' in LAYOUT
    offset = java_block(LAYOUT, 'private void applyTopPanelOffset()')
    assert 'setTopMargin(scrollSlidingTextTabStrip, tabsTop + shift)' in offset
    assert 'setTopMargin(storiesContainer, tabsTop + dp(48) + shift)' in offset
    assert 'setPageOverscan(page.listView, page.selectedType);' in LAYOUT
    assert 'setPageOverscan(page.animationSupportingListView, page.selectedType);' in LAYOUT
    assert 'setPageOverscan(mediaPages[a].listView, mediaPages[a].selectedType)' in LAYOUT
    assert 'canvas.clipRect(0, listView.getTop()' in LAYOUT


@pytest.mark.skipif(not shutil.which('java'), reason='JDK required')
def test_story_grid_viewport_moves_below_tabs_for_each_player_height(tmp_path):
    methods = ''.join(java_block(LAYOUT, marker) for marker in (
        'private boolean hasSeparatedStoryGrid(', 'private int getTabsContentTop(',
        'private int getPageListTopMargin(', 'private int getPagePaddingTop(', 'private float getStoryGridClipTop(',
        'public static boolean isAnyStoryPageType(', 'public static boolean isStoryAlbumPageType(',
    ))
    probe = tmp_path / 'GridViewportProbe.java'
    probe.write_text('''class GridViewportProbe {
        static final int TAB_STORIES=8, TAB_ARCHIVED_STORIES=9, TAB_STORIES_ALBUM_PREFIX=0x10000,
            TAB_STORIES_ALBUM_MASK=0xffff, TAB_PHOTOVIDEO=0;
        int density=1, pagesTabsTop, topLayoutPadding, pagesOverscanTop;
        boolean pagesFullscreen, materialProfile;
        static class TabStrip {float y; int height; float getY(){return y;} int getHeight(){return height;}}
        TabStrip scrollSlidingTextTabStrip=new TabStrip();
        int getStoriesTabsPadding(int type){return type==TAB_STORIES || isStoryAlbumPageType(type) ? dp(40):0;}
        int dp(int d){return d*density;}
        ''' + methods + '''
        static void check(boolean b){if(!b)throw new AssertionError();}
        public static void main(String[] args) {
            GridViewportProbe p = new GridViewportProbe();
            // Sweep the actual player animation (48dp row plus 7dp pill gap)
            // in both directions. Scroll and pinch see the same viewport below tabs.
            for(int density=1;density<=5;density++) for(boolean full:new boolean[]{false,true})
            for(boolean material:new boolean[]{false,true}) for(int type:new int[]{TAB_STORIES,TAB_ARCHIVED_STORIES,0x10003,TAB_PHOTOVIDEO}) {
                p.density=density;p.pagesFullscreen=full;p.materialProfile=material;
                p.pagesTabsTop=p.dp(4);p.pagesOverscanTop=p.dp(110);
                int extras=p.getStoriesTabsPadding(type)+(type==TAB_ARCHIVED_STORIES?p.dp(64):0);
                for(int shift=0;shift<=55;shift++) {
                    p.topLayoutPadding=p.dp(shift);
                    boolean separated=full && material && isAnyStoryPageType(type);
                    int margin=p.getPageListTopMargin(type),padding=p.getPagePaddingTop(type);
                    int tabTop=p.pagesTabsTop+p.topLayoutPadding;
                    if(separated) {
                        check(margin==tabTop+p.dp(58)+p.getStoriesTabsPadding(type)); // both rows reserve a real viewport
                        check(padding==(type==TAB_ARCHIVED_STORIES?p.dp(64):0));
                        p.scrollSlidingTextTabStrip.height=p.dp(50);
                        // Actual tab drawn a little lower than the requested layout during a transition.
                        p.scrollSlidingTextTabStrip.y=tabTop+p.dp(7);
                        check(p.getStoryGridClipTop(type)==margin+p.dp(7));
                        p.scrollSlidingTextTabStrip.y=tabTop-p.dp(7);
                        check(p.getStoryGridClipTop(type)==margin);
                        p.scrollSlidingTextTabStrip.height=0;
                        check(p.getStoryGridClipTop(type)==margin);
                    } else {
                        check(margin==-p.pagesOverscanTop);
                        check(padding==tabTop+p.dp(54)+p.pagesOverscanTop+extras);
                    }
                    check(margin+padding>=tabTop+p.dp(54)+extras);
                }
            }
        }
    }''')
    subprocess.run(['java', str(probe)], check=True, timeout=30)

def test_story_grid_clips_to_actual_tab_bounds_even_during_player_relayout():
    clip = java_block(LAYOUT, 'private float getStoryGridClipTop(')
    assert 'getPageListTopMargin(type)' in clip
    assert 'scrollSlidingTextTabStrip.getY() + scrollSlidingTextTabStrip.getHeight()' in clip
    assert 'dp(8) + getStoriesTabsPadding(type)' in clip
    root_draw = java_block(LAYOUT, 'protected boolean drawChild(Canvas canvas, View child, long drawingTime)', after='public boolean canZoomOut()')
    assert 'canvas.clipRect(0, getStoryGridClipTop(type)' in root_draw
    assert 'getStoryGridClipTop(selectedType) - mediaPages[0].getY()' in LAYOUT
    assert 'ev.getY() >= swipeTop' in LAYOUT
    assert 'setPageOverscan(mp.listView, mp.selectedType)' in LAYOUT
    assert 'setPageOverscan(mp.animationSupportingListView, mp.selectedType)' in LAYOUT
    progress = java_block(LAYOUT, 'private void updateProgressViewLayout(')
    assert 'getPageListTopMargin(page.selectedType) + getPagePaddingTop(page.selectedType)' in progress
