package app.exteraless.appearance;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.ChatActivityTopPanelLayout;
import org.telegram.ui.Components.ChatAvatarContainer;
import org.telegram.ui.Components.chat.layouts.ChatActivityFadeView;

/**
 * Material 3 для шапки чата.
 * exteraGram: com/exteragram/messenger/utils/ui/ChatHeaderUiHelper.java (233 строки).
 *
 * Перенесены только те методы, у которых в нашем дереве есть на что опереться;
 * ProfileTransitionState опущен — см. notes.
 */
public final class ChatHeaderUiHelper {

    private ChatHeaderUiHelper() {
    }

    public static boolean isMaterial3ChatHeaderStyle() {
        return AppearanceConfig.newChatHeaderStyle();
    }

    /** Назад ? 4 : (m3 ? 57 : 52). */
    public static int getAvatarContainerLeftMargin(boolean withBackButton) {
        if (withBackButton) {
            return 4;
        }
        return isMaterial3ChatHeaderStyle() ? 57 : 52;
    }

    /** M3 ? 0 : 1 пиксель отступа вокруг аватарки. */
    public static int getAvatarInsetPx() {
        return isMaterial3ChatHeaderStyle() ? 0 : 1;
    }

    public static int getAvatarSizePx(int sizeDp) {
        return AndroidUtilities.dp(sizeDp) - getAvatarInsetPx() * 2;
    }

    /** M3 ? 46 : 42. */
    public static int getChatAvatarSizeDp() {
        return isMaterial3ChatHeaderStyle() ? 46 : 42;
    }

    /**
     * Радиус аватарки в шапке. У exteraGram это ExteraConfig.getAvatarCorners
     * (ChatHeaderUiHelper.java:159-165) из отдельного среза «углы аватарок»; у нас его нет,
     * поэтому радиусы пропорциональны размеру. При 42dp значения совпадают с прежними
     * (21 / 16 / 11 — ChatAvatarContainer.java:1510, 1618, 1626).
     */
    public static int getChatAvatarRadius(int sizeDp, boolean forum, boolean hasStories) {
        return AppearanceConfig.getAvatarCorners(AndroidUtilities.dp(sizeDp),
                forum ? AppearanceConfig.CORNER_TYPE_FORUM : AppearanceConfig.CORNER_TYPE_DEFAULT, hasStories);
    }

    /** Dp(m3 ? 78 : 48). */
    public static int getChatTopFadeHeight() {
        return AndroidUtilities.dp(isMaterial3ChatHeaderStyle() ? 78.0f : 48.0f);
    }

    /** M3 ? height + dp(42) : height. */
    public static int getChatTopFadeZone(int height) {
        return isMaterial3ChatHeaderStyle() ? height + AndroidUtilities.dp(42.0f) : height;
    }

    public static int getScaledChatTopFadeZone(ActionBar actionBar, int height) {
        final int measuredHeight = actionBar.getMeasuredHeight();
        final int zone = getChatTopFadeZone(measuredHeight);
        if (measuredHeight == 0 || zone >= height) {
            return height;
        }
        return zone + Math.round((height - zone) * 0.5f);
    }

    public static int getChatFadeColorKey() {
        return Theme.key_windowBackgroundGray;
    }

    public static void setupChatTopFade(ChatActivityFadeView fadeView, ActionBar actionBar, int fadeColor, int actionBarHeight) {
        fadeView.setFadeTopAlpha(actionBar.getVisibility() == ActionBar.VISIBLE ? 255 : 0);
        final int zone = getChatTopFadeZone(actionBarHeight);
        if (isMaterial3ChatHeaderStyle()) {
            fadeView.setFadeZoneTop(getScaledChatTopFadeZone(actionBar, zone));
            fadeView.setTopFadeColor(fadeColor);
        } else {
            fadeView.setFadeZoneTop(zone);
        }
        fadeView.setFadeHeightTop(getChatTopFadeHeight());
    }

    public static float getTopPanelActionBarGapOffset(ChatActivityTopPanelLayout topPanel) {
        if (!isSeparateButtonsStyle() || topPanel == null) {
            return 0.0f;
        }
        return getTopPanelPillGap() * topPanel.getMetadata().getTotalVisibility();
    }

    /** The outer 1dp inset on each 48dp row makes this 4dp layout gap a 6dp visual gap. */
    public static int getTopPanelPillGap() {
        return AndroidUtilities.dp(4);
    }
    public static int getTopPanelRowHeightDp() {
        return 48;
    }

    public static int getTopPanelPillInset() {
        return AndroidUtilities.dp(1);
    }

    /** Align the first capsule with the same air gap as the rest, measured from the actual header button. */
    public static float getAlignedTopPanelTranslation(ActionBar actionBar, ChatActivityTopPanelLayout panel, float ordinaryTranslation) {
        if (!isSeparateButtonsStyle() || actionBar.getVisibility() != ActionBar.VISIBLE
                || actionBar.getMeasuredHeight() == 0 || panel.getTop() == 0) return ordinaryTranslation;
        final float headerButtonBottom = actionBar.getY() + actionBar.getMeasuredHeight() - actionBar.getExtraHeight()
                - (ActionBar.getCurrentActionBarHeight() - AndroidUtilities.dp(46)) / 2f;
        final float normalTop = panel.getTop() + panel.getPaddingTop() + getTopPanelPillInset()
                + getTopPanelTranslationY(0, 0, 0);
        return ordinaryTranslation + headerButtonBottom + AndroidUtilities.dp(6) - normalTop;
    }

