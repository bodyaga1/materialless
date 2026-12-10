package org.telegram.ui;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.R;

public class LauncherIconController {
    public static void tryFixLauncherIconIfNeeded() {
        LauncherIcon explicit = null;
        int enabled = 0;
        for (LauncherIcon icon : LauncherIcon.values()) {
            if (isEnabled(icon)) {
                enabled++;
                if (isExplicitlyEnabled(icon)) {
                    explicit = icon;
                }
            }
        }
        if (enabled == 0) {
            setIcon(LauncherIcon.MATERIALLESS_LIGHT);
        } else if (enabled > 1) {
            // после смены иконки по умолчанию мог остаться выбранным старый вариант вместе с новым:
            // оставляем тот, что человек выбирал сам, иначе иконку по умолчанию
            setIcon(explicit != null ? explicit : LauncherIcon.MATERIALLESS_LIGHT);
        }
    }

    private static boolean isExplicitlyEnabled(LauncherIcon icon) {
        Context ctx = ApplicationLoader.applicationContext;
        return ctx.getPackageManager().getComponentEnabledSetting(icon.getComponentName(ctx))
                == PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
    }

    public static boolean isEnabled(LauncherIcon icon) {
        Context ctx = ApplicationLoader.applicationContext;
        int i = ctx.getPackageManager().getComponentEnabledSetting(icon.getComponentName(ctx));
        // Пока пользователь ничего не выбирал, включённой считается иконка по умолчанию:
        // именно она включена у alias в манифесте, и переключатель должен
        // показывать выбранным то, что человек видит на рабочем столе.
        return i == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                || i == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && icon == LauncherIcon.MATERIALLESS_LIGHT;
    }

    /**
     * Фон системной заставки (до запуска приложения) для выбранной иконки.
     * Для новогодней иконки он зелёный, как у вращающегося логотипа, поэтому при переходе
     * на нашу заставку цвет не меняется. Работает на Android 13+ (setSplashScreenTheme).
     */
    public static void applySplashTheme(android.app.Activity activity, LauncherIcon icon) {
        if (activity == null || android.os.Build.VERSION.SDK_INT < 33) {
            return;
        }
        try {
            int theme = R.style.Theme_TMessages_Start;
            if (icon == LauncherIcon.NEWYEAR) {
                theme = R.style.Theme_TMessages_Start_NewYear;
            } else if (icon.isLightPalette()) {
                // бежевый фон, как у светлой иконки и её вращающегося логотипа
                theme = R.style.Theme_TMessages_Start_Light;
            }
            activity.getSplashScreen().setSplashScreenTheme(theme);
        } catch (Throwable ignore) {
        }
    }

