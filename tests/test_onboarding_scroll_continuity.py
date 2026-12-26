"""Actual responsive onboarding reparent and scroll continuity in synthetic geometry."""
import shutil
import subprocess
from pathlib import Path
import pytest
from java_source import java_block

ROOT=Path(__file__).resolve().parents[1]
JAVA=ROOT/'TMessagesProj/src/main/java/app/exteraless/onboarding'
HOST=JAVA/'MateriallessOnboardingActivity.java'
PERSONALIZATION=JAVA/'OnboardingPersonalization.java'
FIX=ROOT/'tests/onboarding/OnboardingScrollContinuityFixture.java'

@pytest.fixture(scope='module')
def scroll_classes(tmp_path_factory):
    javac,java=shutil.which('javac'),shutil.which('java')
    if not javac or not java: pytest.skip('JDK required')
    source=HOST.read_text(encoding='utf-8')
    adaptive='\n'.join(java_block(source,name) for name in (
        'private static final class ReadingPosition {','private boolean renderedReadingContextMatches()',
        'private boolean readingContextMatches(', 'private boolean readingHierarchyMeasured()',
        'private ArrayList<View> readingAnchors()', 'private Rect readingBounds(',
        'private int readingPxToDp(', 'private int readingDpToPx(', 'private ReadingPosition captureReadingPosition()',
        'private ReadingPosition readingForReplacement()', 'private void cancelReadingRestore()',
         'private void abandonReadingPosition()', 'private static final class ShortcutReveal {',
        'private View currentActionShortcutTarget()', 'private void updateJumpToActionsEnabled()',
        'private boolean isShortcutView(', 'private boolean isShortcutDestinationCurrent(', 'private boolean isShortcutRevealCurrent(',
        'private void removeShortcutRevealListener()', 'private void abandonShortcutReveal()', 'private void onExplicitReadingInteraction()',
        'private void requestShortcutReveal(', 'private boolean shortcutRectVisible(', 'private boolean shortcutLeadingVisible(', 'private void performShortcutReveal(',
        'private boolean isReadingScrollAction(',
        'private void rememberReadingBeforeAdaptive()', 'private void restoreReadingPosition(',
        'private void queueReadingRestore()', 'private View visibleInputFocus(', 'private static boolean isReadingDescendant(', 'private void restoreMovedInputFocus(',
        'private void queueAdaptiveLayout()', 'private void cancelAdaptiveLayout()', 'private void adaptToWindow()',
        'private static boolean canPinFooter(', 'private static boolean canPinPreview(', 'private static boolean shouldPutWelcomeArtBeforeActions(',
        'private void ensurePersonalization(', 'private void clearPersonalizationCallbacks(',
        'public void onPause()', 'public void onResume()', 'public void onFragmentDestroy()'))
    create=java_block(source,'public View createView(Context context)')
    screen_ctor=create[create.index('screen = new LinearLayout(context) {'):create.index('        screen.setOrientation(')]
    jump=create[create.index('jumpToActions.setOnClickListener('):create.index('        header.addView(jumpToActions,')].replace('android.graphics.Rect','Rect')
    primary_action=create[create.index('primary.setOnClickListener('):create.index('        footer.addView(primary,')]
    skip_action=create[create.index('skip.setOnClickListener('):create.index('        footer.addView(skip,')]
    scroll_ctor=create[create.index('scroll = new ScrollView(context) {'):create.index('        scroll.setVerticalScrollBarEnabled(')]
    create=create[create.index('{')+1:create.index('        actionBar.setAddToContainer(false);')]
    render=java_block(source,'private void renderPage(boolean animate)')
    # Exact lifecycle and scroll/measure tail; substitute only actual Android
    # page-body construction (rows arranged with synthetic measured heights).
    prefix=render[:render.index('        TextView pageTitle;')]
    tail=render[render.index('        updateChrome();'):render.index('        if (animate && pageChanged)')]
    render=prefix+'        rebuildBody();\n'+tail+'    }'
    prefs=PERSONALIZATION.read_text(encoding='utf-8')
    preview='\n'.join(java_block(prefs,name) for name in ('public int measurePinnedPreview(', 'public View placePreview(', 'private static int inlinePreviewArtworkHeight(',
        'boolean needsInlinePreviewViewport(', 'public void setInlinePreviewViewport(', 'private void setPreviewArtworkHeight(',
        'private void collectReadingAnchors(', 'private void readingInteraction()', 'boolean isPreviewReturnSource(')).replace('android.view.ViewGroup','ViewGroup')
    preview += '\n' + next(line for line in prefs.splitlines() if 'private static final int PREVIEW_INLINE_DP' in line)
    for name in ('setOnDraftChanged(Runnable listener)', 'getReadingAnchors()', 'getPreviewPanel()', 'setReadingInteractionCallback(Runnable callback)', 'getPreviewLabel()', 'setPreviewReturnCallback(Consumer<View> callback)'):
        line=next(line for line in prefs.splitlines() if name in line and '{' in line and '}' in line and not line.startswith('        '))
        preview+='\n'+line
    fixture=FIX.read_text(encoding='utf-8').replace('//PRODUCTION_CREATE_PREFIX',create).replace('//PRODUCTION_SCREEN_CTOR',screen_ctor).replace('//PRODUCTION_SCROLL_CTOR',scroll_ctor).replace('//PRODUCTION_JUMP_ACTION',jump).replace('//PRODUCTION_PRIMARY_ACTION',primary_action).replace('//PRODUCTION_SKIP_ACTION',skip_action).replace('//PRODUCTION_ADAPTIVE',adaptive).replace('//PRODUCTION_RENDER',render).replace('//PRODUCTION_PREVIEW',preview)
    fixture=fixture.replace('android.os.Build','Build').replace('android.text.TextUtils','TextUtils')
    out=tmp_path_factory.mktemp('actual-onboarding-scroll');path=out/FIX.name;path.write_text(fixture,encoding='utf-8')
    subprocess.run([javac,'-encoding','UTF-8','-d',str(out),str(path)],check=True,timeout=30)
    return java,out

