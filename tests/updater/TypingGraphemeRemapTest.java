import java.text.BreakIterator;
import java.util.*;

// Synthetic text/span storage only; segmentation, range migration, insertion,
// and transparent-mask creation are taken from the application source.
class View {}
class ForegroundColorSpan { final int color; ForegroundColorSpan(int c) { color = c; } }
class ReplacementSpan {}
interface Spannable { Object[] getSpans(int start, int end, Class<?> type); }
class Editable implements Spannable {
    String text;
    final Map<Object, int[]> masks = new IdentityHashMap<>();
    Editable(String text) { this.text = text; }
    int length() { return text.length(); }
    void setSpan(Object span, int start, int end, int flags) { masks.put(span, new int[]{start, end}); }
    void removeSpan(Object span) { masks.remove(span); }
    public Object[] getSpans(int start, int end, Class<?> type) { return new Object[0]; }
}
class EditText extends View { final Editable text; EditText(String s) { text = new Editable(s); } Editable getText() { return text; } }
class AnimLog { static void report(String label, Throwable t) { throw new AssertionError(label, t); } }
class AnimationState {
    String prevText; int prevLen;
    final Map<Integer, CharAnimData> charStartTimes = new HashMap<>();
    Map<Integer, Object> hiddenSpans = new HashMap<>();
}
class Settings {
    boolean insertWaveEnabled, implodeEnabled, charTriggersEnabled, powerModeEnabled, powerSparks;
    boolean animateAllLines = true, ignoreSpaces = true;
    int insertWaveStep, implodeCount;
}
class Power {
    float comboIntensity(AnimationState state, long now) { return 0; }
    void triggerShake(EditText e, AnimationState a, long now, float strength) {}
}
class Spawner {
    void spawnImplodeParticles(EditText e, AnimationState a, int start, String s, long delay) {}
    void spawnStyledParticles(EditText e, AnimationState a, int start, String s, int count, int kind, float intensity) {}
}
// PRODUCTION_DATA
// PRODUCTION_GRAPHEMES

public class TypingGraphemeRemapTest {
    private static final int IMPLODE_BUDGET = 120;
    final Settings settings = new Settings();
    final GraphemeClusters clusters = new GraphemeClusters();
    final Power power = new Power();
    final Spawner spawner = new Spawner();
    // PRODUCTION_METHODS

    void edit(EditText editText, AnimationState state, String string) {
        TypingGraphemeRemapTest chars = this;
        int length = string.length();
        int lastLineStart = 0;
        long now = 2000;
        editText.text.text = string;
        // PRODUCTION_DIFF
        boolean changed = removed > 0 || inserted > 0;
        // PRODUCTION_SHIFT
        if (inserted > 0) {
            // PRODUCTION_INSERT
        }
        if (changed) {
            if (!state.charStartTimes.isEmpty()) updateHiddenSpans(editText, state);
            else removeHiddenSpans(editText, state);
        }
    }

    static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }

    void scenario(String oldText, String newText, String... preserve) {
        EditText e = new EditText(oldText);
        AnimationState state = new AnimationState();
        state.prevText = oldText;
        state.prevLen = oldText.length();
        if (!oldText.isEmpty()) addInsertedAnimations(e, state, oldText, 0, oldText.length(), 0, 1000);
        Map<Integer, CharAnimData> previous = new HashMap<>(state.charStartTimes);
        updateHiddenSpans(e, state);
        edit(e, state, newText);
        BreakIterator b = BreakIterator.getCharacterInstance();
        b.setText(newText);
        for (var entry : state.charStartTimes.entrySet()) {
            int start = entry.getKey();
            CharAnimData a = entry.getValue();
            int end = start + a.length;
            check(start >= 0 && end <= newText.length(), "out-of-bounds animation hides text: " + a.text + " at " + start);
            check(newText.substring(start, end).equals(a.text), "stale animation content: " + a.text + " at " + start);
            check(b.isBoundary(start) && b.following(start) == end, "partly shaped cluster masked: " + a.text + " at " + start);
            Object span = state.hiddenSpans.get(start);
            check(span instanceof ForegroundColorSpan && ((ForegroundColorSpan)span).color == 0, "missing mask");
            check(Arrays.equals(e.text.masks.get(span), new int[]{start, end}), "mask differs from drawable range");
        }
        check(e.text.masks.size() == state.charStartTimes.size(), "orphan mask");
        for (String item : preserve) {
            // Explicit old:new offsets select unaffected animations; preserve the
            // actual data (timing, geometry, trigger) rather than restarting them.
            String[] offsets = item.split(":");
            if (offsets[0].equals("new")) {
                CharAnimData fresh = state.charStartTimes.get(Integer.parseInt(offsets[1]));
                check(fresh != null && fresh.startTime == 2000, "fresh inserted cluster missing: " + item);
                continue;
            }
            CharAnimData old = previous.get(Integer.parseInt(offsets[0]));
            check(old != null, "invalid test: no old animation for " + item);
            check(state.charStartTimes.get(Integer.parseInt(offsets[1])) == old, "unaffected animation restarted/dropped: " + item);
        }
    }

    void run(String name) {
        switch (name) {
            case "accent-delete": scenario("a\u0301", "a"); break;
            case "accent-delete-middle": scenario("Xa\u0301Y", "XaY", "0:0", "3:2"); break;
            case "separator-delete": scenario("Xa \u0301Y", "Xa\u0301Y", "0:0", "4:3"); break;
            case "zwj-insert": scenario("ab", "a\u200db", "1:2"); break;
            case "variation-insert": scenario("ab", "a\ufe0fb", "1:2"); break;
            case "keycap-insert": scenario("1b", "1\u20e3b", "1:2"); break;
            case "prepend-insert": scenario("ab", "a\u0600b", "0:0"); break;
            case "hangul-merge": scenario("X\u1100 \u1161Y", "X\u1100\u1161Y", "0:0", "4:3"); break;
            case "combining-insert": scenario("ab", "a\u0301b", "1:2", "new:0"); break;
            case "regional-insert": scenario("a🇺🇸b", "a🇺🇳🇸b", "0:0", "5:7"); break;
            case "regional-delete": scenario("a🇺🇳🇸b", "a🇺🇸b", "0:0", "7:5"); break;
            case "prefix-insert": scenario("ab", "Xab", "0:1", "1:2", "new:0"); break;
            case "suffix-insert": scenario("ab", "abX", "0:0", "1:1", "new:2"); break;
            case "middle-replace": scenario("abcd", "aXYd", "0:0", "3:3", "new:1", "new:2"); break;
            case "whole-delete": scenario("a\u0301b", ""); break;
            case "wide-replace": scenario("a\u0301bc\u0301d", "abXcd", "5:4", "new:1", "new:2", "new:3"); break;
            default: throw new AssertionError(name);
        }
    }
    public static void main(String[] args) { new TypingGraphemeRemapTest().run(args[0]); }
}
