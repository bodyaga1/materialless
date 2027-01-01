"""Exercise the actual main-settings transformation, not a second list model."""
from pathlib import Path
import re
import shutil
import subprocess

import pytest
from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'


@pytest.mark.skipif(not shutil.which('javac'), reason='requires JDK')
def test_first_visit_sections_and_explicit_layouts(tmp_path):
    source = (JAVA / 'app/exteraless/settingslist/SettingsListTweaks.java').read_text()
    config = (JAVA / 'app/exteraless/settingslist/MslConfig.java').read_text()
    start = source.index('    /** «Лог изменений»')
    end = source.index('    // ------------------------------------------------------------------ названия скрытых пунктов')
    methods = source[start:end]
    methods = methods.replace('app.exteraless.appearance.FloatingDockConfig', 'FloatingDockConfig')
    methods = methods.replace('app.exteraless.features.BuiltInFeatures', 'BuiltInFeatures')
    resources = sorted(set(re.findall(r'R\.string\.(\w+)', methods)))
    resource_fields = '\n'.join(f'static final int {name} = {i};' for i,name in enumerate(resources, 1))
    help_id = resources.index('SettingsHelp')+1
    debug_id = resources.index('SettingsDebug')+1
    grouping = java_block(config, 'public static boolean useDefaultSections()')
    harness = r'''
import java.util.*;
class DefaultSettingsSectionsProbe {
    static class SettingsActivity {
        static class SettingCell { static class Factory {} }
        static class AccountCell { static class Factory {} }
    }
    static class UniversalAdapter {static final int VIEW_TYPE_SHADOW=1,VIEW_TYPE_CUSTOM_SHADOW=2,VIEW_TYPE_HEADER=3;}
    static class UItem {
        final int id,viewType; final Class<?> factory; CharSequence text; int intValue;
        UItem(int id,int type,Class<?> factory,CharSequence title){this.id=id;viewType=type;this.factory=factory;text=title;}
        boolean instanceOf(Class<?> type){return factory==type;}
        static UItem option(int id){return new UItem(id,10,SettingsActivity.SettingCell.Factory.class,"Option "+id);}
        static UItem account(int id){return new UItem(id,11,SettingsActivity.AccountCell.Factory.class,"Account "+id);}
        static UItem asShadow(Object unused){return new UItem(0,UniversalAdapter.VIEW_TYPE_SHADOW,null,null);}
        static UItem asHeader(CharSequence title){return new UItem(0,UniversalAdapter.VIEW_TYPE_HEADER,null,title);}
        static UItem asCustomShadow(Object unused,int height){return new UItem(0,UniversalAdapter.VIEW_TYPE_CUSTOM_SHADOW,null,null);}
    }
    static class View {View(Object unused){}}
    static class ApplicationLoader {static Object applicationContext;}
    static class R {static class string { // RESOURCE_FIELDS
    }}
    static class LocaleController {static String getString(int n){return n==HELP_ID ? "Help" : n==DEBUG_ID ? "Debug" : "Resource "+n;}}
    static class FloatingDockConfig {static String tr(String ru,String en){return en;}}
    static class BuiltInFeatures {static boolean expressive;static boolean expressiveSettings(){return expressive;} static boolean hideUnusedSettings(){return false;}}
    static class MslConfig {
        static final String KEY_ORDER="order",KEY_KNOWN="known",KEY_REGROUP="regroup";
        static final String DEBLOAT_PREMIUM="premium",DEBLOAT_STARS="stars",DEBLOAT_TON="ton",DEBLOAT_WALLET="wallet",DEBLOAT_BUSINESS="business",DEBLOAT_GIFT="gift",DEBLOAT_HELP="help";
        static final HashMap<String,Object> settings=new HashMap<>();
        static class SharedPreferences {boolean contains(String key){return settings.containsKey(key);}}
        static SharedPreferences prefs(){return new SharedPreferences();}
        static boolean enabled(){return true;}static boolean anyDebloat(){return List.of(DEBLOAT_PREMIUM,DEBLOAT_STARS,DEBLOAT_TON,DEBLOAT_WALLET,DEBLOAT_BUSINESS,DEBLOAT_GIFT,DEBLOAT_HELP).stream().anyMatch(MslConfig::debloat);}
        static boolean debloat(String key){return Boolean.TRUE.equals(settings.get(key));}
        static String str(String key){return (String)settings.getOrDefault(key,"");}
        static void setStr(String key,String value){settings.put(key,value);}
        static boolean regroup(){return Boolean.TRUE.equals(settings.get(KEY_REGROUP));}
        static int itemGroup(int id,int fallback){return fallback;}
        static boolean isItemHidden(int id){return false;}
        // DEFAULT_GROUPING
    }
    static class SettingsListTweaks {
        // PRODUCTION
    }
    static void expect(boolean b,String message){if(!b)throw new AssertionError(message);}
    record Fixture(ArrayList<UItem> items,UItem profile,UItem suggestion,UItem account,UItem version) {}
    static Fixture fixture(boolean account,boolean paid,boolean debug,boolean unknown){
        var rows=new ArrayList<UItem>();
        UItem profile = UItem.asCustomShadow(null,100);rows.add(profile);
        rows.add(UItem.option(-10));rows.add(UItem.asShadow(null));
        UItem suggestion = new UItem(0,12,null,"Account safety suggestion");rows.add(suggestion);rows.add(UItem.asShadow(null));
        UItem accountItem = UItem.account(7);
        if(account){rows.add(UItem.asHeader("Accounts"));rows.add(accountItem);rows.add(UItem.asShadow(null));}
        rows.add(UItem.option(-1));rows.add(UItem.asShadow(null));
        for(int id:new int[]{1,2,101,3,5,6,7,8,9,10})rows.add(UItem.option(id));
        if(paid){rows.add(UItem.asShadow(null));for(int id:new int[]{11,12,25})rows.add(UItem.option(id));}
        rows.add(UItem.asShadow(null));rows.add(UItem.asHeader("Help"));for(int id:new int[]{17,18,23,19})rows.add(UItem.option(id));
        if(debug){rows.add(UItem.asShadow(null));rows.add(UItem.asHeader("Debug"));for(int id:new int[]{20,21,22})rows.add(UItem.option(id));}
        if(unknown)rows.add(UItem.option(999));
        UItem version=UItem.asCustomShadow(null,12);rows.add(version);
        return new Fixture(rows,profile,suggestion,accountItem,version);
    }
    static Map<String,List<Integer>> sections(ArrayList<UItem> rows){
        var result=new LinkedHashMap<String,List<Integer>>();String current="";
        for(var item:rows){
            if(item.viewType==UniversalAdapter.VIEW_TYPE_HEADER){current=item.text.toString();expect(!result.containsKey(current),"duplicate heading "+current);result.put(current,new ArrayList<>());}
            if(item.instanceOf(SettingsActivity.SettingCell.Factory.class)){result.computeIfAbsent(current,k->new ArrayList<>()).add(item.id);}
        }
        return result;
    }
    static List<Integer> optionIds(ArrayList<UItem> rows){return rows.stream().filter(r->r.instanceOf(SettingsActivity.SettingCell.Factory.class)).map(r->r.id).toList();}
    static void verifyDefault(boolean account,boolean paid,boolean debug,boolean unknown){
        MslConfig.settings.clear();var fixture=fixture(account,paid,debug,unknown);var before=new ArrayList<>(optionIds(fixture.items));
        SettingsListTweaks.apply(fixture.items);var grouped=sections(fixture.items);
        expect(List.of(-1,-10).equals(grouped.get("Client settings")),"materialless must be first and changelog in client section");
        expect(List.of(1,3,8).equals(grouped.get("Account and security")),"account and security should be one clear group");
        expect(List.of(2,7,101).equals(grouped.get("Appearance and chats")),"folders and stickers must be with chats");
        expect(List.of(5,6).equals(grouped.get("Notifications and data")),"notification and storage settings misplaced");
        expect(List.of(10,9).equals(grouped.get("Language and performance")),"language and energy settings misplaced");
        expect(grouped.containsKey("Subscriptions and wallet")==paid,"empty wallet heading");
        expect(List.of(17,18,23,19).equals(grouped.get("Help")),"help heading was lost");
        expect(grouped.containsKey("Debug")==debug,"missing or empty debug heading");
        expect(grouped.containsKey("Other settings")==unknown,"unexpected item lost its section");
        expect(fixture.items.get(0)==fixture.profile && fixture.items.get(fixture.items.size()-1)==fixture.version,"profile and version rows moved");
        expect(fixture.items.indexOf(fixture.suggestion)>0 && fixture.items.contains(fixture.account)==account,"suggestion/account row lost");
        expect(grouped.containsKey("Accounts")==account,"account heading missing or left behind");
        var after=new ArrayList<>(optionIds(fixture.items)); Collections.sort(before);Collections.sort(after);
        expect(before.equals(after),"a setting was dropped or duplicated");
        expect(MslConfig.str(MslConfig.KEY_KNOWN).startsWith("-1:Option -1|-10:Option -10"),"editor must start in displayed order");
        expect(!MslConfig.settings.containsKey(MslConfig.KEY_ORDER)&&!MslConfig.settings.containsKey(MslConfig.KEY_REGROUP),"default view wrote a custom preference");
    }
    public static void main(String[] args){
        for(boolean account:new boolean[]{false,true})for(boolean paid:new boolean[]{false,true})for(boolean debug:new boolean[]{false,true})for(boolean unknown:new boolean[]{false,true})verifyDefault(account,paid,debug,unknown);
        MslConfig.settings.clear();MslConfig.settings.put(MslConfig.KEY_REGROUP,false);
        var explicitOff=fixture(true,true,true,false);SettingsListTweaks.apply(explicitOff.items);
        expect(!sections(explicitOff.items).containsKey("Client settings"),"explicit regroup=false was overridden");
        MslConfig.settings.clear();MslConfig.settings.put(MslConfig.KEY_REGROUP,true);
        var explicitOn=fixture(true,true,true,false);SettingsListTweaks.apply(explicitOn.items);
        expect(!sections(explicitOn.items).containsKey("Client settings"),"existing regroup layout was overridden");
        MslConfig.settings.clear();MslConfig.settings.put(MslConfig.KEY_ORDER,"10,-1,1");
        var order=fixture(false,true,false,false);SettingsListTweaks.apply(order.items);
        expect(!sections(order.items).containsKey("Client settings"),"custom order must not be overridden");
        var ids=optionIds(order.items);expect(ids.indexOf(10)<ids.indexOf(-1)&&ids.indexOf(-1)<ids.indexOf(1),"custom order changed");
        MslConfig.settings.clear();MslConfig.settings.put(MslConfig.KEY_ORDER,"");
        var explicitEmpty=fixture(false,false,false,false);SettingsListTweaks.apply(explicitEmpty.items);
        expect(!sections(explicitEmpty.items).containsKey("Client settings"),"explicit empty order was overridden");
        MslConfig.settings.clear();
        var future=fixture(false,false,false,false);var extra=new UItem(555,13,null,"Future non-option row");
        int insertAt=0;while(future.items.get(insertAt).id!=1)insertAt++;
        future.items.add(insertAt,extra);SettingsListTweaks.apply(future.items);
        expect(future.items.contains(extra),"unknown accessory row must not be dropped by default grouping");
        MslConfig.settings.clear();MslConfig.settings.put(MslConfig.DEBLOAT_HELP,true);
        var hidden=fixture(false,false,false,false);SettingsListTweaks.apply(hidden.items);
        expect(!sections(hidden.items).containsKey("Help")&&!optionIds(hidden.items).contains(17),"hidden help reappeared");
        MslConfig.settings.clear();BuiltInFeatures.expressive=true;
        var expressive=fixture(false,true,true,false);SettingsListTweaks.apply(expressive.items);
        expect(sections(expressive.items).containsKey("Chats, notifications and data")&&!sections(expressive.items).containsKey("Appearance and chats"),"Expressive group defaults changed");
    }
}
'''
    code = harness.replace('// RESOURCE_FIELDS', resource_fields).replace('HELP_ID', str(help_id)).replace('DEBUG_ID', str(debug_id))
    path = tmp_path / 'DefaultSettingsSectionsProbe.java'
    path.write_text(code.replace('// DEFAULT_GROUPING', grouping).replace('// PRODUCTION', methods))
    subprocess.run(['javac', '-encoding', 'UTF-8', '-d', str(tmp_path), str(path)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'DefaultSettingsSectionsProbe'], check=True)
