"""Actual onboarding shortcut focus/reveal lifecycle in synthetic geometry."""
import shutil
import subprocess
from pathlib import Path
import pytest
from java_source import java_block

ROOT=Path(__file__).resolve().parents[1]
JAVA=ROOT/'TMessagesProj/src/main/java/app/exteraless/onboarding'
HOST=JAVA/'MateriallessOnboardingActivity.java'
PERSONALIZATION=JAVA/'OnboardingPersonalization.java'
FIX=ROOT/'tests/onboarding/OnboardingShortcutFixture.java'

@pytest.fixture(scope='module')
def shortcut_classes(tmp_path_factory):
    javac,java=shutil.which('javac'),shutil.which('java')
    if not javac or not java: pytest.skip('JDK required')
    source=HOST.read_text(encoding='utf-8')
    adaptive='\n'.join(java_block(source,name) for name in (
        'private static final class ReadingPosition {','private boolean renderedReadingContextMatches()',
        'private boolean readingContextMatches(', 'private static final class ShortcutReveal {',
        'private View currentActionShortcutTarget()', 'private void updateJumpToActionsEnabled()',
        'private boolean isShortcutView(', 'private boolean isShortcutDestinationCurrent(',
        'private boolean isShortcutRevealCurrent(', 'private void removeShortcutRevealListener()',
        'private void abandonShortcutReveal()', 'private void onExplicitReadingInteraction()',
        'private void requestShortcutReveal(', 'private boolean shortcutRectVisible(',
        'private boolean shortcutLeadingVisible(', 'private void performShortcutReveal(', 'private boolean readingHierarchyMeasured()',
        'private ArrayList<View> readingAnchors()', 'private Rect readingBounds(',
        'private int readingPxToDp(', 'private int readingDpToPx(', 'private ReadingPosition captureReadingPosition()',
        'private ReadingPosition readingForReplacement()', 'private void cancelReadingRestore()',
        'private void abandonReadingPosition()', 'private boolean isReadingScrollAction(',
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
        'private void collectReadingAnchors(', 'private void readingInteraction()', 'private TextView previewReturn(', 'boolean isPreviewReturnSource(')).replace('android.view.ViewGroup','ViewGroup').replace('android.view.accessibility.AccessibilityManager','AccessibilityManager').replace('android.graphics.Rect','Rect')
    preview += '\n' + next(line for line in prefs.splitlines() if 'private static final int PREVIEW_INLINE_DP' in line)
    for name in ('setOnDraftChanged(Runnable listener)', 'getReadingAnchors()', 'getPreviewPanel()', 'getPreviewLabel()', 'setPreviewReturnCallback(Consumer<View> callback)', 'setReadingInteractionCallback(Runnable callback)'):
        line=next(line for line in prefs.splitlines() if name in line and '{' in line and '}' in line and not line.startswith('        '))
        preview+='\n'+line
    fixture=FIX.read_text(encoding='utf-8').replace('//PRODUCTION_CREATE_PREFIX',create).replace('//PRODUCTION_SCREEN_CTOR',screen_ctor).replace('//PRODUCTION_SCROLL_CTOR',scroll_ctor).replace('//PRODUCTION_JUMP_ACTION',jump).replace('//PRODUCTION_PRIMARY_ACTION',primary_action).replace('//PRODUCTION_SKIP_ACTION',skip_action).replace('//PRODUCTION_ADAPTIVE',adaptive).replace('//PRODUCTION_RENDER',render).replace('//PRODUCTION_PREVIEW',preview)
    fixture=fixture.replace('android.os.Build','Build').replace('android.text.TextUtils','TextUtils')
    out=tmp_path_factory.mktemp('actual-onboarding-shortcut');path=out/FIX.name;path.write_text(fixture,encoding='utf-8')
    subprocess.run([javac,'-encoding','UTF-8','-d',str(out),str(path)],check=True,timeout=30)
    return java,out

@pytest.mark.parametrize('scenario',[
    *[f'jump:{kind}' for kind in ('keyboard','a11y','fallback-keyboard','fallback-a11y','hidden-primary','ineligible-primary','disabled-skip','hidden-skip','hidden-link','disabled-link','paused','detached-target','touch-mode','refused-a11y')],
    *[f'preview:{kind}' for kind in ('keyboard','a11y','clip-keyboard','clip-a11y','advanced-keyboard','advanced-a11y','hidden-link','ancestor-hidden','pinned','retired','wrong-page','disabled-link','large-label-keyboard','large-label-a11y','touch-mode','refused-a11y')],
    *[f'delay-{which}:{phase}' for which in ('jump','preview') for phase in ('valid','recreate','page','rerender','route','pause','destroy','detached','pin','hidden-source','disabled-source','hidden-target','disabled-target','touch','touch-move','user-rect','wheel','key','a11y-scroll','direct-action')],
    'delay-preview:choice','delay-jump:fallback-replaced','supersede','unmeasured:jump','unmeasured:preview','reentrant:rect','reentrant:input','reentrant:a11y','enablement','passive',
    *[f'host-{kind}:{reason}:{phase}' for kind in ('jump','preview') for reason in ('null','finishing','destroyed','covered','removing') for phase in ('immediate','delayed')],
    'host-jump:replaced:delayed','host-preview:replaced:delayed','zero-viewport:jump','zero-viewport:preview',
    'focusable-reentry:page','focusable-reentry:activity','focusable-reentry:covered','manager-change:panel','manager-change:label',
    *[f'partial:{reason}' for reason in ('accepted','threshold','insufficient','trailing','fit-clipped','invisible')],
    *[f'focus-event:{reason}' for reason in ('newer','refused','other','stale-owner','passive','own','reentrant-newer','own-newer')],
    *[f'navigation-{kind}:{reason}:{phase}' for kind in ('jump','preview') for reason in ('host-allow','host-deny','host-throw','sheet','dialog-showing','dialog-hidden') for phase in ('immediate','delayed')],
    'obscured-during-reveal',
])
def test_onboarding_shortcuts(shortcut_classes,tmp_path,scenario):
    java,out=shortcut_classes
    subprocess.run([java,'-ea','-cp',str(out),'OnboardingShortcutFixture',scenario],cwd=tmp_path,check=True,timeout=15)
    assert list(tmp_path.iterdir())==[], 'synthetic Android geometry never accesses settings'
