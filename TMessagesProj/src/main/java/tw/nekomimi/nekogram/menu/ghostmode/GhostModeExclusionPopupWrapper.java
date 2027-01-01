package tw.nekomimi.nekogram.menu.ghostmode;

import static org.telegram.messenger.LocaleController.getString;

import com.radolyn.ayugram.utils.AyuGhostPreferences;

import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.ActionBarMenuSubItem;
import org.telegram.ui.ActionBar.ActionBarPopupWindow;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.PopupSwipeBackLayout;

public class GhostModeExclusionPopupWrapper {

    private final long chatId;
    private final int account;
    private final org.telegram.messenger.UserConfig.AccountSession owner;
    private final ActionBarMenuSubItem defaultItem;
    private final ActionBarMenuSubItem readExclusionItem;
    private final ActionBarMenuSubItem typingExclusionItem;
    public ActionBarPopupWindow.ActionBarPopupWindowLayout windowLayout;

    public GhostModeExclusionPopupWrapper(BaseFragment fragment, PopupSwipeBackLayout swipeBackLayout, long chatId, Theme.ResourcesProvider resourcesProvider) {
        var context = fragment.getParentActivity();
        windowLayout = new ActionBarPopupWindow.ActionBarPopupWindowLayout(context, 0, resourcesProvider, ActionBarPopupWindow.ActionBarPopupWindowLayout.FLAG_USE_SWIPEBACK);
        windowLayout.setFitItems(true);
        this.chatId = chatId;
        this.account = fragment.getCurrentAccount();
        this.owner = org.telegram.messenger.UserConfig.getInstance(account).getAccountSession();

        if (swipeBackLayout != null) {
            var backItem = ActionBarMenuItem.addItem(windowLayout, R.drawable.msg_arrow_back, getString(R.string.Back), false, resourcesProvider);
            backItem.setOnClickListener(view -> swipeBackLayout.closeForeground());
            ActionBarMenuItem.addColoredGap(windowLayout, resourcesProvider);
        }

        defaultItem = ActionBarMenuItem.addItem(windowLayout, 0, getString(R.string.Default), true, resourcesProvider);
        defaultItem.setChecked(!AyuGhostPreferences.getGhostModeTypingExclusion(account, chatId) && !AyuGhostPreferences.getGhostModeReadExclusion(account, chatId));
        defaultItem.setOnClickListener(view -> {
            if (!org.telegram.messenger.UserConfig.getInstance(account).matchesAccountSession(owner)) return;
            AyuGhostPreferences.setGhostModeTypingExclusion(account, chatId, false);
            AyuGhostPreferences.setGhostModeReadExclusion(account, chatId, false);
            updateItems();
        });

        readExclusionItem = ActionBarMenuItem.addItem(windowLayout, 0, getString(R.string.GhostModeExcludeRead), true, resourcesProvider);
        readExclusionItem.setChecked(AyuGhostPreferences.getGhostModeReadExclusion(account, chatId));
        readExclusionItem.setOnClickListener(view -> {
            if (!org.telegram.messenger.UserConfig.getInstance(account).matchesAccountSession(owner)) return;
            AyuGhostPreferences.setGhostModeReadExclusion(account, chatId, !AyuGhostPreferences.getGhostModeReadExclusion(account, chatId));
            updateItems();
        });

        typingExclusionItem = ActionBarMenuItem.addItem(windowLayout, 0, getString(R.string.GhostModeExcludeTyping), true, resourcesProvider);
        typingExclusionItem.setChecked(AyuGhostPreferences.getGhostModeTypingExclusion(account, chatId));
        typingExclusionItem.setOnClickListener(view -> {
            if (!org.telegram.messenger.UserConfig.getInstance(account).matchesAccountSession(owner)) return;
            AyuGhostPreferences.setGhostModeTypingExclusion(account, chatId, !AyuGhostPreferences.getGhostModeTypingExclusion(account, chatId));
            updateItems();
        });
    }

    public void updateItems() {
        boolean readExcluded = AyuGhostPreferences.getGhostModeReadExclusion(account, chatId);
        boolean typingExcluded = AyuGhostPreferences.getGhostModeTypingExclusion(account, chatId);

        defaultItem.setChecked(!typingExcluded && !readExcluded);
        readExclusionItem.setChecked(readExcluded);
        typingExclusionItem.setChecked(typingExcluded);

    }
}
