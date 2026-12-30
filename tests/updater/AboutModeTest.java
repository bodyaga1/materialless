import java.util.*;

public class AboutModeTest {
    static class BuiltInFeatures { static boolean expressive;static boolean expressiveSettings(){return expressive;} }
    static class FloatingDockConfig { static String tr(String ru,String en){return en;} }
    static class BuildVars { static String displayVersion(){return "1.7.9 v12";} }
    static class BuildConfig { static String VERSION_NAME="1.7.4";static int VERSION_CODE=1324; }
    static class PluginsConstants { static String SDK_VERSION="1.4.6.5"; }
    static class TLRPC { static int LAYER=234; }
    static class R { static class drawable { static int msg_link=1,msg_channel=2,msg_info=3,msg_download=4; } }
    static class Browser { static void openUrl(Object activity,String url){} }
    static class UniversalAdapter {}
    static class Context {}
    static int dp(int value) { return value; }
    static class LayoutHelper {
        static final int WRAP_CONTENT = -2;
        static Object createFrame(int width, int height) { return new Object(); }
    }
    static class FrameLayout {
        final List<Object> children = new ArrayList<>();
        FrameLayout(Context ignored) {}
        void setPadding(int left,int top,int right,int bottom) {}
        void addView(Object view) { children.add(view); }
        void addView(Object view,Object params) { addView(view); }
    }
    static class LinearLayout extends FrameLayout {
        static final int VERTICAL = 1;
        String description;
        java.util.function.Consumer<LinearLayout> click;
        LinearLayout(Context context) { super(context); }
        void setOrientation(int orientation) {}
        void setBackground(Object drawable) {}
        void setContentDescription(String contentDescription) { description = contentDescription; }
        void setOnClickListener(java.util.function.Consumer<LinearLayout> callback) { click = callback; }
    }
    static class TextView {
        CharSequence text;
        TextView(CharSequence value) { text = value; }
        void setText(CharSequence value) { text = value; }
    }
    static class ExpressiveStyle {
        final int hero=1, text=2, secondary=3;
        ExpressiveStyle(Object provider) {}
        static Object shape(int color,int top,int bottom) { return new Object(); }
        static Object ripple(Object shape,int color) { return new Object(); }
        static TextView label(Context context,CharSequence value,int size,int color,boolean bold) { return new TextView(value); }
        static Object row(int width,int height,int gravity,int top) { return new Object(); }
    }
    static class ActiveInstallStats {
        record Counts(long active30d) {}
        static boolean available = true;
        static int consent, calls;
        static Counts cached;
        static Counts cachedCounts() { return cached; }
        static java.util.function.Consumer<Counts> callback;
        static boolean isAvailable() { return available; }
        static int consentState() { return consent; }
        static void fetchCounts(java.util.function.Consumer<Counts> requested) { calls++; callback = requested; }
    }
    static class MateriallessStatsActivity {}
    static class UItem {
        int id;String title,value;boolean enabled=true;Object customView;
        static UItem item(int id,CharSequence title,CharSequence value){UItem i=new UItem();i.id=id;i.title=title==null?null:title.toString();i.value=value==null?null:value.toString();return i;}
        static UItem asHeader(String title){return item(0,title,null);}
        static UItem asButton(int id,String title){return item(id,title,null);}
        static UItem asButton(int id,String title,String value){return item(id,title,value);}
        static UItem asButton(int id,int icon,String title){return item(id,title,null);}
        static UItem asButton(int id,int icon,String title,String value){return item(id,title,value);}
        static UItem asShadow(String title){return item(0,title,null);}
        static UItem asCustomShadow(Object view,int height){UItem i=item(0,null,null);i.customView=view;return i;}
        UItem setEnabled(boolean enabled){this.enabled=enabled;return this;}
    }
    static class ExpressiveAbout {
        String name;ExpressiveAbout(Object context,java.util.function.Consumer<String> open,java.util.function.IntUnaryOperator colors){}
        void setHeroTexts(String name,String tagline){this.name=name;}
        void addTo(ArrayList<UItem> items){items.add(UItem.asHeader(name));}
    }
    ExpressiveAbout about;
    FrameLayout statsCard;
    TextView monthlyCount;
    boolean isFinished;
    Object opened;
    Object getResourceProvider(){return null;}
    void presentFragment(Object fragment){opened=fragment;}
    Object getParentActivity(){return null;}int getThemedColor(int key){return key;}void refreshVersions(){}
    void create(){Context context=new Context();
        // PRODUCTION_MODE
    }
    // PRODUCTION_ITEMS
    UItem find(List<UItem> items,int id){for(UItem i:items)if(i.id==id)return i;throw new AssertionError("Missing item "+id);}
    static void require(boolean value,String why){if(!value)throw new AssertionError(why);}
    void verifyStatsCard() {
        ArrayList<UItem> items=new ArrayList<>();fillItems(items,null);
        require(items.stream().filter(i -> i.customView==statsCard).count()==1,"missing/duplicate stats card");
        require(statsCard.children.size()==1,"expected one card surface");
        LinearLayout card=(LinearLayout)statsCard.children.get(0);
        require(card.children.contains(monthlyCount) && card.description.contains("statistics"),"missing stats content/accessibility");
        require(card.click != null,"stats card has no navigation");
        card.click.accept(card);
        require(opened instanceof MateriallessStatsActivity,"stats card opens the wrong screen");
    }
    public static void main(String[] args){
        Locale.setDefault(Locale.US);
        AboutModeTest screen=new AboutModeTest();
        BuiltInFeatures.expressive=false;screen.create();
        if(screen.about!=null)throw new AssertionError("Disabled Expressive must use standard About");
        ArrayList<UItem> items=new ArrayList<>();screen.fillItems(items,null);
        if(!"materialless".equals(items.get(0).title))throw new AssertionError("Wrong client name");
        if(!"1.7.9 v12".equals(screen.find(items,-101).value))throw new AssertionError("Wrong displayed revision");
        if(!"1324".equals(screen.find(items,-102).value))throw new AssertionError("Wrong build code");
        if(!"1.4.6.5".equals(screen.find(items,-104).value))throw new AssertionError("Wrong plugin API");
        if(screen.find(items,-102).enabled)throw new AssertionError("Build information must not look like a dead action");
        for(int id=1;id<=6;id++)if(!screen.find(items,id).enabled)throw new AssertionError("Link disabled: "+id);
        screen.verifyStatsCard();
        screen.refreshStatsCard();
        require(ActiveInstallStats.calls==0 && "—".contentEquals(screen.monthlyCount.text),"unconsented About requested statistics");
        ActiveInstallStats.consent=1;
        ActiveInstallStats.available=false;
        screen.refreshStatsCard();
        require(ActiveInstallStats.calls==0,"unconfigured stats requested");
        ActiveInstallStats.available=true;
        screen.refreshStatsCard();
        require(ActiveInstallStats.calls==1,"consented About did not request statistics");
        ActiveInstallStats.callback.accept(new ActiveInstallStats.Counts(123));
        require("123".contentEquals(screen.monthlyCount.text),"monthly count not displayed");
        ActiveInstallStats.cached = new ActiveInstallStats.Counts(123);
        screen.refreshStatsCard();
        ActiveInstallStats.callback.accept(null);
        require("123".contentEquals(screen.monthlyCount.text),"failed refresh erased cached value");
        ActiveInstallStats.cached = null;
        screen.refreshStatsCard();
        var staleCallback=ActiveInstallStats.callback;
        BuiltInFeatures.expressive=true;screen.create();
        if(screen.about==null||!"materialless".equals(screen.about.name))throw new AssertionError("Expressive About must use materialless");
        screen.verifyStatsCard();
        staleCallback.accept(new ActiveInstallStats.Counts(987));
        require("—".contentEquals(screen.monthlyCount.text),"stale response changed rebuilt label");
        screen.refreshStatsCard();
        ActiveInstallStats.consent=0;
        ActiveInstallStats.callback.accept(new ActiveInstallStats.Counts(456));
        require("—".contentEquals(screen.monthlyCount.text),"response survived withdrawal of consent");
        ActiveInstallStats.consent=1;
        screen.refreshStatsCard();
        screen.isFinished=true;
        ActiveInstallStats.callback.accept(new ActiveInstallStats.Counts(789));
        require("—".contentEquals(screen.monthlyCount.text),"response changed dismissed About");
        screen.isFinished=false;
        BuiltInFeatures.expressive=false;screen.create();
        if(screen.about!=null)throw new AssertionError("A rebuilt screen must restore standard About");
        screen.verifyStatsCard();
        System.out.println("About mode and identity: all checks passed");
    }
}
