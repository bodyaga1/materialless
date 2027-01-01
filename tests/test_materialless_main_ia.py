"""Exercise the real main settings destinations and legacy search IDs on the host JDK."""
import re
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

from java_source import java_block

SOURCE = (Path(__file__).resolve().parents[1] /
          "TMessagesProj/src/main/java/app/exteraless/settings/MateriallessSettingsActivity.java")


@unittest.skipUnless(shutil.which("java"), "JDK required")
class MateriallessMainIA(unittest.TestCase):
    def test_grouped_main_routes_and_search_offsets(self):
        source = SOURCE.read_text(encoding="utf-8")
        methods = "\n".join(java_block(source, signature) for signature in (
            "private static final class Row {",
            "private Row row(",
            "private void header(",
            "private void mainHeader(",
            "private void link(",
            "private void addMainRows(",
            "public String getSearchRowTitle(",
            "public HashMap<Integer, String> getSearchRows(",
            "private static HashMap<Integer, String> legacySearchOffsets(",
        ))
        methods += source[source.index("    private static final String[][] LEGACY_MAIN_ROW_GROUPS"):
                          source.index("    @Override\n    public HashMap<Integer, String> getSearchRows()")]
        # Android-only destinations are represented by distinct host fixtures. Real selection and action lambdas run.
        methods = methods.replace("app.exteraless.onboarding.", "").replace("app.exteraless.plugins.ui.", "")
        methods = methods.replace("org.telegram.messenger.LocaleController", "LocaleController")
        methods = methods.replace("app.exteraless.settingslist.", "").replace("app.exteraless.badges.", "")
        icons = sorted(set(re.findall(r"R\.drawable\.(\w+)", methods)))
        harness = r'''
import java.util.*;
import java.util.function.BooleanSupplier;

class BaseNekoSettingsActivity {
    static final int TYPE_SHADOW=1, TYPE_HEADER=4, TYPE_DETAIL_SETTINGS=6;
    int rowCount, currentAccount;
    HashMap<Integer,String> actual = new HashMap<>();
    HashMap<String,Integer> visible = new HashMap<>();
    int addRow() { return rowCount++; }
    int addRow(String key) { int i=rowCount++; actual.put(i,key); visible.put(key,i); return i; }
    public HashMap<Integer,String> getSearchRows() { return actual; }
}
class MateriallessSettingsActivity extends BaseNekoSettingsActivity {
    static final int PAGE_MAIN=0, PAGE_INTERFACE=1, PAGE_CHATS=2, PAGE_NOTIFICATIONS=3, PAGE_LOCAL_PREMIUM=4;
    final int page; int groupIndex=-1, groupStyle;
    final ArrayList<Row> rows = new ArrayList<>();
    final HashMap<String,String> searchTitles = new HashMap<>();
    Object opened; static String external; static boolean russian;
    MateriallessSettingsActivity(int page) { this.page=page; }
    static String tr(String ru,String en) { return russian ? ru : en; }
    void presentFragment(Object value) { opened=value; }
    Object getParentActivity() { return this; }
    Controller getMessagesController() { return new Controller(); }
    static class SettingsSectionStyle { static int seed(int index) { return index+100; } }
    static class MateriallessStatsActivity {}
    static class SupporterSheet { static void showSelf(MateriallessSettingsActivity screen) { screen.opened=new SupporterSheet(); } }
    static class SealCollectionActivity { final long owner; SealCollectionActivity(long owner) { this.owner=owner; } }
    static class UserConfig { long getClientUserId() { return 12345; } }
    UserConfig getUserConfig() { return new UserConfig(); }
    static class Controller { void openByUserName(String name, Object screen, int mode) { external=name+":"+mode; } }
    static class Browser { static void openUrl(Object activity, String url) { external=url; } }
    static class R { static class drawable { // ICONS
    } static class string { static int OpenExteraBadges=1; } }
    static class LocaleController { static String getString(int resource) { return "Badges"; } }
    static class MateriallessOnboardingActivity { final boolean fromSettings; MateriallessOnboardingActivity(boolean v){fromSettings=v;} }
    static class PluginsActivity {}
    static class OpenExteraAyuMomentsActivity {}
    static class OpenExteraGeneralActivity {}
    static class OpenExteraCloudActivity {}
    static class OpenExteraOtherActivity {}
    static class MateriallessUpdateActivity {}
    static class MateriallessAboutActivity {}
    static class BadgesAdminActivity { static boolean canOpen(int account) { return account==1; } }
    // METHODS
    static void expect(boolean expected, String message) { if (!expected) throw new AssertionError(message); }
    Row find(String key) { return rows.get(visible.get(key)); }
    Object open(String key) { opened=null; external=null; find(key).action.run(); return opened; }
    static void expectedAt(HashMap<Integer,String> actual, int i, String key) {
        expect(key.equals(actual.get(i)), "legacy slot "+i+" should be "+key+" not "+actual.get(i));
    }
    void verifyMain(boolean badges) {
        currentAccount=badges?1:0; addMainRows();
        String[] expected={"onboarding","interface","messages","notifications","privacy","general","activeInstallStats","plugins","localPremiumMenu",
            "cloud","other","updates","supporter","collectibleSeals","about","source","channel"};
        ArrayList<String> keys = new ArrayList<>(); ArrayList<String> headers = new ArrayList<>();
        HashMap<String,Integer> styles = new HashMap<>(); int style=-1;
        for (Row row: rows) {
            if (row.type==TYPE_HEADER) { headers.add(row.title); style=row.style; }
            if (row.key!=null) {
                expect(row.style==style,"row tone belongs to its current group");
                if (!row.key.equals("badges")) keys.add(row.key);
                expect(row.title.equals(getSearchRowTitle(row.key)),"search row title remains visible");
                styles.put(row.key,row.style);
            }
        }
        expect(keys.equals(Arrays.asList(expected)),"grouped visible route order");
        expect(headers.equals(Arrays.asList(russian?new String[]{"Начало и оформление","Приватность и сеть","Расширения","Перенос и обслуживание","О проекте"}:
            new String[]{"Getting started","Privacy and network","Extensions","Transfer and maintenance","Project"})),"five localized groups");
        expect(new HashSet<>(styles.values()).size()==5,"distinct section accents");
        expect(visible.containsKey("badges")==badges,"badge route keeps current-account authorization");
        expect(((MateriallessSettingsActivity)open("interface")).page==PAGE_INTERFACE,"interface route");
        expect(((MateriallessSettingsActivity)open("messages")).page==PAGE_CHATS,"messages route");
        expect(((MateriallessSettingsActivity)open("notifications")).page==PAGE_NOTIFICATIONS,"notifications route");
        expect(open("privacy") instanceof OpenExteraAyuMomentsActivity,"privacy route");
        expect(open("general") instanceof OpenExteraGeneralActivity,"network route");
        expect(open("plugins") instanceof PluginsActivity,"plugins route");
        expect(open("activeInstallStats") instanceof MateriallessStatsActivity,"statistics route");
        expect(open("supporter") instanceof SupporterSheet,"supporter route");
        expect(((SealCollectionActivity)open("collectibleSeals")).owner==12345,"collection belongs to current user");
        expect(((MateriallessSettingsActivity)open("localPremiumMenu")).page==PAGE_LOCAL_PREMIUM,"local premium route");
        expect(((MateriallessOnboardingActivity)open("onboarding")).fromSettings,"open wizard from settings");
        expect(open("cloud") instanceof OpenExteraCloudActivity,"cloud route");
        expect(open("other") instanceof OpenExteraOtherActivity,"advanced route");
        expect(open("updates") instanceof MateriallessUpdateActivity,"updates route");
        expect(open("about") instanceof MateriallessAboutActivity,"about route");
        open("source"); expect("https://github.com/bodyaga1/materialless".equals(external),"source URL unchanged");
        open("channel"); expect("oppochatt:1".equals(external),"channel route unchanged");
        if (badges) expect(open("badges") instanceof BadgesAdminActivity,"badge route");
        HashMap<Integer,String> stable=getSearchRows();
        String[] first={"onboarding","interface","messages","notifications","privacy"};
        String[] second={"plugins","general","cloud","other","localPremiumMenu"};
        String[] third={"updates","about","source","channel"};
        for(int i=0;i<first.length;i++)expectedAt(stable,i+1,first[i]);
        for(int i=0;i<second.length;i++)expectedAt(stable,i+8,second[i]);
        if(badges)expectedAt(stable,13,"badges");
        for(int i=0;i<third.length;i++)expectedAt(stable,i+15+(badges?1:0),third[i]);
        expect(stable.size()==keys.size()+(badges?1:0),"no stale or duplicate search routes");
        expect(!actual.equals(stable),"search offsets are no longer visual positions");
        expect("interface".equals(actual.get(visible.get("interface"))),"visual deep-link scroll index stays real");
        int next=19+(badges?1:0);
        expectedAt(stable,next++,"activeInstallStats");
        expectedAt(stable,next++,"supporter");
        expectedAt(stable,next++,"collectibleSeals");
        actual.put(80,"futureRoute"); expectedAt(getSearchRows(),next,"futureRoute");
    }
    static void verifyInterface(int flags) {
        // Independent legacy pre-regroup inventory: first two keys visible even when redesign is off.
        String[][] old={
            {"materiallessRedesigns","tapVibration","appearance","expressiveSettings","fontFamily","customAccents","cardSize",
             "materialMotion","springNavigation","sectionAnimationEditor","profileDropdownMotion","centeredProfile","scrollAppear","scrollAnimationEditor",
             "scrollBlur","scrollBlurStrength","newLoginDesign","chatCards","chatBackdrop"},
            {"headerSurface","bottomSurface","plateStyle","inputPlate","inputPlateBlur","headerPlateBlur","separateMediaActions","groupHeaderButtons","headerPlate"},
            {"dialogsSearchLeft","dialogsGhostButton","floatingDock","floatingDockSettings","materialSettingsListSwitch","materialSettingsList","hideShortcuts"},
            {"splashSpeed","newYearHat","hatTilt","selectionGarland","hideUnusedSettings"}};
        boolean redesign=(flags&1)!=0, sdk=(flags&2)!=0, expressive=(flags&4)!=0, cards=(flags&8)!=0;
        HashMap<Integer,String> expected=new HashMap<>(); int offset=1; ArrayList<String> visible=new ArrayList<>();
        for (int group=0; group<old.length;group++) {
            if (group>0 && !redesign) break;
            if (group>0) offset+=2;
            for(String key:old[group]) {
                if (!redesign && !key.equals("materiallessRedesigns") && !key.equals("tapVibration")) continue;
                if (!sdk && Arrays.asList("customAccents","scrollBlur","scrollBlurStrength").contains(key)) continue;
                if (!expressive && Arrays.asList("centeredProfile","hideUnusedSettings").contains(key)) continue;
                if(List.of("groupHeaderButtons","headerPlate","headerPlateBlur","bottomSurface","inputPlateBlur","chatBackdrop").contains(key)) { offset++; continue; }
                expected.put(offset++,key); visible.add(key);
            }
        }
        MateriallessSettingsActivity screen = new MateriallessSettingsActivity(PAGE_INTERFACE);
        Collections.reverse(visible); int i=0;
        for(String key:visible) screen.actual.put(i+=2,key);
        expect(expected.equals(screen.getSearchRows()),"legacy appearance IDs flags="+flags+" expected="+expected+" actual="+screen.getSearchRows());
        Row sample=screen.row(TYPE_DETAIL_SETTINGS,"fontFamily","Font","Current",1,()->{});
        expect(sample.style=="fontFamily".hashCode(),"ungrouped rows retain per-row styling");
        screen.header("Оформление","Appearance");
        Row grouped=screen.row(TYPE_DETAIL_SETTINGS,"sample","Sample","Current",1,()->{});
        expect(grouped.style==SettingsSectionStyle.seed(screen.groupIndex),"grouped appearance rows inherit section seed");
        if(redesign) {
            screen.actual.put(501,"profilePublicDesign");
            screen.actual.put(502,"splashStyle");
            HashMap<Integer,String> withNew=screen.getSearchRows();
            for(var entry:expected.entrySet()) expect(entry.getValue().equals(withNew.get(entry.getKey())),"new launch mode cannot renumber legacy IDs");
            int last=Collections.max(withNew.keySet());
            expectedAt(withNew,last-1,"profilePublicDesign"); expectedAt(withNew,last,"splashStyle");
        }
    }
    public static void main(String[] args) {
        for(boolean ru:new boolean[]{false,true}) { russian=ru; for(boolean b:new boolean[]{false,true}) new MateriallessSettingsActivity(PAGE_MAIN).verifyMain(b); }
        for(int flags=0;flags<16;flags++) verifyInterface(flags);
        for(int page : new int[]{PAGE_CHATS,PAGE_NOTIFICATIONS,PAGE_LOCAL_PREMIUM}) {
            MateriallessSettingsActivity screen=new MateriallessSettingsActivity(page); screen.actual.put(7,"setting");
            expect(screen.getSearchRows()==screen.actual,"other pages keep base search map");
        }
    }
}
'''
        harness = harness.replace("// METHODS", methods).replace("// ICONS", "\n".join(
            f"static final int {name}={index};" for index, name in enumerate(icons, start=1)))
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "MateriallessSettingsActivity.java"
            path.write_text(harness, encoding="utf-8")
            subprocess.run(["javac", str(path)], check=True)
            subprocess.run(["java", "-ea", "-cp", directory, "MateriallessSettingsActivity"], check=True)

    def test_view_binds_group_style_without_changing_click_or_deep_link(self):
        source = SOURCE.read_text(encoding="utf-8")
        binding = java_block(source, "public void onBindViewHolder(")
        self.assertIn("row.checked != null && row.checked.getAsBoolean(), row.style);", binding)
        self.assertIn("label.setAccessibilityHeading(true)", source)
        self.assertIn("row.action.run();", java_block(source, "protected void onItemClick("))
