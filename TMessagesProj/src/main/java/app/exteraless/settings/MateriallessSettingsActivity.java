package app.exteraless.settings;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.LinearLayout;
import android.view.Gravity;

import androidx.recyclerview.widget.RecyclerView;

import org.telegram.ui.ActionBar.Theme;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.browser.Browser;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextDetailSettingsCell;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.LaunchActivity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.EnumSet;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;

import app.exteraless.appearance.AppearanceConfig;
import app.exteraless.appearance.ChatCardStyle;
import app.exteraless.appearance.FloatingDockConfig;
import app.exteraless.appearance.NewYearHat;
import app.exteraless.chats.ChatsConfig;
import app.exteraless.features.BuiltInFeatures;
import app.exteraless.features.MessageMotion;
import app.exteraless.features.QuickStickers;
import app.exteraless.premium.LocalPremiumReactions;
import app.exteraless.premium.SharedLocalPremium;
import app.exteraless.premium.ProfileDesignSync;
import app.exteraless.settingslist.PublicProfileDesign;
import app.exteraless.appearance.ComposerButtonShape;
import app.exteraless.settingslist.MslConfig;
import app.exteraless.settingslist.ExpressiveProfile;
import app.exteraless.settingslist.ProfileStudioEditor;
import app.exteraless.settingslist.ProfileStudioDraft;
import app.exteraless.settingslist.AvatarFrameStyle;
import app.exteraless.settingslist.AvatarPhotoCrop;
import org.telegram.ui.Components.ProfileActionsView;
import app.exteraless.settingslist.ProfileStudioSettings;
import app.exteraless.settingslist.ProfileStudioStyle;
import app.exteraless.settingslist.ExpressivePreference;
import app.exteraless.settingslist.ExpressiveStyle;
import app.exteraless.settingslist.ExpressiveActionSheet;
import tw.nekomimi.nekogram.NekoConfig;
import tw.nekomimi.nekogram.helpers.AppRestartHelper;
import tw.nekomimi.nekogram.settings.BaseNekoSettingsActivity;
import tw.nekomimi.nekogram.ui.cells.HeaderCell;
import xyz.nextalone.nagram.NaConfig;

/** One entry for all client settings, grouped by what they change. */
public class MateriallessSettingsActivity extends BaseNekoSettingsActivity {
    public static final int PAGE_MAIN = 0;
    public static final int PAGE_INTERFACE = 1;
    public static final int PAGE_CHATS = 2;
    public static final int PAGE_NOTIFICATIONS = 3;
    public static final int PAGE_LOCAL_PREMIUM = 4;
    private static final int MENU_SEARCH = 2;

    private static final class Row {
        int type, icon, style;
        String key, title, subtitle;
        Runnable action;
        BooleanSupplier checked;
        Boolean expanded;
    }

    private final int page;
    private boolean material;
    private int groupStyle, groupIndex;
    private final ArrayList<Row> rows = new ArrayList<>();
    private enum AppearanceGroup { MOTION, SURFACES, LAUNCH }
    private final EnumSet<AppearanceGroup> expandedAppearanceGroups = EnumSet.noneOf(AppearanceGroup.class);
    private final HashMap<String, String> searchTitles = new HashMap<>();
    private final LongConsumer premiumStateChanged = this::onPremiumStateChanged;

    private void onPremiumStateChanged(long userId) {
        if (page == PAGE_LOCAL_PREMIUM && !isFinished) {
            updateRows();
            if (listAdapter != null) listAdapter.notifyDataSetChanged();
        }
    }

    public MateriallessSettingsActivity() {
        this(PAGE_MAIN);
    }

    public MateriallessSettingsActivity(int page) {
        this.page = page;
    }

    private static String tr(String ru, String en) {
        return FloatingDockConfig.tr(ru, en);
    }

    private Row row(int type, String key, String title, String subtitle, int icon, Runnable action) {
        Row row = new Row();
        row.type = type;
        row.key = key;
        row.title = title;
        row.subtitle = subtitle;
        row.icon = icon;
        row.style = page == PAGE_MAIN || groupIndex >= 0 ? groupStyle : (key == null ? icon : key.hashCode());
        row.action = action;
        rows.add(row);
        if (key == null) addRow(); else addRow(key);
        return row;
    }

    private void header(String ru, String en) {
        if (!rows.isEmpty()) row(TYPE_SHADOW, null, null, null, 0, null);
        if (page != PAGE_MAIN) {
            groupStyle = app.exteraless.settingslist.SettingsSectionStyle.seed(++groupIndex);
        }
        row(TYPE_HEADER, null, tr(ru, en), null, 0, null);
    }

    private void mainHeader(String ru, String en, int style) {
        groupStyle = style;
        header(ru, en);
    }

    private void link(String key, String title, String subtitle, int icon, Runnable action) {
        row(TYPE_DETAIL_SETTINGS, key, title, subtitle, icon, action);
    }

    private void toggle(String key, String title, int icon, BooleanSupplier checked, Runnable action) {
        row(TYPE_CHECK, key, title, null, icon, action).checked = checked;
    }

    private static String[] plateNames() {
        return new String[]{tr("Классическая", "Classic"), "Telegram Liquid Glass", tr("Матовое стекло", "Frosted glass")};
    }

    private static String[] cardNames() {
        return new String[]{tr("Компактные", "Compact"), tr("Большие", "Large")};
    }

    private static String[] scrollBlurStrengthNames() {
        return new String[]{tr("Мягкое", "Soft"), tr("Обычное", "Normal"), tr("Сильное", "Strong")};
    }

    @Override
    protected void updateRows() {
        super.updateRows();
        rows.clear();
        groupIndex = -1;
        groupStyle = 0;
        switch (page) {
            case PAGE_INTERFACE -> addAppearanceRows();
            case PAGE_CHATS -> addChatRows();
            case PAGE_LOCAL_PREMIUM -> addLocalPremiumRows();
            case PAGE_NOTIFICATIONS -> addNotificationRows();
            default -> addMainRows();
        }
        row(TYPE_SHADOW, null, null, null, 0, null);
    }

    @Override
    protected List<CollapsibleGroup> collapsibleGroups() {
        if (page != PAGE_INTERFACE) return Collections.emptyList();
        List<CollapsibleGroup> groups = new ArrayList<>();
        for (AppearanceGroup group : AppearanceGroup.values()) {
            groups.add(new CollapsibleGroup(() -> expandedAppearanceGroups.contains(group), expanded -> {
                if (expanded) expandedAppearanceGroups.add(group);
                else expandedAppearanceGroups.remove(group);
            }));
        }
        return groups;
    }

    private boolean advancedAppearance(AppearanceGroup group, String title, String detail, int icon) {
        boolean expanded = expandedAppearanceGroups.contains(group);
        row(TYPE_DETAIL_SETTINGS, null, title, (expanded ? tr("Свернуть", "Collapse") : tr("Раскрыть", "Expand")) + " · " + detail,
                icon, () -> {
                    if (!expandedAppearanceGroups.remove(group)) expandedAppearanceGroups.add(group);
                    updateRows();
                    if (listAdapter != null) listAdapter.notifyDataSetChanged();
                }).expanded = expanded;
        return expanded;
    }

    @Override
    protected void onSearchRowsBuilt() {
        searchTitles.clear();
        for (Row row : rows) if (row.key != null) searchTitles.put(row.key, row.title);
    }

    private void addAppearanceRows() {
        header("Стиль клиента", "Client style");
        toggle("materiallessRedesigns", tr("Редизайны materialless", "Materialless redesigns"), R.drawable.msg_theme,
                BuiltInFeatures::redesignsEnabled, this::toggleRedesigns);
        toggle("tapVibration", tr("Вибрация интерфейса", "Interface vibration"), R.drawable.msg_notifications,
                () -> !NekoConfig.disableVibration.Bool(), () -> NekoConfig.disableVibration.toggleConfigBool());
        if (!BuiltInFeatures.redesignsEnabled()) {
            return;
        }
        toggle("expressiveSettings", "Material 3 Expressive", R.drawable.msg_customize,
                BuiltInFeatures::expressiveSettings, () -> {
                    BuiltInFeatures.setBool(BuiltInFeatures.EXPRESSIVE_SETTINGS, !BuiltInFeatures.expressiveSettings());
                    refreshDesign();
                });
        link("appearance", tr("Темы и компоненты интерфейса", "Themes and interface components"),
                tr("Material, аватары, папки и значки", "Material, avatars, folders and icons"), R.drawable.msg_theme,
                () -> presentFragment(new OpenExteraAppearanceActivity()));
        link("cardSize", tr("Размер карточек настроек", "Settings card size"),
                cardNames()[BuiltInFeatures.largeCards() ? 1 : 0], R.drawable.msg_list, this::chooseCardSize);
        link("fontFamily", tr("Шрифт интерфейса", "Interface font"),
                tr("Предпросмотр и импорт TTF или OTF", "Preview and import TTF or OTF"), R.drawable.msg_edit,
                () -> presentFragment(new MaterialFontsActivity()));
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            link("customAccents", tr("Акценты темы", "Theme accents"),
                    tr("Палитра Monet из своих цветов", "Monet palette from your colors"), R.drawable.msg_theme,
                    () -> presentFragment(new MaterialAccentActivity()));
        }
        if (BuiltInFeatures.expressiveSettings() && getUserConfig().getCurrentUser() != null) {
            link("profileStudio", ProfileStudioEditor.title(),
                    tr("Обложка, палитра и оформление профиля", "Cover, palette and profile layout"),
                    R.drawable.msg_customize, this::chooseProfileStudio);
        }

        if (getUserConfig().getCurrentUser() != null) {
            link("profilePublicDesign", tr("Публикация оформления", "Profile design publication"),
                    publicDesignSubtitle(), R.drawable.msg_openprofile, this::choosePublicProfileDesign);
        }

        toggle("savedMessagesHeaderButton", tr("Избранное в шапке", "Saved Messages in header"), R.drawable.msg_saved,
                () -> AppearanceConfig.savedMessagesHeaderButton.Bool(),
                () -> AppearanceConfig.savedMessagesHeaderButton.toggleConfigBool());
        toggle("pinInSelectionBar", tr("Закрепление в шапке выделения", "Pin in selection bar"), R.drawable.msg_pin,
                () -> AppearanceConfig.pinInSelectionBar.Bool(),
                () -> AppearanceConfig.pinInSelectionBar.toggleConfigBool());

