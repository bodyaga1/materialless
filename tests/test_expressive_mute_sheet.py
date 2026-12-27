"""Expressive and classic notification sheets share the same four actions."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"

def test_mute_surface_and_actions(tmp_path):
    sheet = (ROOT / "app/exteraless/settingslist/ExpressiveActionSheet.java").read_text()
    for invariant in ("fullWidth = true", "occupyNavigationBar = true", "drawNavigationBar = false",
                      "backgroundPaddingLeft = backgroundPaddingTop = 0", "shape(colors.surface, 40, 0)",
                      "dp(16) + super.getLeftInset()", "dp(16) + super.getRightInset()", "dp(16) + getSystemBottomInset()"):
        assert invariant in sheet
    source = (ROOT / "org/telegram/ui/Components/AlertsCreator.java").read_text()
    one = java_block(source, "public static BottomSheet createMuteAlert(BaseFragment fragment, final long dialog_id")
    multi = java_block(source, "public static BottomSheet createMuteAlert(BaseFragment fragment, ArrayList<Long>")
    helper = java_block(source, "private static BottomSheet createMuteAlertInternal(")
    assert "new ArrayList<>(dialog_ids)" in multi
    assert "fragment.getCurrentAccount()" in helper and "UserConfig.selectedAccount" not in helper
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    # Compile and exercise the real routing with simple stand-ins for Android views.
    f = tmp_path / "MuteProbe.java"
    f.write_text('''import java.util.*;
    public class MuteProbe {
        static class Theme {static class ResourcesProvider {}}
        static class BaseFragment {Object getParentActivity(){return this;}int getCurrentAccount(){return 2;}}
        static class R {static class string {static int MuteFor=1,MuteDisable=2,Notifications=3;}static class drawable {static int baseline_schedule_24=4,msg_mute=5;}}
        static class LocaleController {static String formatString(int id,String s){return s;}static String formatPluralString(String s,int n){return s+n;}static String getString(int n){return ""+n;}}
        interface Click {void click(Object a,int b);}
        static class BottomSheet {
            ArrayList<Runnable> actions=new ArrayList<>();
            static class Builder {
                BottomSheet sheet=new BottomSheet();
                Builder(Object a,boolean b,Theme.ResourcesProvider p){}
                void setTitle(String s,boolean b){}
                void setItems(CharSequence[] items,Click click){for(int i=0;i<items.length;i++){final int index=i;sheet.actions.add(()->click.click(null,index));}}
                BottomSheet create(){return sheet;}
            }
        }
        static class app {static class exteraless {
          static class features {static class BuiltInFeatures {static boolean enabled;static boolean expressiveSettings(){return enabled;}}}
          static class settingslist {static class ExpressiveActionSheet extends BottomSheet {
            ExpressiveActionSheet(Object context,Theme.ResourcesProvider provider,String title){}
            void addAction(CharSequence title,int icon,boolean destructive,Runnable r){actions.add(r);}
            void addPrimaryAction(CharSequence title,int icon,Runnable r){actions.add(r);}
          }}
        }}
        static class NotificationsController {
            static final int SETTING_MUTE_HOUR=10,SETTING_MUTE_8_HOURS=11,SETTING_MUTE_2_DAYS=12,SETTING_MUTE_FOREVER=13;
            static ArrayList<String> calls=new ArrayList<>();
            static NotificationsController getInstance(int a){if(a!=2)throw new AssertionError("wrong account");return new NotificationsController();}
            void setDialogNotificationsSettings(long dialog,long topic,int setting){calls.add(dialog+":"+topic+":"+setting);}
        }
        static class BulletinFactory {
            static boolean canShowBulletin(BaseFragment f){return true;}
            static BulletinFactory createMuteBulletin(BaseFragment f,int setting,int n,Theme.ResourcesProvider p){return new BulletinFactory();}
            void show(){}
        }
    ''' + one + multi + helper + '''
        public static void main(String[] args) {
            BaseFragment f=new BaseFragment();
            for(boolean enabled:new boolean[]{false,true}){
                app.exteraless.features.BuiltInFeatures.enabled=enabled;
                BottomSheet sheet=createMuteAlert(f,42L,9000000000L,null);
                if(sheet.actions.size()!=4)throw new AssertionError();
                for(int i=0;i<4;i++){NotificationsController.calls.clear();sheet.actions.get(i).run();
                    if(!NotificationsController.calls.equals(List.of("42:9000000000:"+(10+i))))throw new AssertionError(NotificationsController.calls);}
                ArrayList<Long> ids=new ArrayList<>(List.of(5L,6L));sheet=createMuteAlert(f,ids,7,null);ids.clear();
                NotificationsController.calls.clear();sheet.actions.get(3).run();
                if(!NotificationsController.calls.equals(List.of("5:7:13","6:7:13")))throw new AssertionError(NotificationsController.calls);
            }
        }
    }''')
    subprocess.run([javac,"-d",str(tmp_path),str(f)],check=True,timeout=30)
    subprocess.run([java,"-cp",str(tmp_path),"MuteProbe"],check=True,timeout=30)