    public static void setIcon(LauncherIcon icon) {
        Context ctx = ApplicationLoader.applicationContext;
        PackageManager pm = ctx.getPackageManager();
        for (LauncherIcon i : LauncherIcon.values()) {
            pm.setComponentEnabledSetting(i.getComponentName(ctx), i == icon ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED :
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
        }
    }

    public enum LauncherIcon {
        MATERIALLESS_LIGHT("MaterialessLightIcon", R.drawable.materialless_light_icon_background,
                R.drawable.materialless_light_icon_foreground, R.string.AppIconMaterialessLight),
        EXTERALESS("ExteralessIcon", R.drawable.exteraless_icon_background,
                R.drawable.exteraless_icon_foreground, R.string.AppIconExteraless),
        PALMS("PalmsIcon", R.drawable.palms_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconPalms),
        EXTERAGRAM_LIGHT("ExteragramLightIcon", R.drawable.exteragram_light_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconExteragramLight),
        EXTERALESS_OLD_LIGHT("ExteralessOldLightIcon", R.drawable.exteraless_old_light_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconExteralessOldLight),
        AYUGRAM_LIGHT("AyugramLightIcon", R.drawable.ayugram_light_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconAyugramLight),
        CHERRYGRAM_LIGHT("CherrygramLightIcon", R.drawable.cherrygram_light_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconCherrygramLight),
        BLUEPRINT_LIGHT("BlueprintLightIcon", R.drawable.blueprint_light_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconBlueprintLight),
        RED_LIGHT("RedLightIcon", R.drawable.red_light_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconRedLight),
        NYA_LIGHT("NyaLightIcon", R.drawable.nya_light_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconNyaLight),
        AYU_LIGHT("AyuLightIcon", R.drawable.ayu_light_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconAyuLight),
        QUACK_LIGHT("QuackLightIcon", R.drawable.quack_light_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconQuackLight),
        GO_LIGHT("GoLightIcon", R.drawable.go_light_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconGoLight),
        HAND_LIGHT("HandLightIcon", R.drawable.hand_light_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconHandLight),
        MONO_LIGHT("MonoLightIcon", R.drawable.mono_light_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconMonoLight),
        NOTHING_LIGHT("NothingLightIcon", R.drawable.nothing_light_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconNothingLight),
        PLUS_LIGHT("PlusLightIcon", R.drawable.plus_light_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconPlusLight),
        TELEGRAM_LIGHT("TelegramLightIcon", R.drawable.telegram_light_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconTelegramOriginalLight),
        VINTAGE_LIGHT("VintageLightIcon", R.drawable.vintage_light_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconVintageLight),
        AQUA_LIGHT("AquaLightIcon", R.drawable.aqua_light_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconAquaLight),
        PREMIUM_LIGHT("PremiumLightIcon", R.drawable.premium_light_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconPremiumLight),
        TURBO_LIGHT("TurboLightIcon", R.drawable.turbo_light_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconTurboLight),
        NOX_LIGHT("NoxLightIcon", R.drawable.nox_light_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconNoxLight),
        NEWYEAR("NewYearIcon", R.drawable.newyear_icon_background,
                R.drawable.newyear_icon_foreground, R.string.AppIconNewYear),
        EXTERAGRAM("ExteragramIcon", R.drawable.exteragram_icon_background,
                R.drawable.exteragram_icon_foreground, R.string.AppIconExteragram),
        EXTERALESS_OLD("ExteralessOldIcon", R.drawable.exteraless_old_icon_background,
                R.drawable.exteraless_old_icon_foreground, R.string.AppIconExteralessOld),
        AYUGRAM("AyugramIcon", R.drawable.ayugram_icon_background,
                R.drawable.ayugram_icon_foreground, R.string.AppIconAyugram),
        CHERRYGRAM("CherrygramIcon", R.drawable.cherrygram_icon_background,
                R.drawable.cherrygram_icon_foreground, R.string.AppIconCherrygram),
        BLUEPRINT("BlueprintIcon", R.drawable.blueprint_icon_background,
                R.drawable.blueprint_icon_foreground, R.string.AppIconBlueprint),
        RED("RedIcon", R.drawable.red_icon_background,
                R.drawable.red_icon_foreground, R.string.AppIconRed),
        NYA("NyaIcon", R.drawable.nya_icon_background,
                R.drawable.nya_icon_foreground, R.string.AppIconNya),
        AYU("AyuIcon", R.drawable.ayu_icon_background,
                R.drawable.ayu_icon_foreground, R.string.AppIconAyu),
        QUACK("QuackIcon", R.drawable.quack_icon_background,
                R.drawable.quack_icon_foreground, R.string.AppIconQuack),
        GO("GoIcon", R.drawable.go_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconGo),
        HAND("HandIcon", R.drawable.hand_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconHand),
        MONO("MonoIcon", R.drawable.mono_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconMono),
        NOTHING("NothingIcon", R.drawable.nothing_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconNothing),
        PLUS("PlusIcon", R.drawable.plus_icon_background,
                R.drawable.app_icon_empty_foreground, R.string.AppIconPlus),
        TELEGRAM("TelegramIcon", R.drawable.icon_background_sa,
                R.mipmap.icon_foreground_sa, R.string.AppIconTelegramOriginal),
        VINTAGE("VintageIcon", R.drawable.icon_6_background_sa,
                R.mipmap.icon_6_foreground_sa, R.string.AppIconVintage),
        AQUA("AquaIcon", R.drawable.icon_4_background_sa,
                R.mipmap.icon_foreground_sa, R.string.AppIconAqua),
        PREMIUM("PremiumIcon", R.drawable.icon_3_background_sa,
                R.mipmap.icon_3_foreground_sa, R.string.AppIconPremium),
        TURBO("TurboIcon", R.drawable.icon_5_background_sa,
                R.mipmap.icon_5_foreground_sa, R.string.AppIconTurbo),
        NOX("NoxIcon", R.mipmap.icon_2_background_sa,
                R.mipmap.icon_foreground_sa, R.string.AppIconNox);

        public final String key;
        public final int background;
        public final int foreground;
        public final int title;
        public final boolean premium;

        private ComponentName componentName;

        /** «materialless light» и все перекрашенные под него иконки: беж и тёмно-коричневый. */
        public boolean isLightPalette() {
            return this == MATERIALLESS_LIGHT || name().endsWith("_LIGHT");
        }

        public ComponentName getComponentName(Context ctx) {
            if (componentName == null) {
                componentName = new ComponentName(ctx.getPackageName(), "org.telegram.messenger." + key);
            }
            return componentName;
        }

        LauncherIcon(String key, int background, int foreground, int title) {
            this(key, background, foreground, title, false);
        }

        LauncherIcon(String key, int background, int foreground, int title, boolean premium) {
            this.key = key;
            this.background = background;
            this.foreground = foreground;
            this.title = title;
            this.premium = premium;
        }

    }
}
