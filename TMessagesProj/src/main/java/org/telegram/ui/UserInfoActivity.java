package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.replaceArrows;
import static org.telegram.messenger.AndroidUtilities.replaceSingleTag;
import static org.telegram.messenger.LocaleController.formatString;
import static org.telegram.messenger.LocaleController.getString;
import static org.telegram.ui.Cells.TextCell.applyNewSpan;
import static org.telegram.ui.Components.Premium.LimitReachedBottomSheet.TYPE_ACCOUNTS;

import android.content.Context;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Keep;

import org.telegram.PhoneFormat.PhoneFormat;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.BotWebViewVibrationEffect;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_account;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.SimpleActionBarDoneButton;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.Business.BusinessChatbotController;
import org.telegram.ui.Business.ChatbotsActivity;
import org.telegram.ui.Business.LocationActivity;
import org.telegram.ui.Business.OpeningHoursActivity;
import org.telegram.ui.Cells.EditTextCell;
import org.telegram.ui.Components.AlertsCreator;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.IconBackgroundColors;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.Premium.LimitReachedBottomSheet;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;
import org.telegram.ui.Components.UniversalRecyclerView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Objects;

import tw.nekomimi.nekogram.helpers.PasscodeHelper;

public class UserInfoActivity extends UniversalFragment implements NotificationCenter.NotificationCenterDelegate {

    private EditTextCell firstNameEdit;
    private EditTextCell lastNameEdit;
    private EditTextCell bioEdit;

    private int bioInfoHash = Integer.MIN_VALUE;
    private CharSequence bioInfo;
    private CharSequence birthdayInfo;

