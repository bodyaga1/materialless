import java.util.HashMap;

public class MonetRefreshTest {
    static class Theme {
        static int refreshes;
        static class ThemeInfo {boolean monet=true; boolean isMonet(){return monet;}}
        static final ThemeInfo active=new ThemeInfo();
        static ThemeInfo getActiveTheme(){return active;}
        static boolean isCurrentThemeNight(){return true;}
        static void applyTheme(ThemeInfo info,boolean night){refreshes++;getColor("a1_600");}
    }
    static class NotificationCenter {
        static int needSetDayNightTheme,events;
        static NotificationCenter getGlobalInstance(){return new NotificationCenter();}
        void postNotificationName(Object... args){events++;}
    }
    static class ApplicationLoader {
        static ApplicationLoader applicationContext=new ApplicationLoader();
        int getColor(int key){return systemColor;}
    }
    static class android {static class R {static class color {static int system_accent1_600=1;}}}
    static final HashMap<String,Integer> tokenCache=new HashMap<>();
    static int lastMonetColor,systemColor=0xff556677;
    static void invalidateRoleTrust(){}
    static String getCustomAccents(){return "";}
    static Integer computeToken(String token, String seeds, java.util.function.Function<String,Integer> resolver){return systemColor;}
    static int getColor(String token){return resolveToken(token);}
    // PRODUCTION_MONET
    public static void main(String[] args){
        getColor("a1_600");
        refreshMonetThemeIfChanged();
        if(Theme.refreshes!=0)throw new AssertionError("spurious refresh on resume");
        systemColor=0xff113344;
        refreshMonetThemeIfChanged();
        if(getColor("a1_600")!=systemColor)throw new AssertionError("cached accent survived wallpaper change");
        refreshMonetThemeIfChanged();
        if(Theme.refreshes!=1||NotificationCenter.events!=1)throw new AssertionError("expected one refresh per change");
        Theme.active.monet=false;
        refreshMonetThemeIfChanged();
        systemColor=0xff116633;
        Theme.active.monet=true;
        refreshMonetThemeIfChanged();
        if(getColor("a1_600")!=systemColor)throw new AssertionError("stale accent after switching back to Monet");
    }
}
