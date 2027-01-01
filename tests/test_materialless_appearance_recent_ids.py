"""Appearance search IDs across every conditional inventory, with fixture-local flags only."""
from pathlib import Path
import re
import shutil
import subprocess

import pytest

from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"


def inventory_method(source):
    """Keep actual row visibility branches; replace Android row construction with key collection."""
    body = java_block(source, "private void addAppearanceRows()")
    calls = list(re.finditer(r'\b(?:link|toggle)\("([^"]+)"', body))
    keys = [match.group(1) for match in calls]
    for match in reversed(calls):
        start = body.index("(", match.start())
        depth, quoted, escaped = 0, False, False
        for end in range(start, len(body)):
            char = body[end]
            if quoted:
                if escaped:
                    escaped = False
                elif char == "\\":
                    escaped = True
                elif char == '"':
                    quoted = False
            elif char == '"':
                quoted = True
            elif char == "(":
                depth += 1
            elif char == ")":
                depth -= 1
                if depth == 0:
                    break
        assert depth == 0 and body[end + 1] == ";", match.group(1)
        body = body[:match.start()] + f'add("{match.group(1)}")' + body[end + 1:]
    body = re.sub(r"R\.drawable\.\w+", "0", body)
    body = body.replace("android.os.Build.VERSION.SDK_INT", "sdkInt").replace(
        "app.exteraless.badges.NewYearAnnouncement", "NewYearAnnouncement")
    assert len(keys) == len(set(keys)) and len(keys) > 40
    return body, keys


