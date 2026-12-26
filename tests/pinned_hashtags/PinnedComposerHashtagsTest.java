import app.exteraless.chats.PinnedComposerHashtags;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

public final class PinnedComposerHashtagsTest {
    private static void equal(Object expected, Object actual) {
        if (!expected.equals(actual)) {
            throw new AssertionError("Expected " + expected + ", got " + actual);
        }
    }

    private static void rejected(String input) {
        try {
            PinnedComposerHashtags.parse(input);
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Accepted invalid input: " + input);
    }

    public static void main(String[] args) {
        switch (args[0]) {
            case "editor":
                equal(List.of("#Blog", "#Привет", "#你好", "#𐐀_3", "#2Release"),
                        PinnedComposerHashtags.parse(" #Blog\r\n#blog\n\n#Привет\r#你好\n#𐐀_3\n#2Release "));
                equal(List.of(), PinnedComposerHashtags.parse("\n \n"));
                equal(List.of("#" + "𐐀".repeat(256)),
                        PinnedComposerHashtags.parse("#" + "𐐀".repeat(256)));
                for (String invalid : List.of("Notes", "#", "#___", "#٢٢", "#123", "#New York", "##Topic",
                        "#Topic!", "#abc@channel", "#🙂", "#Okay\n#no!", "#" + "𐐀".repeat(257))) {
                    rejected(invalid);
                }
                List<String> max = new ArrayList<>();
                for (int i = 0; i < PinnedComposerHashtags.MAX_PINS; i++) {
                    max.add("#Entry" + i);
                }
                String stored = String.join("\n", max);
                equal(max, PinnedComposerHashtags.parse(stored + "\n#entry0"));
                rejected(stored + "\n#OneTooMany");
                break;
            case "suggestions":
                Locale original = Locale.getDefault();
                Locale.setDefault(Locale.forLanguageTag("tr-TR"));
                try {
                    List<String> pins = List.of("#INTRO", "#Идеи", "#inbox", "#Коты");
                    List<String> recent = Arrays.asList("#Intro", null, "#Info", "#info", "#Active", "#идеи");
                    equal(List.of("#INTRO", "#inbox", "#Info"),
                            PinnedComposerHashtags.suggestions("#i", pins, recent, Function.identity()));
                    equal(List.of("#Идеи"),
                            PinnedComposerHashtags.suggestions("#ИД", pins, recent, Function.identity()));
                    equal(List.of("#INTRO", "#Идеи", "#inbox", "#Коты", "#Info", "#Active"),
                            PinnedComposerHashtags.suggestions("#", pins, recent, Function.identity()));
                    equal(pins, PinnedComposerHashtags.suggestions("#", pins, List.<String>of(), Function.identity()));
                    equal(List.of(), PinnedComposerHashtags.suggestions("#zzz", pins, recent, Function.identity()));
                } finally {
                    Locale.setDefault(original);
                }
                break;
            case "owner":
                Object malformedRestoredPreference = 42L;
                equal("", PinnedComposerHashtags.readStored(() -> (String) malformedRestoredPreference));
                equal("", PinnedComposerHashtags.readStored(() -> null));
                equal("#Valid", PinnedComposerHashtags.readStored(() -> "#Valid"));
                String account1 = PinnedComposerHashtags.preferenceKey(4294967297L);
                String account2 = PinnedComposerHashtags.preferenceKey(1L);
                equal(false, account1.equals(account2));
                equal(account1, PinnedComposerHashtags.preferenceKey(4294967297L));
                break;
            default:
                throw new AssertionError(args[0]);
        }
    }
}
