"""Compile actual InterfaceFonts and exercise ordinary saved/preview/font-weight workflows."""
from pathlib import Path
import shutil
import subprocess
import pytest

ROOT=Path(__file__).resolve().parents[1]
FONT=ROOT/'TMessagesProj/src/main/java/app/exteraless/appearance/InterfaceFonts.java'
FIX=Path(__file__).parent/'onboarding/InterfaceFontsCompatibilityFixture.java'

# Synthetic Android boundaries: real production preference keys, control flow,
# file ownership/header checks and Java file IO; fake platform glyph loading.
STUBS={
'android/content/SharedPreferences.java': '''package android.content;
public interface SharedPreferences { int getInt(String key,int def); String getString(String key,String def); boolean contains(String key);
 Editor edit(); interface Editor { Editor putInt(String k,int v); Editor putString(String k,String v); Editor remove(String k); boolean commit(); void apply(); } }''',
'android/content/FontPrefs.java': '''package android.content;
import java.util.*;
public class FontPrefs implements SharedPreferences {
 public final Map<String,Object> disk=new HashMap<>(),memory=new HashMap<>(); public int commits,applies; public boolean failNextCommit;
 public int getInt(String k,int d){return (Integer)memory.getOrDefault(k,d);} public String getString(String k,String d){return (String)memory.getOrDefault(k,d);} public boolean contains(String k){return memory.containsKey(k);}
 public void seed(String k,Object v){memory.put(k,v);disk.put(k,v);} public Editor edit(){return new Edit();}
 class Edit implements Editor {final Map<String,Object> staged=new HashMap<>();final Set<String> removed=new HashSet<>();
  public Editor putInt(String k,int v){staged.put(k,v);return this;}public Editor putString(String k,String v){staged.put(k,v);return this;}public Editor remove(String k){removed.add(k);return this;}
  void mutate(){for(String k:removed)memory.remove(k);memory.putAll(staged);} public boolean commit(){commits++;mutate();if(failNextCommit){failNextCommit=false;return false;}disk.clear();disk.putAll(memory);return true;} public void apply(){applies++;mutate();}
 }
}''',
'android/content/Context.java': '''package android.content; import java.io.File;
public class Context {public static final int MODE_PRIVATE=0; final File root; public final FontPrefs prefs=new FontPrefs();
 public Context(File root){this.root=root;}public File getNoBackupFilesDir(){return root;}public Object getAssets(){return new Object();}
 public SharedPreferences getSharedPreferences(String name,int mode){if(!name.equals("materialless_fonts"))throw new AssertionError(name);return prefs;}}
''',
'android/graphics/Typeface.java': '''package android.graphics; import java.io.File;
public class Typeface {public static final int NORMAL=0,BOLD=1,ITALIC=2;public static final Typeface DEFAULT=new Typeface("system",NORMAL),SERIF=new Typeface("serif",NORMAL);
 public final String name;final int style;private Typeface(String n,int s){name=n;style=s;}public int getStyle(){return style;}
 public static Typeface createFromAsset(Object assets,String name){return new Typeface(name,NORMAL);}
 public static Typeface create(String name,int style){return new Typeface(name,style);}public static Typeface create(Typeface face,int style){return new Typeface(face.name,style);}
 public static Typeface create(Typeface face,int weight,boolean italic){return new Typeface(face.name,(italic?ITALIC:0)|(weight>400?BOLD:0));}
 public static Typeface createFromFile(File file){if(!file.isFile())throw new IllegalArgumentException("missing synthetic font");return new Typeface(file.getAbsolutePath(),NORMAL);}
 public static class Builder {final File file;public Builder(File f){file=f;}public Typeface build(){return createFromFile(file);}
  public Builder setWeight(int w){return this;}public Builder setItalic(boolean i){return this;}public Builder setFontVariationSettings(String s){return this;}}
 public static class CustomFallbackBuilder {
  public CustomFallbackBuilder(android.graphics.fonts.FontFamily f){}
  public CustomFallbackBuilder addCustomFallback(android.graphics.fonts.FontFamily f){return this;}
  public CustomFallbackBuilder setStyle(android.graphics.fonts.FontStyle f){return this;}
  public CustomFallbackBuilder setSystemFallback(String f){return this;}
  public Typeface build(){return new Typeface("custom-fallback",NORMAL);}
 }
}''',
 'android/graphics/fonts/Font.java': """package android.graphics.fonts; import java.io.*;
public class Font {public static class Builder {public Builder(File f){}public Builder setWeight(int w){return this;}public Builder setSlant(int s){return this;}public Builder setFontVariationSettings(String s){return this;}public Font build() throws IOException{return new Font();}}}""",
 'android/graphics/fonts/FontStyle.java': """package android.graphics.fonts;public class FontStyle {public static final int FONT_SLANT_ITALIC=1,FONT_SLANT_UPRIGHT=0;public FontStyle(int w,int s){}}""",
 'android/graphics/fonts/FontFamily.java': """package android.graphics.fonts;public class FontFamily {public static class Builder {public Builder(Font f){}public FontFamily build(){return new FontFamily();}}}""",
'android/os/Build.java': '''package android.os; public class Build {public static class VERSION {public static int SDK_INT=30;}}''',
'org/telegram/messenger/ApplicationLoader.java': '''package org.telegram.messenger; public class ApplicationLoader{public static android.content.Context applicationContext;}''',
'org/telegram/messenger/AndroidUtilities.java': '''package org.telegram.messenger;public class AndroidUtilities {
 public static int clears;public static final String TYPEFACE_RITALIC="fonts/ritalic.ttf",TYPEFACE_ROBOTO_MEDIUM_ITALIC="fonts/rmediumitalic.ttf",TYPEFACE_ROBOTO_EXTRA_BOLD="fonts/rextrabold.ttf",TYPEFACE_ROBOTO_MEDIUM="fonts/rmedium.ttf",TYPEFACE_ROBOTO_REGULAR="fonts/rregular.ttf";
 public static void clearTypefaceCache(){clears++;}
 public static final java.util.List<Runnable> posted=new java.util.ArrayList<>();
 public static void runOnUIThread(Runnable task){posted.add(task);}}''',
'org/telegram/messenger/FileLog.java': '''package org.telegram.messenger;public class FileLog {public static int errors;public static void e(Throwable e){errors++;}}''',
'org/telegram/ui/ActionBar/Theme.java': '''package org.telegram.ui.ActionBar;public class Theme{public static int refreshes;public static void refreshInterfaceFonts(){refreshes++;}}''',
'app/exteraless/features/BuiltInFeatures.java': '''package app.exteraless.features;public class BuiltInFeatures{public static boolean enabled=true;public static boolean redesignsEnabled(){return enabled;}}''',
 'tw/nekomimi/nekogram/NekoConfig.java': '''package tw.nekomimi.nekogram;public class NekoConfig{public static final BoolItem typeface=new BoolItem();public static class BoolItem{public boolean value;public boolean Bool(){return value;}}}''',
 'tw/nekomimi/nekogram/helpers/TypefaceHelper.java': '''package tw.nekomimi.nekogram.helpers;public class TypefaceHelper{public static android.graphics.Typeface createTypeface(String path){return android.graphics.Typeface.create("helper:"+path,0);}}'''
}
@pytest.fixture(scope='module')
def fonts_classes(tmp_path_factory):
    javac,java=shutil.which('javac'),shutil.which('java')
    if not javac or not java: pytest.skip('JDK required')
    out=tmp_path_factory.mktemp('actual-interface-fonts-compat');src=out/'src';sources=[]
    for name,value in STUBS.items():
        path=src/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(value,encoding='utf-8');sources.append(path)
    subprocess.run([javac,'-encoding','UTF-8','-d',out,FONT,FONT.with_name('InterfaceFontVariants.java'),FIX,*sources],check=True,timeout=30)
    return java,out

@pytest.mark.parametrize('scenario',['builtins','local-preview','legacy-platform','classic','validation','cached-missing','preview-retry'])
def test_interface_fonts_normal_legacy_workflows(fonts_classes,tmp_path,scenario):
    java,out=fonts_classes
    subprocess.run([java,'-ea','-cp',out,'InterfaceFontsCompatibilityFixture',scenario,str(tmp_path)],check=True,timeout=15)
