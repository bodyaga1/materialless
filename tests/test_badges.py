"""Run the badge repository with signed fixtures, a controlled clock and offline HTTP."""
import os
import shutil
import subprocess
from pathlib import Path

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'TMessagesProj/src/main/java'


@pytest.fixture(scope='module')
def badge_classes(tmp_path_factory):
    if not shutil.which('javac'):
        pytest.skip('JDK required')
    cache = Path(os.environ.get('GRADLE_USER_HOME', Path.home() / '.gradle'))
    jars = sorted((cache / 'caches/modules-2/files-2.1/org.json/json').glob('*/*/json-*.jar'))
    if not jars:
        pytest.skip('org.json from the project Gradle cache required')
    out = tmp_path_factory.mktemp('badges')
    stubs = {
        'androidx/annotation/NonNull.java': 'package androidx.annotation; public @interface NonNull {}',
        'android/os/SystemClock.java': '''
package android.os;
public class SystemClock {
    public static volatile long now = 12345;
    public static long elapsedRealtime() {return now;}
}
''',
        'android/content/Context.java': '''
package android.content;
public class Context {
    public static final int MODE_PRIVATE = 0;
    public final SharedPreferences prefs = new SharedPreferences();
    public SharedPreferences getSharedPreferences(String name, int mode) {return prefs;}
}
''',
        'android/content/SharedPreferences.java': '''
package android.content;
import java.util.*;
public class SharedPreferences {
    public final List<Set<String>> writes = new ArrayList<>();
    private final Map<String,Object> store = new HashMap<>();
    public synchronized String getString(String key, String def) {return (String)store.getOrDefault(key, def);}
    public synchronized long getLong(String key, long def) {return (Long)store.getOrDefault(key, def);}
    public synchronized int getInt(String key, int def) {return (Integer)store.getOrDefault(key, def);}
    public Editor edit() {return new Editor();}
    public class Editor {
        private final Map<String,Object> pending = new HashMap<>();
        public Editor putString(String key, String value) {pending.put(key, value); return this;}
        public Editor putLong(String key, long value) {pending.put(key, value); return this;}
        public Editor putInt(String key, int value) {pending.put(key, value); return this;}
        public Editor remove(String key) {return putString(key, null);}
        public void apply() {
            synchronized (SharedPreferences.this) {
                writes.add(Set.copyOf(pending.keySet()));
                pending.forEach((k,v) -> {if (v == null) store.remove(k); else store.put(k,v);});
            }
        }
    }
}
''',
        'android/util/Base64.java': '''
package android.util;
public class Base64 {
    public static final int NO_WRAP = 2, DEFAULT = 0;
    public static String encodeToString(byte[] b, int flags) {return java.util.Base64.getEncoder().encodeToString(b);}
    public static byte[] decode(String s, int flags) {return java.util.Base64.getMimeDecoder().decode(s);}
}
''',
        'org/telegram/messenger/ApplicationLoader.java': '''
package org.telegram.messenger;
public class ApplicationLoader {public static final android.content.Context applicationContext = new android.content.Context();}
''',
        'org/telegram/messenger/AndroidUtilities.java': '''
package org.telegram.messenger;
import java.util.concurrent.*;
public class AndroidUtilities {
    public static final BlockingQueue<Runnable> ui = new LinkedBlockingQueue<>();
    public static final BlockingQueue<Runnable> delayed = new LinkedBlockingQueue<>();
    public static void runOnUIThread(Runnable r) {ui.add(r);}
    public static void runOnUIThread(Runnable r, long delay) {delayed.add(r);}
    public static void cancelRunOnUIThread(Runnable r) {delayed.remove(r);}
}
''',
        'org/telegram/messenger/UserConfig.java': '''
package org.telegram.messenger;
public class UserConfig {
    public static int selectedAccount = 0;
    public static final int MAX_ACCOUNT_COUNT = 10;
    public static long clientUserId = 1;
    public static UserConfig getInstance(int account) { return new UserConfig(); }
    public long getClientUserId() { return clientUserId; }
}
''',
        'app/exteraless/features/BuiltInFeatures.java': '''
package app.exteraless.features;
public class BuiltInFeatures { public static boolean compactSealShowcase() { return false; } }
''',
        'app/exteraless/premium/SharedLocalPremium.java': '''
package app.exteraless.premium;
import org.json.JSONObject;
public class SharedLocalPremium {
    public interface GiftResult { void done(JSONObject data, String error); }
    public static void requestSealPreferences(int account, long after, GiftResult result) { result.done(null, "offline"); }
    public static void selectSeal(int account, JSONObject body, GiftResult result) { result.done(null, "offline"); }
    public static void requestSealShowcases(int account, long after, GiftResult result) { result.done(null, "offline"); }
    public static void selectSealShowcase(int account, JSONObject body, GiftResult result) { result.done(null, "offline"); }
    public static void requestNewYearGrants(int account, long after, GiftResult result) { result.done(null, "offline"); }
    public static void claimNewYearGrant(int account, GiftResult result) { result.done(null, "offline"); }
    public static boolean captureProof;
    public static final java.util.concurrent.BlockingQueue<GiftResult> proofRequests = new java.util.concurrent.LinkedBlockingQueue<>();
    public static void requestSealTransfers(int account, String action, JSONObject body, GiftResult result) {
        if (captureProof && "proof".equals(action)) proofRequests.add(result);
        else result.done(null, "offline");
    }
}
''',
        'com/exteragram/messenger/badges/BadgesController.java': '''
package com.exteragram.messenger.badges;
import com.exteragram.messenger.badges.source.ApiBadgeSource;
public class BadgesController {
    public static final BadgesController INSTANCE = new BadgesController();
    private final ApiBadgeSource source = new ApiBadgeSource();
    public ApiBadgeSource getApiBadgeSource() {return source;}
}
''',
    }
    for name, text in stubs.items():
        path = out / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding='utf-8')
    admin = (JAVA / 'app/exteraless/settings/BadgesAdminActivity.java').read_text(encoding='utf-8')
    methods = [java_block(admin, 'private void showEntryMenu('), java_block(admin, 'private void showBadgeMenu('),
               java_block(admin, 'private void addBadgeTo('),
               java_block(admin, 'private boolean changed(')]
    grant = (JAVA / 'app/exteraless/badges/BadgeGrant.java').read_text(encoding='utf-8')
    methods.append(java_block(grant, 'private static void showEntryMenu('))
    methods.append(java_block(grant, 'private static void showBadgeMenu('))
    methods.append(java_block(grant, 'private static void addBadge('))
    methods.append(java_block(grant, 'private static boolean changed('))
    picker = (JAVA / 'app/exteraless/badges/BadgePicker.java').read_text(encoding='utf-8')
    picker_methods = '\n'.join(java_block(picker, signature) for signature in (
        'public static CharSequence entryLabel(', 'public static void showBadgeListActions(', 'public static void showActions(', 'private static void showActions(',
    ))
    # Keep production menu construction and row dispatch; replace only the Android host/sheet types.
    picker_methods = picker_methods.replace('BaseFragment fragment', 'BadgeMenuTest fragment').replace(
        'Context context', 'Object context',
    ).replace('app.exteraless.settingslist.ExpressiveActionSheet', 'ExpressiveActionSheet').replace('FloatingDockConfig.tr(', 'tr(')
    menu = (ROOT / 'tests/android/BadgeMenuTest.java').read_text(encoding='utf-8')
    (out / 'BadgeMenuTest.java').write_text(
        menu.replace('// PICKER_ACTIONS', picker_methods).replace('// SUPPORTER_NAME', java_block((JAVA / 'app/exteraless/badges/SupporterSheet.java').read_text(), 'public static String kindName(')).replace('// ADMIN_MENU', '\n'.join(methods)),
        encoding='utf-8',
    )
    # Existing owner-catalogue tests exercise a build with the event issuer
    # disabled; campaign signature checks below use an independent fixture key.
    import re
    grant = JAVA / 'app/exteraless/badges/NewYearGrant.java'
    test_grant = out / 'app/exteraless/badges/NewYearGrant.java'
    test_grant.parent.mkdir(parents=True, exist_ok=True)
    test_grant.write_text(re.sub(r'(ISSUER_PUBLIC_KEY = )"[^"]*";', r'\1"";', grant.read_text()))
    # The legacy catalogue-only cases also predate the transfer issuer. Disable
    # its pin only in this fixture; test_verified_transfer_overlay recompiles the
    # production verifier/ledger with its own signing key and verifies live-mode rules.
    transfer = JAVA / 'app/exteraless/badges/SealTransferProof.java'
    test_transfer = out / 'app/exteraless/badges/SealTransferProof.java'
    test_transfer.write_text(re.sub(r'(ISSUER_PUBLIC_KEY = )"[^"]*";', r'\1"";', transfer.read_text()))
    sources = [JAVA / 'app/exteraless/badges' / f'{name}.java'
               for name in ('BadgesConfig', 'BadgesCrypto', 'BadgesRepository', 'SupporterBadge', 'SealPreferences', 'SealShowcases', 'NewYearClaims', 'SealTransferLedger')]
    sources.extend(JAVA / 'com/exteragram/messenger' / f'{name}.java' for name in (
        'api/dto/BadgeDTO', 'api/model/ProfileStatus', 'badges/source/BadgeInfo', 'badges/source/ApiBadgeSource'))
    subprocess.run(['javac', '-encoding', 'UTF-8', '-cp', jars[-1], '-d', out, *out.rglob('*.java'),
                    *sources, ROOT / 'tests/android/BadgesRepositoryTest.java'], check=True)
    return os.pathsep.join((str(out), str(jars[-1])))


