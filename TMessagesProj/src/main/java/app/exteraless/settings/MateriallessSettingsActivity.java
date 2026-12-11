package app.exteraless.settings;

import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.R;
import org.telegram.messenger.browser.Browser;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenu;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextCell;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.LaunchActivity;

import app.exteraless.appearance.AppearanceConfig;
import app.exteraless.appearance.FloatingDockConfig;
import app.exteraless.appearance.NewYearHat;
import app.exteraless.features.BuiltInFeatures;
import app.exteraless.settingslist.MslConfig;
import tw.nekomimi.nekogram.helpers.AppRestartHelper;
import tw.nekomimi.nekogram.settings.BaseNekoSettingsActivity;
import tw.nekomimi.nekogram.ui.cells.HeaderCell;

/**
 * Корневой экран materialless. Устроен так же, как корневой экран exteraless
 * ({@link OpenExteraSettingsActivity}): About-шапка, затем карточки с иконками.
 * Здесь только то, что добавлено в форке: плавающий dock, список настроек и бейджи.
 * Настройки дока и списка настроек видны, только пока включён их выключатель.
 */
public class MateriallessSettingsActivity extends BaseNekoSettingsActivity {

    private static final int MENU_SEARCH = 2;

    private static final int TYPE_ABOUT = 100;

    private int aboutRow;

    private int dockHeaderRow;
    private int dockRow;
    private int dockSettingsRow;
    private int dockDividerRow;

    private int listHeaderRow;
    private int listRow;
    private int listSettingsRow;
    private int expressiveRow;
    private int listDividerRow;

    private int exteralessLinkRow;
    private int exteralessLinkDividerRow;

    private int splashSpeedRow;
    private int clientsHeaderRow;
    private int separateAyuRow;
    private int separateExteralessRow;
    private int clientsDividerRow;

    private int hatRow;

    private int pluginsHeaderRow;
    private int hideShortcutsRow;
    private int favStickersRow;
    private int pinnedRow;
    private int unlinkedStickersRow;
    private int inputPlateRow;
    private int inputPlateBlurRow;
    private int headerPlateRow;
    private int inAppHeaderRow;
    private int inAppRow;
    private int inAppSettingsRow;
    private int inAppDividerRow;
    private int motionHeaderRow;
    private int motionRow;
    private int motionSettingsRow;
    private int motionDividerRow;
    private int stickersHeaderRow;
    private int quickStickersRow;
    private int quickStickersSettingsRow;
    private int quickStickersDividerRow;
    private int pluginsDividerRow;

    private int badgesRow;
    private int badgesDividerRow;

    private int linksHeaderRow;
    private int channelRow;
    private int sourceRow;
    private int linksDividerRow;

    private static String tr(String ru, String en) {
        return FloatingDockConfig.tr(ru, en);
    }

