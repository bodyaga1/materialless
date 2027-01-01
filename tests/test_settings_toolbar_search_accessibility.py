from pathlib import Path
import re
import subprocess
import pytest

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'TMessagesProj/src/main/java'
SETTINGS = JAVA / 'app/exteraless/settings'


@pytest.fixture(scope='module')
def compiled(tmp_path_factory):
    m = (SETTINGS/'MateriallessSettingsActivity.java').read_text(encoding='utf-8')
    e = (SETTINGS/'OpenExteraSettingsActivity.java').read_text(encoding='utf-8')
    def extract(src, marker):
        start = src.index(marker)
        end = src.index('});', start) + len('});')
        return (src[start:end]
                .replace('org.telegram.ui.ActionBar.ActionBar.ActionBarMenuOnItemClick','ActionBar.ActionBarMenuOnItemClick')
                .replace('org.telegram.ui.ActionBar.ActionBarMenu','ActionBarMenu')
                .replace('org.telegram.ui.SettingsActivity','SettingsActivity')
                .replace('org.telegram.messenger.LocaleController','LocaleController'))
    for src in (m,e):
        assert re.search(r'private static final int MENU_SEARCH\s*=\s*2;',src)
    assert re.search(r'private static final int MENU_CLOUD\s*=\s*1;',e)
    material = extract(m,'actionBar.createMenu().addItem(MENU_SEARCH,')
    extera = extract(e,'final org.telegram.ui.ActionBar.ActionBarMenu menu = actionBar.createMenu();')
    out = tmp_path_factory.mktemp('settings-toolbar-search')
    (out/'Probe.java').write_text(PROBE.replace('/* MATERIAL */',material).replace('/* EXTERA */',extera),encoding='utf-8')
    subprocess.run(['javac','-encoding','UTF-8','-d',str(out),str(out/'Probe.java')],
                   check=True,capture_output=True,text=True)
    return out


@pytest.mark.parametrize('screen',['material','extera'])
@pytest.mark.parametrize('locale',['en','ru'])
@pytest.mark.parametrize('case',['label','route'])
def test_toolbar_search(compiled,screen,locale,case):
    result=subprocess.run(['java','-cp',str(compiled),'Probe',screen,locale,case],capture_output=True,text=True)
    assert result.returncode==0,result.stderr+result.stdout


PROBE=r'''
import java.util.LinkedHashMap;
public class Probe {
 static final int MENU_SEARCH=2,MENU_CLOUD=1;
 static class R {
   static class drawable{static final int outline_header_search=10,cloud_sync=11;}
   static class string{static final int Search=20;}
 }
 static String locale;
 static class LocaleController {
   static String getString(int id) {
     require(id==R.string.Search,"existing localized Search resource");
     return locale.equals("ru")?"Поиск":"Search";
   }
 }
 static String getString(int id){return LocaleController.getString(id);}
 static class ActionBarMenuItem {
   final int id,icon; final Object provider; String description;
   ActionBarMenuItem(int id,int icon,Object provider){this.id=id;this.icon=icon;this.provider=provider;}
   void setContentDescription(CharSequence text){description=text.toString();}
 }
 static class ActionBarMenu {
   final LinkedHashMap<Integer,ActionBarMenuItem> items=new LinkedHashMap<>();
   ActionBarMenuItem addItem(int id,int icon,Object resources){
     ActionBarMenuItem item=new ActionBarMenuItem(id,icon,resources);
     require(items.put(id,item)==null,"no duplicate action id");return item;
   }
 }
 static class ActionBar {
   abstract static class ActionBarMenuOnItemClick{public abstract void onItemClick(int id);}
   final ActionBarMenu menu=new ActionBarMenu(); ActionBarMenuOnItemClick listener;
   ActionBarMenu createMenu(){return menu;}
   void setActionBarMenuOnItemClick(ActionBarMenuOnItemClick callback){listener=callback;}
 }
 static class SettingsActivity {
   static SettingsActivity forSearch(){return new SettingsActivity();}
 }
 static class OpenExteraCloudActivity {
   OpenExteraCloudActivity(){throw new AssertionError("cloud action must not run in local search fixture");}
 }
 final ActionBar actionBar=new ActionBar(); final Object provider=new Object();
 String route; int searchCalls,backCalls;
 Object getResourceProvider(){return provider;}
 void presentFragment(Object fragment){require(fragment instanceof SettingsActivity,"search fragment only");route="fragment";searchCalls++;}
 void showSettingsSearchDialog(){route="dialog";searchCalls++;}
 void finishFragment(){backCalls++;}
 void material(){/* MATERIAL */}
 void extera(){/* EXTERA */}
 static void require(boolean value,String what){if(!value)throw new AssertionError(what);}
 public static void main(String[] args){
   boolean isMaterial=args[0].equals("material");locale=args[1];
   Probe p=new Probe();if(isMaterial)p.material();else p.extera();
   ActionBarMenuItem item=p.actionBar.menu.items.get(MENU_SEARCH);
   require(item!=null&&item.id==2&&item.icon==R.drawable.outline_header_search&&item.provider==p.provider,"same search action identity/icon/provider");
   require(p.actionBar.menu.items.size()==(isMaterial?1:2),"same toolbar action count");
   if(!isMaterial){
     ActionBarMenuItem cloud=p.actionBar.menu.items.get(MENU_CLOUD);
     require(cloud!=null&&cloud.icon==R.drawable.cloud_sync&&cloud.description==null,"unrelated cloud untouched (not dispatched)");
   }
   if(args[2].equals("label")){
     require((locale.equals("ru")?"Поиск":"Search").equals(item.description),"search action has localized description");
   }else{
     require(p.searchCalls==0&&p.backCalls==0,"construction dispatches nothing");
     p.actionBar.listener.onItemClick(item.id);
     require(p.searchCalls==1&&(isMaterial?"fragment":"dialog").equals(p.route),"same one search route");
     p.actionBar.listener.onItemClick(-1);
     require(p.backCalls==1&&p.searchCalls==1,"same back behavior");
   }
 }
}
'''