        header("Навигация и настройки", "Navigation and settings");
        toggle("floatingDock", tr("Плавающая панель навигации", "Floating navigation dock"), R.drawable.msg_home,
                () -> AppearanceConfig.floatingDock.Bool(), () -> {
                    AppearanceConfig.floatingDock.toggleConfigBool();
                    showRestartHint();
                });
        link("floatingDockSettings", tr("Настройки панели навигации", "Dock settings"),
                tr("Кнопки, стили, порядок и цвета", "Buttons, styles, order and colors"), R.drawable.msg_home,
                () -> presentFragment(new FloatingDockSettingsActivity()));
        toggle("dialogsSearchLeft", tr("Лупа слева при прокрутке", "Collapse search to the left"), R.drawable.outline_header_search,
                BuiltInFeatures::searchLeft, () -> BuiltInFeatures.setBool(BuiltInFeatures.SEARCH_LEFT, !BuiltInFeatures.searchLeft()));
        toggle("dialogsDockSearchOnly", tr("Скрывать поиск сверху, если он есть в доке", "Hide top search when dock search is available"),
                R.drawable.outline_header_search, BuiltInFeatures::dockSearchOnly,
                () -> BuiltInFeatures.setBool(BuiltInFeatures.DOCK_SEARCH_ONLY, !BuiltInFeatures.dockSearchOnly()));
        toggle("dialogsGhostButton", tr("Кнопка «Призрак» в свободном углу", "Ghost button in the free corner"), R.drawable.ayu_ghost,
                BuiltInFeatures::ghostButton, () -> BuiltInFeatures.setBool(BuiltInFeatures.GHOST_BUTTON, !BuiltInFeatures.ghostButton()));
        toggle("materialSettingsListSwitch", tr("Настраиваемый список настроек", "Custom settings list"), R.drawable.msg_reorder,
                MslConfig::enabled, () -> MslConfig.setBool(MslConfig.KEY_ENABLED, !MslConfig.enabled()));
        link("materialSettingsList", tr("Настройки списка", "List settings"),
                tr("Группы, порядок и скрытые пункты", "Groups, order and hidden items"), R.drawable.msg_reorder,
                () -> presentFragment(new MaterialSettingsListActivity()));
        if (BuiltInFeatures.expressiveSettings()) {
            toggle("hideUnusedSettings", tr("Скрыть дополнительные функции", "Hide extra features"), R.drawable.msg_customize,
                    BuiltInFeatures::hideUnusedSettings, () -> changePlate(BuiltInFeatures.HIDE_UNUSED_SETTINGS, !BuiltInFeatures.hideUnusedSettings()));
        }
        toggle("hideShortcuts", tr("Скрыть ярлыки чатов", "Hide chat shortcuts"), R.drawable.msg_customize,
                BuiltInFeatures::hideShortcuts, () -> {
                    BuiltInFeatures.setBool(BuiltInFeatures.HIDE_SHORTCUTS, !BuiltInFeatures.hideShortcuts());
                    for (int a = 0; a < org.telegram.messenger.UserConfig.MAX_ACCOUNT_COUNT; a++) {
                        if (org.telegram.messenger.UserConfig.getInstance(a).isClientActivated()) {
                            org.telegram.messenger.MediaDataController.getInstance(a).buildShortcuts();
                        }
                    }
                });