@pytest.mark.parametrize('scenario',[
    'first','navigate','bottom','inline-art-order','inline-artwork-size','recreate','render','measured','unmeasured','jump:actual','jump:stale','jump-normal:keyboard-primary','jump-normal:keyboard-skip','jump-normal:touch-primary','jump-normal:touch-skip','jump-normal:talkback-primary','jump-normal:talkback-skip','passive-a11y-focus','repeat-recreate','review-change','shorter','stale-owner','stale-page','repeat-adapt','stable-adapt','font-scale','route-change:direct','route-change:applied','touch-adapt','touch-rerender','reveal:actual','reveal:noop','stale-reveal','focused-footer','focus-fallback','focus-disabled','focus-stale-generation','focus-stale-owner','direct-action:primary','direct-action:skip','direct-action:stale-primary','direct-action:stale-skip','reentrant-adapt:measure','reentrant-adapt:footer','reentrant-adapt:preview','detached','pause-resume','destroy-stale','personalization-interaction','stale-personalization','recreate-topology:pin','recreate-topology:unpin','recreate-topology:pinned-render','top-topology',
]+[f'adapt:{kind}-{direction}' for kind in ('preview','welcome','footer') for direction in ('pin','unpin')
]+[f'user-{phase}:{action}' for phase in ('page','adapt') for action in ('touch','wheel','key','accessibility')])
def test_onboarding_scroll_continuity(scroll_classes,tmp_path,scenario):
    java,out=scroll_classes
    subprocess.run([java,'-ea','-cp',str(out),'OnboardingScrollContinuityFixture',scenario],cwd=tmp_path,check=True,timeout=15)
    assert list(tmp_path.iterdir())==[], 'synthetic Android geometry never accesses settings'
