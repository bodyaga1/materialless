package org.telegram.ui;

public interface MainTabsActivityController {
    void setTabsVisible(boolean visible);

    default boolean hasUsableDockSearch(DialogsActivity activity) {
        return false;
    }
}
