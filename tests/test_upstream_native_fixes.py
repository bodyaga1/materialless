"""Isolated native regressions for the cherry-picked exteraless compatibility fixes."""
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
CPP = shutil.which("c++") or shutil.which("clang++") or shutil.which("g++")
JNI = ROOT / "TMessagesProj/jni"


@unittest.skipUnless(CPP and Path("/proc/self/fd").is_dir(), "Linux C++ compiler required")
class UpstreamNativeFixTests(unittest.TestCase):
    def run_cpp(self, source, *flags):
        with tempfile.TemporaryDirectory() as directory:
            src = Path(directory) / "test.cpp"
            exe = Path(directory) / "test"
            src.write_text(source, encoding="utf-8")
            subprocess.run([CPP, "-std=c++17", *flags, str(src), "-o", str(exe)], check=True)
            subprocess.run([str(exe)], check=True)

    def test_readlink_fd_resolves_the_decimal_descriptor(self):
        source = (JNI / "utilities.cpp").read_text(encoding="utf-8")
        start = source.index('extern "C" JNIEXPORT jstring Java_org_telegram_messenger_Utilities_readlinkFd')
        end = source.index("\n}", start) + 2
        # Run production JNI function against harmless Linux descriptors;
        # only JNI's conversion to a Java string is stubbed.
        harness = r"""
#include <cassert>
#include <climits>
#include <fcntl.h>
#include <string>
#include <unistd.h>
#define JNIEXPORT
#define JNICALL
using jclass = void*;
using jstring = const char*;
struct JNIEnv {
    std::string value;
    jstring NewStringUTF(const char *text) {
        value = text;
        return value.c_str();
    }
};
thread_local static char buf[PATH_MAX + 1];
// PRODUCTION
int main() {
    JNIEnv env;
    int fd = open("/dev/null", O_RDONLY);
    assert(fd >= 0);
    jstring target = Java_org_telegram_messenger_Utilities_readlinkFd(&env, nullptr, fd);
    assert(target && std::string(target) == "/dev/null");
    int high = fcntl(fd, F_DUPFD, 100);
    assert(high >= 100);
    target = Java_org_telegram_messenger_Utilities_readlinkFd(&env, nullptr, high);
    assert(target && std::string(target) == "/dev/null");
    close(high);
    assert(Java_org_telegram_messenger_Utilities_readlinkFd(&env, nullptr, high) == nullptr);
    close(fd);
}
"""
        self.run_cpp(harness.replace("// PRODUCTION", source[start:end]))

    def test_voip_description_task_registration_and_single_delivery(self):
        source = (JNI / "voip/org_telegram_messenger_voip_Instance.cpp").read_text(encoding="utf-8")
        start = source.index("    std::mutex descriptionTasksMutex;")
        end = source.index("\n}\n\nclass RequestMediaChannelDescriptionTaskJava", start)
        registration = source.index("descriptor.requestMediaChannelDescriptions =")
        add = source.index("addDescriptionTask(", registration)
        notify = source.index('"onParticipantDescriptionsRequired"', registration)
        self.assertLess(add, notify)
        callback = source.index("Java_org_telegram_messenger_voip_NativeInstance_onMediaDescriptionAvailable")
        self.assertLess(source.index("takeDescriptionTask(", callback), source.index("task->call(", callback))
        # Pinned Telegram tgcalls AndroidContext's public vector type is simulated;
        # the production add/take functions are extracted directly.
        harness = r"""
#include <array>
#include <atomic>
#include <cassert>
#include <memory>
#include <mutex>
#include <thread>
#include <vector>
struct RequestMediaChannelDescriptionTask {};
struct AndroidContext {
    std::vector<std::shared_ptr<RequestMediaChannelDescriptionTask>> descriptionTasks;
};
// PRODUCTION
int main() {
    AndroidContext context;
    auto task = std::make_shared<RequestMediaChannelDescriptionTask>();
    addDescriptionTask(nullptr, task);
    addDescriptionTask(&context, nullptr);
    assert(context.descriptionTasks.empty());
    addDescriptionTask(&context, task);
    std::atomic<int> deliveries{0};
    auto deliver = [&] {
        if (takeDescriptionTask(&context, task.get())) ++deliveries;
    };
    std::thread a(deliver), b(deliver);
    a.join(); b.join();
    assert(deliveries == 1 && context.descriptionTasks.empty());
    assert(takeDescriptionTask(&context, task.get()) == nullptr);
    std::array<std::shared_ptr<RequestMediaChannelDescriptionTask>, 64> tasks;
    for (auto &item : tasks) item = std::make_shared<RequestMediaChannelDescriptionTask>();
    auto work = [&](int offset) {
        for (size_t i = offset; i < tasks.size(); i += 4) {
            addDescriptionTask(&context, tasks[i]);
            assert(takeDescriptionTask(&context, tasks[i].get()) == tasks[i]);
        }
    };
    std::thread w0(work, 0), w1(work, 1), w2(work, 2), w3(work, 3);
    w0.join(); w1.join(); w2.join(); w3.join();
    assert(context.descriptionTasks.empty());
}
"""
        self.run_cpp(harness.replace("// PRODUCTION", source[start:end]), "-pthread")