    public static float getFinalTopPanelHeight(float height, ChatActivityTopPanelLayout topPanel) {
        return height + getTopPanelActionBarGapOffset(topPanel);
    }

    /** (a + dp(m3 ? -1 : -5)) - b * c. */
    public static float getTopPanelTranslationY(float base, float value, float factor) {
        return (base + AndroidUtilities.dp(isMaterial3ChatHeaderStyle() ? -1 : -5)) - value * factor;
    }

    public static boolean isLightChatStatusBar(ActionBar actionBar, int color) {
        if (!isMaterial3ChatHeaderStyle() || actionBar.isActionModeShowed()) {
            color = actionBar.getBackgroundColor();
        }
        return AndroidUtilities.computePerceivedBrightness(color) > 0.721f;
    }

    /**
     * Стиль «отдельные круглые подложки»: у каждой кнопки шапки (назад, поиск, звонок, три точки,
     * закреп) своя круглая стеклянная подложка 46dp, а заголовок лежит на вытянутой плашке
     * между кнопками. Сейчас включён вместе с M3-стилем; чтобы вынести в настройку, достаточно
     * поменять это условие.
     */
    public static boolean isSeparateButtonsStyle() {
        return app.exteraless.appearance.HeaderPlate.enabled() || isMaterial3ChatHeaderStyle();
    }

    /**
     * Сплошной цвет подложек кнопок шапки (стрелка, поиск, три точки, закреп, плашка заголовка).
     * Берётся из темы, поэтому сам подстраивается под Monet/любую тему.
     * Если на панели ввода у вас другой ключ, поменяйте его здесь.
     */
    /** Отступ кнопок от края экрана: как у кнопок панели ввода (≈10.5dp). */
    public static int getEdgeMargin() {
        return org.telegram.messenger.AndroidUtilities.dp(21) / 2;
    }

    /** Зазор между кругом «назад» и плашкой заголовка: как между скрепкой и полем ввода (≈12.5dp). */
    public static int getLeftGap() {
        return org.telegram.messenger.AndroidUtilities.dp(25) / 2;
    }

    public static int getTitleInsetWithBackButton() {
        return getEdgeMargin() + org.telegram.messenger.AndroidUtilities.dp(46) + getLeftGap();
    }

    /** Зазор между плашкой заголовка и правыми кругами: как между полем ввода и кнопкой записи (≈12.5dp). */
    public static int getRightGap() {
        return org.telegram.messenger.AndroidUtilities.dp(25) / 2;
    }

    /**
     * Цвет иконок на кнопках шапки: тот же ключ темы, что и у иконок панели ввода,
     * поэтому подстраивается под Monet и любую тему.
     */
    public static int getButtonIconColor(org.telegram.ui.ActionBar.Theme.ResourcesProvider provider) {
        final int icon = Theme.getColor(Theme.key_chat_messagePanelIcons, provider);
        final int surface = getButtonFillColor(provider) | 0xff000000;
        if (androidx.core.graphics.ColorUtils.calculateContrast(icon, surface) >= 3.0) return icon;
        return app.exteraless.settingslist.ExpressiveStyle.ink(surface);
    }

    /**
     * Радиус нижних углов общей подложки шапки. Круг кнопки (23dp) + отступ до края подложки:
     * так угол подложки концентричен кругам кнопок и отступы везде одинаковые, как у панели ввода.
     */
    public static int getPlateBottomRadius() {
        return org.telegram.messenger.AndroidUtilities.dp(23) + getEdgeMargin();
    }

    /**
     * На сколько опустить низ подложки, чтобы от нижнего края кругов кнопок (и круга закрепа)
     * до низа подложки был тот же отступ, что и с боков (getEdgeMargin()).
     */
    public static float getPlateBottomExtra(ActionBar actionBar) {
        final float gapNow = (ActionBar.getCurrentActionBarHeight() - org.telegram.messenger.AndroidUtilities.dp(46)) / 2f;
        return Math.max(0f, getEdgeMargin() - gapNow);
    }

    /** Change only the shape, never header button bounds/touch targets or layout. */
    public static float localCornerRadius(Theme.ResourcesProvider provider, float inherited) {
        int header = Theme.getLocalChatAppearance(provider).header();
        if (header == 0) return inherited;
        return Math.min(inherited, AndroidUtilities.dp(Theme.getLocalChatAppearance(provider).headerRadius(23)));
    }

    public static int getButtonFillColor(org.telegram.ui.ActionBar.Theme.ResourcesProvider provider) {
        return org.telegram.ui.ActionBar.Theme.getColor(org.telegram.ui.ActionBar.Theme.key_chat_messagePanelBackground, provider);
    }

    public static void applyChatHeaderGlassStyle(ActionBar actionBar) {
        if (isSeparateButtonsStyle()) {
            actionBar.setSeparateGlassButtons(true);
            return;
        }
        /* M3 без отдельных кнопок убирает среднюю стеклянную плашку под заголовком и её тень. */
        if (isMaterial3ChatHeaderStyle()) {
            actionBar.setDrawGlassMiddlePill(false);
            actionBar.setGlassShadowAlpha(0.0f);
        }
    }

    public static void setupGlassAvatarContainer(ChatAvatarContainer avatarContainer) {
        avatarContainer.setGlassMode();
        if (isMaterial3ChatHeaderStyle()) {
            avatarContainer.setAvatarSizeInDp(getChatAvatarSizeDp());
        }
    }
}
