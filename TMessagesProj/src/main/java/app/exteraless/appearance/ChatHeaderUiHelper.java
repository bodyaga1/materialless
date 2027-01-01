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
        if (topPanel == null || !topPanel.hasMaterialChatSpacing()) {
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
        if (!panel.hasMaterialChatSpacing() || actionBar.getVisibility() != ActionBar.VISIBLE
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
        return !app.exteraless.features.BuiltInFeatures.originalTelegramHeaders()
                && (getHeaderStyle() != 0 || app.exteraless.appearance.HeaderPlate.enabled() || isMaterial3ChatHeaderStyle());
    }

    /** Composer/recording controls must not be disabled by the independent header preset. */
    public static boolean isSeparateControlsStyle() {
        return app.exteraless.features.BuiltInFeatures.redesignsEnabled()
                && (app.exteraless.features.BuiltInFeatures.originalTelegramHeaders() || isSeparateButtonsStyle());
    }

    /**
     * Сплошной цвет подложек кнопок шапки (стрелка, поиск, три точки, закреп, плашка заголовка).
     * Берётся из темы, поэтому сам подстраивается под Monet/любую тему.
     * Если на панели ввода у вас другой ключ, поменяйте его здесь.
     */
    public static int getHeaderStyle() {
        return app.exteraless.features.BuiltInFeatures.redesignsEnabled()
                ? app.exteraless.features.BuiltInFeatures.headerStyle() : 0;
    }

    /** Keep input/composer spacing independent of header appearance. */
    public static int getInputEdgeMargin() {
        return AndroidUtilities.dp(21) / 2;
    }
    public static int getInputGap() {
        return AndroidUtilities.dp(25) / 2;
    }

    public static int getEdgeMargin() {
        return getEdgeMargin(getHeaderStyle());
    }
    public static int getEdgeMargin(int style) {
        return switch (style) {
            case 1 -> AndroidUtilities.dp(16);
            case 2 -> AndroidUtilities.dp(4);
            default -> getInputEdgeMargin();
        };
    }

    public static int getLeftGap() {
        return getHeaderGap(getHeaderStyle());
    }
    public static int getRightGap() {
        return getHeaderGap(getHeaderStyle());
    }
    public static int getHeaderGap(int style) {
        return style == 1 || style == 2 ? AndroidUtilities.dp(6) : getInputGap();
    }

    public static int getTitleInsetWithBackButton() {
        return getEdgeMargin() + AndroidUtilities.dp(46) + getLeftGap();
    }

    /** The centered chat's avatar is an independent 46dp action on the right. */
    public static int getCenteredChatTitleWidth(int containerWidth) {
        return Math.max(0, containerWidth - AndroidUtilities.dp(46) - getRightGap());
    }

    public static int getCenteredChatRightMargin(int visibleMenuWidth) {
        return getEdgeMargin() + (visibleMenuWidth > 0
                ? Math.max(0, visibleMenuWidth - 2 * AndroidUtilities.dp(3)) + getRightGap() : 0);
    }

    /** Separate color roles so composer/backdrop colors do not follow header presets. */
    public static int getHeaderButtonFillColor(Theme.ResourcesProvider provider) {
        return getHeaderButtonFillColor(provider, getHeaderStyle());
    }

    public static int getHeaderButtonFillColor(Theme.ResourcesProvider provider, int style) {
        final int original = getButtonFillColor(provider) | 0xff000000;
        if (style == 1) {
            // Studio uses a subtly tonal theme surface rather than a fixed palette.
            return androidx.core.graphics.ColorUtils.blendARGB(original | 0xff000000,
                    Theme.getColor(Theme.key_featuredStickers_addButton, provider) | 0xff000000, .06f);
        }
        // Telegram is a spacing preset, not a glass/transparency preset.
        return original;
    }

    public static int getHeaderButtonIconColor(Theme.ResourcesProvider provider) {
        return getHeaderButtonIconColor(provider, getHeaderStyle());
    }

    public static int getHeaderButtonIconColor(Theme.ResourcesProvider provider, int style) {
        if (style != 1) return getButtonIconColor(provider);
        final int icon = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, provider) | 0xff000000;
        final int surface = getHeaderButtonFillColor(provider, style) | 0xff000000;
        return androidx.core.graphics.ColorUtils.calculateContrast(icon, surface) >= 3.0 ? icon
                : app.exteraless.settingslist.ExpressiveStyle.ink(surface);
    }

    public static int getHeaderPositiveFillColor(Theme.ResourcesProvider provider) {
        return getHeaderPositiveFillColor(provider, getHeaderStyle());
    }
    public static int getHeaderPositiveFillColor(Theme.ResourcesProvider provider, int style) {
        return style == 1 ? Theme.getColor(Theme.key_featuredStickers_addButton, provider) | 0xff000000
                : getHeaderButtonFillColor(provider, style);
    }
    public static int getHeaderPositiveIconColor(Theme.ResourcesProvider provider) {
        return getHeaderPositiveIconColor(provider, getHeaderStyle());
    }
    public static int getHeaderPositiveIconColor(Theme.ResourcesProvider provider, int style) {
        return style == 1 ? app.exteraless.settingslist.ExpressiveStyle.ink(getHeaderPositiveFillColor(provider, style))
                : getHeaderButtonIconColor(provider, style);
    }

    public static int getHeaderOutlineColor(Theme.ResourcesProvider provider) {
        return getHeaderOutlineColor(provider, getHeaderStyle());
    }
    public static int getHeaderOutlineColor(Theme.ResourcesProvider provider, int style) {
        return 0;
    }

    /** Drawing shared with normal headers and the visual picker; reset the caller's paint. */
    public static void drawHeaderOutline(android.graphics.Canvas canvas, android.graphics.Paint paint,
                                         android.graphics.RectF bounds, float radius, int color, float alpha) {
        if (color == 0 || alpha <= 0f || bounds.width() < 2 || bounds.height() < 2) return;
        final int oldColor = paint.getColor();
        final float oldWidth = paint.getStrokeWidth();
        final android.graphics.Paint.Style oldStyle = paint.getStyle();
        paint.setStyle(android.graphics.Paint.Style.STROKE);
        paint.setStrokeWidth(AndroidUtilities.dp(1));
        paint.setColor(color);
        paint.setAlpha(Math.round(android.graphics.Color.alpha(color) * Math.min(1f, alpha)));
        final float inset = paint.getStrokeWidth() / 2f;
        canvas.drawRoundRect(bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset,
                Math.max(0, radius - inset), Math.max(0, radius - inset), paint);
        paint.setStyle(oldStyle);
        paint.setStrokeWidth(oldWidth);
        paint.setColor(oldColor);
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
    }
}
