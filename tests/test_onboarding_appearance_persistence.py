"""Actual onboarding Boolean writes against synthetic SharedPreferences storage."""
import re
import shutil
import subprocess
from pathlib import Path
import pytest
from java_source import java_block

ROOT=Path(__file__).resolve().parents[1]
JAVA=ROOT/'TMessagesProj/src/main/java'
PERSONALIZATION=JAVA/'app/exteraless/onboarding/OnboardingPersonalization.java'
WIZARD=JAVA/'app/exteraless/onboarding/MateriallessOnboardingActivity.java'
CARDS=JAVA/'app/exteraless/appearance/ChatCardStyle.java'
DOCK_UI=JAVA/'app/exteraless/appearance/MainTabsUiHelper.java'
CONFIG=JAVA/'tw/nekomimi/nekogram/config/ConfigItem.java'
FEATURES=JAVA/'app/exteraless/features/BuiltInFeatures.java'
DRAFT=JAVA/'app/exteraless/onboarding/OnboardingPreferenceDraft.java'
FIX=ROOT/'tests/onboarding/OnboardingAppearancePersistenceFixture.java'

STUBS={
'android/content/SharedPreferences.java': '''package android.content;
import java.util.Set;
public interface SharedPreferences{
 boolean getBoolean(String key,boolean def); int getInt(String key,int def); String getString(String key,String def); boolean contains(String key);
 Editor edit();
 interface Editor{
 Editor putBoolean(String key,boolean v); Editor putInt(String key,int v); Editor putLong(String key,long v);
 Editor putFloat(String key,float v); Editor putString(String key,String v); Editor putStringSet(String key,Set<String> v);
 Editor remove(String key); boolean commit(); void apply();
 }
}''',
'android/content/Context.java': '''package android.content; public class Context{
 public static final int MODE_PRIVATE=0; final SharedPreferences prefs;
 public Context(SharedPreferences prefs){this.prefs=prefs;}
 public SharedPreferences getSharedPreferences(String name,int mode){return prefs;}
}''',
'android/content/FaultPrefs.java': '''package android.content;
import java.util.*;
/** Model Android's commit-to-memory before disk result, and async apply.
 * A true commit writes the current whole map; no process can rely on an
 * unflushed apply or a false acknowledgement. All inputs are synthetic. */
public class FaultPrefs implements SharedPreferences{
 public enum Mode{NONE,EDIT_THROW,PUT_THROW,BEFORE_MEMORY_THROW,COMMIT_FALSE,AFTER_MEMORY_THROW,READ_THROW,READBACK_MISMATCH,MISSING_ON_ACK}
 public final String name; public final Map<String,Boolean> memory=new HashMap<>(),disk=new HashMap<>();
 public String failKey; public Mode mode=Mode.NONE; public int commits,applies; public final List<Set<String>> committedKeys=new ArrayList<>();
 public FaultPrefs(String name){this.name=name;}
 public void reset(){memory.clear();disk.clear();failKey=null;mode=Mode.NONE;commits=applies=0;committedKeys.clear();}
 public void seed(String k,boolean v){memory.put(k,v);disk.put(k,v);}
 public boolean getBoolean(String k,boolean d){if(mode==Mode.READ_THROW&&commits>0&&Objects.equals(k,failKey))throw new IllegalStateException("synthetic readback error");return memory.getOrDefault(k,d);}
 public int getInt(String k,int d){return d;}
 public String getString(String k,String d){return d;}
 public boolean contains(String k){return memory.containsKey(k);}
 public Editor edit(){if(mode==Mode.EDIT_THROW)throw new IllegalStateException("synthetic edit error");return new Edit();}
 private class Edit implements Editor{
   final Map<String,Boolean> staged=new HashMap<>();final Set<String> removed=new HashSet<>();
   public Editor putBoolean(String k,boolean v){if(mode==Mode.PUT_THROW&&Objects.equals(k,failKey))throw new IllegalStateException("synthetic put error");staged.put(k,v);return this;}
   public Editor putInt(String k,int v){return this;}public Editor putLong(String k,long v){return this;}
   public Editor putFloat(String k,float v){return this;}public Editor putString(String k,String v){return this;}
   public Editor putStringSet(String k,Set<String> v){return this;}
   public Editor remove(String k){removed.add(k);return this;}
   boolean fails(){return failKey!=null&&(staged.containsKey(failKey)||removed.contains(failKey));}
   void mutate(){if(fails()&&mode==Mode.BEFORE_MEMORY_THROW)throw new IllegalStateException("synthetic write-before-memory error");memory.putAll(staged);for(String k:removed)memory.remove(k);
     if(fails()&&mode==Mode.AFTER_MEMORY_THROW)throw new IllegalStateException("synthetic write-after-memory error");}
   public boolean commit(){commits++;committedKeys.add(new HashSet<>(staged.keySet()));mutate();if(fails()&&mode==Mode.COMMIT_FALSE)return false;if(fails()&&mode==Mode.MISSING_ON_ACK)memory.remove(failKey);disk.clear();disk.putAll(memory);if(fails()&&mode==Mode.READBACK_MISMATCH)memory.put(failKey,!staged.get(failKey));return true;}
   public void apply(){applies++;mutate();/* async disk write deliberately not drained */}
 }
}''',
'android/util/Base64.java': '''package android.util; public class Base64{public static final int DEFAULT=0;public static String encodeToString(byte[] v,int flags){return java.util.Base64.getEncoder().encodeToString(v);}}''',
'org/telegram/messenger/LocaleController.java': '''package org.telegram.messenger; public class LocaleController { public static boolean isRTL; }''',
'org/telegram/messenger/ApplicationLoader.java': '''package org.telegram.messenger; public class ApplicationLoader{public static android.content.Context applicationContext;}''',
'org/telegram/messenger/FileLog.java': '''package org.telegram.messenger; public class FileLog{public static int errors;public static void e(Throwable error){errors++;}public static void e(String msg){errors++;}}''',
'tw/nekomimi/nekogram/NekoConfig.java': '''package tw.nekomimi.nekogram; public class NekoConfig{public static final Object sync=new Object();public static android.content.SharedPreferences preferences;public static android.content.SharedPreferences getPreferences(){return preferences;}}''',
}