def test_appearance_recent_ids_follow_keys_across_feature_visibility(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    screen = (JAVA / "app/exteraless/settings/MateriallessSettingsActivity.java").read_text()
    helper = (JAVA / "tw/nekomimi/nekogram/helpers/SettingsHelper.java").read_text()
    inventory, keys = inventory_method(screen)
    groups = screen[screen.index("    private static final String[][] LEGACY_MAIN_ROW_GROUPS"):
                    screen.index("    @Override\n    public HashMap<Integer, String> getSearchRows()")]
    fields = "\n".join(re.findall(
        r"private static final int (?:SEARCH_GUID_UNMAPPED|PILL_STACK_HISTORY_V1|GLYPH_HISTORY_V1|MATERIALLESS_APPEARANCE_HISTORY_V1)\s*=\s*[^;]+;",
        helper))
    guid = next(line.strip() for line in screen.splitlines() if "public int getSearchGuid()" in line)
    methods = "\n".join(java_block(helper, name) for name in (
        "private static int stableSettingsSearchGuid(", "public static boolean isAmbiguousLegacySearchGuid(",
        "public static int normalizeLegacySearchGuid("))
    fixture = r'''
import java.util.*;
class AppearanceRecentProbe {
    static boolean redesign,expressive,cards,profile,holiday,music,russian,original;
    static int sdkInt;
    static String tr(String ru,String en){return russian?ru:en;}
    static class BuiltInFeatures{
        static boolean redesignsEnabled(){return redesign;}
        static boolean originalTelegramHeaders(){return original;}
        static boolean expressiveSettings(){return expressive;}
    }
    static class ChatCardStyle{static boolean enabled(){return cards;}}
    static class AppearanceConfig{static boolean md3Player(){return music;}}
    static class NewYearAnnouncement{static boolean canPreview(int account){return holiday;}}
    static class UserConfig{Object getCurrentUser(){return profile?new Object():null;}}
    enum AppearanceGroup{MOTION,SURFACES,COMPOSER,CHAT_LIST,LAUNCH}
    static class BaseNekoSettingsActivity{public int getSearchGuid(){return 0;}}
    static class PillStackSettingsActivity extends BaseNekoSettingsActivity{}
    static class OpenExteraGlyphActivity extends BaseNekoSettingsActivity{}
    static class MateriallessSettingsActivity extends BaseNekoSettingsActivity{
        static final int PAGE_MAIN=0,PAGE_INTERFACE=1;
        final int page;int currentAccount;
        final HashMap<Integer,String> actual=new LinkedHashMap<>();
        MateriallessSettingsActivity(int p){page=p;}
        UserConfig getUserConfig(){return new UserConfig();}
        void header(String ru,String en){}
        boolean advancedAppearance(AppearanceGroup group,String title,String description,int icon){return true;}
        void add(String key){actual.put(actual.size(),key);}
        // SEARCH_GUID
        // INVENTORY
    }
    // GROUPS
    // OFFSETS
    // FIELDS
    // METHODS
    static final Map<String,Integer> SAFE_PREFIX=Map.of(
        "materiallessRedesigns",32101,"tapVibration",32102,"appearance",32103,
        "expressiveSettings",32104,"fontFamily",32105);
    // Append-only contract. Reordering source rows must never renumber already published history IDs.
    static final List<String> V1_KEYS=List.of(
        "cardSize","customAccents","profileStudio","profilePublicDesign","floatingDock",
        "floatingDockSettings","dialogsSearchLeft","dialogsDockSearchOnly","dialogsGhostButton",
        "materialSettingsListSwitch","materialSettingsList","hideUnusedSettings","hideShortcuts","animationStudio",
        "materialMotion","springNavigation","sectionAnimationEditor","profileDropdownMotion","settingsCardCollapse",
        "scrollAppear","scrollAnimationEditor","scrollBlur","scrollBlurStrength","headerStyle","plateStyle",
        "headerSurface","headerPlate","headerPlateBlur","chatHeaderStackBlur","groupHeaderButtons","bottomSurface",
        "inputPlate","composerButtonShape","inputPlateBlur","separateMediaActions","chatCards","chatBackdrop",
        "newLoginDesign","splashStyle","splashSpeed","newYearHat","newYearAnnouncementPreview",
        "hatTilt","selectionGarland","musicPlayerStyle","savedMessagesHeaderButton","pinInSelectionBar");
    static void expect(boolean v,String m){if(!v)throw new AssertionError(m);}
    static Map<Integer,Set<String>> oldMeanings=new TreeMap<>();
    static Map<String,Integer> byKey=new HashMap<>();
    static Map<Integer,String> byGuid=new HashMap<>();
    public static void main(String[] args){
        int cases=0;
        for(int flags=0;flags<512;flags++){
            redesign=(flags&1)!=0;expressive=(flags&2)!=0;cards=(flags&4)!=0;
            profile=(flags&8)!=0;holiday=(flags&16)!=0;music=(flags&32)!=0;
            russian=(flags&64)!=0;sdkInt=(flags&128)!=0?31:30;original=(flags&256)!=0;
            var screen=new MateriallessSettingsActivity(1);screen.addAppearanceRows();
            expect(screen.getSearchGuid()==32100,"appearance legacy range changed");
            var slots=legacySearchOffsets(screen.actual,LEGACY_INTERFACE_ROW_GROUPS);
            expect(new HashSet<>(slots.values()).equals(new HashSet<>(screen.actual.values())),
                    "visible search inventory altered flags="+flags);
            for(var e:slots.entrySet()){
                String key=e.getValue();int old=screen.getSearchGuid()+e.getKey();
                oldMeanings.computeIfAbsent(old,id->new HashSet<>()).add(key);
                int stable=stableSettingsSearchGuid(screen,old,key);
                expect(stable!=SEARCH_GUID_UNMAPPED,"actual row unmapped: "+key);
                Integer earlier=byKey.putIfAbsent(key,stable);
                if(earlier!=null)expect(earlier==stable,"appearance recent retargets: "+key+" "+earlier+" -> "+stable+" flags="+flags);
                String owner=byGuid.putIfAbsent(stable,key);
                expect(owner==null||owner.equals(key),"different rows share stable ID "+stable+" "+owner+" / "+key);
                expect(!isAmbiguousLegacySearchGuid(stable),"new stable ID quarantined "+key);
            }
            cases++;
        }
        expect(byKey.keySet().equals(Set.of(KEYS)),"not all actual appearance rows covered");
        for(var e:SAFE_PREFIX.entrySet()){
            expect(byKey.get(e.getKey()).equals(e.getValue()),"provably unique legacy GUID lost "+e);
            expect(oldMeanings.get(e.getValue()).equals(Set.of(e.getKey())),"legacy prefix became ambiguous "+e);
        }
        Set<String> retired=Set.of("groupHeaderButtons","headerPlate","headerPlateBlur","chatHeaderStackBlur","bottomSurface","inputPlateBlur","chatBackdrop");
        expect(byKey.size()==SAFE_PREFIX.size()+V1_KEYS.size()-retired.size(),"versioned history map incomplete");
        for(String key:retired) {
            expect(!byKey.containsKey(key),"retired setting still searchable: "+key);
            expect(!byGuid.containsKey(0x8D160000|(V1_KEYS.indexOf(key)+1)),"retired history ID reused: "+key);
        }
        for(int i=0;i<V1_KEYS.size();i++) {
            if(retired.contains(V1_KEYS.get(i))) continue;
            expect(byKey.get(V1_KEYS.get(i))==(0x8D160000|(i+1)),"published appearance identifier renumbered "+V1_KEYS.get(i));
        }
        for(var e:oldMeanings.entrySet())if(e.getValue().size()>1)
            expect(isAmbiguousLegacySearchGuid(e.getKey()),"old ambiguous search GUID restores "+e);
        for(int i=32106;i<=32199;i++)
            expect(isAmbiguousLegacySearchGuid(i)&&normalizeLegacySearchGuid(i)==i,"legacy appearance migration guessed "+i);
        for(int i:new int[]{32099,32100,32101,32102,32103,32104,32105,32200,32201,32300,32400,29900,31017}){
            expect(!isAmbiguousLegacySearchGuid(i),"unrelated legacy ID quarantined "+i);
        }
        for(int p:new int[]{0,2,3,4}){
            var other=new MateriallessSettingsActivity(p);
            int old=other.getSearchGuid()+8;
            expect(stableSettingsSearchGuid(other,old,"headerSurface")==old,"nonappearance Materialless ID changed");
        }
        expect(stableSettingsSearchGuid(new BaseNekoSettingsActivity(),21001,"appearance")==21001,
            "non-Materialless ID changed");
        expect(stableSettingsSearchGuid(new MateriallessSettingsActivity(1),32120,"futureUnknown")==SEARCH_GUID_UNMAPPED,
            "unknown future row silently receives positional history");
        System.out.println(cases+" flag/locale inventories, "+byKey.size()+" actual appearance keys");
    }
}
'''
    for marker, code in (
        ("SEARCH_GUID", guid), ("INVENTORY", inventory), ("GROUPS", groups),
        ("OFFSETS", java_block(screen, "private static HashMap<Integer, String> legacySearchOffsets(")),
        ("FIELDS", fields), ("METHODS", methods),
    ):
        fixture = fixture.replace("// " + marker + "\n", code + "\n")
    fixture = fixture.replace("Set.of(KEYS)", "Set.of(" + ",".join('"' + key + '"' for key in keys) + ")")
    path = tmp_path / "AppearanceRecentProbe.java"
    path.write_text(fixture)
    subprocess.run([javac, "-d", str(tmp_path), str(path)], check=True, timeout=30)
    result = subprocess.run([java, "-cp", str(tmp_path), "AppearanceRecentProbe"], capture_output=True,
                            text=True, timeout=30)
    assert result.returncode == 0, result.stdout + result.stderr
