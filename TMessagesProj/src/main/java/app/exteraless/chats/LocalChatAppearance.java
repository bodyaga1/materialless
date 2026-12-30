package app.exteraless.chats;

import app.exteraless.features.AvatarShapeIds;

/** A dialog-scoped rendering preset. Zero encoding means that all settings follow the app. */
public record LocalChatAppearance(int bubble, int palette, int composer, int header) {
    public static final LocalChatAppearance DEFAULT = new LocalChatAppearance(0, 0, -1, 0);
    public static final int BUBBLE_COUNT = 5, PALETTE_COUNT = 7, HEADER_COUNT = 4;
    private static final int[] RADII = {0, 0, 6, 12, 17};
    private static final int[] PALETTES = {0, 0xff799cf1, 0xffa18ee3, 0xff49b8a3, 0xffe6a970, 0xffd987ae, 0xff92bd68};
    private static final int[] HEADER_RADII = {0, 23, 14, 8};
    private static final int MASK = (1 << 14) - 1;

    public boolean valid() {
        return bubble >= 0 && bubble < BUBBLE_COUNT && palette >= 0 && palette < PALETTE_COUNT
                && (composer == -1 || AvatarShapeIds.composerAvailable(composer))
                && header >= 0 && header < HEADER_COUNT;
    }

    public int encode() {
        if (!valid()) throw new IllegalArgumentException("Invalid local chat appearance");
        return bubble | palette << 3 | (composer + 1) << 6 | header << 12;
    }

    public static LocalChatAppearance decode(int value) {
        if (value < 0 || (value & ~MASK) != 0) return DEFAULT;
        LocalChatAppearance decoded = new LocalChatAppearance(value & 7, value >> 3 & 7,
                (value >> 6 & 63) - 1, value >> 12 & 3);
        return decoded.valid() ? decoded : DEFAULT;
    }

    public int bubbleRadius(int inherited) { return bubble == 0 ? inherited : RADII[bubble]; }
    public int composerShape(int inherited) { return composer == -1 ? inherited : composer; }
    public int headerRadius(int inherited) { return header == 0 ? inherited : HEADER_RADII[header]; }
    public int paletteSeed() { return PALETTES[palette]; }
    public boolean customBubbles() { return bubble != 0 || palette != 0; }

    public LocalChatAppearance withBubble(int value) { return new LocalChatAppearance(value, palette, composer, header); }
    public LocalChatAppearance withPalette(int value) { return new LocalChatAppearance(bubble, value, composer, header); }
    public LocalChatAppearance withComposer(int value) { return new LocalChatAppearance(bubble, palette, value, header); }
    public LocalChatAppearance withHeader(int value) { return new LocalChatAppearance(bubble, palette, composer, value); }

    static String key(long owner, long dialog) {
        if (owner <= 0 || dialog == 0) throw new IllegalArgumentException("Missing chat identity");
        return "materialless_chat_appearance_v1_" + owner + "_" + dialog;
    }
}