@pytest.fixture(scope='module')
def appearance_classes(tmp_path_factory):
    javac,java=shutil.which('javac'),shutil.which('java')
    if not javac or not java: pytest.skip('JDK required')
    source=PERSONALIZATION.read_text(encoding='utf-8')
    apply_methods=('public boolean apply()', 'private static boolean applyThemeChoice(', 'private boolean checkedBooleanWrite(')
    # Accessors are single-line methods, so extract literal source rather than stubbing.
    apply='\n'.join(java_block(source,name) for name in apply_methods)
    for name in ('didFontApplyFail','didFontApplyUnconfirmed','didBooleanApplyFail','didThemeApplyFail','didApplyFail'):
        apply+='\n'+re.search(r'(?m)^    public boolean '+name+r'\(\) \{[^\n]+\}$',source).group(0)
    card_source=CARDS.read_text(encoding='utf-8')
    cards='\n'.join(java_block(card_source,name) for name in ('public static boolean enabled()', 'public static void setEnabled(', 'public static boolean setEnabledChecked('))
    dock_ui=java_block(DOCK_UI.read_text(encoding='utf-8'),'public static boolean isFloatingDock()')
    source=WIZARD.read_text(encoding='utf-8')
    begin=source.index('        OnboardingPersonalization current = personalization;')
    end=source.index('        boolean changed = appearanceCommitAttempted;',begin)
    host=source[begin:end]
    fixture=FIX.read_text(encoding='utf-8').replace('//PRODUCTION_CHAT_CARDS',cards).replace('//PRODUCTION_DOCK_UI',dock_ui).replace('//PRODUCTION_APPLY',apply).replace('//PRODUCTION_HOST',host)
    names=sorted(set(re.findall(r'R\.string\.(\w+)',fixture)))
    fixture=fixture.replace('//RESOURCES','\n'.join(f'static final int {n}={i};' for i,n in enumerate(names,1)))
    out=tmp_path_factory.mktemp('actual-onboarding-appearance')
    path=out/FIX.name;path.write_text(fixture,encoding='utf-8')
    stubs=[]
    for name,value in STUBS.items():
        dest=out/name;dest.parent.mkdir(parents=True,exist_ok=True);dest.write_text(value,encoding='utf-8');stubs.append(str(dest))
    subprocess.run([javac,'-encoding','UTF-8','-d',str(out),str(path),str(CONFIG),str(FEATURES),str(JAVA/"app/exteraless/features/AvatarShapeIds.java"),str(DRAFT),*stubs],check=True,timeout=30)
    return java,out

@pytest.mark.parametrize('scenario',[
    'success','unchanged','classic','legacy','font:font-ok','font:font-false','font:font-exception','mixed',
    'hidden-navigation','live-drift','classic-enable','classic-enable-hidden','font-dock','font-and-boolean','theme-throw','features-empty','features-only-changed','checked-wrong-type','style-refresh-throw','features-failed-mixed','dock-failed-mixed','style-dock-fail',

]+[f'fault:{key}:{mode}' for key in ('style','expressive','dock','cards','motion','large')
   for mode in ('EDIT_THROW','PUT_THROW','BEFORE_MEMORY_THROW','COMMIT_FALSE','AFTER_MEMORY_THROW')
]+[f'fault:{key}:{mode}' for key in ('style','expressive','motion','large') for mode in ('READ_THROW','READBACK_MISMATCH','MISSING_ON_ACK')
]+[f'missing-cache-default:{key}' for key in ('dock','cards')
]+[f'cache-read:{key}:{mode}' for key in ('dock','cards') for mode in ('READ_THROW','READBACK_MISMATCH')
]+[f'checked:{key}:{mode}' for key in ('dock','cards') for mode in ('NONE','EDIT_THROW','PUT_THROW','BEFORE_MEMORY_THROW','COMMIT_FALSE','AFTER_MEMORY_THROW','READ_THROW','READBACK_MISMATCH')])
def test_onboarding_appearance_persistence(appearance_classes,tmp_path,scenario):
    java,out=appearance_classes
    subprocess.run([java,'-ea','-cp',str(out),'OnboardingAppearancePersistenceFixture',scenario],cwd=tmp_path,check=True,timeout=15)
    assert list(tmp_path.iterdir())==[], 'synthetic settings cannot access real files'
