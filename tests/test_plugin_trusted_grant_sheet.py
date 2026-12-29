"""Dangerous denial grants require one host review of the exact registered artifact."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
SOURCE = (ROOT / "app/exteraless/plugins/PluginDenialNotice.java").read_text()


def test_denial_bulletin_routes_to_review_and_both_confirmations_keep_the_warning():
    show = java_block(SOURCE, "private static boolean show(String pluginId, String permission)")
    assert "grant(fragment, pluginId, name, permission, plugin)" in show
    entry = java_block(SOURCE, "private static void grant(BaseFragment fragment")
    assert "fragment.getParentActivity() == null" in entry
    assert "if (!PluginPermissions.isDangerous(permission))" in entry
    assert entry.index("if (!PluginPermissions.isDangerous(permission))") < entry.index("applyGrant(")
    assert "prepareTrustedGrant(fragment, pluginId, name, permission, displayed)" in entry

    prepare = java_block(SOURCE, "private static void prepareTrustedGrant(")
    assert "PluginsController.runOnPluginsQueue" in prepare and "controller.runPluginPolicyMutation(" in prepare
    assert "controller.registeredPluginSourceForReview(id)" in prepare and "PluginVersionRequirements.fingerprint(source)" in prepare
    assert "PluginPermissions.getStored(id)" in prepare
    assert "showTrustedGrantConfirmation(current, review)" in prepare
    assert "grantOnePermission(" not in prepare

    dialog = java_block(SOURCE, "private static void showTrustedGrantConfirmation(")
    assert "BuiltInFeatures.expressiveSettings()" in dialog
    assert "PluginPermissionsActivity.titleOf(review.permission)" in dialog
    assert "PluginGrantTrustedConfirm" in dialog and "PluginLevelTrusted" in dialog
    assert "PluginPermissionsActivity.infoOf(review.permission)" in dialog and "PluginPermissionsHooksWarning" in dialog
    assert '"ID: " + review.id + "\\nSHA-256: " + review.digest' in dialog
    assert "Theme.key_text_RedRegular" in dialog and "dangerSurface.setStroke" in dialog
    assert "sheet.addConfirmationButtons(LocaleController.getString(R.string.Cancel)," in dialog
    assert "LocaleController.getString(R.string.PluginDeniedGrant), true, confirm)" in dialog
    assert "Runnable confirm = () -> confirmTrustedGrant(fragment, review);" in dialog
    assert ".setPositiveButton(LocaleController.getString(R.string.PluginDeniedGrant), (d, w) -> confirm.run())" in dialog
    assert ".setNegativeButton(LocaleController.getString(R.string.Cancel), null)" in dialog


def test_actual_review_and_confirmation_reject_stale_file_policy_context_and_double_submit(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK unavailable")
    methods = "\n".join(java_block(SOURCE, signature) for signature in (
        "private static void grant(BaseFragment fragment",
        "private static final class TrustedGrantReview",
        "private static boolean sameGrantHost(",
        "private static boolean sameGrantRegistration(",
        "private static boolean sameGrantPolicy(",
        "private static void prepareTrustedGrant(",
        "private static void confirmTrustedGrant(",
        "private static boolean grantOnePermission(",
    ))
    file = tmp_path / "TrustedGrantProbe.java"
    file.write_text('''
import java.io.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.lang.ref.WeakReference;
class TrustedGrantProbe {
    static class Activity {boolean finishing,destroyed;boolean isFinishing(){return finishing;}boolean isDestroyed(){return destroyed;}}
    static class BaseFragment {
        Activity activity=new Activity();boolean isFinished,paused,removing;int account=0;
        Activity getParentActivity(){return activity;}boolean isPaused(){return paused;}
        boolean isRemovingFromStack(){return removing;}int getCurrentAccount(){return account;}
    }
    static class UserConfig {
        static long operator=42;
        static UserConfig getInstance(int a){return new UserConfig();}
        long getClientUserId(){return operator;}
    }
    static class LaunchActivity {
        static BaseFragment last;static BaseFragment getSafeLastFragment(){return last;}
    }
    static class SharedConfig {static boolean isWaitingForPasscodeEnter;}
    static class Plugin {String id;Plugin(String id){this.id=id;}}
    static class PluginSinkGate {
        static boolean foreign;static boolean refuseFromPlugin(String what,boolean allow){return foreign;}
    }
    static class PluginTrustLevel {
        static final int GATED=1,TRUSTED=2;static int level=GATED;
        static boolean allows(String id,String perm){return level==TRUSTED || !PluginPermissions.isDangerous(perm);}
        static int getLevel(String id){return level;}
        static boolean setLevel(String id,int l){level=l;return true;}
    }
    static class PluginPermissions {
        static List<String> stored=new ArrayList<>();static int grants;
        static boolean isKnown(String p){return Set.of("hooks","native","network").contains(p);}
        static boolean isDangerous(String p){return "hooks".equals(p)||"native".equals(p);}
        static List<String> getStored(String id){return stored==null?null:new ArrayList<>(stored);}
        static boolean grant(String id,String p){grants++;stored.add(p);return true;}
    }
    static class PluginsController {
        static final PluginsController INSTANCE=new PluginsController();
        static PluginsController getInstance(){return INSTANCE;}
        Plugin plugin;File source;long epoch;boolean malformed,enabled,busy;
        static ArrayDeque<Runnable> jobs=new ArrayDeque<>();
        static void runOnPluginsQueue(Runnable r){jobs.add(r);}
        static void next(){jobs.remove().run();}
        Plugin getPlugin(String id){return plugin;}boolean isMalformedPluginSource(String id){return malformed;}
        boolean isPluginCallbackGenerationCurrent(String id,long e){return enabled&&epoch==e;}
        long runtimeDispatchEpoch(){return epoch;}
        File registeredPluginSourceForReview(String id){return source;}
        boolean runPluginPolicyMutation(Runnable r){if(busy)return false;r.run();return true;}
    }
    static class PluginVersionRequirements {
        static String digest;
        static String fingerprint(File f)throws IOException {return digest;}
        static boolean matchesReview(File f,String expected){return expected.equals(digest);}
    }
    static class AndroidUtilities {static void runOnUIThread(Runnable r){r.run();}}
    static class FileLog {static void e(Exception e){throw new AssertionError(e);}}
    static TrustedGrantReview shown;
    static int errors,success,ordinary;
    static void showTrustedGrantConfirmation(BaseFragment f,TrustedGrantReview r){shown=r;}
    static void grantReviewFailed(BaseFragment f,boolean busy){errors++;}
    static void grantFeedback(BaseFragment f,String id,String name){success++;}
    static void applyGrant(BaseFragment f,String id,String name,String perm,int level){ordinary++;}
''' + methods + '''
    static void check(boolean b){if(!b)throw new AssertionError();}
    static BaseFragment reset(){
        PluginsController c=PluginsController.INSTANCE;
        c.plugin=new Plugin("test");c.source=new File("registered.py");c.epoch=5;c.enabled=true;c.busy=false;c.malformed=false;
        PluginPermissions.stored=new ArrayList<>(List.of("network"));PluginPermissions.grants=0;PluginTrustLevel.level=1;
        PluginVersionRequirements.digest="a".repeat(64);PluginsController.jobs.clear();PluginSinkGate.foreign=false;
        SharedConfig.isWaitingForPasscodeEnter=false;UserConfig.operator=42;shown=null;errors=success=ordinary=0;
        BaseFragment f=new BaseFragment();LaunchActivity.last=f;return f;
    }
    static TrustedGrantReview review(BaseFragment f){
        grant(f,"test","Test","hooks",PluginsController.INSTANCE.plugin);
        check(shown==null&&PluginPermissions.grants==0&&PluginsController.jobs.size()==1);
        PluginsController.next();check(shown!=null&&PluginPermissions.grants==0);return shown;
    }
    static void confirm(BaseFragment f,TrustedGrantReview r){confirmTrustedGrant(f,r);PluginsController.next();}
    static void noGrant(){check(PluginPermissions.grants==0&&PluginTrustLevel.level==1&&success==0);}
    public static void main(String[] args) {
        BaseFragment f=reset();f.activity=null;
        grant(f,"test","Test","hooks",PluginsController.INSTANCE.plugin);
        check(PluginsController.jobs.isEmpty());noGrant();
        f=reset();grant(f,"test","Test","network",PluginsController.INSTANCE.plugin);check(ordinary==1&&PluginsController.jobs.isEmpty());
        f=reset();TrustedGrantReview r=review(f); // Dismissing/canceling never submits a job.
        check(PluginsController.jobs.isEmpty());noGrant();
        confirmTrustedGrant(f,r);confirmTrustedGrant(f,r);
        check(PluginsController.jobs.size()==1);PluginsController.next();
        check(PluginPermissions.grants==1&&PluginTrustLevel.level==2&&success==1);
        check(PluginPermissions.stored.equals(List.of("network","hooks")));

        f=reset();r=review(f);PluginVersionRequirements.digest="b".repeat(64);
        confirm(f,r);noGrant();
        f=reset();r=review(f);PluginsController.INSTANCE.source=new File("replacement.py");confirm(f,r);noGrant();
        f=reset();r=review(f);PluginsController.INSTANCE.plugin=new Plugin("test");confirm(f,r);noGrant();
        f=reset();r=review(f);PluginsController.INSTANCE.epoch++;confirm(f,r);noGrant();
        f=reset();r=review(f);PluginPermissions.stored.clear();confirm(f,r);noGrant();
        f=reset();r=review(f);PluginsController.INSTANCE.busy=true;confirm(f,r);noGrant();
        f=reset();r=review(f);confirmTrustedGrant(f,r);UserConfig.operator=43;PluginsController.next();noGrant();
        f=reset();r=review(f);confirmTrustedGrant(f,r);f.activity=null;PluginsController.next();noGrant();
        f=reset();r=review(f);SharedConfig.isWaitingForPasscodeEnter=true;confirmTrustedGrant(f,r);
        check(PluginsController.jobs.isEmpty());noGrant();
        f=reset();r=review(f);PluginSinkGate.foreign=true;confirmTrustedGrant(f,r);
        check(PluginsController.jobs.isEmpty());noGrant();
    }
}
''')
    subprocess.run([javac, "-d", str(tmp_path), str(file)], check=True, timeout=30)
    subprocess.run([java, "-cp", str(tmp_path), "TrustedGrantProbe"], check=True, timeout=30)