    private ArrayList<TL_account.TL_connectedBot> bots = new ArrayList<>();

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.EditAccountInfo2);
    }

    private static final int done_button = 1;
    private SimpleActionBarDoneButton doneButton;

    public UniversalRecyclerView listView;

    @Override
    public boolean onFragmentCreate() {
        getNotificationCenter().addWeakObserver(this, NotificationCenter.userInfoDidLoad);
        getNotificationCenter().addWeakObserver(this, NotificationCenter.privacyRulesUpdated);
        getNotificationCenter().addWeakObserver(this, NotificationCenter.updateInterfaces);
        getNotificationCenter().addWeakObserver(this, NotificationCenter.updatedChatbot);
        getContactsController().loadPrivacySettings();
        BusinessChatbotController.getInstance(currentAccount).load(null);
        return super.onFragmentCreate();
    }

    @Override
    public void onFragmentDestroy() {
        getNotificationCenter().removeObserver(this, NotificationCenter.userInfoDidLoad);
        getNotificationCenter().removeObserver(this, NotificationCenter.privacyRulesUpdated);
        getNotificationCenter().removeObserver(this, NotificationCenter.updateInterfaces);
        getNotificationCenter().removeObserver(this, NotificationCenter.updatedChatbot);
        super.onFragmentDestroy();
        // Preserve the existing save-on-back behavior, but never silently retry a rejected batch.
        if (!saveFailed && !saveInFlight && hasChanges()) {
            processDone(false);
        }
    }

    private void openBioSettings() {
        presentFragment(new PrivacyControlActivity(ContactsController.PRIVACY_RULES_TYPE_BIO, true));
    }

    private void updateBioInfo() {
        final int oldBioInfoHash = bioInfoHash;
        final boolean hasBio = bioEdit != null && !TextUtils.isEmpty(bioEdit.getText());
        if (!hasBio) {
            bioInfo = getString(R.string.EditProfileBioInfo2);
            bioInfoHash = Objects.hash(0);
        } else {
            final ArrayList<TLRPC.PrivacyRule> bioRules = getContactsController().getPrivacyRules(ContactsController.PRIVACY_RULES_TYPE_BIO);
            if (bioRules == null) {
                bioInfo = getString(R.string.Loading);
                bioInfoHash = Objects.hash(1);
            } else {
                int type = -1, currentType = -1;
                Boolean premium = null, miniapps = null;
                boolean hadAllowContacts = false;
                int currentPlus = 0, currentMinus = 0;
                for (int a = 0; a < bioRules.size(); a++) {
                    final TLRPC.PrivacyRule rule = bioRules.get(a);
                    if (rule instanceof TLRPC.TL_privacyValueAllowChatParticipants) {
                        final TLRPC.TL_privacyValueAllowChatParticipants privacyValueAllowChatParticipants = (TLRPC.TL_privacyValueAllowChatParticipants) rule;
                        for (int b = 0, N = privacyValueAllowChatParticipants.chats.size(); b < N; b++) {
                            final TLRPC.Chat chat = getMessagesController().getChat(privacyValueAllowChatParticipants.chats.get(b));
                            if (chat != null) {
                                currentPlus += Math.max(0, chat.participants_count - 1);
                            }
                        }
                    } else if (rule instanceof TLRPC.TL_privacyValueDisallowChatParticipants) {
                        final TLRPC.TL_privacyValueDisallowChatParticipants privacyValueDisallowChatParticipants = (TLRPC.TL_privacyValueDisallowChatParticipants) rule;
                        for (int b = 0, N = privacyValueDisallowChatParticipants.chats.size(); b < N; b++) {
                            final TLRPC.Chat chat = getMessagesController().getChat(privacyValueDisallowChatParticipants.chats.get(b));
                            if (chat != null) {
                                currentMinus += Math.max(0, chat.participants_count - 1);
                            }
                        }
                    } else if (rule instanceof TLRPC.TL_privacyValueAllowUsers) {
                        final TLRPC.TL_privacyValueAllowUsers privacyValueAllowUsers = (TLRPC.TL_privacyValueAllowUsers) rule;
                        currentPlus += privacyValueAllowUsers.users.size();
                    } else if (rule instanceof TLRPC.TL_privacyValueDisallowUsers) {
                        final TLRPC.TL_privacyValueDisallowUsers privacyValueDisallowUsers = (TLRPC.TL_privacyValueDisallowUsers) rule;
                        currentMinus += privacyValueDisallowUsers.users.size();
                    } else if (rule instanceof TLRPC.TL_privacyValueAllowAll) {
                        type = 0;
                    } else if (rule instanceof TLRPC.TL_privacyValueDisallowAll && !hadAllowContacts) {
                        type = 1;
                    } else if (rule instanceof TLRPC.TL_privacyValueAllowContacts) {
                        hadAllowContacts = true;
                        type = 2;
                    } else if (type == -1) {
                        if (rule instanceof TLRPC.TL_privacyValueAllowAll) {
                            type = 0;
                        } else if (rule instanceof TLRPC.TL_privacyValueDisallowAll && !hadAllowContacts) {
                            type = 1;
                        } else {
                            type = 2;
                        }
                    }
                }
                if (type == PrivacyControlActivity.TYPE_EVERYBODY || type == -1 && (currentMinus > 0 || miniapps != null && !miniapps)) {
                    currentType = PrivacyControlActivity.TYPE_EVERYBODY;
                } else if (type == PrivacyControlActivity.TYPE_CONTACTS || type == -1 && currentMinus > 0 && currentPlus > 0) {
                    currentType = PrivacyControlActivity.TYPE_CONTACTS;
                } else if (type == PrivacyControlActivity.TYPE_NOBODY || type == -1 && (currentPlus > 0 || miniapps != null && miniapps)) {
                    currentType = PrivacyControlActivity.TYPE_NOBODY;
                }

                if (currentType == PrivacyControlActivity.TYPE_EVERYBODY) {
                    if (currentMinus <= 0) {
                        bioInfo = replaceArrows(AndroidUtilities.replaceSingleTag(getString(R.string.EditProfileBioInfoEveryone), this::openBioSettings), true);
                    } else {
                        bioInfo = replaceArrows(AndroidUtilities.replaceSingleTag(formatString(R.string.EditProfileBioInfoEveryoneExcept, currentMinus), this::openBioSettings), true);
                    }
                } else if (currentType == PrivacyControlActivity.TYPE_CONTACTS) {
                    if (currentMinus <= 0 && currentPlus <= 0) {
                        bioInfo = replaceArrows(AndroidUtilities.replaceSingleTag(getString(R.string.EditProfileBioInfoContacts), this::openBioSettings), true);
                    } else {
                        String extra = "";
                        if (currentPlus > 0) {
                            extra += "+" + currentPlus;
                        }
                        if (currentMinus > 0) {
                            if (extra.length() > 0) extra += ", ";
                            extra += "-" + currentMinus;
                        }
                        bioInfo = replaceArrows(AndroidUtilities.replaceSingleTag(formatString(R.string.EditProfileBioInfoContactsExtra, extra), this::openBioSettings), true);
                    }
                } else if (currentType == PrivacyControlActivity.TYPE_EVERYBODY) {
                    if (currentPlus <= 0) {
                        bioInfo = replaceArrows(AndroidUtilities.replaceSingleTag(getString(R.string.EditProfileBioInfoNobody), this::openBioSettings), true);
                    } else {
                        bioInfo = replaceArrows(AndroidUtilities.replaceSingleTag(formatString(R.string.EditProfileBioInfoNobodyExcept, currentPlus), this::openBioSettings), true);
                    }
                } else {
                    bioInfo = AndroidUtilities.replaceSingleTag(getString(R.string.EditProfileBioInfoUnknown), this::openBioSettings);
                }
                bioInfoHash = Objects.hash(10 + currentType, currentPlus, currentMinus);
            }
        }
        if (oldBioInfoHash != bioInfoHash && listView != null) {
            listView.adapter.update(entryFinished);
        }
    }

    @Override
    protected boolean useSimpleActionBar() {
        return true;
    }

    @Override
    public View createView(Context context) {
        entryFinished = false;
        // Rebuilding fragment views (e.g. after a theme change) must preserve the unsaved draft.
        final boolean restoreDraft = valueSet && profileOwner == getUserConfig().getClientUserId();
        final String draftFirst = restoreDraft ? firstNameEdit.getText().toString() : "";
        final String draftLast = restoreDraft ? lastNameEdit.getText().toString() : "";
        final String draftBio = restoreDraft ? bioEdit.getText().toString() : "";
        if (!restoreDraft) valueSet = false;
        doneButton = null;
        setHasOwnBackground(true);
        firstNameEdit = new EditTextCell(context, getString(R.string.EditProfileFirstName), false, false, -1, resourceProvider) {
            @Override
            protected void onTextChanged(CharSequence newText) {
                super.onTextChanged(newText);
                checkDone(true);
            }
        };
        firstNameEdit.setDivider(true);
        firstNameEdit.hideKeyboardOnEnter();
        lastNameEdit = new EditTextCell(context, getString(R.string.EditProfileLastName), false, false, -1, resourceProvider) {
            @Override
            protected void onTextChanged(CharSequence newText) {
                super.onTextChanged(newText);
                checkDone(true);
            }
        };
        lastNameEdit.hideKeyboardOnEnter();
        bioEdit = new EditTextCell(context, getString(R.string.EditProfileBioHint2), true, false, getMessagesController().getAboutLimit(), resourceProvider) {
            @Override
            protected void onTextChanged(CharSequence newText) {
                super.onTextChanged(newText);
                checkDone(true);
                updateBioInfo();
            }
        };
        bioEdit.setShowLimitWhenEmpty(true);
        if (restoreDraft) {
            firstNameEdit.setText(draftFirst);
            lastNameEdit.setText(draftLast);
            bioEdit.setText(draftBio);
        }
        updateBioInfo();
        bioInfo = AndroidUtilities.replaceSingleTag(getString(R.string.EditProfileBioInfo2), this::openBioSettings);

        super.createView(context);
        this.listView = super.listView;
        // On entry the first editor must not acquire focus and ask the recycler
        // to reveal itself before the user has chosen a field.
        contentView.setFocusableInTouchMode(true);
        contentView.setDescendantFocusability(android.view.ViewGroup.FOCUS_BEFORE_DESCENDANTS);
        contentView.requestFocus();
        listView.setSettingsSections();
        listView.setSectionsDrawBackground(true);
        listView.setClipToPadding(false);
        if (parentLayout != null && parentLayout.isRightLayout()) {
            simpleActionBar.setBackButtonImage(R.drawable.ic_ab_close);
        }

        simpleActionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
            if (id == -1) {
                if (onBackPressed(true)) {
                    finishFragment();
                }
            } else if (id == done_button) {
                processDone(true);
            }
            }
        });
        doneButton = simpleActionBar.createDoneButton(done_button, LocaleController.getString(R.string.Save));
        updateEditAvailability(false);

        setValue();

        return fragmentView;
    }

    @Override
    protected RecyclerListView getListViewForSimpleGlass() {
        return listView;
    }

    private static final int BUTTON_BIRTHDAY = 1;
    private static final int BUTTON_REMOVE_BIRTHDAY = 2;
    private static final int BUTTON_CHANNEL = 3;
    private static final int BUTTON_HOURS = 4;
    private static final int BUTTON_LOCATION = 5;
    private static final int BUTTON_AI = 6;
    private static final int INFO_PHONE = 7;
    private static final int INFO_USERNAME = 8;
    private static final int INFO_BIRTHDAY = 9;
    private static final int BUTTON_ADD_ACCOUNT = 10;
    private static final int BUTTON_LOGOUT = 11;

    private final ArrayList<Integer> accountNumbers = new ArrayList<>();
    private void updateAccounts() {
        accountNumbers.clear();
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (PasscodeHelper.isAccountHidden(a)) continue;
            if (UserConfig.getInstance(a).isClientActivated() && currentAccount != a) {
                accountNumbers.add(a);
            }
        }
        Collections.sort(accountNumbers, (o1, o2) -> {
            long l1 = UserConfig.getInstance(o1).loginTime;
            long l2 = UserConfig.getInstance(o2).loginTime;
            if (l1 > l2) {
                return 1;
            } else if (l1 < l2) {
                return -1;
            }
            return 0;
        });
    }

    @Keep
    public int firstNameRow;
    @Keep
    public int lastNameRow;
    @Keep
    public int bioRow;
    @Keep
    public int birthdayRow;
    @Keep
    public int numberRow;
    @Keep
    public int usernameRow;
    @Keep
    public int channelRow;
    @Keep
    public int addAccountRow;
    @Keep
    public int logoutRow;

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        addAccountRow = -1;
        numberRow = -1;
        updateAccounts();

        items.add(UItem.asHeader(getString(R.string.EditProfileName)));
        firstNameRow = items.size();
        items.add(UItem.asCustom(firstNameEdit));
        lastNameRow = items.size();
        items.add(UItem.asCustom(lastNameEdit));
        items.add(UItem.asShadow(-1, null));
        bioRow = items.size();
        items.add(UItem.asCustom(bioEdit));
        items.add(UItem.asShadow(bioInfo));

        final TLRPC.User user = getUserConfig().getCurrentUser();
        items.add(UItem.asHeader(getString(R.string.EditAccountInfoHeader)));
        if (user != null) {
            numberRow = items.size();
            items.add(SettingsActivity.SettingCell.Factory.of(INFO_PHONE, IconBackgroundColors.GREEN.top, IconBackgroundColors.GREEN.bottom, R.drawable.settings_calls, PhoneFormat.getInstance().format("+" + user.phone), getString(R.string.TapToChangePhone)));
        }
        usernameRow = items.size();
        if (UserObject.getPublicUsername(user) != null) {
            items.add(SettingsActivity.SettingCell.Factory.of(INFO_USERNAME, IconBackgroundColors.ORANGE.top, IconBackgroundColors.ORANGE.bottom, R.drawable.filled_chatlist_mention, "@" + UserObject.getPublicUsername(user), getString(R.string.Username)));
        } else {
            items.add(SettingsActivity.SettingCell.Factory.of(INFO_USERNAME, IconBackgroundColors.ORANGE.top, IconBackgroundColors.ORANGE.bottom, R.drawable.filled_chatlist_mention, getString(R.string.AddUsername), null));
        }
        birthdayRow = items.size();
        if (birthday != null) {
            items.add(SettingsActivity.SettingCell.Factory.of(INFO_BIRTHDAY, IconBackgroundColors.BLUE.top, IconBackgroundColors.BLUE.bottom, R.drawable.filled_birthday, birthdayString(birthday), getString(R.string.ContactBirthday)));
        } else {
            items.add(SettingsActivity.SettingCell.Factory.of(INFO_BIRTHDAY, IconBackgroundColors.BLUE.top, IconBackgroundColors.BLUE.bottom, R.drawable.filled_birthday, getString(R.string.AddBirthday), null));
        }
        if (!getContactsController().getLoadingPrivacyInfo(ContactsController.PRIVACY_RULES_TYPE_BIRTHDAY)) {
            ArrayList<TLRPC.PrivacyRule> rules = getContactsController().getPrivacyRules(ContactsController.PRIVACY_RULES_TYPE_BIRTHDAY);
            if (rules != null && birthdayInfo == null) {
                String string = getString(R.string.EditProfileBirthdayInfoContacts);
                if (!rules.isEmpty()) {
                    for (int i = 0; i < rules.size(); ++i) {
                        if (rules.get(i) instanceof TLRPC.TL_privacyValueAllowContacts) {
                            string = getString(R.string.EditProfileBirthdayInfoContacts);
                            break;
                        }
                        if (rules.get(i) instanceof TLRPC.TL_privacyValueAllowAll || rules.get(i) instanceof TLRPC.TL_privacyValueDisallowAll) {
                            string = getString(R.string.EditProfileBirthdayInfo);
                        }
                    }
                }
                birthdayInfo = AndroidUtilities.replaceArrows(AndroidUtilities.replaceSingleTag(string, () -> {
                    presentFragment(new PrivacyControlActivity(PrivacyControlActivity.PRIVACY_RULES_TYPE_BIRTHDAY));
                }), true);
            }
        }
        items.add(UItem.asShadow(birthdayInfo));

        channelRow = items.size();
        if (channel == null) {
            items.add(SettingsActivity.SettingCell.Factory.of(BUTTON_CHANNEL, IconBackgroundColors.ORANGE.top, IconBackgroundColors.ORANGE.bottom, R.drawable.msg_filled_menu_channels, getString(R.string.EditProfileChannelTitle), null, getString(R.string.EditProfileChannelAdd)));
        } else {
            items.add(SettingsActivity.SettingCell.Factory.of(BUTTON_CHANNEL, IconBackgroundColors.ORANGE.top, IconBackgroundColors.ORANGE.bottom, R.drawable.msg_filled_menu_channels, getString(R.string.EditProfileChannelTitle), channel.title));
        }
        if (hadHours) {
            items.add(SettingsActivity.SettingCell.Factory.of(BUTTON_HOURS, IconBackgroundColors.ORANGE_DEEP.top, IconBackgroundColors.ORANGE_DEEP.bottom, R.drawable.filled_premium_hours, getString(R.string.EditProfileHours)));
        }
        if (hadLocation) {
            items.add(SettingsActivity.SettingCell.Factory.of(BUTTON_LOCATION, IconBackgroundColors.RED.top, IconBackgroundColors.RED.bottom, R.drawable.filled_location, getString(R.string.EditProfileLocation)));
        }
        if (bots != null && !bots.isEmpty()) {
            final StringBuilder value = new StringBuilder();
            for (final TL_account.TL_connectedBot bot : bots) {
                final TLRPC.User botUser = MessagesController.getInstance(currentAccount).getUser(bot.bot_id);
                if (botUser != null) {
                    if (value.length() > 0) value.append(", ");
                    value.append(UserObject.getUserName(botUser));
                }
            }
            items.add(SettingsActivity.SettingCell.Factory.of(BUTTON_AI, IconBackgroundColors.PURPLE.top, IconBackgroundColors.PURPLE.bottom, R.drawable.premium_ai_editor, getString(R.string.EditProfileChatAutomation), value));
        } else {
            items.add(SettingsActivity.SettingCell.Factory.of(BUTTON_AI, IconBackgroundColors.PURPLE.top, IconBackgroundColors.PURPLE.bottom, R.drawable.premium_ai_editor, applyNewSpan(getString(R.string.EditProfileChatAutomation))));
        }
        items.add(UItem.asShadow(-3, getString(R.string.EditProfileChatAutomationInfo)));
        final boolean hasAddAccount = UserConfig.getActivatedAccountsCount() < UserConfig.MAX_ACCOUNT_COUNT;
        if (hasAddAccount) {
            addAccountRow = items.size();
            items.add(InfoCell.Factory.of(BUTTON_ADD_ACCOUNT, R.drawable.outline_add_account, getString(R.string.AddAccount), null, 0).accent());
        }
        if (!accountNumbers.isEmpty()) {
            if (!hasAddAccount) {
                items.add(UItem.asHeader(getString(R.string.SettingsAccounts)));
            }
            for (int i = 0; i < accountNumbers.size(); ++i) {
                items.add(SettingsActivity.AccountCell.Factory.of(i, accountNumbers.get(i)));
            }
            if (!UserConfig.hasPremiumOnAccounts()) {
                final int moreAccounts = Math.max(0, UserConfig.getMaxAccountCount() - UserConfig.getActivatedAccountsCount());
                items.add(UItem.asShadow(
                    TextUtils.concat(
                        moreAccounts > 0 ? LocaleController.formatPluralStringComma("AddAccountInfo1", moreAccounts) + " " : "",
                        replaceSingleTag(LocaleController.formatPluralStringComma("AddAccountInfo2", UserConfig.getMaxAccountCount()), () -> {
                            presentFragment(new PremiumPreviewFragment("add_account"));
                        })
                    )
                ));
            } else {
                items.add(UItem.asShadow(null));
            }
        }
        logoutRow = items.size();
        items.add(InfoCell.Factory.of(BUTTON_LOGOUT, R.drawable.msg_leave, getString(R.string.LogOut), null, 0).red());
        items.add(UItem.asShadow(-4, null));
    }

    public static String birthdayString(TL_account.TL_birthday birthday) {
        if (birthday == null) {
            return "—";
        }
        if ((birthday.flags & 1) != 0) {
            Calendar calendar = Calendar.getInstance();
            calendar.set(Calendar.YEAR, birthday.year);
            calendar.set(Calendar.MONTH, birthday.month - 1);
            calendar.set(Calendar.DAY_OF_MONTH, birthday.day);
            return LocaleController.getInstance().getFormatterBoostExpired().format(calendar.getTimeInMillis());
        } else {
            Calendar calendar = Calendar.getInstance();
            calendar.set(Calendar.MONTH, birthday.month - 1);
            calendar.set(Calendar.DAY_OF_MONTH, birthday.day);
            return LocaleController.getInstance().getFormatterDayMonth().format(calendar.getTimeInMillis());
        }
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == BUTTON_ADD_ACCOUNT) {
            int freeAccounts = 0;
            Integer availableAccount = null;
            for (int a = UserConfig.MAX_ACCOUNT_COUNT - 1; a >= 0; a--) {
                if (!UserConfig.getInstance(a).isClientActivated()) {
                    freeAccounts++;
                    if (availableAccount == null) {
                        availableAccount = a;
                    }
                }
            }
            if (!UserConfig.hasPremiumOnAccounts()) {
                freeAccounts -= (UserConfig.MAX_ACCOUNT_COUNT - UserConfig.MAX_ACCOUNT_DEFAULT_COUNT);
            }
            if (freeAccounts > 0 && availableAccount != null) {
                presentFragment(new LoginActivity(availableAccount));
            } else if (!UserConfig.hasPremiumOnAccounts()) {
                showDialog(new LimitReachedBottomSheet(this, getContext(), TYPE_ACCOUNTS, currentAccount, null));
            }
        } else if (item.instanceOf(SettingsActivity.AccountCell.Factory.class)) {
            final int account = item.intValue;
            if (LaunchActivity.instance != null) {
                LaunchActivity.instance.switchToAccount(account, true);
            }
        } else if (item.id == BUTTON_BIRTHDAY || item.id == INFO_BIRTHDAY) {
            if (!profileReady() || saveInFlight) return;
            showDialog(AlertsCreator.createBirthdayPickerDialog(
                getContext(),
                getString(R.string.EditProfileBirthdayTitle),
                getString(R.string.EditProfileBirthdayButton),
                birthday,
                selectedBirthday -> {
                    if (!profileReady() || saveInFlight || isFinished) return;
                    birthday = selectedBirthday;
                    if (listView != null) {
                        listView.adapter.update(entryFinished);
                    }
                    checkDone(true);
                },
                null,
                false, birthday != null, getResourceProvider()
            ).create());
        } else if (item.id == BUTTON_REMOVE_BIRTHDAY) {
            if (!profileReady() || saveInFlight) return;
            birthday = null;
            if (listView != null) {
                listView.adapter.update(entryFinished);
            }
            checkDone(true);
        } else if (item.id == BUTTON_CHANNEL) {
            if (!profileReady() || saveInFlight) return;
            presentFragment(new ChooseChannelFragment(
                channels,
                draftChannelId, chat -> {
                    if (!profileReady() || saveInFlight || isFinished) return;
                    long selected = chat == null ? 0 : chat.id;
                    if (draftChannelId == selected) return;
                    draftChannelId = selected;
                    channel = chat;
                    if (chat != null) {
                        BulletinFactory.of(this).createSimpleBulletin(R.raw.contact_check, getString(R.string.EditProfileChannelSet)).show();
                    }
                    checkDone(true);
                    if (listView != null) {
                        listView.adapter.update(entryFinished);
                    }
                }
            ));
//            showDialog(new ChooseChannel(this, channels, (channel == null ? 0 : channel.id), chat -> {
//                if (channel == chat) return;
//                channel = chat;
//                checkDone(true);
//                if (listView != null) {
//                    listView.adapter.update(entryFinished);
//                }
//            }));
        } else if (item.id == BUTTON_LOCATION) {
            presentFragment(new LocationActivity());
        } else if (item.id == BUTTON_HOURS) {
            presentFragment(new OpeningHoursActivity());
        } else if (item.id == BUTTON_AI) {
            presentFragment(new ChatbotsActivity());
        } else if (item.id == INFO_PHONE) {
            presentFragment(new ActionIntroActivity(ActionIntroActivity.ACTION_TYPE_CHANGE_PHONE_NUMBER));
        } else if (item.id == INFO_USERNAME) {
            presentFragment(new ChangeUsernameActivity());
        } else if (item.id == BUTTON_LOGOUT) {
            presentFragment(new LogoutActivity());
        }
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        final TLRPC.User user = getUserConfig().getCurrentUser();
        if (user == null || !item.instanceOf(SettingsActivity.SettingCell.Factory.class)) {
            return false;
        }
        final String text;
        final int copiedText;
        if (item.id == INFO_PHONE && !TextUtils.isEmpty(user.phone)) {
            text = "+" + user.phone;
            copiedText = R.string.PhoneCopied;
        } else if (item.id == INFO_USERNAME && UserObject.getPublicUsername(user) != null) {
            text = "@" + UserObject.getPublicUsername(user);
            copiedText = R.string.UsernameCopied;
        } else {
            return false;
        }
        ItemOptions.makeOptions(this, view)
            .setScrimViewBackground(listView.getClipBackground(view))
            .add(R.drawable.msg_copy, getString(R.string.Copy), () -> {
                if (AndroidUtilities.addToClipboard(text) && AndroidUtilities.shouldShowClipboardToast()) {
                    BulletinFactory.of(this).createCopyBulletin(getString(copiedText)).show();
                }
            })
            .show();
        return true;
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.userInfoDidLoad) {
            if (args.length > 0 && args[0] instanceof Long userId && userId == getUserConfig().getClientUserId()) setValue();
        } else if (id == NotificationCenter.updateInterfaces) {
            if (listView != null) {
                listView.adapter.update(entryFinished);
            }
        } else if (id == NotificationCenter.privacyRulesUpdated) {
            updateBioInfo();
            if (listView != null) {
                listView.adapter.update(entryFinished);
            }
        } else if (id == NotificationCenter.updatedChatbot) {
            final TL_account.connectedBots bots = BusinessChatbotController.getInstance(currentAccount).getValue();
            this.bots = bots != null && bots.connected_bots != null ? bots.connected_bots : new ArrayList<>();
            if (listView != null) {
                listView.adapter.update(entryFinished);
            }
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        channels.invalidate();
        channels.subscribe(() -> {
            if (listView != null) {
                listView.adapter.update(entryFinished);
            }
        });
        channels.fetch();
        birthdayInfo = null;
        setValue();
        if (listView != null) {
            listView.adapter.update(entryFinished);
        }
    }

    private String currentFirstName;
    private String currentLastName;
    private String currentBio;
    private TL_account.TL_birthday currentBirthday;
    private long currentChannel, draftChannelId;
    private long profileOwner;
    private boolean saveInFlight, saveFailed;

    private TL_account.TL_birthday birthday;
    private TLRPC.Chat channel;

    private boolean hadHours, hadLocation;

    private AdminedChannelsFetcher channels = new AdminedChannelsFetcher(currentAccount, true);

    private boolean entryFinished;

    @Override public void onTransitionAnimationEnd(boolean isOpen, boolean backward) {
        super.onTransitionAnimationEnd(isOpen, backward);
        if (isOpen) entryFinished = true;
    }

    @Override public void onBecomeFullyVisible() {
        super.onBecomeFullyVisible();
        entryFinished = true;
    }

    private boolean valueSet;

    private boolean profileReady() {
        return valueSet && profileOwner > 0 && profileOwner == getUserConfig().getClientUserId();
    }

    private void setValue() {
        if (valueSet || firstNameEdit == null || lastNameEdit == null || bioEdit == null || isFinished) return;

        final long selfId = getUserConfig().getClientUserId();
        final TLRPC.User ownUser = getUserConfig().getCurrentUser();
        if (selfId <= 0 || ownUser == null) return;
        TLRPC.UserFull userFull = getMessagesController().getUserFull(selfId);
        if (userFull == null) {
            getMessagesController().loadUserInfo(ownUser, true, getClassGuid());
            return;
        }

        TLRPC.User user = userFull.user == null ? ownUser : userFull.user;
        currentFirstName = Objects.toString(user.first_name, "");
        currentLastName = Objects.toString(user.last_name, "");
        currentBio = Objects.toString(userFull.about, "");
        firstNameEdit.setText(currentFirstName);
        lastNameEdit.setText(currentLastName);
        bioEdit.setText(currentBio);
        birthday = currentBirthday = userFull.birthday;
        currentChannel = (userFull.flags2 & 64) != 0 ? userFull.personal_channel_id : 0;
        // The channel object can be absent in a cold cache. Its ID is still the draft value.
        draftChannelId = currentChannel;
        channel = currentChannel == 0 ? null : getMessagesController().getChat(currentChannel);
        hadHours = userFull.business_work_hours != null;
        hadLocation = userFull.business_location != null;
        profileOwner = selfId;
        valueSet = true;
        updateEditAvailability(true);

        if (listView != null && listView.adapter != null) {
            listView.adapter.update(entryFinished);
        }
    }

    public boolean hasChanges() {
        return profileReady() && firstNameEdit != null && lastNameEdit != null && bioEdit != null && (
            !TextUtils.equals(currentFirstName, firstNameEdit.getText().toString()) ||
            !TextUtils.equals(currentLastName, lastNameEdit.getText().toString()) ||
            !TextUtils.equals(currentBio, bioEdit.getText().toString()) ||
            !birthdaysEqual(currentBirthday, birthday) ||
            currentChannel != draftChannelId
        );
    }

    public static boolean birthdaysEqual(TL_account.TL_birthday a, TL_account.TL_birthday b) {
        return !((a == null) == (b != null) || a != null && (a.day != b.day || a.month != b.month || a.year != b.year));
    }

    private void updateEditAvailability(boolean animated) {
        boolean enabled = profileReady() && !saveInFlight;
        firstNameEdit.editText.setEnabled(enabled);
        lastNameEdit.editText.setEnabled(enabled);
        bioEdit.editText.setEnabled(enabled);
        if (doneButton != null) doneButton.setLoading(saveInFlight, animated);
        checkDone(animated);
    }

    private void checkDone(boolean animated) {
        if (doneButton == null) return;
        doneButton.setActive(saveInFlight || hasChanges(), animated);
    }

    private int shiftDp = -4;
    private void processDone(boolean error) {
        if (saveInFlight || !profileReady() || !hasChanges()) return;
        if (TextUtils.isEmpty(firstNameEdit.getText())) {
            if (error) {
                BotWebViewVibrationEffect.APP_ERROR.vibrate();
                AndroidUtilities.shakeViewSpring(firstNameEdit, shiftDp = -shiftDp);
            }
            return;
        }
        final long owner = profileOwner;
        TLRPC.User user = getUserConfig().getCurrentUser();
        TLRPC.UserFull userFull = getMessagesController().getUserFull(owner);
        if (user == null || userFull == null) return;

        // Stage only changed fields. A failed operation must not touch the live cache or
        // make a successfully changed birthday/channel get sent again on the next Save.
        ArrayList<TLObject> requests = new ArrayList<>();
        TL_account.updateProfile profile = new TL_account.updateProfile();
        String first = firstNameEdit.getText().toString();
        String last = lastNameEdit.getText().toString();
        String about = bioEdit.getText().toString();
        if (!TextUtils.equals(currentFirstName, first)) {
            profile.flags |= 1;
            profile.first_name = first;
        }
        if (!TextUtils.equals(currentLastName, last)) {
            profile.flags |= 2;
            profile.last_name = last;
        }
        if (!TextUtils.equals(currentBio, about)) {
            profile.flags |= 4;
            profile.about = about;
        }
        if (profile.flags != 0) requests.add(profile);

        if (!birthdaysEqual(currentBirthday, birthday)) {
            TL_account.updateBirthday req = new TL_account.updateBirthday();
            if (birthday != null) {
                req.flags |= 1;
                req.birthday = birthday;
            }
            requests.add(req);
        }
        final long selectedChannelId = draftChannelId;
        if (currentChannel != selectedChannelId) {
            TL_account.updatePersonalChannel req = new TL_account.updatePersonalChannel();
            req.channel = MessagesController.getInputChannel(channel);
            requests.add(req);
        }
        if (requests.isEmpty()) return;

        saveInFlight = true;
        saveFailed = false;
        if (!isFinished) updateEditAvailability(true);
        final int[] remaining = {requests.size()};
        for (TLObject req : requests) {
            getConnectionsManager().sendRequest(req, (res, err) -> AndroidUtilities.runOnUIThread(() -> {
                // Account slots may be reused while the editor is closing.
                if (getUserConfig().getClientUserId() != owner) {
                    saveInFlight = false;
                    if (!isFinished) updateEditAvailability(false);
                    return;
                }
                boolean accepted = err == null && (req instanceof TL_account.updateProfile
                        ? res instanceof TLRPC.User updated && updated.id == owner
                        : res instanceof TLRPC.TL_boolTrue);
                if (accepted) {
                    TLRPC.UserFull full = getMessagesController().getUserFull(owner);
                    if (full == null) full = userFull;
                    if (req instanceof TL_account.updateProfile changed) {
                        TLRPC.User updated = (TLRPC.User) res;
                        getMessagesController().putUser(updated, false);
                        full.user = updated;
                        getMessagesStorage().putUsersAndChats(Collections.singletonList(updated), null, true, true);
                        if ((changed.flags & 1) != 0) {
                            currentFirstName = Objects.toString(updated.first_name, "");
                            if (!isFinished) firstNameEdit.setText(currentFirstName);
                        }
                        if ((changed.flags & 2) != 0) {
                            currentLastName = Objects.toString(updated.last_name, "");
                            if (!isFinished) lastNameEdit.setText(currentLastName);
                        }
                        if ((changed.flags & 4) != 0) {
                            full.about = changed.about;
                            full.flags = TextUtils.isEmpty(full.about) ? full.flags & ~2 : full.flags | 2;
                            currentBio = changed.about;
                        }
                    } else if (req instanceof TL_account.updateBirthday changed) {
                        full.birthday = changed.birthday;
                        full.flags2 = full.birthday == null ? full.flags2 & ~32 : full.flags2 | 32;
                        currentBirthday = changed.birthday;
                        getMessagesController().invalidateContentSettings();
                        getNotificationCenter().postNotificationName(NotificationCenter.premiumPromoUpdated);
                    } else if (req instanceof TL_account.updatePersonalChannel) {
                        if (full.personal_channel_id != selectedChannelId) full.personal_channel_message = 0;
                        full.personal_channel_id = selectedChannelId;
                        full.flags2 = selectedChannelId == 0 ? full.flags2 & ~64 : full.flags2 | 64;
                        currentChannel = selectedChannelId;
                    }
                    getMessagesStorage().updateUserInfo(full, false);
                    getNotificationCenter().postNotificationName(NotificationCenter.mainUserInfoChanged);
                    getNotificationCenter().postNotificationName(NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_NAME);
                } else {
                    saveFailed = true;
                    if (!isFinished && getContext() != null) {
                        if (req instanceof TL_account.updateBirthday && err != null && err.text != null && err.text.startsWith("FLOOD_WAIT_")) {
                            showDialog(new AlertDialog.Builder(getContext(), resourceProvider)
                                    .setTitle(getString(R.string.PrivacyBirthdayTooOftenTitle))
                                    .setMessage(getString(R.string.PrivacyBirthdayTooOftenMessage))
                                    .setPositiveButton(getString(R.string.OK), null).create());
                        } else if (err != null) {
                            BulletinFactory.showError(err);
                        } else {
                            BulletinFactory.of(this).createErrorBulletin(getString(R.string.UnknownError)).show();
                        }
                    }
                }
                if (--remaining[0] == 0) {
                    saveInFlight = false;
                    if (!isFinished) {
                        updateEditAvailability(true);
                        if (!saveFailed && !hasChanges()) finishFragment();
                    }
                }
            }), ConnectionsManager.RequestFlagDoNotWaitFloodWait);
        }
    }

    public static class AdminedChannelsFetcher {
        public final int currentAccount;
        public final boolean for_personal;
        public AdminedChannelsFetcher(int currentAccount, boolean for_personal) {
            this.currentAccount = currentAccount;
            this.for_personal = for_personal;
        }

        public boolean loaded, loading;
        public final ArrayList<TLRPC.Chat> chats = new ArrayList<>();

        public void invalidate() {
            loaded = false;
        }

        public void fetch() {
            if (loaded || loading) return;
            loading = true;
            TLRPC.TL_channels_getAdminedPublicChannels req = new TLRPC.TL_channels_getAdminedPublicChannels();
            req.for_personal = for_personal;
            ConnectionsManager.getInstance(currentAccount).sendRequest(req, (res, err) -> AndroidUtilities.runOnUIThread(() -> {
                if (res instanceof TLRPC.messages_Chats) {
                    chats.clear();
                    chats.addAll(((TLRPC.messages_Chats) res).chats);
                }
                MessagesController.getInstance(currentAccount).putChats(chats, false);
                loading = false;
                loaded = true;
                for (Runnable callback : callbacks) {
                    callback.run();
                }
                callbacks.clear();
            }));
        }

        private ArrayList<Runnable> callbacks = new ArrayList<>();
        public void subscribe(Runnable whenDone) {
            if (loaded)
                whenDone.run();
            else
                callbacks.add(whenDone);
        }
    }

    private static class InfoCell extends LinearLayout implements Theme.Colorable {

        private final Theme.ResourcesProvider resourcesProvider;

        private final ImageView iconView;
        private final LinearLayout textLayout;
        private final TextView titleView;
        private final TextView subtitleView;
        private final ImageView icon2View;

        private boolean accent;
        private boolean red;

        public InfoCell(Context context, Theme.ResourcesProvider resourcesProvider) {
            super(context);
            setOrientation(HORIZONTAL);

            this.resourcesProvider = resourcesProvider;

            iconView = new ImageView(context);
            iconView.setScaleType(ImageView.ScaleType.CENTER);
            addView(iconView, LayoutHelper.createLinear(40, 40, Gravity.CENTER_VERTICAL | Gravity.LEFT, 12, 0, 12, 0));

            textLayout = new LinearLayout(context);
            textLayout.setOrientation(LinearLayout.VERTICAL);
            textLayout.setPadding(0, dp(10), 0, dp(10));
            addView(textLayout, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1.0f, Gravity.FILL_HORIZONTAL | Gravity.CENTER_VERTICAL, 0, 0, 32, 0));

            titleView = new TextView(context);
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
            textLayout.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.FILL_HORIZONTAL | Gravity.LEFT, 0, 0, 0, 0));

            subtitleView = new TextView(context);
            subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            textLayout.addView(subtitleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.FILL_HORIZONTAL | Gravity.LEFT, 0, 4.33f, 0, 0));

            icon2View = new ImageView(context);
            icon2View.setScaleType(ImageView.ScaleType.CENTER);
            addView(icon2View, LayoutHelper.createLinear(40, 40, Gravity.CENTER_VERTICAL | Gravity.RIGHT, 12, 0, 12, 0));
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(
                MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY),
                heightMeasureSpec
            );
        }

        private int appliedIconColor;

        @Override
        public void updateColors() {
            final int iconColor = Theme.getColor(red ? Theme.key_text_RedBold : accent ? Theme.key_windowBackgroundWhiteBlueText : Theme.key_windowBackgroundWhiteBlackText, resourcesProvider);
            if (iconColor != appliedIconColor || iconView.getColorFilter() == null || icon2View.getColorFilter() == null) {
                appliedIconColor = iconColor;
                iconView.setColorFilter(new PorterDuffColorFilter(iconColor, PorterDuff.Mode.SRC_IN));
                icon2View.setColorFilter(new PorterDuffColorFilter(iconColor, PorterDuff.Mode.SRC_IN));
            }
            titleView.setTextColor(Theme.getColor(red ? Theme.key_text_RedRegular : accent ? Theme.key_windowBackgroundWhiteBlueText : Theme.key_windowBackgroundWhiteBlackText, resourcesProvider));
            subtitleView.setTextColor(Theme.getColor(red ? Theme.key_text_RedRegular : accent ? Theme.key_windowBackgroundWhiteBlueText : Theme.key_windowBackgroundWhiteGrayText, resourcesProvider));
        }

        public void set(int icon, CharSequence title, CharSequence subtitle, boolean accent, boolean red, int icon2) {
            this.accent = accent;
            this.red = red;
            iconView.setImageResource(icon);
            if (icon2 != 0) {
                icon2View.setVisibility(View.VISIBLE);
                icon2View.setImageResource(icon2);
            } else {
                icon2View.setVisibility(View.GONE);
            }
            titleView.setText(title);
            subtitleView.setText(subtitle);
            subtitleView.setVisibility(TextUtils.isEmpty(subtitle) ? View.GONE : View.VISIBLE);
            final int p = dp(TextUtils.isEmpty(subtitle) ? 15 : 10);
            textLayout.setPadding(0, p, 0, p);
            updateColors();
        }

        public static class Factory extends UItem.UItemFactory<InfoCell> {
            static { setup(new Factory()); }

            @Override
            public InfoCell createView(Context context, RecyclerListView listView, int currentAccount, int classGuid, Theme.ResourcesProvider resourcesProvider) {
                return new InfoCell(context, resourcesProvider);
            }

            @Override
            public void bindView(View view, UItem item, boolean divider, UniversalAdapter adapter, UniversalRecyclerView listView) {
                ((InfoCell) view).set(item.iconResId, item.text, item.subtext, item.accent, item.red, item.intValue);
            }

            public static UItem of(int id, int icon, CharSequence title, CharSequence subtitle, int icon2) {
                final UItem item = UItem.ofFactory(Factory.class);
                item.id = id;
                item.iconResId = icon;
                item.text = title;
                item.subtext = subtitle;
                item.intValue = icon2;
                return item;
            }
        }
    }

    @Override
    public boolean isSupportEdgeToEdge() {
        return true;
    }
}