@pytest.mark.parametrize('scenario', [
    'fresh', 'expired', 'damaged', 'future', 'long-session', 'retry', 'shared', 'shared-error',
    'local-key-client-access', 'access-restrictions-list', 'experimental-seals-disabled', 'supporter-catalogue', 'seal-grant-preflight', 'bulk-seal-grant', 'collectible-catalogue', 'guitar-catalogue', 'pioneer-catalogue', 'new-year-grants',
    'reject-old', 'same-signed-revision', 'invalid', 'truncated', 'edit', 'remove', 'cold-edit', 'snapshot', 'atomic-cache',
    'close-refresh', 'close-error', 'close-publish', 'close-read-error', 'publish', 'publish-failure',
    'queued-edits', 'during-publish', 'after-publish', 'changed-branch', 'remote-changed', 'limit',
    'menu-edit', 'menu-revoke', 'menu-all', 'menu-update', 'menu-emoji', 'menu-closed',
    'menu-add', 'menu-revoke-current', 'menu-all-current', 'menu-full',
    'late-publish', 'unchanged-time', 'dirty-refresh', 'publish-create', 'publish-no-content',
    'publish-error', 'publish-retry', 'snapshot-dto',
    'start-shared', 'etag-damaged', 'etag-304', 'etag-empty', 'start-only', 'listener', 'auto-refresh',
    'confirmed', 'changed-since-confirm', 'failed-reload', 'edit-while-reloading', 'menu-old-entry',
    'grant-edit', 'grant-revoke', 'grant-all', 'grant-update', 'grant-emoji', 'grant-closed', 'grant-old-entry',
    'grant-add', 'grant-revoke-current', 'grant-all-current', 'grant-full',
])
def test_badge_repository(badge_classes, scenario):
    subprocess.run(['java', '-ea', '-cp', badge_classes, 'BadgesRepositoryTest', scenario], check=True, timeout=12)


