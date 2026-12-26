package app.exteraless.drawer;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/** Pure merge of the drawer editor's rendered permutation into its full order. */
public final class MainMenuReorder {
    /** Each visible divider has a unique editor row ID at or below this value. */
    public static final int DIVIDER_ID_BASE = -2000;

    private MainMenuReorder() {}

    /**
     * Full IDs include known ordinary items and distinct divider row IDs, not
     * the repeated storage value -1. Rendered IDs must be the exact ordered
     * subsequence shown by the editor (dividers are always shown). The callback
     * must be a complete permutation of those rendered IDs.
     *
     * Return a new order with omitted ordinary items at the same slots, or
     * null for an inconsistent snapshot or invalid callback. The caller must
     * separately confirm the snapshot still describes the current layout/view.
     */
    public static List<Integer> merge(List<Integer> fullRowIds, List<Integer> renderedRowIds,
            List<Integer> reorderedRowIds) {
        if (fullRowIds == null || renderedRowIds == null || reorderedRowIds == null
                || renderedRowIds.size() != reorderedRowIds.size()
                || renderedRowIds.size() > fullRowIds.size()) {
            return null;
        }

        final Set<Integer> full = new HashSet<>();
        for (Integer id : fullRowIds) {
            if (id == null || !isRowId(id) || !full.add(id)) return null;
        }

        final Set<Integer> rendered = new HashSet<>();
        for (Integer id : renderedRowIds) {
            if (!full.contains(id) || !rendered.add(id)) return null;
        }
        // Verify the source snapshot's relative order as well as membership.
        final Iterator<Integer> before = renderedRowIds.iterator();
        for (Integer id : fullRowIds) {
            if (rendered.contains(id)) {
                if (!before.hasNext() || !id.equals(before.next())) return null;
            } else if (id <= DIVIDER_ID_BASE) {
                return null;
            }
        }
        if (before.hasNext()) return null;

        final Set<Integer> reordered = new HashSet<>();
        for (Integer id : reorderedRowIds) {
            if (!rendered.contains(id) || !reordered.add(id)) return null;
        }

        final ArrayList<Integer> merged = new ArrayList<>(fullRowIds.size());
        final Iterator<Integer> after = reorderedRowIds.iterator();
        for (Integer id : fullRowIds) {
            // The set marks rendered slots, not the positions of moved rows.
            merged.add(rendered.contains(id) ? after.next() : id);
        }
        return merged;
    }

    private static boolean isRowId(int id) {
        if (id <= DIVIDER_ID_BASE) return true;
        MainMenuItem item = MainMenuItem.getById(id);
        return item != null && item != MainMenuItem.DIVIDER;
    }
}