    @Override
    protected void updateRows() {
        super.updateRows();

        aboutRow = addRow("about");

        // Когда exteraless не вынесен вкладкой в главные настройки, вход в него здесь.
        exteralessLinkRow = -1;
        exteralessLinkDividerRow = -1;
        if (!BuiltInFeatures.separateExteralessSettings()) {
            exteralessLinkRow = addRow("exteralessLink");
            exteralessLinkDividerRow = addRow();
        }

        dockHeaderRow = addRow("dockHeader");
        dockRow = addRow("floatingDock");
        dockSettingsRow = -1;
        if (AppearanceConfig.floatingDock.Bool()) {
            dockSettingsRow = addRow("floatingDockSettings");
        }
        dockDividerRow = addRow();

        listHeaderRow = addRow("settingsHeader");
        listRow = addRow("materialSettingsListSwitch");
        listSettingsRow = -1;
        if (MslConfig.enabled()) {
            listSettingsRow = addRow("materialSettingsList");
        }
        expressiveRow = addRow("expressiveSettings");
        listDividerRow = addRow();

        inAppHeaderRow = addRow("notificationsHeader");
        inAppRow = addRow("inAppNotifications");
        inAppSettingsRow = -1;
        if (BuiltInFeatures.inAppEnabled()) {
            inAppSettingsRow = addRow("inAppNotificationsSettings");
        }
        inAppDividerRow = addRow();

        motionHeaderRow = addRow("messagesHeader");
        motionRow = addRow("messageMotion");
        motionSettingsRow = -1;
        if (app.exteraless.features.MessageMotion.enabled()) {
            motionSettingsRow = addRow("messageMotionSettings");
        }
        motionDividerRow = addRow();

        stickersHeaderRow = addRow("stickersHeader");
        quickStickersRow = addRow("quickStickers");
        quickStickersSettingsRow = -1;
        if (app.exteraless.features.QuickStickers.enabled()) {
            quickStickersSettingsRow = addRow("quickStickersSettings");
        }
        favStickersRow = addRow("favStickers");
        unlinkedStickersRow = addRow("unlinkedStickers");
        quickStickersDividerRow = addRow();

        clientsHeaderRow = addRow("clientsHeader");
        separateAyuRow = addRow("separateAyuSettings");
        separateExteralessRow = addRow("separateExteralessSettings");
        clientsDividerRow = addRow();

        pluginsHeaderRow = addRow("pluginsHeader");
        hatRow = addRow("newYearHat");
        hideShortcutsRow = addRow("hideShortcuts");
        pinnedRow = addRow("unlimitedPinnedDialogs");
        inputPlateRow = addRow("inputPlate");
        inputPlateBlurRow = addRow("inputPlateBlur");
        headerPlateRow = addRow("headerPlate");
        splashSpeedRow = addRow("splashSpeed");
        pluginsDividerRow = addRow();

        badgesRow = addRow("badges");
        badgesDividerRow = addRow();

        linksHeaderRow = addRow("linksHeader");
        channelRow = addRow("channel");
        sourceRow = addRow("source");
        linksDividerRow = addRow();
    }

