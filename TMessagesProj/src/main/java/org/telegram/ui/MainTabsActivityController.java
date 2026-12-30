package org.telegram.ui;

public interface MainTabsActivityController {
    void setTabsVisible(boolean visible);

    /** A search route is configured for this Chats page, regardless of tab/dock animation. */
    default boolean hasConfiguredDockSearch(DialogsActivity activity) {
        return false;
    }

    default boolean hasUsableDockSearch(DialogsActivity activity) {
        return false;
    }
}
