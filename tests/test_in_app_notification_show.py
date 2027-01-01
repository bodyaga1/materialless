"""Execute the delayed banner handoff with controllable fragment/container lifecycle."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
UPDATER = ROOT / "TMessagesProj/src/main/java/app/exteraless/features/InAppNotifications.java"


def test_delayed_banner_only_shows_and_vibrates_on_current_attached_origin(tmp_path):
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK required")
    source = UPDATER.read_text(encoding="utf-8")
    show = java_block(source, "private void show(")
    deferred = show[show.index("        AndroidUtilities.runOnUIThread("):show.rindex("    }")]
    guard = java_block(source, "private static boolean canUseOrigin(").replace(
        "tw.nekomimi.nekogram.helpers.PasscodeHelper", "PasscodeHelper") if "private static boolean canUseOrigin(" in source else ""
    harness = """
public class BannerHandoffProbe {
    int vibrations;
    void vibrate(){vibrations++;}
    static class View {
        boolean attached=true;
        boolean isAttachedToWindow(){return attached;}
    }
    static class BaseFragment {
        View container=new View();
        boolean isFinished;
        Object getParentActivity(){return this;}
        View getBulletinLayoutContainer(){return container;}
    }
    static class Bulletin {
        boolean showing;
        boolean accepts=true;
        void show(boolean top){showing=accepts;}
        boolean isShowing(){return showing;}
    }
    static class UserConfig {
        static final UserConfig CONFIG=new UserConfig();
        static class AccountSession {}
        AccountSession session=new AccountSession();
        static UserConfig getInstance(int account){return CONFIG;}
        static boolean isValidAccount(int account){return account==0;}
        boolean matchesAccountSession(AccountSession expected){return expected==session;}
    }
    static class LaunchActivity {
        static BaseFragment fragment;
        static BaseFragment getLastFragment(){return fragment;}
    }
    static class PasscodeHelper {
        static boolean hidden;
        static boolean isAccountHidden(int account){return hidden;}
    }
    static class BuiltInFeatures {
        static boolean enabled=true;
        static boolean inAppEnabled(){return enabled;}
    }
    static class ApplicationLoader {static boolean mainInterfacePaused;}
    static class AndroidUtilities {
        static Runnable pending;
        static void runOnUIThread(Runnable task){pending=task;}
        static void flush(){Runnable task=pending;pending=null;task.run();}
    }
    // PRODUCTION_GUARD
    void schedule(BaseFragment fragment,View container,UserConfig.AccountSession session,
                  int account,Bulletin bulletin,boolean top) {
        // PRODUCTION_HANDOFF
    }
    static void expect(boolean b,String why){if(!b)throw new AssertionError(why);}
    public static void main(String[] args) {
        BannerHandoffProbe ui=new BannerHandoffProbe();
        for(int scenario=0;scenario<7;scenario++){
            BaseFragment current=new BaseFragment();
            LaunchActivity.fragment=current;
            BuiltInFeatures.enabled=true;
            PasscodeHelper.hidden=false;
            ApplicationLoader.mainInterfacePaused=false;
            Bulletin bulletin=new Bulletin();
            UserConfig.AccountSession session=UserConfig.CONFIG.session;
            ui.schedule(current,current.container,session,0,bulletin,true);
            switch(scenario){
                case 0 -> LaunchActivity.fragment=new BaseFragment();
                case 1 -> current.container=new View();
                case 2 -> current.container.attached=false;
                case 3 -> UserConfig.CONFIG.session=new UserConfig.AccountSession();
                case 4 -> ApplicationLoader.mainInterfacePaused=true;
                case 5 -> PasscodeHelper.hidden=true;
                case 6 -> BuiltInFeatures.enabled=false;
            }
            AndroidUtilities.flush();
            expect(!bulletin.showing&&ui.vibrations==0,"Stale banner handoff escaped scenario "+scenario);
        }
        BuiltInFeatures.enabled=true;
        BaseFragment current=new BaseFragment();
        LaunchActivity.fragment=current;
        Bulletin bulletin=new Bulletin();
        ui.schedule(current,current.container,UserConfig.CONFIG.session,0,bulletin,true);
        AndroidUtilities.flush();
        expect(bulletin.showing&&ui.vibrations==1,"Current attached banner did not vibrate exactly once");
        bulletin=new Bulletin();bulletin.accepts=false;
        ui.schedule(current,current.container,UserConfig.CONFIG.session,0,bulletin,true);
        AndroidUtilities.flush();
        expect(ui.vibrations==1,"Rejected Bulletin triggered vibration");
    }
}
"""
    probe = tmp_path / "BannerHandoffProbe.java"
    probe.write_text(harness.replace("// PRODUCTION_HANDOFF", deferred)
                     .replace("// PRODUCTION_GUARD", guard), encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", str(probe)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "BannerHandoffProbe"], check=True)
    assert "vibrate();" not in java_block(source, "private void handle(")
