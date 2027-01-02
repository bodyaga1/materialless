from pathlib import Path
import subprocess
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/org/telegram/ui'
PROFILE = (ROOT / 'ProfileActivity.java').read_text()
ACTIONS = (ROOT / 'Components/ProfileActionsView.java').read_text()


def test_linked_channel_async_tiles_keep_expanded_hero(tmp_path):
    geometry = java_block(PROFILE, 'private int visibleExpressiveHeaderTop()')
    capture = java_block(PROFILE, 'private void saveScrollPosition()')
    file = tmp_path / 'ProfileAnchor.java'
    file.write_text('''
import java.util.ArrayList;
public class ProfileAnchor {
    static class View {
        int position, top, bottom;
        View(int p, int t, int b) { position=p; top=t; bottom=b; }
        int getTop(){ return top; }
        int getBottom(){ return bottom; }
    }
    static class RecyclerView { static final int SCROLL_STATE_IDLE=0; }
    static class RecyclerListView {
        static final int NO_POSITION = -1;
        boolean pending; int state;
        boolean hasPendingAdapterUpdates(){return pending;}
        int getScrollState(){return state;}
        ArrayList<View> children = new ArrayList<>();
        int getChildCount(){return children.size();}
        View getChildAt(int i){return children.get(i);}
        int getChildAdapterPosition(View v){return v.position;}
        int getHeight(){return 800;}
    }
    class Layout {
        boolean pendingScroll;
        boolean hasPendingScrollPosition(){return pendingScroll;}
        View findViewByPosition(int p) {
            for(View v:listView.children) if(v.position==p)return v;
            return null;
        }
    }
    Object expressiveProfile = new Object();
    RecyclerListView listView = new RecyclerListView();
    Layout layoutManager = new Layout();
    int emptyRow=0, emptyRow2=-1, sharedMediaRow=4;
    boolean allowPullingDown, isPulledDown, savedScrollToSharedMedia, searchMode, profileHeaderScrollPending;
    float extraHeight;
    int savedScrollPosition=-1, savedScrollOffset;
    int getHeaderExtraHeight(){return 280;}
''' + geometry + capture + '''
    void check(int position, int offset) {
        saveScrollPosition();
        if (savedScrollPosition != position || savedScrollOffset != offset)
            throw new AssertionError(savedScrollPosition + ":" + savedScrollOffset);
    }
    void run() {
        View tiles = new View(0, 280, 440);
        View media = new View(4, 730, 1500);
        listView.children.add(tiles);
        listView.children.add(media);
        // Initial linked-channel snapshot has media visible and one action row.
        check(0, 280);
        // A late second tile row would move hero to 160 if media remained anchored.
        tiles.bottom += 120;
        media.top += 120;
        check(0, 280);
        // A partly collapsed hero preserves the exact scroll where the user left it.
        tiles.top = 120;
        media.top = 690;
        check(0, 120);
        // Below the hero, media retains its viewport anchor.
        tiles.top = -10;
        check(4, 690);
        // Explicit media navigation remains authoritative.
        tiles.top = 280;
        savedScrollToSharedMedia = true;
        savedScrollPosition = 4;
        savedScrollOffset = 0;
        check(4, 0);
        savedScrollToSharedMedia = false;
        // A pull-down photo gesture keeps its additional expansion.
        allowPullingDown=true;
        tiles.top=340;
        check(0, 340);
        allowPullingDown=false;
        check(0, 280);
        // Two independent callbacks before the first layout cannot replace its
        // queued row-zero anchor with the stale position (or visible media).
        listView.pending = true;
        layoutManager.pendingScroll = true;
        tiles.top = 120;
        check(0, 280);
        tiles.position = -1;
        check(0, 280);
        // A full refresh can invalidate every child even when no offset was queued.
        layoutManager.pendingScroll = false;
        savedScrollPosition = -1;
        extraHeight = 260;
        check(0, 260);
        // Explicit navigation or touch drag prevents fallback from stealing scroll.
        savedScrollPosition = -1;
        layoutManager.pendingScroll = true;
        check(4,690);
        layoutManager.pendingScroll = false;
        listView.state = 1;
        check(4,690);
        listView.state = 0;
        listView.pending = false;
        tiles.position = 0;
        tiles.top = 280;
        // Old classic layout keeps its native media behavior.
        expressiveProfile = null;
        check(4, 690);
    }
    public static void main(String[] args) { new ProfileAnchor().run(); }
}
''')
    subprocess.run(['javac', str(file)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'ProfileAnchor'], check=True)


def test_late_action_tile_rebind_keeps_anchor_without_stealing_pending_scroll():
    bind = java_block(PROFILE, 'private void bindExpressiveActions()')
    assert bind.index('visibleExpressiveHeaderTop()') < bind.index('expressiveProfile.bindTiles')
    assert 'listView.getScrollState() == RecyclerView.SCROLL_STATE_IDLE' in bind
    assert '!layoutManager.hasPendingScrollPosition()' in bind
    assert '!savedScrollToSharedMedia && !searchMode' in bind
    assert 'listAdapter.notifyItemChanged(position)' in bind
    assert bind.index('visibleExpressiveHeaderTop()') < bind.index('listAdapter.notifyItemChanged(position)')
    update = java_block(PROFILE, 'private void updateListAnimated(boolean updateOnlineCount, boolean triedInLayout)')
    assert 'headerFullyOpen' in update
    assert 'if (keepHeaderAnchor && headerFullyOpen) savedScrollOffset = getHeaderExtraHeight();' in update
    assert update.index('if (savedScrollToSharedMedia)') < update.index('else if (keepHeaderAnchor)')
    assert 'expressiveProfile != null && emptyRow == -1 ? emptyRow2 : emptyRow' in PROFILE


def test_action_updates_resolve_current_mask_on_handler_not_stale_snapshot():
    apply = java_block(ACTIONS, 'private void applyVisibleActions()')
    current = java_block(ACTIONS, 'private void applyVisibleActionsNow()')
    assert '++actionsGeneration' in apply
    assert 'generation == actionsGeneration && !isApplying' in apply
    assert 'List<Action> out' not in apply
    assert 'List<Action> out' in current
    assert 'case MODE_CHANNEL:' in current
    assert 'KEY_DISCUSS' in current and 'KEY_LEAVE' in current
    assert 'actions.addAll(out)' in current
