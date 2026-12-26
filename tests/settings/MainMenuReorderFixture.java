import app.exteraless.drawer.MainMenuItem;
import app.exteraless.drawer.MainMenuReorder;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Actual pure editor row merge, using only real registry IDs and distinct UI divider tokens. */
public class MainMenuReorderFixture {
    static final int ARCH = MainMenuItem.ARCHIVE.getId();
    static final int WALLET = MainMenuItem.WALLET.getId();
    static final int GROUP = MainMenuItem.NEW_GROUP.getId();
    static final int PROFILE = MainMenuItem.PROFILE.getId();
    static final int SAVED = MainMenuItem.SAVED.getId();
    static final int SETTINGS = MainMenuItem.SETTINGS.getId();
    static final int PLUGINS = MainMenuItem.PLUGINS.getId();
    static final int QR = MainMenuItem.QR.getId();
    static final int D0 = -2000, D1 = -2001, D2 = Integer.MIN_VALUE;
    static int checked;
    static List<Integer> rows(Integer... values) { return Arrays.asList(values); }
    static void require(boolean value, String label) { if (!value) throw new AssertionError(label); }
    static void equal(Object actual, Object expected, String label) {
        if (!Objects.equals(actual, expected)) throw new AssertionError(label + ": expected " + expected + ", got " + actual);
    }
    static void verify(List<Integer> full, List<Integer> rendered, List<Integer> order, List<Integer> expected, String label) {
        List<Integer> f = new ArrayList<>(full), r = new ArrayList<>(rendered), o = new ArrayList<>(order);
        List<Integer> merged = MainMenuReorder.merge(Collections.unmodifiableList(f), Collections.unmodifiableList(r), Collections.unmodifiableList(o));
        equal(merged, expected, label + " exact merged row order");
        require(merged != f && merged != r && merged != o, label + " independent result");
        equal(f, full, label + " full row input unchanged");
        equal(r, rendered, label + " rendered row input unchanged");
        equal(o, order, label + " reordered row input unchanged");
        equal(new HashSet<>(merged), new HashSet<>(full), label + " all original row identities preserved");
        equal(merged.size(), full.size(), label + " same row count");
        List<Integer> projection = new ArrayList<>();
        Set<Integer> renderedIds = new HashSet<>(rendered);
        for (int i = 0; i < full.size(); i++) {
            if (renderedIds.contains(full.get(i))) projection.add(merged.get(i));
            else equal(merged.get(i), full.get(i), label + " latent row stays at original absolute slot " + i);
        }
        equal(projection, order, label + " displayed projection exactly matches drag order");
        // The helper returns its own mutable result, suitable for caller-side
        // divider conversion, not a mutable alias of a snapshot.
        merged.clear();
        equal(f, full, label + " mutating merged copy cannot change full snapshot");
        equal(r, rendered, label + " mutating merged copy cannot change rendered snapshot");
        equal(o, order, label + " mutating merged copy cannot change reordered snapshot");
        checked++;
    }
    static void knownCases() {
        verify(rows(ARCH,WALLET,D0,GROUP,D1,PROFILE,SETTINGS), rows(ARCH,D0,GROUP,D1,PROFILE,SETTINGS),
                rows(GROUP,D1,ARCH,PROFILE,D0,SETTINGS), rows(GROUP,WALLET,D1,ARCH,PROFILE,D0,SETTINGS),
                "visible wallet unavailable; repeated dividers retain stable identities");
        verify(rows(PLUGINS,WALLET,GROUP,QR), rows(PLUGINS,GROUP,QR), rows(QR,PLUGINS,GROUP),
                rows(QR,WALLET,PLUGINS,GROUP), "hidden wallet unavailable; hidden positional order persists");
        verify(rows(WALLET,ARCH,D0,GROUP,SAVED), rows(ARCH,D0,GROUP), rows(GROUP,ARCH,D0),
                rows(WALLET,GROUP,ARCH,D0,SAVED), "latent leading/trailing rows retained");
        verify(rows(ARCH,WALLET,D0,GROUP,D1), rows(ARCH,D0,GROUP,D1), rows(ARCH,D0,GROUP,D1),
                rows(ARCH,WALLET,D0,GROUP,D1), "no-op returns original content, no data change");
        verify(rows(WALLET), rows(), rows(), rows(WALLET), "only latent ordinary row remains untouched");
        verify(rows(), rows(), rows(), rows(), "empty section no-op");
        verify(rows(D0,WALLET,D2,D1), rows(D0,D2,D1), rows(D1,D0,D2), rows(D1,WALLET,D0,D2),
                "distinct divider identities, including lowest valid integer token");
        verify(rows(ARCH,SETTINGS), rows(ARCH,SETTINGS), rows(SETTINGS,ARCH), rows(SETTINGS,ARCH),
                "ordinary all-rendered reorder unchanged");
    }
    static void refuse(List<Integer> full, List<Integer> rendered, List<Integer> order, String label) {
        List<Integer> f = full == null ? null : new ArrayList<>(full);
        List<Integer> r = rendered == null ? null : new ArrayList<>(rendered);
        List<Integer> o = order == null ? null : new ArrayList<>(order);
        equal(MainMenuReorder.merge(f,r,o), null, label + " rejected");
        equal(f,full,label+" full snapshot untouched");
        equal(r,rendered,label+" rendered snapshot untouched");
        equal(o,order,label+" reorder input untouched");
        checked++;
    }
    static void staleAndInvalid() {
        List<Integer> full = rows(ARCH,WALLET,D0,GROUP,D1,PROFILE);
        List<Integer> rendered = rows(ARCH,D0,GROUP,D1,PROFILE);
        List<Integer> after = rows(PROFILE,D1,ARCH,D0,GROUP);
        refuse(full, rows(GROUP,D0,ARCH,D1,PROFILE), after, "stale rendered sequence not an ordered subsequence");
        refuse(rows(ARCH,WALLET,D0,PROFILE,D1,GROUP), rendered, after, "same IDs but full snapshot order changed");
        refuse(rows(ARCH,WALLET,D0,GROUP,D1,SAVED), rendered, after, "stale full membership changed");
        refuse(full, rows(ARCH,D0,GROUP,D1,PROFILE,SAVED), after, "render snapshot includes opposite or removed row");
        refuse(full, rows(ARCH,D0,GROUP,PROFILE), rows(PROFILE,D0,ARCH,GROUP), "render snapshot omits a required divider occurrence");
        refuse(full, rendered, rows(PROFILE,D1,ARCH,D0,WALLET), "newly available latent row cannot enter stale permutation");
        refuse(full, rendered, rows(PROFILE,D1,ARCH,D0,PLUGINS), "foreign ordinary row cannot enter permutation");
        refuse(full, rendered, rows(PROFILE,D1,ARCH,D0,ARCH), "ordinary duplicate substitutes a missing row");
        refuse(full, rendered, rows(PROFILE,D1,ARCH,D0,D1), "duplicate divider token substitutes a missing row");
        refuse(full, rendered, rows(PROFILE,D1,ARCH,D2,GROUP), "unrecognized divider token from another render");
        refuse(full, rendered, rows(PROFILE,D1,ARCH,D0), "missing observed row");
        refuse(full, rendered, rows(PROFILE,D1,ARCH,D0,GROUP,QR), "extra row");
        refuse(full, rows(ARCH,D0,D0,GROUP,D1,PROFILE), after, "duplicate rendered occurrence");
        refuse(rows(ARCH,WALLET,WALLET), rows(ARCH), rows(ARCH), "duplicate full ordinary ID even if latent");
        refuse(rows(ARCH,D0,D0), rows(ARCH,D0), rows(ARCH,D0), "duplicate full divider identity");
        refuse(rows(ARCH,999999), rows(ARCH), rows(ARCH), "unknown latent ID is not a canonical editor row");
        refuse(rows(ARCH,-1), rows(ARCH,-1), rows(-1,ARCH), "raw divider value is not a stable UI row identity");
        refuse(rows(ARCH,-1999), rows(ARCH,-1999), rows(-1999,ARCH), "negative action/header token outside divider range");
        refuse(rows(ARCH,null), rows(ARCH), rows(ARCH), "null full row");
        refuse(full, rows(ARCH,D0,GROUP,D1,null), after, "null rendered row");
        refuse(full, rendered, rows(PROFILE,D1,ARCH,D0,null), "null reordered row");
        refuse(null, rendered, after, "null full snapshot");
        refuse(full, null, after, "null rendered snapshot");
        refuse(full, rendered, null, "null reorder input");
    }
    static void permutations(List<Integer> values, int start, List<List<Integer>> output) {
        if (start == values.size()) { output.add(new ArrayList<>(values)); return; }
        for (int i = start; i < values.size(); i++) {
            Collections.swap(values,start,i);
            permutations(values,start+1,output);
            Collections.swap(values,start,i);
        }
    }
    static List<List<Integer>> permutations(List<Integer> values) {
        List<List<Integer>> result = new ArrayList<>();
        permutations(new ArrayList<>(values),0,result);
        return result;
    }
    static void exhaustive(List<Integer> all, List<Integer> ordinary) {
        for (List<Integer> full : permutations(all)) {
            for (int mask = 0; mask < (1 << ordinary.size()); mask++) {
                // The independent oracle chooses positional slots directly.
                // All real divider rows render, even when no ordinary item does.
                Set<Integer> latent = new HashSet<>();
                for (int i=0;i<ordinary.size();i++) if ((mask & (1<<i)) != 0) latent.add(ordinary.get(i));
                List<Integer> shown = new ArrayList<>();
                List<Integer> slots = new ArrayList<>();
                for (int i=0;i<full.size();i++) if (!latent.contains(full.get(i))) {
                    shown.add(full.get(i)); slots.add(i);
                }
                for (List<Integer> order : permutations(shown)) {
                    List<Integer> expected = new ArrayList<>(full);
                    for (int i=0;i<slots.size();i++) expected.set(slots.get(i),order.get(i));
                    verify(full,shown,order,expected,"exhaustive permutation " + checked);
                }
            }
        }
    }
    public static void main(String[] args) {
        switch (args[0]) {
            case "known": knownCases(); break;
            case "stale-invalid": staleAndInvalid(); break;
            case "visible-exhaustive": exhaustive(rows(ARCH,WALLET,GROUP,D0,D1),rows(ARCH,WALLET,GROUP)); break;
            case "hidden-exhaustive": exhaustive(rows(PLUGINS,WALLET,QR,PROFILE),rows(PLUGINS,WALLET,QR,PROFILE)); break;
            default: throw new AssertionError(args[0]);
        }
        require(checked > 0,"test must exercise actual merge");
        System.out.println("verified " + checked + " merge cases");
    }
}