def test_chat_badge_subscription():
    source = (JAVA / 'org/telegram/ui/ChatActivity.java').read_text(encoding='utf-8')
    create = java_block(source, 'public boolean onFragmentCreate()')
    assert create.rindex('return false;') < create.index('addListener(badgesListener)') < create.rindex('return true;')
    assert 'removeListener(badgesListener)' in java_block(source, 'public void onFragmentDestroy()')


def test_verified_transfer_overlay(badge_classes, tmp_path):
    """Compile the real verifier/ledger with a distinct temporary fixture key, not production."""
    import base64
    import re
    if not shutil.which("openssl"):
        pytest.skip("OpenSSL required for a temporary transfer fixture")
    pem = tmp_path / "fixture.pem"
    subprocess.run(["openssl", "genpkey", "-algorithm", "EC", "-pkeyopt", "ec_paramgen_curve:prime256v1", "-out", pem], check=True)
    public = base64.b64encode(subprocess.check_output(["openssl", "pkey", "-in", pem, "-pubout", "-outform", "DER"])).decode()
    private = base64.b64encode(subprocess.check_output(["openssl", "pkcs8", "-topk8", "-nocrypt", "-in", pem, "-outform", "DER"])).decode()
    root = JAVA / "app/exteraless/badges"
    proof = tmp_path / "SealTransferProof.java"
    proof.write_text(re.sub(r'(ISSUER_PUBLIC_KEY = )"[^"]*";', lambda m: m.group(1) + '"' + public + '";',
                            (root / "SealTransferProof.java").read_text()))
    subprocess.run(["javac", "-encoding", "UTF-8", "-cp", badge_classes, "-d", tmp_path, proof, root / "SealTransferLedger.java"], check=True)
    for scenario in ("transfer-proof", "transfer-refresh"):
        subprocess.run(["java", "-ea", "-Dmaterialless.fixture.transfer=" + private,
                        "-cp", os.pathsep.join((str(tmp_path), badge_classes)), "BadgesRepositoryTest", scenario], check=True, timeout=12)