        header("Анимации и переходы", "Motion and transitions");
        if (advancedAppearance(AppearanceGroup.MOTION, tr("Настроить анимации", "Customize animations"),
                tr("Скорость, переходы и прокрутка", "Speed, transitions and scrolling"), R.drawable.msg_speed)) {
            link("animationStudio", AnimationStudioActivity.title(),
                    AnimationStudioActivity.name(app.exteraless.appearance.MaterialMotion.preset()), R.drawable.msg_speed,
                    () -> presentFragment(new AnimationStudioActivity()));
            toggle("materialMotion", tr("Анимации Material", "Material animations"), R.drawable.msg_autodelete,
                    BuiltInFeatures::materialMotion, () -> BuiltInFeatures.setBool(BuiltInFeatures.MATERIAL_MOTION, !BuiltInFeatures.materialMotion()));
            toggle("springNavigation", tr("Плавные переходы экранов", "Smooth screen transitions"), R.drawable.msg_speed,
                    BuiltInFeatures::springNavigation, () -> BuiltInFeatures.setBool(BuiltInFeatures.SPRING_NAVIGATION, !BuiltInFeatures.springNavigation()));
            link("sectionAnimationEditor", tr("Переходы экранов", "Screen transitions"),
                    tr("Пресеты, скорость и предпросмотр", "Presets, speed and preview"), R.drawable.msg_speed,
                    () -> presentFragment(new SectionAnimationSettingsActivity()));
            toggle("profileDropdownMotion", tr("Анимация открытия профилей", "Profile opening animation"), R.drawable.msg_openprofile,
                    BuiltInFeatures::profileDropdownMotion, () -> BuiltInFeatures.setBool(BuiltInFeatures.PROFILE_DROPDOWN_MOTION, !BuiltInFeatures.profileDropdownMotion()));
            toggle("settingsCardCollapse", tr("Сворачивание карточки настроек", "Collapsing settings card"), R.drawable.msg_openprofile,
                    BuiltInFeatures::settingsCardCollapse, () -> BuiltInFeatures.setBool(BuiltInFeatures.SETTINGS_CARD_COLLAPSE, !BuiltInFeatures.settingsCardCollapse()));
            toggle("scrollAppear", tr("Появление карточек при прокрутке", "Card appearance on scroll"), R.drawable.msg_list,
                    BuiltInFeatures::scrollAppear, () -> BuiltInFeatures.setBool(BuiltInFeatures.SCROLL_APPEAR, !BuiltInFeatures.scrollAppear()));
            link("scrollAnimationEditor", tr("Редактор анимаций списков", "List animation editor"),
                    tr("Скорость, масштаб, смещение и пружина", "Speed, scale, travel and spring"), R.drawable.msg_speed,
                    () -> presentFragment(new ScrollAnimationSettingsActivity()));
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                toggle("scrollBlur", tr("Размытие при прокрутке", "Motion blur on scroll"), R.drawable.msg_list,
                        BuiltInFeatures::scrollBlur, () -> BuiltInFeatures.setBool(BuiltInFeatures.SCROLL_BLUR, !BuiltInFeatures.scrollBlur()));
                link("scrollBlurStrength", tr("Интенсивность размытия в движении", "Motion blur intensity"),
                        scrollBlurStrengthNames()[BuiltInFeatures.scrollBlurStrength()], R.drawable.msg_list, this::chooseScrollBlurStrength);
            }
        }

        header("Подложки и чаты", "Surfaces and chats");
        if (advancedAppearance(AppearanceGroup.SURFACES, tr("Настроить панели и карточки", "Customize surfaces and cards"),
                tr("Фон, размытие, шапка и поле ввода", "Background, blur, header and composer"), R.drawable.msg_theme)) {
            link("headerStyle", app.exteraless.appearance.HeaderStylePicker.title(),
                    app.exteraless.appearance.HeaderStylePicker.name(BuiltInFeatures.headerStyle()), R.drawable.msg_customize,
                    () -> {
                        if (getParentActivity() != null) showDialog(app.exteraless.appearance.HeaderStylePicker.create(
                                getParentActivity(), getResourceProvider(), this::refreshDesign));
                    });
            link("plateStyle", tr("Стиль подложек", "Surface style"), plateNames()[BuiltInFeatures.plateStyle()],
                    R.drawable.msg_theme, this::choosePlateStyle);
            toggle("headerSurface", tr("Общий фон шапок", "Header backdrop"), R.drawable.msg_customize,
                    BuiltInFeatures::headerSurface, () -> changePlate(BuiltInFeatures.HEADER_SURFACE, !BuiltInFeatures.headerSurface()));
            toggle("headerPlate", tr("Подложка шапки чата", "Chat header plate"), R.drawable.msg_customize,
                    BuiltInFeatures::headerPlate, () -> changePlate(BuiltInFeatures.HEADER_PLATE, !BuiltInFeatures.headerPlate()));
            toggle("headerPlateBlur", tr("Размытие под шапкой", "Blur behind the header"), R.drawable.msg_customize,
                    BuiltInFeatures::headerPlateBlur, () -> changePlate(BuiltInFeatures.HEADER_PLATE_BLUR, !BuiltInFeatures.headerPlateBlur()));
            toggle("chatHeaderStackBlur", tr("Размытие всей шапки чата", "Blur the entire chat header"), R.drawable.msg_customize,
                    BuiltInFeatures::chatHeaderStackBlur, () -> changePlate(BuiltInFeatures.CHAT_HEADER_STACK_BLUR, !BuiltInFeatures.chatHeaderStackBlur()));
            toggle("groupHeaderButtons", tr("Объединять кнопки шапки", "Group header buttons"), R.drawable.msg_customize,
                    BuiltInFeatures::groupHeaderButtons, () -> changePlate(BuiltInFeatures.GROUP_HEADER_BUTTONS, !BuiltInFeatures.groupHeaderButtons()));
            toggle("bottomSurface", tr("Общий фон нижних панелей", "Bottom bar backdrop"), R.drawable.msg_customize,
                    BuiltInFeatures::bottomSurface, () -> changePlate(BuiltInFeatures.BOTTOM_SURFACE, !BuiltInFeatures.bottomSurface()));
            toggle("inputPlate", tr("Подложка панели ввода", "Input plate"), R.drawable.msg_customize,
                    BuiltInFeatures::inputPlate, () -> changePlate(BuiltInFeatures.INPUT_PLATE, !BuiltInFeatures.inputPlate()));
            link("composerButtonShape", ComposerButtonShape.title(),
                    ComposerButtonShape.name(BuiltInFeatures.composerButtonShape()), R.drawable.msg_customize,
                    () -> {
                        if (getParentActivity() != null) {
                            showDialog(ComposerButtonShape.create(getParentActivity(), getResourceProvider(), this::refreshDesign));
                        }
                    });
            toggle("inputPlateBlur", tr("Размытие под панелью ввода", "Blur behind the composer"), R.drawable.msg_customize,
                    BuiltInFeatures::inputPlateBlur, () -> changePlate(BuiltInFeatures.INPUT_PLATE_BLUR, !BuiltInFeatures.inputPlateBlur()));
            toggle("separateMediaActions", tr("Раздельные кнопки выбора медиа", "Separate media selection buttons"), R.drawable.msg_customize,
                    BuiltInFeatures::separateMediaActions, () -> changePlate(BuiltInFeatures.SEPARATE_MEDIA_ACTIONS, !BuiltInFeatures.separateMediaActions()));
            toggle("chatCards", tr("Карточки чатов", "Chat cards"), R.drawable.msg_discussion,
                    ChatCardStyle::enabled, () -> {
                        ChatCardStyle.setEnabled(!ChatCardStyle.enabled());
                        refreshDesign();
                    });
            if (ChatCardStyle.enabled()) {
                link("chatBackdrop", tr("Фон списка чатов", "Chat list background"),
                        chatBackdropNames()[ChatCardStyle.getBackdropPreset()], R.drawable.msg_theme, this::chooseChatBackdrop);
            }
        }

        header("Запуск и украшения", "Launch and decoration");
        if (advancedAppearance(AppearanceGroup.LAUNCH, tr("Настроить запуск и украшения", "Customize launch and decorations"),
                tr("Заставка, вход и сезонные эффекты", "Splash, login and seasonal effects"), R.drawable.msg_emoji_smiles)) {
            toggle("newLoginDesign", tr("Новый дизайн входа", "New login design"), R.drawable.msg_customize,
                    () -> NaConfig.INSTANCE.getNewLoginDesign().Bool(),
                    () -> NaConfig.INSTANCE.getNewLoginDesign().toggleConfigBool());
            link("splashStyle", app.exteraless.appearance.LaunchAnimationPicker.title(),
                    app.exteraless.appearance.LaunchAnimationPicker.name(BuiltInFeatures.splashStyle()),
                    R.drawable.msg_autodelete, this::chooseSplashStyle);
            link("splashSpeed", tr("Скорость анимации запуска", "Launch animation speed"),
                    new String[]{tr("Быстро", "Fast"), tr("Обычно", "Normal"), tr("Медленно", "Slow")}[BuiltInFeatures.splashSpeed()],
                    R.drawable.msg_autodelete, this::chooseSplashSpeed);
            toggle("newYearHat", tr("Новогодняя шапочка", "New Year hat"), R.drawable.msg_emoji_smiles,
                    NewYearHat::enabled, () -> NewYearHat.setEnabled(!NewYearHat.enabled()));
            if (app.exteraless.badges.NewYearAnnouncement.canPreview(currentAccount)) {
                link("newYearAnnouncementPreview", tr("Предпросмотр новогоднего объявления", "Preview New Year announcement"),
                        tr("Тест без выдачи печати", "Test without issuing a seal"), R.drawable.msg_emoji_smiles,
                        () -> app.exteraless.badges.NewYearAnnouncement.showPreview(this));
            }
            toggle("hatTilt", tr("Наклонить шапочку вправо", "Tilt the hat to the right"), R.drawable.msg_emoji_smiles,
                    NewYearHat::tilted, () -> NewYearHat.setTilted(!NewYearHat.tilted()));
            toggle("selectionGarland", tr("Гирлянда на названии и при выборе чатов", "Title and chat selection lights"), R.drawable.deproko_baseline_lamp_filled_24,
                    BuiltInFeatures::garland, () -> BuiltInFeatures.setBool(BuiltInFeatures.GARLAND, !BuiltInFeatures.garland()));
        }

        if (AppearanceConfig.md3Player()) {
            header("Музыка", "Music");
            link("musicPlayerStyle", musicPlayerStyleTitle(), musicPlayerStyleNames()[AppearanceConfig.useExteraMusicPlayer() ? 1 : 0],
                    R.drawable.msg_filled_data_music, this::chooseMusicPlayerStyle);
        }
    }

    private void addChatRows() {
        toggle("hideViaBot", tr("Скрывать отметку через бота", "Hide via bot"), R.drawable.msg_customize,
                BuiltInFeatures::hideViaBot, () -> changePlate(BuiltInFeatures.HIDE_VIA_BOT, !BuiltInFeatures.hideViaBot()));
        header("Чаты и сообщения", "Chats and messages");
        link("chats", tr("Поведение чатов", "Chat behavior"),
                tr("Сообщения, поиск и поле ввода", "Messages, search and composer"), R.drawable.msg_discussion,
                () -> presentFragment(new OpenExteraChatsActivity()));
        link("menus", tr("Меню и действия", "Menus and actions"),
                tr("Команды чата и меню сообщений", "Chat actions and message menus"), R.drawable.msg_list,
                () -> presentFragment(new OpenExteraChatsActivity(OpenExteraChatsActivity.SCREEN_MENUS)));
        link("media", tr("Фото, видео и голосовые", "Photos, video and voice"),
                tr("Камера, качество и воспроизведение", "Camera, quality and playback"), R.drawable.msg_media,
                () -> presentFragment(new OpenExteraChatsActivity(OpenExteraChatsActivity.SCREEN_MEDIA)));
        link("hiding", tr("Скрытие элементов", "Hidden interface elements"),
                tr("Истории, кнопки и предложения", "Stories, buttons and suggestions"), R.drawable.msg_customize,
                () -> presentFragment(new OpenExteraChatsActivity(OpenExteraChatsActivity.SCREEN_HIDING)));
        toggle("nextChatPreview", tr("Карточка следующего чата", "Next chat preview"), R.drawable.msg_discussion,
                BuiltInFeatures::nextChatPreview, () -> BuiltInFeatures.setBool(BuiltInFeatures.NEXT_CHAT_PREVIEW, !BuiltInFeatures.nextChatPreview()));
        toggle("roundRecorderPanel", tr("Новый дизайн видеокружков", "New video message recorder"), R.drawable.msg_media,
                BuiltInFeatures::roundRecorderPanel,
                () -> BuiltInFeatures.setBool(BuiltInFeatures.ROUND_RECORDER_PANEL, !BuiltInFeatures.roundRecorderPanel()));
        link("localRoundVideoShape", tr("Форма видеокружков", "Video message shape"),
                localRoundVideoShapeNames()[app.exteraless.camera.LocalRoundVideoShape.selected()] + tr(" · Только у вас", " · Local only"),
                R.drawable.msg_media, this::chooseLocalRoundVideoShape);
        header("Безлимитные кружки", "Long video messages");
        toggle("longRoundEnabled", tr("Безлимитные кружки", "Long video messages"), R.drawable.msg_media,
                app.exteraless.camera.LongRoundConfig::enabled,
                () -> BuiltInFeatures.setBool(app.exteraless.camera.LongRoundConfig.ENABLED, !app.exteraless.camera.LongRoundConfig.enabled()));
        link("longRoundMinutes", tr("Максимальная запись", "Maximum recording"),
                longRoundMinuteLabel(app.exteraless.camera.LongRoundConfig.minutes()), R.drawable.msg_media,
                () -> chooseLongRoundDuration(true));
        link("longRoundSeconds", tr("Длина одного кружка", "Duration per video message"),
                app.exteraless.camera.LongRoundConfig.seconds() + tr(" сек.", " sec."), R.drawable.msg_media,
                () -> chooseLongRoundDuration(false));
        toggle("longRoundRing", tr("Кольцо и счётчик по кружкам", "Ring and part counter"), R.drawable.msg_customize,
                app.exteraless.camera.LongRoundConfig::ring,
                () -> BuiltInFeatures.setBool(app.exteraless.camera.LongRoundConfig.RING, !app.exteraless.camera.LongRoundConfig.ring()));
        toggle("longRoundProgress", tr("Уведомления о подготовке", "Preparation notifications"), R.drawable.msg_notifications,
                app.exteraless.camera.LongRoundConfig::progress,
                () -> BuiltInFeatures.setBool(app.exteraless.camera.LongRoundConfig.PROGRESS, !app.exteraless.camera.LongRoundConfig.progress()));
        header("Анимации", "Animations");
        toggle("messageMotion", tr("Анимации сообщений", "Message animations"), R.drawable.msg_message,
                MessageMotion::enabled, () -> BuiltInFeatures.setBool(MessageMotion.ENABLED, !MessageMotion.enabled()));
        link("messageMotionSettings", tr("Настройки анимаций", "Animation settings"),
                tr("Появление сообщений и прокрутка", "Message appearance and scrolling"), R.drawable.msg_message,
                () -> presentFragment(new MessageMotionSettingsActivity()));
        toggle("textAnimation", tr("Анимация текста при вводе", "Typing animation"), R.drawable.msg_edit,
                () -> ChatsConfig.textAnimation.Bool(), () -> ChatsConfig.textAnimation.toggleConfigBool());
        header("Стикеры", "Stickers");
        toggle("quickStickers", tr("Быстрые стикеры", "Quick stickers"), R.drawable.msg_sticker,
                QuickStickers::enabled, () -> BuiltInFeatures.setBool(QuickStickers.ENABLED, !QuickStickers.enabled()));
        link("quickStickersSettings", tr("Настройки быстрых стикеров", "Quick sticker settings"),
                tr("Подложка и скорость появления", "Background and appearance speed"), R.drawable.msg_sticker,
                () -> presentFragment(new QuickStickersSettingsActivity()));
        toggle("favStickers", tr("Безлимитные избранные стикеры", "Unlimited favorite stickers"), R.drawable.msg_fave,
                () -> NekoConfig.unlimitedFavedStickers.Bool(), () -> NekoConfig.unlimitedFavedStickers.toggleConfigBool());
        toggle("unlinkedStickers", tr("Стикеры без привязки к паку", "Unlinked stickers"), R.drawable.msg_sticker,
                BuiltInFeatures::unlinkedStickers, () -> BuiltInFeatures.setBool(BuiltInFeatures.UNLINKED_STICKERS, !BuiltInFeatures.unlinkedStickers()));
        header("Чаты и камера", "Chats and camera");
        toggle("saveCameraToGallery", tr("Сохранять фото и видео камеры", "Save camera media to gallery"), R.drawable.msg_gallery,
                () -> NekoConfig.saveCameraToGallery.Bool(), () -> NekoConfig.saveCameraToGallery.toggleConfigBool());
        toggle("dontScrollOnSend", tr("Не прокручивать чат при отправке", "Don't scroll chat on send"), R.drawable.msg_send,
                () -> NekoConfig.dontScrollOnSend.Bool(), () -> NekoConfig.dontScrollOnSend.toggleConfigBool());
    }

    private void addLocalPremiumRows() {
        header("Оформление и реакции", "Appearance and reactions");
        toggle("localPremium", tr("Локальный Premium", "Local Premium"), R.drawable.msg_emoji_gem,
                () -> NekoConfig.localPremium.Bool(), this::toggleLocalPremium);
        boolean linked = SharedLocalPremium.hasGiftSession(currentAccount);
        boolean premium = NekoConfig.localPremium.Bool();
        if (getUserConfig().getClientUserId() > 0) {
            long userId = getUserConfig().getClientUserId();
            row(TYPE_CHECK, "hideLocalPremiumNameDecoration", tr("Скрыть Premium-звезду", "Hide Premium star"),
                    tr("Скрывает также локальный эмодзи-статус. Для других пользователей materialless включите общий дизайн профиля.",
                            "Also hides the local emoji status. Share your profile design to hide the star for other materialless users."),
                    R.drawable.msg_emoji_gem, () -> {
                        if (getUserConfig().getClientUserId() == userId) SharedLocalPremium.setHideNameDecoration(currentAccount, !SharedLocalPremium.hideNameDecoration(userId));
                    }).checked = () -> SharedLocalPremium.hideNameDecoration(userId);
        }
        boolean published = linked && SharedLocalPremium.enabled(getUserConfig().getClientUserId());
        boolean pendingRemoval = SharedLocalPremium.pendingRevocation(getUserConfig().getClientUserId());
        String syncSubtitle = pendingRemoval ? (linked ? tr("Нажмите, чтобы повторить удаление.", "Tap to retry removal.")
                        : tr("Переподключите аккаунт только для удаления оформления.", "Relink your account solely to remove shared appearance."))
                        : premium ? (published ? tr("Оформление опубликовано. Реакции доступны в личных чатах.",
                                "Appearance is published. Reactions are available in private chats.")
                        : SharedLocalPremium.needsAppearanceReview(getUserConfig().getClientUserId())
                                ? tr("Синхронизация оформления требует повторного подтверждения. Ранее опубликованное оформление может оставаться доступным. Нажмите для проверки привязки.",
                                        "Appearance sync needs approval again. Previously shared appearance may still be visible. Tap to review linking.")
                                : tr("Подключает оформление и реакции через бота materialless.",
                                        "Connects appearance and reactions through the materialless bot."))
                        : tr("Подключи аккаунт, чтобы видеть реакции собеседника в личных чатах.",
                                "Link an account to see the other person's reactions in private chats.");
        if (SharedLocalPremium.otherPendingRevocations(getUserConfig().getClientUserId())) {
            syncSubtitle += "\n" + tr("Удаление оформления других аккаунтов ещё не подтверждено. Переключитесь на них или войдите снова для проверки.",
                    "Appearance removal for other accounts is not confirmed. Switch to or sign in to those accounts to check.");
        }
        if (NekoConfig.localPremium.Bool()) {
            syncSubtitle += "\n" + tr("В группах визуальные реакции видны только на этом устройстве.",
                    "In groups, visual reactions are visible only on this device.");
        }
        link("localPremiumReactions",
                pendingRemoval ? tr("Удаление общего оформления не подтверждено", "Shared appearance removal not confirmed")
                        : linked ? tr("Синхронизация materialless", "materialless sync") : tr("Подключить аккаунт", "Link account"),
                syncSubtitle, R.drawable.msg_reactions, this::linkLocalPremiumReactions);
        toggle("localPremiumFolderIcons", tr("Локальные значки папок", "Local folder icons"), R.drawable.msg_folders,
                () -> AppearanceConfig.localPremiumFolderIcons.Bool(), () -> {
                    AppearanceConfig.localPremiumFolderIcons.toggleConfigBool();
                    for (int account = 0; account < org.telegram.messenger.UserConfig.MAX_ACCOUNT_COUNT; account++) {
                        if (org.telegram.messenger.UserConfig.isValidAccount(account)) {
                            NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.localFolderIconsChanged);
                        }
                    }
                });
    }

    private void addNotificationRows() {
        header("В приложении", "In the app");
        toggle("inAppNotifications", tr("Уведомления в приложении", "In-app notifications"), R.drawable.msg_notifications,
                BuiltInFeatures::inAppEnabled, () -> BuiltInFeatures.setBool(BuiltInFeatures.IN_APP, !BuiltInFeatures.inAppEnabled()));
        link("inAppNotificationsSettings", tr("Настройки уведомлений", "Notification settings"),
                tr("Источники, положение, звук и вибрация", "Sources, position, sound and vibration"), R.drawable.msg_notifications,
                () -> presentFragment(new InAppNotificationsSettingsActivity()));
        header("Доставка уведомлений", "Notification delivery");
        if (android.os.Build.VERSION.SDK_INT >= 36) {
            toggle("liveUpdates", tr("Живые уведомления · Live Updates", "Live Updates"), R.drawable.msg_notifications,
                    () -> BuiltInFeatures.bool(app.exteraless.notifications.LiveUpdates.PREF_KEY, false), () -> {
                        String key = app.exteraless.notifications.LiveUpdates.PREF_KEY;
                        BuiltInFeatures.setBool(key, !BuiltInFeatures.bool(key, false));
                        app.exteraless.notifications.LiveUpdates.onPreferenceChanged();
                    });
        }
        link("pushServiceType", tr("Системные уведомления", "System notifications"),
                tr("Push-служба и работа в фоне", "Push service and background operation"), R.drawable.msg_notifications, () -> {
                    OpenExteraGeneralActivity target = new OpenExteraGeneralActivity();
                    presentFragment(target);
                    AndroidUtilities.runOnUIThread(() -> target.scrollToRow("pushServiceType", null));
                });
        if (android.os.Build.MANUFACTURER.equalsIgnoreCase("Nothing")) {
            link("glyph", "Nothing Glyph", tr("Подсветка при сообщениях и звонках", "Lights for messages and calls"),
                    R.drawable.deproko_baseline_lamp_filled_24, () -> presentFragment(new OpenExteraGlyphActivity()));
        }
    }

    private void addMainRows() {
        mainHeader("Начало и оформление", "Getting started", 0);
        link("onboarding", tr("Мастер настройки", "Setup wizard"),
                tr("Быстрая персонализация и перенос настроек", "Quick personalization and settings transfer"), R.drawable.msg_customize,
                () -> presentFragment(new app.exteraless.onboarding.MateriallessOnboardingActivity(true)));
        link("interface", tr("Оформление и навигация", "Appearance and navigation"),
                tr("Темы, шрифты, панель навигации", "Themes, fonts and navigation dock"), R.drawable.msg_theme,
                () -> presentFragment(new MateriallessSettingsActivity(PAGE_INTERFACE)));
        link("messages", tr("Чаты и сообщения", "Chats and messages"),
                tr("Поле ввода, анимации, медиа и стикеры", "Composer, animations, media and stickers"), R.drawable.msg_discussion,
                () -> presentFragment(new MateriallessSettingsActivity(PAGE_CHATS)));
        link("notifications", tr("Уведомления", "Notifications"),
                tr("Всплывающие сообщения, звук и push", "In-app alerts, sound and push"), R.drawable.msg_notifications,
                () -> presentFragment(new MateriallessSettingsActivity(PAGE_NOTIFICATIONS)));
        mainHeader("Приватность и сеть", "Privacy and network", 5);
        link("privacy", tr("Приватность и история", "Privacy and history"),
                tr("Режим призрака, удалённые сообщения и правки", "Ghost mode, deleted messages and edits"), R.drawable.ayu_ghost,
                () -> presentFragment(new OpenExteraAyuMomentsActivity()));
        link("general", tr("Перевод, сеть и загрузки", "Translation, network and downloads"),
                tr("DNS, скорость, архив и карты", "DNS, speed, archive and maps"), R.drawable.msg_media,
                () -> presentFragment(new OpenExteraGeneralActivity()));
        link("activeInstallStats", tr("Статистика использования", "Usage statistics"),
                tr("Добровольный подсчёт активных установок", "Optional active-install counts"), R.drawable.msg_info,
                () -> presentFragment(new MateriallessStatsActivity()));
        mainHeader("Расширения", "Extensions", 10);
        link("plugins", tr("Плагины", "Plugins"), tr("Установка, разрешения и журнал", "Install, permissions and activity log"),
                R.drawable.msg_plugins, () -> presentFragment(new app.exteraless.plugins.ui.PluginsActivity()));
        link("localPremiumMenu", tr("Локальный Premium", "Local Premium"),
                tr("Оформление профиля, эмодзи и реакции", "Profile appearance, emoji and reactions"), R.drawable.msg_emoji_gem,
                () -> presentFragment(new MateriallessSettingsActivity(PAGE_LOCAL_PREMIUM)));
        if (BadgesAdminActivity.canOpen(currentAccount)) {
            link("badges", org.telegram.messenger.LocaleController.getString(R.string.OpenExteraBadges),
                    tr("Управление бейджами", "Manage badges"), R.drawable.msg_emoji_gem,
                    () -> presentFragment(new BadgesAdminActivity()));
        }
        mainHeader("Перенос и обслуживание", "Transfer and maintenance", 3);
        link("cloud", tr("Резервная копия настроек", "Settings backup"),
                tr("Копия в Telegram и восстановление", "Back up to Telegram and restore"), R.drawable.cloud_sync,
                () -> presentFragment(new OpenExteraCloudActivity()));
        link("other", tr("Расширенные настройки", "Advanced settings"),
                tr("Диагностика, импорт, экспорт и сброс", "Diagnostics, import, export and reset"), R.drawable.msg_settings,
                () -> presentFragment(new OpenExteraOtherActivity()));
        mainHeader("О проекте", "Project", 2);
        link("updates", tr("Обновления", "Updates"), tr("Версия, загрузка и список изменений", "Version, download and changelog"),
                R.drawable.msg_download, () -> presentFragment(new MateriallessUpdateActivity()));
        link("supporter", tr("Поддержать проект", "Support the project"),
                tr("Четыре номерные печати за звёзды", "Four numbered seals for Stars"), R.drawable.msg_emoji_gem,
                () -> app.exteraless.badges.SupporterSheet.showSelf(this));
        link("collectibleSeals", tr("Коллекционные печати", "Collectible seals"),
                tr("Моя коллекция, витрина и главная печать", "My collection, showcase and main seal"), R.drawable.msg_emoji_gem,
                () -> presentFragment(new app.exteraless.badges.SealCollectionActivity(getUserConfig().getClientUserId())));
        link("about", tr("О приложении", "About"), "materialless", R.drawable.msg_info,
                () -> presentFragment(new MateriallessAboutActivity()));
        link("source", tr("Исходный код", "Source code"), "GitHub · bodyaga1/materialless", R.drawable.msg_link,
                () -> Browser.openUrl(getParentActivity(), "https://github.com/bodyaga1/materialless"));
        link("channel", tr("Канал проекта", "Project channel"), "@oppochatt", R.drawable.msg_channel,
                () -> getMessagesController().openByUserName("oppochatt", this, 1));
    }

    private void changePlate(String key, boolean value) {
        BuiltInFeatures.setBool(key, value);
        refreshDesign();
    }

    private void toggleRedesigns() {
        BuiltInFeatures.setBool(BuiltInFeatures.MATERIALLESS_REDESIGNS, !BuiltInFeatures.redesignsEnabled());
        AndroidUtilities.clearTypefaceCache();
        Theme.refreshInterfaceFonts();
        if (org.telegram.ui.PhotoViewer.hasInstance()) {
            org.telegram.ui.PhotoViewer viewer = org.telegram.ui.PhotoViewer.getInstance();
            if (!viewer.isVisibleOrAnimating()) viewer.destroyPhotoViewer();
        }
        refreshDesign();
    }

    private void toggleLocalPremium() {
        if (NekoConfig.localPremium.Bool()) {
            SharedLocalPremium.disableLocalPremium(currentAccount, this::onPremiumSynced);
            refreshPremiumRows();
        } else if (getParentActivity() != null) {
            final long userId = getUserConfig().getClientUserId();
            showDialog(new org.telegram.ui.ActionBar.AlertDialog.Builder(getParentActivity(), getResourceProvider())
                    .setTitle(tr("Включить Local Premium?", "Enable Local Premium?"))
                    .setMessage(tr("materialless опубликует оформление профиля и откроет премиум-реакции в личных чатах. При первой привязке клиент отправит одну команду служебному боту.",
                            "materialless will publish your profile appearance and enable premium reactions in private chats. Linking sends one command to the service bot."))
                    .setNegativeButton(org.telegram.messenger.LocaleController.getString(R.string.Cancel), null)
                    .setPositiveButton(tr("Включить", "Enable"), (dialog, which) -> {
                        if (isFinished || NekoConfig.localPremium.Bool() || getUserConfig().getClientUserId() != userId) return;
                        NekoConfig.localPremium.toggleConfigBool();
                        refreshPremiumRows();
                        SharedLocalPremium.activateAfterOptIn(currentAccount, this::onPremiumSynced);
                    }).create());
        }
    }

    private void linkLocalPremiumReactions() {
        long userId = getUserConfig().getClientUserId();
        if (SharedLocalPremium.busy(userId)) return;
        if (SharedLocalPremium.pendingRevocation(userId)) {
            if (SharedLocalPremium.hasGiftSession(currentAccount)) {
                SharedLocalPremium.retryRevocation(currentAccount, this::onPremiumSynced);
            } else if (getParentActivity() != null) {
                showDialog(new org.telegram.ui.ActionBar.AlertDialog.Builder(getParentActivity(), getResourceProvider())
                        .setTitle(tr("Переподключить для удаления?", "Relink to remove appearance?"))
                        .setMessage(tr("Удаление общего оформления ещё не подтверждено. Клиент отправит одну команду служебному боту, чтобы восстановить доступ и удалить оформление. Новое оформление опубликовано не будет.",
                                "Shared appearance removal is not confirmed. The client will send one command to the service bot to restore access and remove appearance. No new appearance will be published."))
                        .setNegativeButton(org.telegram.messenger.LocaleController.getString(R.string.Cancel), null)
                        .setPositiveButton(tr("Переподключить", "Relink"), (dialog, which) -> {
                            if (isFinished || getUserConfig().getClientUserId() != userId || !SharedLocalPremium.pendingRevocation(userId)) return;
                            SharedLocalPremium.linkForGifts(currentAccount, ok -> {
                                if (ok && getUserConfig().getClientUserId() == userId && SharedLocalPremium.pendingRevocation(userId)) {
                                    SharedLocalPremium.retryRevocation(currentAccount, this::onPremiumSynced);
                                } else onPremiumSynced(false);
                            });
                        }).create());
            }
            return;
        }
        if (NekoConfig.localPremium.Bool()) {
            if (SharedLocalPremium.hasGiftSession(currentAccount) &&
                    SharedLocalPremium.enabled(getUserConfig().getClientUserId())) return;
            // Global Local Premium may have been enabled from a different account.
            // Linking or publishing this user's appearance still requires their explicit approval.
        } else if (SharedLocalPremium.hasGiftSession(currentAccount)) {
            return;
        }
        LocalPremiumReactions.confirmLink(this, this::onPremiumSynced);
    }

    private void onPremiumSynced(boolean ok) {
        if (isFinished) return;
        refreshPremiumRows();
        if (!ok && getParentActivity() != null) {
            BulletinFactory.of(this).createErrorBulletin(SharedLocalPremium.pendingRevocation(getUserConfig().getClientUserId())
                    ? tr("Удаление оформления не подтверждено. Повторите попытку.", "Appearance removal is not confirmed. Please retry.")
                    : tr("Не удалось подключить синхронизацию", "Could not connect sync")).show();
        }
    }

    private void refreshPremiumRows() {
        updateRows();
        if (listAdapter != null) listAdapter.notifyDataSetChanged();
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.mainUserInfoChanged);
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.reloadInterface);
    }

    private void refreshDesign() {
        int position = layoutManager == null ? -1 : layoutManager.findFirstVisibleItemPosition();
        View anchor = position < 0 ? null : layoutManager.findViewByPosition(position);
        int offset = anchor == null ? 0 : anchor.getTop() - listView.getPaddingTop();
        updateRows();
        if (getParentLayout() != null) getParentLayout().rebuildAllFragmentViews(true, true);
        if (listAdapter != null) listAdapter.notifyDataSetChanged();
        if (layoutManager != null && position >= 0) layoutManager.scrollToPositionWithOffset(position, offset);
    }

    private static String musicPlayerStyleTitle() {
        return tr("Музыкальный плеер", "Music player");
    }

    private static String[] musicPlayerStyleNames() {
        return new String[]{"materialless", tr("В стиле exteraGram", "exteraGram style")};
    }

    private static String longRoundMinuteLabel(int minutes) {
        return minutes == 0 ? tr("Без лимита (предохранитель 30 мин)", "Unlimited (30 min safety cap)")
                : minutes + tr(" мин.", " min.");
    }

    private void chooseLongRoundDuration(boolean minutes) {
        if (getParentActivity() == null) return;
        int[] values = minutes ? app.exteraless.camera.LongRoundConfig.MINUTE_CHOICES : app.exteraless.camera.LongRoundConfig.SECOND_CHOICES;
        int current = minutes ? app.exteraless.camera.LongRoundConfig.minutes() : app.exteraless.camera.LongRoundConfig.seconds();
        String[] labels = new String[values.length];
        int selected = 0;
        for (int i = 0; i < values.length; i++) {
            labels[i] = minutes ? longRoundMinuteLabel(values[i]) : values[i] + tr(" сек.", " sec.");
            if (values[i] == current) selected = i;
        }
        String title = minutes ? tr("Максимальная запись", "Maximum recording") : tr("Длина одного кружка", "Duration per video message");
        java.util.function.IntConsumer choose = index -> {
            BuiltInFeatures.setInt(minutes ? app.exteraless.camera.LongRoundConfig.MINUTES : app.exteraless.camera.LongRoundConfig.SECONDS, values[index]);
            updateRows();
            if (listAdapter != null) listAdapter.notifyDataSetChanged();
        };
        if (BuiltInFeatures.expressiveSettings()) showDialog(app.exteraless.settingslist.ExpressiveChoiceDialog.create(
                getParentActivity(), getResourceProvider(), title, labels, selected, choose));
        else showDialog(org.telegram.ui.Components.AlertsCreator.createSingleChoiceDialog(
                getParentActivity(), labels, title, selected, (dialog, index) -> choose.accept(index)));
    }

    private void showInterfaceChoice(String title, String[] names, int selected, java.util.function.IntConsumer choose) {
        if (getParentActivity() == null) return;
        if (BuiltInFeatures.expressiveSettings()) {
            showDialog(app.exteraless.settingslist.ExpressiveChoiceSheet.create(
                    getParentActivity(), getResourceProvider(), title, names, selected, choose));
        } else {
            showDialog(org.telegram.ui.Components.AlertsCreator.createSingleChoiceDialog(getParentActivity(), names,
                    title, selected, (dialog, which) -> choose.accept(which)));
        }
    }

    private void chooseMusicPlayerStyle() {
        showInterfaceChoice(musicPlayerStyleTitle(), musicPlayerStyleNames(),
                AppearanceConfig.useExteraMusicPlayer() ? 1 : 0, which -> {
                    AppearanceConfig.setUseExteraMusicPlayer(which == 1);
                    updateRows();
                    if (listAdapter != null) listAdapter.notifyDataSetChanged();
                });
    }

    private String[] localRoundVideoShapeNames() {
        return new String[]{tr("Круг", "Circle"), tr("Сердце", "Heart"),
                tr("Шестиугольник", "Hexagon"), tr("Скруглённый квадрат", "Squircle")};
    }

    private void chooseLocalRoundVideoShape() {
        String title = tr("Форма видеокружков", "Video message shape");
        String[] names = localRoundVideoShapeNames();
        int selected = app.exteraless.camera.LocalRoundVideoShape.selected();
        java.util.function.IntConsumer choose = which -> {
            app.exteraless.camera.LocalRoundVideoShape.select(which);
            updateRows();
            if (listAdapter != null) listAdapter.notifyDataSetChanged();
        };
        if (!BuiltInFeatures.expressiveSettings()) {
            showInterfaceChoice(title + tr(" · Только у вас", " · Local only"), names, selected, choose);
            return;
        }
        if (getParentActivity() == null) return;
        ExpressiveActionSheet sheet = new ExpressiveActionSheet(getParentActivity(), getResourceProvider(), title);
        sheet.addSubtitle(tr("Форма меняется только на вашем устройстве. Получатели увидят обычный кружок.",
                "Shapes change only on this device. Recipients receive the regular circle."));
        ExpressiveStyle colors = new ExpressiveStyle(getResourceProvider());
        for (int i = 0; i < names.length; i++) {
            final int choice = i;
            final int ink = i == selected ? colors.primary : colors.secondary;
            android.graphics.drawable.Drawable sample = new android.graphics.drawable.Drawable() {
                private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                private final android.graphics.Path path = new android.graphics.Path();
                @Override public void draw(android.graphics.Canvas canvas) {
                    android.graphics.Rect b = getBounds();
                    paint.setColor(ink);
                    org.telegram.utils.roundvideo.RoundVideoShapes.outline(path,
                            org.telegram.utils.roundvideo.RoundVideoShapes.profile(choice), b.exactCenterX(), b.exactCenterY(),
                            Math.min(b.width(), b.height()) * .5f);
                    canvas.drawPath(path, paint);
                }
                @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
                @Override public void setColorFilter(android.graphics.ColorFilter filter) { paint.setColorFilter(filter); }
                @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
            };
            sheet.addPreviewAction(names[i] + (i == selected ? tr(" · Выбрано", " · Selected") : ""), sample, () -> choose.accept(choice));
        }
        sheet.addCenteredChoice(org.telegram.messenger.LocaleController.getString(R.string.Cancel), false, true, null);
        showDialog(sheet);
    }

    private void chooseScrollBlurStrength() {
        showInterfaceChoice(tr("Интенсивность размытия в движении", "Motion blur intensity"), scrollBlurStrengthNames(),
                BuiltInFeatures.scrollBlurStrength(), which -> {
                    BuiltInFeatures.setInt(BuiltInFeatures.SCROLL_BLUR_STRENGTH, which);
                    updateRows();
                    if (listAdapter != null) listAdapter.notifyDataSetChanged();
                });
    }

    private String publicDesignFailure(long owner) {
        return switch (ProfileDesignSync.lastFailure(owner)) {
            case "session" -> tr("Нужно повторно привязать аккаунт", "Account must be linked again");
            case "blocked" -> tr("Сервер отклонил доступ", "Server denied access");
            case "unsupported" -> tr("На сервере нет поддержки публикации", "Server does not support publication");
            case "invalid" -> tr("Сервер отклонил данные дизайна", "Server rejected the design");
            case "ack" -> tr("Сервер не подтвердил запись", "Server did not confirm the write");
            case "readback" -> tr("Публичная копия не совпадает. Повторите синхронизацию.", "Public copy does not match. Resync the design.");
            case "network" -> tr("Не удалось связаться с сервером", "Could not connect to the server");
            case "server" -> tr("Ошибка сервера", "Server error");
            default -> tr("Сохранено, ожидается подтверждение сервера", "Saved, awaiting server confirmation");
        };
    }

    private String publicDesignSubtitle() {
        final long owner = getUserConfig().getClientUserId();
        final String status;
        if (ProfileDesignSync.pendingRemoval(owner)) status = tr("Удаление не подтверждено. Нажмите для повтора.", "Removal not confirmed. Tap to retry.")
                + " " + publicDesignFailure(owner);
        else if (ProfileDesignSync.needsReview(currentAccount, owner)) status = tr("Нужна актуальная привязка. Нажмите для проверки.", "An active link is required. Tap to check.");
        else if (ProfileDesignSync.enabled(owner)) status = ProfileDesignSync.pending(owner)
                ? publicDesignFailure(owner)
                : ProfileDesignSync.verified(owner)
                    ? tr("Дизайн проверен в открытом доступе", "Public design verified")
                    : tr("Ранее отправлено. Проверьте повторной синхронизацией.", "Previously sent. Resync to verify.");
        else status = tr("Сохранение в Студии профиля автоматически публикует дизайн по Telegram ID. Нажмите, чтобы опубликовать текущее оформление.",
                "Saving in Profile Studio publishes your design by Telegram ID automatically. Tap to publish the current design.");
        return status + "\n" + tr("Цвет и фоновые эмодзи Local Premium синхронизируются отдельно.",
                "Local Premium profile color and background emoji sync separately.");
    }

    private void choosePublicProfileDesign() {
        if (getParentActivity() == null) return;
        int account = currentAccount;
        long owner = getUserConfig().getClientUserId();
        if (owner <= 0) return;
        long revision = ProfileDesignSync.revision(owner);
        if (ProfileDesignSync.pendingRemoval(owner)) {
            if (SharedLocalPremium.hasGiftSession(account)) {
                ProfileDesignSync.sync(account, owner, this::onPublicDesignSynced);
            } else {
                showDialog(new org.telegram.ui.ActionBar.AlertDialog.Builder(getParentActivity(), getResourceProvider())
                        .setTitle(tr("Переподключить для удаления?", "Relink to remove shared design?"))
                        .setMessage(tr("materialless отправит одну команду служебному боту, чтобы удалить опубликованный дизайн. Ничего нового опубликовано не будет.",
                                "materialless will send one command to the service bot to remove the published design. No new design will be published."))
                        .setNegativeButton(org.telegram.messenger.LocaleController.getString(R.string.Cancel), null)
                        .setPositiveButton(tr("Переподключить", "Relink"), (d, w) -> {
                            if (isFinished || currentAccount != account || getUserConfig().getClientUserId() != owner
                                    || ProfileDesignSync.revision(owner) != revision || !ProfileDesignSync.pendingRemoval(owner)) return;
                            SharedLocalPremium.linkForGifts(account, ok -> {
                                if (ok && ProfileDesignSync.pendingRemoval(owner) && ProfileDesignSync.revision(owner) == revision)
                                    ProfileDesignSync.sync(account, owner, this::onPublicDesignSynced);
                                else onPublicDesignSynced(false);
                            });
                        }).create());
            }
            return;
        }
        ProfileDesignSync.Review review = ProfileDesignSync.review(account);
        if (!review.needsLink()) {
            if (ProfileDesignSync.enabled(owner) && !ProfileDesignSync.needsReview(account, owner)) {
                if (ProfileDesignSync.pending(owner)) ProfileDesignSync.sync(account, owner, this::onPublicDesignSynced);
                else ProfileDesignSync.republish(account, owner, this::onPublicDesignSynced);
            } else {
                // A tap on the disclosed publication row is an explicit action.
                // The verified existing account link requires no second confirmation.
                ProfileDesignSync.confirm(review, this::onPublicDesignSynced);
            }
            return;
        }
        showDialog(new org.telegram.ui.ActionBar.AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(tr("Привязать аккаунт?", "Link your account?"))
                .setMessage(tr("Для публикации оформления materialless отправит одну команду служебному боту. Публично доступны только выбранные обложки, палитра, форма и рамка аватара, кадрирование и видимость Premium-звезды по Telegram ID. Фото, переписка и настройки чужих профилей не передаются. Local Premium и реакции синхронизируются отдельно.",
                        "To publish your design, materialless will send one command to the service bot. Only selected covers, palette, avatar shape and frame, crop and Premium-star visibility are public by Telegram ID. Photos, chats and your customizations of other profiles are not shared. Local Premium and reactions sync separately."))
                .setNegativeButton(org.telegram.messenger.LocaleController.getString(R.string.Cancel), null)
                .setPositiveButton(tr("Привязать", "Link"), (d, w) -> {
                    if (!isFinished && currentAccount == account && getUserConfig().getClientUserId() == owner)
                        ProfileDesignSync.confirm(review, this::onPublicDesignSynced);
                }).create());
    }

    private void onPublicDesignSynced(boolean ok) {
        if (isFinished) return;
        refreshProfileAppearanceRows();
        if (!ok && getParentActivity() != null) BulletinFactory.of(this).createErrorBulletin(
                publicDesignFailure(getUserConfig().getClientUserId())).show();
    }

    private void chooseProfileStudio() {
        if (getParentActivity() == null || getUserConfig().getCurrentUser() == null) return;
        final int account = currentAccount;
        final long owner = getUserConfig().getClientUserId();
        // The controller is the same live peer source that ProfileActivity uses. The stored
        // account user may still carry an earlier Premium color, pattern or status.
        final org.telegram.tgnet.TLRPC.User cached = getMessagesController().getUser(owner);
        final org.telegram.tgnet.TLRPC.User user = cached != null && cached.id == owner
                ? cached : getUserConfig().getCurrentUser();
        if (owner <= 0 || user == null || user.id != owner) return;
        final ProfileStudioDraft initial = ProfileStudioSettings.readDraft(account, owner, true,
                BuiltInFeatures.profileAvatarShape(), AvatarFrameStyle.current(), AvatarPhotoCrop.read());
        final int actions = (1 << ProfileActionsView.KEY_EDIT_INFO) | (1 << ProfileActionsView.KEY_SET_PHOTO);
        final CharSequence subtitle = ProfileStudioEditor.ownProfileSubtitle(account, user, getMessagesController().getUserFull(owner));
        presentFragment(ProfileStudioEditor.create(getResourceProvider(), account, user, true,
                ExpressiveProfile.userColor(account, user, null), 0,
                subtitle,
                actions, initial, draft -> {
            if (isFinished || currentAccount != account || getUserConfig().getClientUserId() != owner) return;
            if (!ProfileStudioSettings.writeDraft(account, owner, owner, true, draft)) return;
            BuiltInFeatures.setProfileAvatarShape(draft.shape());
            AvatarFrameStyle.apply(draft.frame());
            AvatarPhotoCrop.save(draft.crop());
            if (ProfileStudioStyle.position(draft.style()) != 0) {
                BuiltInFeatures.setProfileAvatarPosition(ProfileStudioStyle.position(draft.style()) - 1);
            }
            PublicProfileDesign design = ProfileDesignSync.own(account);
            boolean paletteChanged = draft.palette() != initial.palette();
            boolean palette = paletteChanged ? draft.palette() : design.palette();
            if (paletteChanged) BuiltInFeatures.setBool(BuiltInFeatures.PROFILE_AVATAR_PALETTE, palette);
            ProfileDesignSync.saveStudio(account, owner, new PublicProfileDesign(
                    ProfileStudioStyle.withPosition(draft.style(), BuiltInFeatures.profileAvatarPosition() + 1),
                    draft.shape(), draft.frame(), draft.crop().encode(), palette, design.hideStar()), ok -> {
                        if (!isFinished && currentAccount == account && getUserConfig().getClientUserId() == owner
                                && SharedLocalPremium.hasGiftSession(account)) {
                            onPublicDesignSynced(ok);
                        }
                    });
            refreshProfileAppearanceRows();
        }));
    }

    private void refreshProfileAppearanceRows() {
        updateRows();
        if (listAdapter != null) listAdapter.notifyDataSetChanged();
    }

    private void chooseCardSize() {
        showInterfaceChoice(tr("Размер карточек настроек", "Settings card size"), cardNames(),
                BuiltInFeatures.largeCards() ? 1 : 0, which -> {
                    if (BuiltInFeatures.largeCards() == (which == 1)) return;
                    BuiltInFeatures.setBool(BuiltInFeatures.LARGE_CARDS, which == 1);
                    refreshDesign();
                });
    }

    private String[] chatBackdropNames() {
        return new String[]{tr("Как в теме", "Theme default"), tr("Нейтральный", "Neutral"),
                tr("Тональный", "Tonal"), tr("Контрастный", "High separation")};
    }

    private void chooseChatBackdrop() {
        if (getParentActivity() == null) return;
        Activity context = getParentActivity();
        String title = tr("Фон списка чатов", "Chat list background");
        String[] names = chatBackdropNames();
        int selected = ChatCardStyle.getBackdropPreset();
        java.util.function.IntConsumer choose = preset -> {
            ChatCardStyle.setBackdropPreset(preset);
            updateRows();
            if (listAdapter != null) listAdapter.notifyDataSetChanged();
        };
        if (!BuiltInFeatures.expressiveSettings()) {
            showDialog(org.telegram.ui.Components.AlertsCreator.createSingleChoiceDialog(context, names,
                    title, selected, (dialog, preset) -> choose.accept(preset)));
            return;
        }
        Theme.ResourcesProvider provider = getResourceProvider();
        ExpressiveActionSheet sheet = new ExpressiveActionSheet(context, provider, title);
        ExpressiveStyle colors = new ExpressiveStyle(provider);
        for (int i = 0; i < names.length; i++) {
            final int preset = i;
            boolean active = selected == i;
            int fill = active ? colors.primary : ExpressiveStyle.mix(colors.surface, colors.primary, .09f);
            int ink = active ? ExpressiveStyle.ink(fill) : colors.text;
            LinearLayout row = new LinearLayout(context);
            row.setLayoutDirection(org.telegram.messenger.LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(AndroidUtilities.dp(64));
            row.setPaddingRelative(AndroidUtilities.dp(12), AndroidUtilities.dp(8), AndroidUtilities.dp(12), AndroidUtilities.dp(8));
            row.setBackground(ExpressiveStyle.ripple(ExpressiveStyle.shape(fill, 24, 24), ink));
            row.setSelected(active);
            row.setContentDescription(names[i]);

            LinearLayout preview = new LinearLayout(context);
            preview.setOrientation(LinearLayout.VERTICAL);
            preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            preview.setPadding(AndroidUtilities.dp(5), AndroidUtilities.dp(5), AndroidUtilities.dp(5), AndroidUtilities.dp(5));
            preview.setBackground(ExpressiveStyle.shape(ChatCardStyle.backdropColor(provider, preset), 12, 12));
            for (int card = 0; card < 2; card++) {
                View sample = new View(context);
                sample.setBackground(ExpressiveStyle.shape(ChatCardStyle.cardColor(provider, preset), card == 0 ? 8 : 3, card == 0 ? 3 : 8));
                preview.addView(sample, ExpressiveStyle.row(-1, 0, 1, card == 0 ? 0 : 2));
            }
            LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(AndroidUtilities.dp(70), AndroidUtilities.dp(44));
            previewParams.setMarginEnd(AndroidUtilities.dp(12));
            row.addView(preview, previewParams);
            TextView label = ExpressiveStyle.label(context, names[i], 16, ink, true);
            row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
            if (active) {
                android.graphics.drawable.Drawable check = context.getResources().getDrawable(R.drawable.baseline_check_24).mutate();
                check.setTint(ink);
                check.setBounds(0, 0, AndroidUtilities.dp(24), AndroidUtilities.dp(24));
                label.setCompoundDrawablesRelative(null, null, check, null);
                label.setCompoundDrawablePadding(AndroidUtilities.dp(8));
            }
            row.setOnClickListener(v -> {
                if (sheet.isDismissed()) return;
                sheet.dismiss();
                choose.accept(preset);
            });
            sheet.addContentView(row);
        }
        sheet.addCenteredChoice(org.telegram.messenger.LocaleController.getString(R.string.Cancel), false, true, null);
        showDialog(sheet);
    }

    private void choosePlateStyle() {
        showInterfaceChoice(tr("Стиль подложек", "Surface style"), plateNames(),
                BuiltInFeatures.plateStyle(), which -> {
                    if (BuiltInFeatures.plateStyle() == which) return;
                    BuiltInFeatures.setInt(BuiltInFeatures.PLATE_STYLE, which);
                    refreshDesign();
                });
    }

    private void chooseSplashStyle() {
        if (getParentActivity() == null) return;
        showDialog(app.exteraless.appearance.LaunchAnimationPicker.create(getParentActivity(), getResourceProvider(), () -> {
            updateRows();
            if (listAdapter != null) listAdapter.notifyDataSetChanged();
        }));
    }

    private void chooseSplashSpeed() {
        showInterfaceChoice(tr("Скорость анимации запуска", "Launch animation speed"),
                new String[]{tr("Быстро", "Fast"), tr("Обычно", "Normal"), tr("Медленно", "Slow")},
                BuiltInFeatures.splashSpeed(), which -> {
                    BuiltInFeatures.setInt(BuiltInFeatures.SPLASH_SPEED, which);
                    updateRows();
                    if (listAdapter != null) listAdapter.notifyDataSetChanged();
                });
    }

    private void showRestartHint() {
        BulletinFactory.of(this).createSimpleBulletin(R.raw.info,
                org.telegram.messenger.LocaleController.getString(R.string.OEAppearanceNeedRestart),
                org.telegram.messenger.LocaleController.getString(R.string.OEAppearanceRestartNow), () -> {
                    Activity activity = getParentActivity();
                    if (activity != null) AppRestartHelper.triggerRebirth(activity, new Intent(activity, LaunchActivity.class));
                }).show();
    }

    @Override
    public boolean isActionBarCrossfadeEnabled() {
        return !RecyclerListView.materialSettingsEnabled() && super.isActionBarCrossfadeEnabled();
    }

    @Override
    public View createView(Context context) {
        material = RecyclerListView.materialSettingsEnabled();
        View view = super.createView(context);
        if (material) {
            view.setBackgroundColor(new ExpressiveStyle(getResourceProvider()).canvas);
            listView.setSelectorRadius(AndroidUtilities.dp(22));
            listView.disableSections();
            listView.setDrawSelectorBehind(false);
        }
        actionBar.createMenu().addItem(MENU_SEARCH, R.drawable.outline_header_search, getResourceProvider());
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) finishFragment();
                else if (id == MENU_SEARCH) presentFragment(org.telegram.ui.SettingsActivity.forSearch());
            }
        });
        return view;
    }

    @Override protected int getSettingsSideInset() {
        return material ? AndroidUtilities.dp(14) : 0;
    }

    @Override
    public void onResume() {
        updateRows();
        super.onResume();
        if (page == PAGE_LOCAL_PREMIUM) SharedLocalPremium.addStateListener(premiumStateChanged);
        if (page == PAGE_MAIN && !app.exteraless.badges.BadgesConfig.hasOfficialSigningKey()) {
            SharedLocalPremium.refreshBadgeAccess(currentAccount, changed -> {
                if (changed && !isFinished && listAdapter != null) {
                    updateRows();
                    listAdapter.notifyDataSetChanged();
                }
            });
        }
    }

    @Override
    public void onPause() {
        SharedLocalPremium.removeStateListener(premiumStateChanged);
        super.onPause();
    }

    @Override
    public void onFragmentDestroy() {
        SharedLocalPremium.removeStateListener(premiumStateChanged);
        super.onFragmentDestroy();
    }

    @Override
    protected String getActionBarTitle() {
        if (page == PAGE_INTERFACE) return tr("Интерфейс", "Interface");
        if (page == PAGE_CHATS) return tr("Чаты и сообщения", "Chats and messages");
        if (page == PAGE_LOCAL_PREMIUM) return tr("Локальный Premium", "Local Premium");
        if (page == PAGE_NOTIFICATIONS) return tr("Уведомления", "Notifications");
        return "materialless";
    }

    @Override
    public String getSearchTitle() {
        return page == PAGE_INTERFACE ? tr("Оформление и навигация", "Appearance and navigation") : super.getSearchTitle();
    }

    @Override
    protected String getKey() { return "materialless"; }
    @Override
    public int getSearchGuid() { return page == PAGE_MAIN ? 29500 : 32000 + page * 100; }
    @Override
    public int getSearchIcon() { return R.drawable.msg_settings_old; }
    @Override
    public String getSearchRowTitle(String key) {
        for (Row row : rows) if (key.equals(row.key)) return row.title;
        return searchTitles.get(key);
    }

    // Search recents use page GUID + row offset. Do not bind these identities to the new visual order.
    private static final String[][] LEGACY_MAIN_ROW_GROUPS = {
            {"onboarding", "interface", "messages", "notifications", "privacy"},
            {"plugins", "general", "cloud", "other", "localPremiumMenu", "badges"},
            {"updates", "about", "source", "channel"}
    };
    private static final String[][] LEGACY_INTERFACE_ROW_GROUPS = {
            {"materiallessRedesigns", "tapVibration", "appearance", "expressiveSettings", "fontFamily", "customAccents",
                    "cardSize", "materialMotion", "springNavigation", "sectionAnimationEditor", "profileDropdownMotion",
                    "centeredProfile", "scrollAppear", "scrollAnimationEditor", "scrollBlur", "scrollBlurStrength",
                    "newLoginDesign", "chatCards", "chatBackdrop"},
            {"headerSurface", "bottomSurface", "plateStyle", "inputPlate", "inputPlateBlur", "headerPlateBlur",
                    "separateMediaActions", "groupHeaderButtons", "headerPlate"},
            {"dialogsSearchLeft", "dialogsGhostButton", "floatingDock", "floatingDockSettings",
                    "materialSettingsListSwitch", "materialSettingsList", "hideShortcuts"},
            {"splashSpeed", "newYearHat", "newYearAnnouncementPreview", "hatTilt", "selectionGarland", "hideUnusedSettings"}
    };

    @Override
    public HashMap<Integer, String> getSearchRows() {
        HashMap<Integer, String> actual = super.getSearchRows();
        if (page == PAGE_MAIN) return legacySearchOffsets(actual, LEGACY_MAIN_ROW_GROUPS);
        if (page == PAGE_INTERFACE) return legacySearchOffsets(actual, LEGACY_INTERFACE_ROW_GROUPS);
        return actual;
    }

    // Preserve conditional visibility (SDK, theme and authorization), including the gaps for the old section headers.
    private static HashMap<Integer, String> legacySearchOffsets(HashMap<Integer, String> actual, String[][] groups) {
        HashMap<Integer, String> stable = new HashMap<>();
        HashSet<String> remaining = new HashSet<>(actual.values());
        HashSet<String> retiredSlots = new HashSet<>();
        if (remaining.contains("profileStudio")) {
            for (String key : new String[]{"centeredProfile", "profileAvatarShape", "profileAvatarFrame", "profileAvatarCrop", "profileAvatarPalette"}) {
                if (remaining.add(key)) retiredSlots.add(key);
            }
        }
        int offset = 1;
        for (String[] group : groups) {
            boolean first = true;
            for (String key : group) {
                if (!remaining.remove(key)) continue;
                if (first && !stable.isEmpty()) offset += 2;
                first = false;
                stable.put(offset++, key);
            }
        }
        // Avatar search slots follow the legacy rows; keep retired slots reserved.
        String[] avatarRows = {"profileAvatarShape", "profileAvatarFrame", "profileAvatarCrop", "profileAvatarPalette", "profileStudio"};
        ArrayList<String> avatarRowsPresent = new ArrayList<>();
        for (String key : avatarRows) if (remaining.remove(key)) avatarRowsPresent.add(key);
        boolean composerShapePresent = remaining.remove("composerButtonShape");
        boolean headerStylePresent = remaining.remove("headerStyle");
        boolean publicDesignPresent = remaining.remove("profilePublicDesign");
        boolean splashStylePresent = remaining.remove("splashStyle");
        boolean dockSearchOnlyPresent = remaining.remove("dialogsDockSearchOnly");
        boolean settingsCardCollapsePresent = remaining.remove("settingsCardCollapse");
        boolean savedHeaderPresent = remaining.remove("savedMessagesHeaderButton");
        boolean selectionPinPresent = remaining.remove("pinInSelectionBar");
        if (!remaining.isEmpty()) {
            ArrayList<Integer> positions = new ArrayList<>(actual.keySet());
            Collections.sort(positions);
            for (int position : positions) {
                String key = actual.get(position);
                if (remaining.remove(key)) stable.put(offset++, key);
            }
        }
        for (String key : avatarRowsPresent) stable.put(offset++, key);
        if (composerShapePresent) stable.put(offset++, "composerButtonShape");
        if (headerStylePresent) stable.put(offset++, "headerStyle");
        if (publicDesignPresent) stable.put(offset++, "profilePublicDesign");
        if (splashStylePresent) {
            stable.put(offset, "splashStyle");
            offset++;
        }
        if (dockSearchOnlyPresent) stable.put(offset++, "dialogsDockSearchOnly");
        if (settingsCardCollapsePresent) stable.put(offset++, "settingsCardCollapse");
        if (savedHeaderPresent) stable.put(offset++, "savedMessagesHeaderButton");
        if (selectionPinPresent) stable.put(offset, "pinInSelectionBar");
        stable.entrySet().removeIf(entry -> retiredSlots.contains(entry.getValue()));
        return stable;
    }

    @Override
    protected String resolveRowKey(String key) {
        if (key != null && page == PAGE_INTERFACE
                && super.resolveRowKey("profileStudio") != null) {
            for (String moved : new String[]{"centeredProfile", "profileAvatarShape", "profileAvatarFrame", "profileAvatarCrop", "profileAvatarPalette"}) {
                if (moved.equalsIgnoreCase(key)) return "profileStudio";
            }
        }
        return super.resolveRowKey(key);
    }

    /** Resolve before presentation so a link needs only one navigation transition. */
    public static MateriallessSettingsActivity forRow(String key) {
        if (key != null && !key.isEmpty()) {
            for (int candidate = PAGE_MAIN; candidate <= PAGE_LOCAL_PREMIUM; candidate++) {
                MateriallessSettingsActivity target = new MateriallessSettingsActivity(candidate);
                target.buildRowsForSearch();
                if (target.resolveRowKey(key) != null || target.expandGroupFor(key)) return target;
            }
        }
        return new MateriallessSettingsActivity();
    }

    @Override
    public void scrollToRow(String key, Runnable unknown) {
        if (isFinished || isFinishing()) return;
        if (page == PAGE_MAIN && fragmentView != null && resolveRowKey(key) == null) {
            MateriallessSettingsActivity target = forRow(key);
            if (target.page != PAGE_MAIN) {
                if (presentFragment(target)) target.scrollToRow(key, unknown);
                else if (unknown != null) unknown.run();
                return;
            }
        }
        super.scrollToRow(key, unknown);
    }

    @Override
    protected void onItemClick(View view, int position, float x, float y) {
        if (position < 0 || position >= rows.size()) return;
        Row row = rows.get(position);
        if (row.action == null) return;
        row.action.run();
        if (row.checked != null && view instanceof TextCheckCell) ((TextCheckCell) view).setChecked(row.checked.getAsBoolean());
        if (row.checked != null && view instanceof ExpressivePreference cell && row.key.equals(cell.getSettingKey())) {
            cell.setChecked(row.checked.getAsBoolean());
        }
    }

    @Override
    protected BaseListAdapter createAdapter(Context context) { return new ListAdapter(context); }

    private final class ListAdapter extends BaseListAdapter {
        ListAdapter(Context context) { super(context); }
        @Override public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int type) {
            if (!material) return super.onCreateViewHolder(parent, type);
            View view;
            if (type == TYPE_HEADER) {
                TextView label = ExpressiveStyle.label(mContext, null, 14, 0, true);
                label.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(14), AndroidUtilities.dp(14), AndroidUtilities.dp(8));
                if (android.os.Build.VERSION.SDK_INT >= 28) label.setAccessibilityHeading(true);
                view = label;
            } else if (type == TYPE_SHADOW) {
                view = new View(mContext);
                view.setMinimumHeight(AndroidUtilities.dp(8));
            } else {
                view = new ExpressivePreference(mContext, getResourceProvider(), type == TYPE_CHECK, BuiltInFeatures.largeCards());
            }
            view.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
            return new RecyclerListView.Holder(view);
        }
        @Override protected void applySectionBackground(RecyclerView.ViewHolder holder, int position) {
            if (!material) super.applySectionBackground(holder, position);
        }
        @Override
        public int getItemViewType(int position) { return rows.get(position).type; }
        @Override
        public void onBindViewHolder(RecyclerView.ViewHolder holder, int position, boolean partial) {
            Row row = rows.get(position);
            boolean divider = position + 1 < rows.size() && rows.get(position + 1).action != null;
            if (holder.itemView instanceof ExpressivePreference cell) {
                cell.setSettingKey(row.key);
                cell.setDisclosureState(row.expanded);
                boolean first = position == 0 || rows.get(position - 1).action == null;
                cell.bind(row.icon, row.title, row.subtitle, first, !divider,
                        row.checked != null && row.checked.getAsBoolean(), row.style);
            } else if (material && holder.itemView instanceof TextView label) {
                label.setText(row.title);
                label.setTextColor(new ExpressiveStyle(getResourceProvider()).primary);
            } else if (holder.itemView instanceof HeaderCell) {
                ((HeaderCell) holder.itemView).setText(row.title);
            } else if (holder.itemView instanceof TextCheckCell) {
                TextCheckCell cell = (TextCheckCell) holder.itemView;
                cell.setTextAndCheck(row.title, row.checked.getAsBoolean(), divider);
                cell.setIcon(row.icon);
            } else if (holder.itemView instanceof TextDetailSettingsCell) {
                TextDetailSettingsCell cell = (TextDetailSettingsCell) holder.itemView;
                cell.setMultilineDetail(true);
                cell.setTextAndValueAndIcon(row.title, row.subtitle, row.icon, divider);
            }
        }
    }
}
