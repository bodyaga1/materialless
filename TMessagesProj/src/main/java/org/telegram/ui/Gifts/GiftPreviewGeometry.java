package org.telegram.ui.Gifts;

/** Pixel geometry of a compact gift card with a scrollable, equal-width action pane. */
public final class GiftPreviewGeometry {
    private GiftPreviewGeometry() {}

    public record Fit(int width, int cardHeight, int menuMaxHeight, int gap, int verticalMargin) {
        public int top(int availableHeight, int menuHeight, int popupPadding) {
            final int contentHeight = Math.max(0, menuHeight - popupPadding);
            return verticalMargin + Math.max(0, availableHeight - 2 * verticalMargin
                    - cardHeight - gap - contentHeight) / 2;
        }
    }

    private static int px(float density, int dp) {
        return Math.max(1, Math.round(density * dp));
    }

    public static Fit fit(int width, int height, float density, boolean collectible, int popupPadding) {
        width = Math.max(1, width);
        height = Math.max(1, height);
        final int horizontalMargin = Math.min(px(density, 16), (width - 1) / 2);
        final int cardWidth = Math.min(px(density, 320), width - 2 * horizontalMargin);
        final int verticalMargin = Math.min(px(density, 12), Math.max(0, (height - 2) / 4));
        final int space = Math.max(2, height - 2 * verticalMargin);
        final int gap = Math.min(px(density, 8), (space - 2) / 4);
        final int desiredCardHeight = Math.min(px(density, collectible ? 208 : 172),
                Math.max(1, Math.round(cardWidth * (collectible ? .70f : .57f))));
        // Leave two standard rows (or roughly half the space on very short windows)
        // for actions. The native ScrollView exposes all remaining rows.
        final int minMenu = Math.min(px(density, 112), (space - gap) / 2);
        final int cardHeight = Math.min(desiredCardHeight, Math.max(1, space - gap - minMenu));
        final int menuMaxHeight = Math.max(1, space - gap - cardHeight) + Math.max(0, popupPadding);
        return new Fit(cardWidth, cardHeight, menuMaxHeight, gap, verticalMargin);
    }

    /** Preserve both the title and serial on short landscape/split-screen cards. */
    public static float captionScale(float height, float density) {
        return Math.max(.1f, Math.min(1f, height / px(density, 120)));
    }

    public static float artSize(float width, float height, float footer, float desired, float margin) {
        return Math.max(1f, Math.min(desired, Math.min(width - 2 * margin, height - footer - 2 * margin)));
    }
}
