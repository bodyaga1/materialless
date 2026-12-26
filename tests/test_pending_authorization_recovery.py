"""Run the production recovery callback with errors, pending sessions and concurrent updates."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]


def test_pending_session_recovery_and_stale_callbacks(tmp_path):
    if not shutil.which('javac'):
        pytest.skip('JDK required')
    source = (ROOT / 'TMessagesProj/src/main/java/org/telegram/messenger/UnconfirmedAuthController.java').read_text()
    method = java_block(source, 'public void refreshPendingAuthorizations()')
    method = method.replace('android.os.SystemClock.elapsedRealtime()', 'PendingAuthTest.now').replace('android.text.TextUtils.', 'TextUtils.')
    code = '''
import java.util.ArrayList;
public class PendingAuthTest {
    static long now = 1000;
    int currentAccount, authorizationGeneration, notifications, saves, expiryChecks;
    boolean fetchedCache, fetchingAuthorizations;
    long lastAuthorizationRefresh;
    ArrayList<UnconfirmedAuth> auths = new ArrayList<>();
    static class TextUtils { static boolean isEmpty(String s) { return s == null || s.isEmpty(); } }
    static class UserConfig {
        static boolean activated = true;
        static UserConfig getInstance(int a) { return new UserConfig(); }
        boolean isClientActivated() { return activated; }
    }
    interface Callback { void run(Object response, Object error); }
    static class ConnectionsManager {
        static final ConnectionsManager instance = new ConnectionsManager();
        Callback pending; int requests;
        static ConnectionsManager getInstance(int a) { return instance; }
        void sendRequest(Object request, Callback callback) { pending = callback; requests++; }
        void respond(Object response) { Callback c = pending; pending = null; c.run(response, null); }
    }
    static class AndroidUtilities { static void runOnUIThread(Runnable r) { r.run(); } }
    static class NotificationCenter {
        static final int unconfirmedAuthUpdate = 1;
        static final NotificationCenter instance = new NotificationCenter();
        static NotificationCenter getInstance(int a) { return instance; }
        void postNotificationName(int id) { owner.notifications++; }
    }
    static class TL_account {
        static class getAuthorizations {}
        static class authorizations { ArrayList<TLRPC.TL_authorization> authorizations = new ArrayList<>(); }
    }
    static class TLRPC {
        static class TL_authorization {
            boolean current, unconfirmed; long hash; int date_created;
            String device_model, country, region;
        }
    }
    static class TL_update {
        static class TL_updateNewAuthorization { long hash; int date; String device, location; }
    }
    static class UnconfirmedAuth {
        boolean bot; long hash; String location;
        UnconfirmedAuth(TL_update.TL_updateNewAuthorization u) { hash=u.hash; location=u.location; }
    }
    static PendingAuthTest owner;
    void saveCache() { saves++; }
    void scheduleAuthExpireCheck() { expiryChecks++; }
    METHOD
    static void expect(boolean b, String why) { if (!b) throw new AssertionError(why); }
    static TL_account.authorizations response() {
        TL_account.authorizations r = new TL_account.authorizations();
        for (int i=0; i<3; i++) {
            TLRPC.TL_authorization s = new TLRPC.TL_authorization();
            s.hash = 100+i; s.current = i==0; s.unconfirmed = i!=2;
            s.region = "Warsaw"; s.country = "Poland";
            r.authorizations.add(s);
        }
        return r;
    }
    public static void main(String[] args) {
        owner = new PendingAuthTest();
        ConnectionsManager c = ConnectionsManager.instance;
        owner.refreshPendingAuthorizations();
        expect(c.requests==0, "Wait for disk cache");
        owner.fetchedCache = true;
        UserConfig.activated = false;
        owner.refreshPendingAuthorizations();
        expect(c.requests==0, "Never query a logged out account");
        UserConfig.activated = true;
        UnconfirmedAuth bot = new UnconfirmedAuth(new TL_update.TL_updateNewAuthorization());
        bot.bot = true; owner.auths.add(bot);
        owner.refreshPendingAuthorizations();
        owner.refreshPendingAuthorizations();
        expect(c.requests==1, "One request in flight");
        c.respond(response());
        expect(owner.auths.size()==2 && owner.auths.get(0)==bot, "Keep bots and recover only unconfirmed noncurrent sessions");
        expect(owner.auths.get(1).hash==101 && owner.auths.get(1).location.equals("Warsaw, Poland"), "Session identity and location");
        expect(owner.notifications==1 && owner.saves==1 && owner.expiryChecks==1, "Publish and persist recovered state");
        owner.refreshPendingAuthorizations();
        expect(c.requests==1, "Throttle resumes");
        now += 60_001;
        owner.refreshPendingAuthorizations(); c.respond(null);
        expect(owner.auths.size()==2 && owner.notifications==1, "Errors retain warnings");
        now += 60_001;
        owner.refreshPendingAuthorizations(); owner.authorizationGeneration++;
        c.respond(new TL_account.authorizations());
        expect(owner.auths.size()==2, "Late snapshot cannot overwrite live updates or a confirmation");
        now += 60_001;
        owner.refreshPendingAuthorizations(); c.respond(new TL_account.authorizations());
        expect(owner.auths.size()==1 && owner.auths.get(0)==bot, "Remove server-confirmed device warning, preserve bots");
    }
}
'''.replace('METHOD', method)
    path = tmp_path / 'PendingAuthTest.java'
    path.write_text(code)
    subprocess.run(['javac', '-d', str(tmp_path), str(path)], check=True)
    subprocess.run(['java', '-ea', '-cp', str(tmp_path), 'PendingAuthTest'], check=True)