    /** Шапка прозрачная и не занимает места, как на корневом экране exteraless. */
    @Override
    public View createView(Context context) {
        View view = super.createView(context);
        if (actionBar != null && fragmentView instanceof FrameLayout) {
            actionBar.setBackground(null);
            actionBar.setCastShadows(false);
            actionBar.setAddToContainer(false);
            if (actionBar.getTitleTextView() != null) {
                actionBar.getTitleTextView().setAlpha(0f);
            }
            ((FrameLayout) fragmentView).addView(actionBar,
                    LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP));
        }
        if (actionBar != null) {
            final ActionBarMenu menu = actionBar.createMenu();
            menu.addItem(MENU_SEARCH, R.drawable.outline_header_search, getResourceProvider());
            actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
                @Override
                public void onItemClick(int id) {
                    if (id == -1) {
                        finishFragment();
                    } else if (id == MENU_SEARCH) {
                        showSettingsSearchDialog();
                    }
                }
            });
        }
        return view;
    }

    @Override
    protected void setupAdaptiveBackground() {
    }

    @Override
    protected boolean needActionBarBlur() {
        return false;
    }

    @Override
    public void onInsets(int left, int top, int right, int bottom) {
        if (listView != null) {
            listView.setPadding(0, top, 0, bottom);
            listView.setClipToPadding(false);
        }
    }

    @Override
    public void onResume() {
        updateRows();
        super.onResume();
    }

    @Override
    protected String getActionBarTitle() {
        return getString(R.string.OpenExtera);
    }

    @Override
    public int getSearchGuid() {
        return 29500;
    }

    @Override
    public int getSearchIcon() {
        return R.drawable.msg_settings_old;
    }

    @Override
    public String getSearchPrefix() {
        // «floatingDock» находится по строке OEAppearanceFloatingDock
        return "OEAppearance";
    }

    @Override
    protected String getKey() {
        return "materialless";
    }

    @Override
    protected BaseListAdapter createAdapter(Context context) {
        return new ListAdapter(context);
    }

    @Override
    protected void onItemClick(View view, int position, float x, float y) {
        if (position == dockRow) {
            boolean value = AppearanceConfig.floatingDock.toggleConfigBool();
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(value);
            }
            rebuildAfterToggle(dockRow, value);
            showRestartHint();
        } else if (position == dockSettingsRow) {
            presentFragment(new FloatingDockSettingsActivity(FloatingDockSettingsActivity.PAGE_MAIN));
        } else if (position == listRow) {
            boolean value = !MslConfig.enabled();
            MslConfig.setBool(MslConfig.KEY_ENABLED, value);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(value);
            }
            rebuildAfterToggle(listRow, value);
        } else if (position == listSettingsRow) {
            presentFragment(new MaterialSettingsListActivity());
        } else if (position == expressiveRow) {
            boolean value = !BuiltInFeatures.expressiveSettings();
            BuiltInFeatures.setBool(BuiltInFeatures.EXPRESSIVE_SETTINGS, value);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(value);
            }
            // главный экран настроек уже построен: пересобираем вьюхи всего стека
            if (getParentLayout() != null) {
                getParentLayout().rebuildAllFragmentViews(false, false);
            }
        } else if (position == splashSpeedRow) {
            final String[] options = {
                    tr("Быстро", "Fast"), tr("Обычно", "Normal"), tr("Медленно", "Slow")};
            showDialog(org.telegram.ui.Components.AlertsCreator.createSingleChoiceDialog(getParentActivity(),
                    options, tr("Скорость анимации запуска", "Launch animation speed"),
                    BuiltInFeatures.splashSpeed(), (d, which) -> {
                        BuiltInFeatures.setInt(BuiltInFeatures.SPLASH_SPEED, which);
                        if (listAdapter != null) {
                            listAdapter.notifyItemChanged(splashSpeedRow);
                        }
                    }));
        } else if (position == exteralessLinkRow) {
            presentFragment(new OpenExteraSettingsActivity());
        } else if (position == separateExteralessRow) {
            boolean value = !BuiltInFeatures.separateExteralessSettings();
            BuiltInFeatures.setBool(BuiltInFeatures.SEPARATE_EXTERALESS, value);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(value);
            }
            // вкладка в главных настройках и строка входа здесь меняются местами
            updateRows();
            if (listAdapter != null) {
                listAdapter.notifyDataSetChanged();
            }
            if (getParentLayout() != null) {
                getParentLayout().rebuildAllFragmentViews(false, false);
            }
        } else if (position == separateAyuRow) {
            boolean value = !BuiltInFeatures.separateAyuSettings();
            BuiltInFeatures.setBool(BuiltInFeatures.SEPARATE_AYU, value);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(value);
            }
            // пункт появляется или исчезает в главных настройках и в «Other»,
            // а они уже построены: пересобираем вьюхи всего стека
            if (getParentLayout() != null) {
                getParentLayout().rebuildAllFragmentViews(false, false);
            }
        } else if (position == hatRow) {
            boolean value = !NewYearHat.enabled();
            NewYearHat.setEnabled(value);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(value);
            }
            if (listAdapter != null) {
                listAdapter.notifyItemChanged(aboutRow);
            }
        } else if (position == hideShortcutsRow) {
            boolean value = !BuiltInFeatures.hideShortcuts();
            BuiltInFeatures.setBool(BuiltInFeatures.HIDE_SHORTCUTS, value);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(value);
            }
            // сразу пересобираем ярлыки: контакты уходят или возвращаются
            for (int a = 0; a < org.telegram.messenger.UserConfig.MAX_ACCOUNT_COUNT; a++) {
                if (org.telegram.messenger.UserConfig.getInstance(a).isClientActivated()) {
                    org.telegram.messenger.MediaDataController.getInstance(a).buildShortcuts();
                }
            }
        } else if (position == pinnedRow) {
            boolean value = tw.nekomimi.nekogram.NekoConfig.unlimitedPinnedDialogs.toggleConfigBool();
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(value);
            }
        } else if (position == unlinkedStickersRow) {
            // стикеры без привязки к паку: бывший плагин unlinked_stickers
            boolean value = !BuiltInFeatures.unlinkedStickers();
            BuiltInFeatures.setBool(BuiltInFeatures.UNLINKED_STICKERS, value);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(value);
            }
        } else if (position == inputPlateRow) {
            // подложка под панелью ввода: бывший плагин input_plate
            boolean value = !BuiltInFeatures.inputPlate();
            BuiltInFeatures.setBool(BuiltInFeatures.INPUT_PLATE, value);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(value);
            }
            BulletinFactory.of(this).createSimpleBulletin(R.raw.info,
                    tr("Переоткройте чат, чтобы применить", "Reopen the chat to apply")).show();
        } else if (position == headerPlateRow) {
            // общая подложка с блюром под всей шапкой чата
            boolean value = !BuiltInFeatures.headerPlate();
            BuiltInFeatures.setBool(BuiltInFeatures.HEADER_PLATE, value);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(value);
            }
            BulletinFactory.of(this).createSimpleBulletin(R.raw.info,
                    tr("Переоткройте чат, чтобы применить", "Reopen the chat to apply")).show();
        } else if (position == inputPlateBlurRow) {
            // блюр под прозрачной подложкой панели ввода
            boolean value = !BuiltInFeatures.inputPlateBlur();
            BuiltInFeatures.setBool(BuiltInFeatures.INPUT_PLATE_BLUR, value);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(value);
            }
            BulletinFactory.of(this).createSimpleBulletin(R.raw.info,
                    tr("Переоткройте чат, чтобы применить", "Reopen the chat to apply")).show();
        } else if (position == favStickersRow) {
            // безлимитные избранные стикеры: бывший плагин favstickers
            boolean value = tw.nekomimi.nekogram.NekoConfig.unlimitedFavedStickers.toggleConfigBool();
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(value);
            }
        } else if (position == inAppRow) {
            boolean value = !BuiltInFeatures.inAppEnabled();
            BuiltInFeatures.setBool(BuiltInFeatures.IN_APP, value);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(value);
            }
            rebuildAfterToggle(inAppRow, value);
        } else if (position == inAppSettingsRow) {
            presentFragment(new InAppNotificationsSettingsActivity());
        } else if (position == motionRow) {
            boolean value = !app.exteraless.features.MessageMotion.enabled();
            BuiltInFeatures.setBool(app.exteraless.features.MessageMotion.ENABLED, value);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(value);
            }
            rebuildAfterToggle(motionRow, value);
        } else if (position == motionSettingsRow) {
            presentFragment(new MessageMotionSettingsActivity());
        } else if (position == quickStickersRow) {
            boolean value = !app.exteraless.features.QuickStickers.enabled();
            BuiltInFeatures.setBool(app.exteraless.features.QuickStickers.ENABLED, value);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(value);
            }
            rebuildAfterToggle(quickStickersRow, value);
        } else if (position == quickStickersSettingsRow) {
            presentFragment(new QuickStickersSettingsActivity());
        } else if (position == badgesRow) {
            presentFragment(new BadgesAdminActivity());
        } else if (position == channelRow) {
            getMessagesController().openByUserName("oppochatt", this, 1);
        } else if (position == sourceRow) {
            Browser.openUrl(getParentActivity(), "https://github.com/bodyaga1/materialless");
        }
    }

    /** Пересобирает строки: пункт настроек под выключателем появляется или исчезает. */
    private void rebuildAfterToggle(int switchRow, boolean enabled) {
        updateRows();
        if (listAdapter == null) {
            return;
        }
        if (enabled) {
            listAdapter.notifyItemInserted(switchRow + 1);
        } else {
            listAdapter.notifyItemRemoved(switchRow + 1);
        }
        listAdapter.notifyItemChanged(switchRow);
    }

    private void showRestartHint() {
        if (getParentActivity() == null) {
            return;
        }
        BulletinFactory.of(this)
                .createSimpleBulletin(R.raw.info, getString(R.string.OEAppearanceNeedRestart),
                        getString(R.string.OEAppearanceRestartNow),
                        () -> {
                            Activity activity = getParentActivity();
                            if (activity != null) {
                                AppRestartHelper.triggerRebirth(activity,
                                        new Intent(activity, LaunchActivity.class));
                            }
                        })
                .show();
    }

    private class ListAdapter extends BaseListAdapter {

        public ListAdapter(Context context) {
            super(context);
        }

        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            if (viewType == TYPE_ABOUT) {
                AboutHeaderCell view = new AboutHeaderCell(mContext, false);
                view.setOnLogoClickListener(v -> showDialog(
                        new app.exteraless.updater.UpdaterSheet(MateriallessSettingsActivity.this)));
                view.setTag(RecyclerListView.TAG_NOT_SECTION);
                view.setLayoutParams(new RecyclerView.LayoutParams(
                        RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT));
                return new RecyclerListView.Holder(view);
            }
            return super.onCreateViewHolder(parent, viewType);
        }

        @Override
        public void onBindViewHolder(RecyclerView.ViewHolder holder, int position, boolean partial) {
            switch (holder.getItemViewType()) {
                case TYPE_ABOUT: {
                    if (holder.itemView instanceof AboutHeaderCell) {
                        ((AboutHeaderCell) holder.itemView).refreshHat();
                    }
                    break;
                }
                case TYPE_HEADER: {
                    HeaderCell cell = (HeaderCell) holder.itemView;
                    if (position == linksHeaderRow) {
                        cell.setText(getString(R.string.OpenExteraLinks));
                    } else if (position == pluginsHeaderRow) {
                        cell.setText(tr("Функции", "Features"));
                    } else if (position == dockHeaderRow) {
                        cell.setText("Dock");
                    } else if (position == listHeaderRow) {
                        cell.setText(tr("Настройки", "Settings"));
                    } else if (position == inAppHeaderRow) {
                        cell.setText(tr("Уведомления", "Notifications"));
                    } else if (position == motionHeaderRow) {
                        cell.setText(tr("Сообщения", "Messages"));
                    } else if (position == stickersHeaderRow) {
                        cell.setText(tr("Стикеры", "Stickers"));
                    } else if (position == clientsHeaderRow) {
                        cell.setText(tr("Клиенты", "Clients"));
                    }
                    break;
                }
                case TYPE_CHECK: {
                    TextCheckCell cell = (TextCheckCell) holder.itemView;
                    cell.setEnabled(true, null);
                    if (position == dockRow) {
                        cell.setTextAndCheck(getString(R.string.OEAppearanceFloatingDock),
                                AppearanceConfig.floatingDock.Bool(), dockSettingsRow != -1);
                        cell.setIcon(R.drawable.msg_home);
                    } else if (position == listRow) {
                        cell.setTextAndCheck(tr("Список настроек", "Settings list"),
                                MslConfig.enabled(), true);
                        cell.setIcon(R.drawable.msg_reorder);
                    } else if (position == expressiveRow) {
                        cell.setTextAndValueAndCheck(tr("Material 3 Expressive", "Material 3 Expressive"),
                                tr("Карточка профиля, плитки и баннер обновления на главном экране настроек",
                                        "Profile card, tiles and update banner on the main settings screen"),
                                BuiltInFeatures.expressiveSettings(), true, false);
                        cell.setIcon(R.drawable.msg_customize);
                    } else if (position == separateAyuRow) {
                        cell.setTextAndValueAndCheck(tr("Настройки Ayugram отдельно", "Separate Ayugram settings"),
                                tr("Вынести Ayumoments в отдельную вкладку «Настройки ayugram»",
                                        "Move Ayumoments to a separate “Ayugram settings” tab"),
                                BuiltInFeatures.separateAyuSettings(), true, true);
                        cell.setIcon(R.drawable.ayu_ghost);
                    } else if (position == separateExteralessRow) {
                        cell.setTextAndValueAndCheck(tr("Настройки exteraless отдельно", "Separate exteraless settings"),
                                tr("Показывать «Настройки exteraless» отдельной вкладкой в главных настройках",
                                        "Show “exteraless settings” as a separate tab in the main settings"),
                                BuiltInFeatures.separateExteralessSettings(), true, false);
                        cell.setIcon(R.drawable.msg_settings);
                    } else if (position == hatRow) {
                        cell.setTextAndCheck(tr("Новогодняя шапочка", "New Year hat"),
                                NewYearHat.enabled(), true);
                        cell.setIcon(R.drawable.msg_emoji_smiles);
                    } else if (position == hideShortcutsRow) {
                        cell.setTextAndCheck(tr("Скрыть ярлыки", "Hide shortcuts"),
                                BuiltInFeatures.hideShortcuts(), true);
                        cell.setIcon(R.drawable.msg_customize);
                    } else if (position == pinnedRow) {
                        cell.setTextAndCheck(tr("Безлимитные закреплённые чаты", "Unlimited pinned chats"),
                                tw.nekomimi.nekogram.NekoConfig.unlimitedPinnedDialogs.Bool(), true);
                        cell.setIcon(R.drawable.msg_pin);
                    } else if (position == unlinkedStickersRow) {
                        cell.setTextAndCheck(tr("Стикеры без привязки к паку", "Unlinked stickers"),
                                BuiltInFeatures.unlinkedStickers(), false);
                        cell.setIcon(R.drawable.msg_sticker);
                    } else if (position == inputPlateRow) {
                        cell.setTextAndCheck(tr("Подложка панели ввода", "Input plate"),
                                BuiltInFeatures.inputPlate(), true);
                        cell.setIcon(R.drawable.msg_customize);
                    } else if (position == headerPlateRow) {
                        cell.setTextAndCheck(tr("Подложка шапки чата", "Chat header plate"),
                                BuiltInFeatures.headerPlate(), true);
                        cell.setIcon(R.drawable.msg_customize);
                    } else if (position == inputPlateBlurRow) {
                        cell.setTextAndCheck(tr("Блюр подложки", "Input plate blur"),
                                BuiltInFeatures.inputPlateBlur(), true);
                        cell.setIcon(R.drawable.msg_customize);
                    } else if (position == favStickersRow) {
                        cell.setTextAndCheck(tr("Безлимитные избранные стикеры", "Unlimited favorite stickers"),
                                tw.nekomimi.nekogram.NekoConfig.unlimitedFavedStickers.Bool(), true);
                        cell.setIcon(R.drawable.msg_fave);
                    } else if (position == inAppRow) {
                        cell.setTextAndCheck(tr("Уведомления в приложении", "In-app notifications"),
                                BuiltInFeatures.inAppEnabled(), inAppSettingsRow != -1);
                        cell.setIcon(R.drawable.msg_notifications);
                    } else if (position == motionRow) {
                        cell.setTextAndCheck(tr("Анимации сообщений", "Message animations"),
                                app.exteraless.features.MessageMotion.enabled(), motionSettingsRow != -1);
                        cell.setIcon(R.drawable.msg_message);
                    } else if (position == quickStickersRow) {
                        cell.setTextAndCheck(tr("Быстрые стикеры", "Quick stickers"),
                                app.exteraless.features.QuickStickers.enabled(), true);
                        cell.setIcon(R.drawable.msg_sticker);
                    }
                    break;
                }
                case TYPE_TEXT: {
                    TextCell cell = (TextCell) holder.itemView;
                    if (position == exteralessLinkRow) {
                        cell.setTextAndIcon(tr("Настройки exteraless", "exteraless settings"),
                                R.drawable.msg_settings, false);
                    } else if (position == splashSpeedRow) {
                        final String[] names = {tr("Быстро", "Fast"), tr("Обычно", "Normal"), tr("Медленно", "Slow")};
                        cell.setTextAndValueAndIcon(tr("Скорость анимации запуска", "Launch animation speed"),
                                names[BuiltInFeatures.splashSpeed()], R.drawable.msg_autodelete, false);
                    } else if (position == dockSettingsRow) {
                        cell.setTextAndIcon(tr("Настройки dock", "Dock settings"),
                                R.drawable.msg_settings, false);
                    } else if (position == listSettingsRow) {
                        cell.setTextAndIcon(tr("Настройки списка", "List settings"),
                                R.drawable.msg_settings, true);
                    } else if (position == inAppSettingsRow) {
                        cell.setTextAndIcon(tr("Настройки уведомлений", "Notification settings"),
                                R.drawable.msg_settings, false);
                    } else if (position == motionSettingsRow) {
                        cell.setTextAndIcon(tr("Настройки анимаций", "Animation settings"),
                                R.drawable.msg_settings, false);
                    } else if (position == quickStickersSettingsRow) {
                        cell.setTextAndIcon(tr("Настройки стикеров", "Sticker settings"),
                                R.drawable.msg_settings, true);
                    } else if (position == badgesRow) {
                        cell.setTextAndIcon(getString(R.string.OpenExteraBadges),
                                R.drawable.msg_emoji_gem, false);
                    } else if (position == channelRow) {
                        cell.setTextAndValueAndIcon(getString(R.string.ProfileChannel),
                                "@oppochatt", R.drawable.msg_channel, true);
                    } else if (position == sourceRow) {
                        cell.setTextAndValueAndIcon(getString(R.string.OpenExteraSource),
                                "GitHub", R.drawable.msg_language, false);
                    }
                    // Метрики как у корневого экрана exteraless: иконка 21dp, текст 71dp.
                    cell.setImageLeft(21);
                    cell.setOffsetFromImage(71);
                    break;
                }
                case TYPE_INFO_PRIVACY: {
                    TextInfoPrivacyCell cell = (TextInfoPrivacyCell) holder.itemView;
                    if (position == linksDividerRow) {
                        cell.setText(null);
                        cell.setBackground(Theme.getThemedDrawable(mContext,
                                R.drawable.greydivider_bottom, Theme.key_windowBackgroundGrayShadow));
                    }
                    break;
                }
            }
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            int type = holder.getItemViewType();
            return type == TYPE_TEXT || type == TYPE_CHECK;
        }

        @Override
        public int getItemViewType(int position) {
            if (position == aboutRow) {
                return TYPE_ABOUT;
            } else if (position == linksHeaderRow || position == pluginsHeaderRow || position == dockHeaderRow
                    || position == listHeaderRow || position == inAppHeaderRow || position == motionHeaderRow
                    || position == stickersHeaderRow || position == clientsHeaderRow) {
                return TYPE_HEADER;
            } else if (position == splashSpeedRow || position == exteralessLinkRow) {
                return TYPE_TEXT;
            } else if (position == dockRow || position == listRow || position == expressiveRow || position == hatRow || position == separateAyuRow || position == separateExteralessRow
                    || position == hideShortcutsRow || position == favStickersRow || position == pinnedRow || position == inAppRow
                    || position == motionRow || position == quickStickersRow
                    || position == unlinkedStickersRow || position == inputPlateRow || position == inputPlateBlurRow || position == headerPlateRow) {
                return TYPE_CHECK;
            } else if (position == dockDividerRow || position == listDividerRow
                    || position == inAppDividerRow || position == motionDividerRow || position == quickStickersDividerRow
                    || position == exteralessLinkDividerRow || position == pluginsDividerRow || position == clientsDividerRow
                    || position == badgesDividerRow) {
                return TYPE_SHADOW;
            } else if (position == linksDividerRow) {
                return TYPE_INFO_PRIVACY;
            }
            return TYPE_TEXT;
        }
    }
}
