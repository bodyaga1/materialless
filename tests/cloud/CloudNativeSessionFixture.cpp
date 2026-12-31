#include <cassert>
#include <cstdint>
#include <deque>
#include <functional>
#include <memory>
#include <set>
#include <typeinfo>

#define LOGS_ENABLED false
#define DEBUG_D(...) do {} while (false)

static int freed = 0;
struct TLObject { virtual ~TLObject() { ++freed; } };
struct TL_error { int code = 0; };
using onCompleteFunc = std::function<void(TLObject*, TL_error*, int32_t, int64_t, int64_t, int32_t)>;
using onQuickAckFunc = std::function<void()>;
using onWriteToSocketFunc = std::function<void()>;
using onRequestClearFunc = std::function<void()>;
using ConnectionType = int;
static constexpr uint32_t RequestFlagWithoutLogin = 8;

struct Request {
    Request(int32_t, int32_t token, ConnectionType, uint32_t, uint32_t, onCompleteFunc complete, onQuickAckFunc, onWriteToSocketFunc, onRequestClearFunc clear)
        : requestToken(token), onComplete(std::move(complete)), onClear(std::move(clear)) {}
    ~Request() { if (!disableClearCallback && onClear) onClear(); }
    void rejectAccountSession(int32_t dcId);
    int32_t requestToken;
    int64_t messageId = 0;
    TLObject *rawRequest = nullptr;
    std::unique_ptr<TLObject> rpcRequest;
    bool accountRequestMayBeSent = false;
    bool disableClearCallback = false;
    std::function<bool(bool)> accountSessionGuard;
    std::function<void()> onAccountRequestDefinitelyUnsent;
    onCompleteFunc onComplete;
    onRequestClearFunc onClear;
};

struct ConnectionsManager {
    int32_t instanceNum = 0;
    int32_t currentDatacenterId = 1;
    int64_t currentUserId = 41;
    std::set<int32_t> tokensToBeCancelled;
    std::deque<std::function<void()>> tasks;
    std::deque<std::unique_ptr<Request>> waitingLoginRequests, requestsQueue, runningRequests;
    bool networkReady = false;
    bool engineMode = false;
    int emitted = 0;

    void sendRequest(TLObject*, onCompleteFunc, onQuickAckFunc, onWriteToSocketFunc, onRequestClearFunc,
                     uint32_t, uint32_t, ConnectionType, bool, int32_t, int64_t = 0,
                     std::function<bool(bool)> = nullptr, std::function<void()> = nullptr);
    std::unique_ptr<TLObject> wrapInLayer(TLObject* object, int, Request*) { return std::unique_ptr<TLObject>(object); }
    int getDatacenterWithId(uint32_t value) { return value; }
    void scheduleTask(std::function<void()> task) { tasks.push_back(std::move(task)); }
    void runTasks() { while (!tasks.empty()) { auto task = std::move(tasks.front()); tasks.pop_front(); task(); } }
    void processRequestQueue(uint32_t, uint32_t) {
        for (auto iter = runningRequests.begin(); iter != runningRequests.end();) {
            Request* request = iter->get();
            // ACTUAL_RUNNING_GUARD
            ++iter;
        }
        for (auto iter = requestsQueue.begin(); iter != requestsQueue.end();) {
            Request* request = iter->get();
            // ACTUAL_QUEUED_GUARD
            if (!networkReady) { ++iter; continue; }
            // ACTUAL_MARK_SENT
            ++emitted;
            runningRequests.push_back(std::move(*iter));
            iter = requestsQueue.erase(iter);
        }
    }
};

// ACTUAL_NATIVE_ADMISSION
// ACTUAL_REJECTION

int main() {
    ConnectionsManager cm;
    bool exactSession = true;
    bool consent = true;
    int rejected = 0;
    int ambiguous = 0;
    auto submit = [&](int token) {
        cm.sendRequest(new TLObject(), [&](auto, TL_error* error, auto, auto, auto, auto) {
            assert(error && error->code == -1000); ++ambiguous;
        }, nullptr, nullptr, nullptr, 0, 1, 1, true, token, 41,
        [&](bool checkConsent) { return exactSession && (!checkConsent || consent); },
        [&] { ++rejected; });
    };
    submit(1);
    assert(cm.tasks.size() == 1 && rejected == 0);
    cm.currentUserId = 0;
    cm.runTasks();
    assert(freed == 1 && rejected == 1 && cm.waitingLoginRequests.empty());

    cm.currentUserId = 41;
    submit(2);
    exactSession = false;  // login replaced by an identical numeric UID
    cm.runTasks();
    assert(freed == 2 && rejected == 2 && cm.requestsQueue.empty());

    exactSession = true;
    submit(3);
    cm.runTasks();
    assert(cm.requestsQueue.size() == 1 && cm.emitted == 0);
    consent = false;
    cm.networkReady = true;
    cm.processRequestQueue(0, 0);
    assert(freed == 3 && rejected == 3 && cm.emitted == 0);

    consent = true;
    submit(4);
    cm.runTasks();
    assert(cm.runningRequests.size() == 1 && cm.emitted == 1);
    consent = false;
    cm.processRequestQueue(0, 0);
    assert(cm.runningRequests.size() == 1 && rejected == 3 && ambiguous == 0);
    exactSession = false;
    cm.processRequestQueue(0, 0);
    assert(freed == 4 && rejected == 3 && ambiguous == 1 && cm.runningRequests.empty());

    exactSession = true;
    consent = true;
    cm.engineMode = true;
    submit(5);
    cm.runTasks();
    assert(freed == 5 && rejected == 4 && cm.emitted == 1 && cm.requestsQueue.empty());
    cm.engineMode = false;
    cm.currentUserId = 0;
    cm.sendRequest(new TLObject(), nullptr, nullptr, nullptr, nullptr, 0, 1, 1, true, 5);
    cm.runTasks();
    assert(cm.waitingLoginRequests.size() == 1);  // ordinary legacy requests unchanged
}
