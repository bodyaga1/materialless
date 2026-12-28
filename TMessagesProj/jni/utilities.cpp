#include <jni.h>
#include <sys/stat.h>
#include <sys/syscall.h>
#include <fcntl.h>
#include <cerrno>
#include <climits>
#include <unistd.h>
#include <string>

#include <android/log.h>


thread_local static char buf[PATH_MAX + 1];

extern "C" JNIEXPORT jstring Java_org_telegram_messenger_Utilities_readlink(JNIEnv *env, jclass clazz, jstring path) {
    const char *fileName = env->GetStringUTFChars(path, NULL);
    ssize_t result = readlink(fileName, buf, PATH_MAX);
    jstring value = 0;
    if (result != -1) {
        buf[result] = '\0';
        value = env->NewStringUTF(buf);
    }
    env->ReleaseStringUTFChars(path, fileName);
    return value;
}

extern "C" JNIEXPORT jstring Java_org_telegram_messenger_Utilities_readlinkFd(JNIEnv *env, jclass clazz, int fd) {
    std::string path = "/proc/self/fd/";
    path += std::to_string(fd);
    ssize_t result = readlink(path.c_str(), buf, PATH_MAX);
    jstring value = 0;
    if (result != -1) {
        buf[result] = '\0';
        value = env->NewStringUTF(buf);
    }
    return value;
}


// Unlike rename(2), this cannot clobber an unrelated installed plugin.
// Absence of the kernel operation is reported as an error, never emulated
// by an existence check followed by a normal (overwriting) rename.
static int plugin_rename_no_replace(const char *from, const char *to) {
#if defined(__NR_renameat2)
    if (syscall(__NR_renameat2, AT_FDCWD, from, AT_FDCWD, to, 1 /* RENAME_NOREPLACE */) == 0) return 0;
    return errno;
#else
    return ENOSYS;
#endif
}

extern "C" JNIEXPORT jint JNICALL Java_app_exteraless_plugins_PluginReplacementState_renameNoReplace(
        JNIEnv *env, jclass clazz, jstring from, jstring to) {
    const char *src = env->GetStringUTFChars(from, nullptr);
    if (!src) return ENOMEM;
    const char *dst = env->GetStringUTFChars(to, nullptr);
    if (!dst) {
        env->ReleaseStringUTFChars(from, src);
        return ENOMEM;
    }
    int result = plugin_rename_no_replace(src, dst);
    env->ReleaseStringUTFChars(to, dst);
    env->ReleaseStringUTFChars(from, src);
    return result;
}
