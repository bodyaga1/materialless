"""The guarded cloud path must keep account ownership across both dispatch queues."""
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj'
JAVA = (ROOT / 'src/main/java/org/telegram/tgnet/ConnectionsManager.java').read_text()
NATIVE = (ROOT / 'jni/tgnet/ConnectionsManager.cpp').read_text()
JNI = (ROOT / 'jni/TgNetWrapper.cpp').read_text()


def between(source, first, last):
    start = source.index(first)
    return source[start:source.index(last, start)]


def test_exact_session_guard_is_checked_on_the_deferred_stages():
    entry = between(JAVA, 'public int sendRequestForAccountSession', 'private void sendRequestInternal')
    assert entry.index('Utilities.stageQueue.postRunnable') < entry.index('matchesAccountSession(expected)')
    boundary = between(JAVA, 'public static boolean isRequestAccountSessionCurrent', 'public static void onRequestDefinitelyUnsent')
    assert 'matchesAccountSession(callbacks.accountSession)' in boundary
    assert '"isRequestAccountSessionCurrent", "(IIZ)Z"' in JNI
    assert 'jclass_ConnectionsManager_isRequestAccountSessionCurrent, instanceNum, token' in JNI


def test_native_guard_rejects_before_request_is_built_or_queued_for_next_login():
    native = between(NATIVE, 'void ConnectionsManager::sendRequest(TLObject *object, onCompleteFunc onComplete, onQuickAckFunc onQuickAck, onWriteToSocketFunc', 'void ConnectionsManager::cancelRequestsForGuid')
    assert native.index('scheduleTask(') < native.index('currentUserId != expectedUserId || !canEnqueue(true)') < native.index('new Request(')
    assert native.index('onDefinitelyUnsent();') < native.index('new Request(') < native.index('waitingLoginRequests.push_back(')
    assert '"native_sendRequestForAccountSession", "(IJIIIZIIJ)V"' in JNI


def test_definitive_local_rejection_is_not_a_server_response_or_an_unguarded_retry():
    callback = between(JAVA, 'public static void onRequestDefinitelyUnsent', 'public static void onRequestClear')
    assert 'requestCallbacks.remove(requestToken)' in callback
    assert 'callbacks.onDefinitelyUnsent.run()' in callback
    assert '"onRequestDefinitelyUnsent", "(II)V"' in JNI
    retry = between(JAVA, 'if (accountSession == null && BuildVars.DEBUG_PRIVATE_VERSION', 'if (resp != null)')
    assert 'sendRequest(normalizedObject' in retry


def test_queued_requests_recheck_before_first_send_and_running_retries_keep_exact_login():
    processing = between(NATIVE, 'void ConnectionsManager::processRequestQueue', 'for (auto & iter : datacenters) {')
    assert 'accountSessionGuard(false)' in processing[:processing.index('for (auto iter = requestsQueue.begin()')]
    queued = processing[processing.index('for (auto iter = requestsQueue.begin()'):]
    assert queued.index('accountSessionGuard(!request->accountRequestMayBeSent)') < queued.index('accountRequestMayBeSent = true') < queued.index('runningRequests.push_back(')
    assert 'request->rejectAccountSession(currentDatacenterId)' in queued
    reject = (ROOT / 'jni/tgnet/Request.cpp').read_text()
    assert 'if (!accountRequestMayBeSent)' in reject


def test_guarded_transport_does_not_dump_sensitive_cloud_payloads():
    start = JAVA.index('FileLog.dumpResponseAndRequest(')
    assert 'if (accountSession == null)' in JAVA[start-160:start]


def test_cpp_network_thread_admission_no_login_wait_and_no_stale_retry(tmp_path):
    import shutil
    import subprocess
    import pytest

    compiler = shutil.which('c++')
    if compiler is None:
        pytest.skip('C++ compiler unavailable')
    fixture = (Path(__file__).parent / 'cloud/CloudNativeSessionFixture.cpp').read_text()
    native = between(NATIVE, 'void ConnectionsManager::sendRequest(TLObject *object, onCompleteFunc onComplete, onQuickAckFunc onQuickAck, onWriteToSocketFunc', 'void ConnectionsManager::cancelRequestsForGuid').split('#endif')[0]
    processing = between(NATIVE, 'void ConnectionsManager::processRequestQueue', 'for (auto & iter : datacenters) {')
    running = between(processing, 'if (request->accountSessionGuard && !request->accountSessionGuard(false))', '#endif')
    queued = between(processing, 'if (request->accountSessionGuard && !request->accountSessionGuard(!request->accountRequestMayBeSent))', '#endif')
    mark = between(processing, 'if (request->accountSessionGuard) request->accountRequestMayBeSent = true;', '#endif')
    rejection = between((ROOT / 'jni/tgnet/Request.cpp').read_text(), 'void Request::rejectAccountSession', '#endif')
    for key, code in [('NATIVE_ADMISSION', native), ('REJECTION', rejection), ('RUNNING_GUARD', running), ('QUEUED_GUARD', queued), ('MARK_SENT', mark)]:
        fixture = fixture.replace(f'// ACTUAL_{key}', code)
    source = tmp_path / 'CloudNativeSessionFixture.cpp'
    executable = tmp_path / 'cloud-native-session'
    source.write_text(fixture)
    subprocess.run([compiler, '-std=c++17', '-Wall', '-Wextra', '-Werror', str(source), '-o', str(executable)], check=True)
    subprocess.run([str(executable)], check=True)


def test_java_real_dispatch_entry_checks_stage_then_native_callback_exact_identity(tmp_path):
    import shutil
    import subprocess
    import pytest

    java, javac = shutil.which('java'), shutil.which('javac')
    if not java or not javac:
        pytest.skip('JDK unavailable')
    fixture = (Path(__file__).parent / 'cloud/CloudStageSessionFixture.java').read_text()
    entry = between(JAVA, 'public int sendRequestForAccountSession', 'private void sendRequestInternal')
    registry = between(JAVA, 'private final ConcurrentHashMap<Integer, RequestCallbacks>', 'private void listenCancel')
    callbacks = between(JAVA, '@Keep\n    public static boolean isRequestAccountSessionCurrent', 'public static void onRequestClear')
    for key, code in [('ENTRYPOINT', entry), ('REGISTRY', registry), ('JNI_CALLBACKS', callbacks)]:
        fixture = fixture.replace(f'// ACTUAL_{key}', code)
    source = tmp_path / 'CloudStageSessionFixture.java'
    source.write_text(fixture)
    subprocess.run([javac, '-d', str(tmp_path), str(source)], check=True)
    subprocess.run([java, '-cp', str(tmp_path), 'CloudStageSessionFixture'], check=True)
