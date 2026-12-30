#ifndef _GNU_SOURCE
#define _GNU_SOURCE
#endif

#include <jni.h>
#include <android/log.h>
#include <sched.h>
#include <time.h>

#include <cstdio>
#include <cstring>
#include <fstream>
#include <string>
#include <vector>

#include "tinyasr.h"
#include "tinylid.h"

#define LOG_TAG "TinyASR-JNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

double monotonicClock() {
    struct timespec ts {};
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return static_cast<double>(ts.tv_sec) + static_cast<double>(ts.tv_nsec) * 1e-9;
}

void throwRuntime(JNIEnv *env, const char *msg) {
    jclass ex = env->FindClass("java/lang/RuntimeException");
    if (ex != nullptr) {
        env->ThrowNew(ex, msg != nullptr && msg[0] != '\0' ? msg : "TinyASR native error");
    }
}

bool readFileBytes(const char *path, std::vector<uint8_t> &out) {
    std::ifstream in(path, std::ios::binary | std::ios::ate);
    if (!in.is_open()) return false;
    const std::streamsize size = in.tellg();
    if (size <= 0) return false;
    in.seekg(0, std::ios::beg);
    out.resize(static_cast<size_t>(size));
    return static_cast<bool>(in.read(reinterpret_cast<char *>(out.data()), size));
}

int pinCurrentThreadToBigCores() {
    int cap[CPU_SETSIZE];
    int n = 0;
    int maxCap = 0;
    int big = 0;
    for (; n < CPU_SETSIZE; ++n) {
        char path[80];
        std::snprintf(path, sizeof(path), "/sys/devices/system/cpu/cpu%d/cpu_capacity", n);
        FILE *f = std::fopen(path, "r");
        if (f == nullptr) break;
        if (std::fscanf(f, "%d", &cap[n]) != 1) cap[n] = 0;
        std::fclose(f);
        if (cap[n] > maxCap) maxCap = cap[n];
    }
    if (maxCap <= 0) return 0;

    cpu_set_t set;
    CPU_ZERO(&set);
    for (int i = 0; i < n; ++i) {
        if (cap[i] * 10 >= maxCap * 9) {
            CPU_SET(i, &set);
            ++big;
        }
    }
    if (big > 0) {
        sched_setaffinity(0, sizeof(set), &set);
    }
    return big;
}

class JStringUtf {
public:
    JStringUtf(JNIEnv *env, jstring str) : env_(env), str_(str) {
        if (str_ != nullptr) {
            chars_ = env_->GetStringUTFChars(str_, nullptr);
        }
    }
    ~JStringUtf() {
        if (chars_ != nullptr) {
            env_->ReleaseStringUTFChars(str_, chars_);
        }
    }
    const char *c_str() const { return chars_; }

private:
    JNIEnv *env_;
    jstring str_;
    const char *chars_ = nullptr;
};

} // namespace

extern "C" {

JNIEXPORT jint JNICALL
Java_com_tinyasr_lab_engine_TinyAsrNative_nativeVersion(JNIEnv *, jobject) {
    return static_cast<jint>(tinyasr_version());
}

JNIEXPORT jint JNICALL
Java_com_tinyasr_lab_engine_TinyAsrNative_nativePinToBigCores(JNIEnv *, jobject) {
    return static_cast<jint>(pinCurrentThreadToBigCores());
}

// --- ASR Models ---

JNIEXPORT jlong JNICALL
Java_com_tinyasr_lab_engine_TinyAsrNative_nativeLoadModelsFile(
    JNIEnv *env, jobject, jstring jAsrPath, jstring jVadPath
) {
    JStringUtf asrPath(env, jAsrPath);
    JStringUtf vadPath(env, jVadPath);
    char err[512] = {0};
    tinyasr_models *m = tinyasr_load_file(asrPath.c_str(), vadPath.c_str(), err, sizeof(err));
    if (m == nullptr) {
        LOGE("tinyasr_load_file failed: %s", err);
        throwRuntime(env, err);
        return 0;
    }
    LOGI("Loaded TinyASR model from %s (langs=%u, chunk=%ums)",
         asrPath.c_str(), tinyasr_lang_count(m), tinyasr_chunk_ms(m));
    return reinterpret_cast<jlong>(m);
}

JNIEXPORT jboolean JNICALL
Java_com_tinyasr_lab_engine_TinyAsrNative_nativeSetParaFile(
    JNIEnv *env, jobject, jlong handle, jstring jParaPath
) {
    auto *m = reinterpret_cast<tinyasr_models *>(handle);
    if (m == nullptr) return JNI_FALSE;
    if (jParaPath == nullptr) {
        tinyasr_set_para(m, nullptr, 0, nullptr, 0);
        return JNI_TRUE;
    }
    JStringUtf paraPath(env, jParaPath);
    char err[512] = {0};
    int ok = tinyasr_set_para_file(m, paraPath.c_str(), err, sizeof(err));
    if (ok != 1) {
        LOGE("tinyasr_set_para_file failed: %s", err);
        return JNI_FALSE;
    }
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_com_tinyasr_lab_engine_TinyAsrNative_nativeSetThreads(
    JNIEnv *, jobject, jlong handle, jint threads
) {
    auto *m = reinterpret_cast<tinyasr_models *>(handle);
    if (m != nullptr && threads >= 0) {
        tinyasr_set_threads(m, static_cast<uint32_t>(threads));
    }
}

JNIEXPORT jint JNICALL
Java_com_tinyasr_lab_engine_TinyAsrNative_nativeChunkMs(JNIEnv *, jobject, jlong handle) {
    auto *m = reinterpret_cast<const tinyasr_models *>(handle);
    return static_cast<jint>(tinyasr_chunk_ms(m));
}

JNIEXPORT jobjectArray JNICALL
Java_com_tinyasr_lab_engine_TinyAsrNative_nativeModelLangs(JNIEnv *env, jobject, jlong handle) {
    auto *m = reinterpret_cast<const tinyasr_models *>(handle);
    uint32_t count = tinyasr_lang_count(m);
    jclass strClass = env->FindClass("java/lang/String");
    jobjectArray arr = env->NewObjectArray(static_cast<jsize>(count), strClass, nullptr);
    for (uint32_t i = 0; i < count; ++i) {
        const char *code = tinyasr_lang(m, i);
        jstring jCode = env->NewStringUTF(code != nullptr ? code : "");
        env->SetObjectArrayElement(arr, static_cast<jsize>(i), jCode);
        env->DeleteLocalRef(jCode);
    }
    return arr;
}

JNIEXPORT void JNICALL
Java_com_tinyasr_lab_engine_TinyAsrNative_nativeFreeModels(JNIEnv *, jobject, jlong handle) {
    auto *m = reinterpret_cast<tinyasr_models *>(handle);
    if (m != nullptr) {
        tinyasr_free(m);
    }
}

// --- Live Streaming Session ---

JNIEXPORT jlong JNICALL
Java_com_tinyasr_lab_engine_TinyAsrNative_nativeSessionNew(
    JNIEnv *env, jobject, jlong modelHandle, jstring jLang, jint beam, jboolean lowCpu
) {
    auto *m = reinterpret_cast<const tinyasr_models *>(modelHandle);
    JStringUtf lang(env, jLang);
    char err[512] = {0};
    tinyasr_session *s = tinyasr_session_new(
        m,
        lang.c_str(),
        monotonicClock,
        beam >= 0 ? static_cast<uint32_t>(beam) : 0u,
        lowCpu ? 1 : 0,
        err,
        sizeof(err)
    );
    if (s == nullptr) {
        LOGE("tinyasr_session_new failed: %s", err);
        throwRuntime(env, err);
        return 0;
    }
    return reinterpret_cast<jlong>(s);
}

JNIEXPORT void JNICALL
Java_com_tinyasr_lab_engine_TinyAsrNative_nativeSessionSetContext(
    JNIEnv *env, jobject, jlong sessionHandle,
    jstring jTitle, jstring jDescription, jstring jCaption, jfloat score
) {
    auto *s = reinterpret_cast<tinyasr_session *>(sessionHandle);
    if (s == nullptr) return;
    JStringUtf title(env, jTitle);
    JStringUtf desc(env, jDescription);
    JStringUtf caption(env, jCaption);
    tinyasr_session_set_context(s, title.c_str(), desc.c_str(), caption.c_str(), score);
}

JNIEXPORT jstring JNICALL
Java_com_tinyasr_lab_engine_TinyAsrNative_nativeSessionPush(
    JNIEnv *env, jobject, jlong sessionHandle, jfloatArray jPcm, jint length
) {
    auto *s = reinterpret_cast<tinyasr_session *>(sessionHandle);
    if (s == nullptr || jPcm == nullptr || length <= 0) {
        return env->NewStringUTF("[]");
    }
    jfloat *pcm = env->GetFloatArrayElements(jPcm, nullptr);
    if (pcm == nullptr) return env->NewStringUTF("[]");
    const char *json = tinyasr_session_push(s, pcm, static_cast<size_t>(length));
    env->ReleaseFloatArrayElements(jPcm, pcm, JNI_ABORT);
    return env->NewStringUTF(json != nullptr ? json : "[]");
}

JNIEXPORT jstring JNICALL
Java_com_tinyasr_lab_engine_TinyAsrNative_nativeSessionFinish(
    JNIEnv *env, jobject, jlong sessionHandle
) {
    auto *s = reinterpret_cast<tinyasr_session *>(sessionHandle);
    if (s == nullptr) return env->NewStringUTF("[]");
    const char *json = tinyasr_session_finish(s);
    return env->NewStringUTF(json != nullptr ? json : "[]");
}

JNIEXPORT jstring JNICALL
Java_com_tinyasr_lab_engine_TinyAsrNative_nativeSessionLang(
    JNIEnv *env, jobject, jlong sessionHandle
) {
    auto *s = reinterpret_cast<const tinyasr_session *>(sessionHandle);
    const char *lang = tinyasr_session_lang(s);
    return env->NewStringUTF(lang != nullptr ? lang : "");
}

JNIEXPORT void JNICALL
Java_com_tinyasr_lab_engine_TinyAsrNative_nativeSessionFree(
    JNIEnv *, jobject, jlong sessionHandle
) {
    auto *s = reinterpret_cast<tinyasr_session *>(sessionHandle);
    if (s != nullptr) {
        tinyasr_session_free(s);
    }
}

// --- Offline File Transcription ---

JNIEXPORT jlong JNICALL
Java_com_tinyasr_lab_engine_TinyAsrNative_nativeFileNew(
    JNIEnv *env, jobject, jlong modelHandle, jstring jLang, jint beam
) {
    auto *m = reinterpret_cast<const tinyasr_models *>(modelHandle);
    JStringUtf lang(env, jLang);
    char err[512] = {0};
    tinyasr_file *f = tinyasr_file_new(
        m,
        lang.c_str(),
        beam >= 0 ? static_cast<uint32_t>(beam) : 0u,
        err,
        sizeof(err)
    );
    if (f == nullptr) {
        LOGE("tinyasr_file_new failed: %s", err);
        throwRuntime(env, err);
        return 0;
    }
    return reinterpret_cast<jlong>(f);
}

JNIEXPORT void JNICALL
Java_com_tinyasr_lab_engine_TinyAsrNative_nativeFileSetContext(
    JNIEnv *env, jobject, jlong fileHandle,
    jstring jTitle, jstring jDescription, jstring jCaption, jfloat score
) {
    auto *f = reinterpret_cast<tinyasr_file *>(fileHandle);
    if (f == nullptr) return;
    JStringUtf title(env, jTitle);
    JStringUtf desc(env, jDescription);
    JStringUtf caption(env, jCaption);
    tinyasr_file_set_context(f, title.c_str(), desc.c_str(), caption.c_str(), score);
}

JNIEXPORT void JNICALL
Java_com_tinyasr_lab_engine_TinyAsrNative_nativeFilePush(
    JNIEnv *env, jobject, jlong fileHandle, jfloatArray jPcm, jint offset, jint length
) {
    auto *f = reinterpret_cast<tinyasr_file *>(fileHandle);
    if (f == nullptr || jPcm == nullptr || length <= 0) return;
    jfloat *pcm = env->GetFloatArrayElements(jPcm, nullptr);
    if (pcm == nullptr) return;
    tinyasr_file_push(f, pcm + offset, static_cast<size_t>(length));
    env->ReleaseFloatArrayElements(jPcm, pcm, JNI_ABORT);
}

JNIEXPORT void JNICALL
Java_com_tinyasr_lab_engine_TinyAsrNative_nativeFileFinish(JNIEnv *, jobject, jlong fileHandle) {
    auto *f = reinterpret_cast<tinyasr_file *>(fileHandle);
    if (f != nullptr) tinyasr_file_finish(f);
}

JNIEXPORT jstring JNICALL
Java_com_tinyasr_lab_engine_TinyAsrNative_nativeFileNext(JNIEnv *env, jobject, jlong fileHandle) {
    auto *f = reinterpret_cast<tinyasr_file *>(fileHandle);
    if (f == nullptr) return nullptr;
    const char *json = tinyasr_file_next(f);
    return json != nullptr ? env->NewStringUTF(json) : nullptr;
}

JNIEXPORT jfloat JNICALL
Java_com_tinyasr_lab_engine_TinyAsrNative_nativeFileProgress(JNIEnv *, jobject, jlong fileHandle) {
    auto *f = reinterpret_cast<const tinyasr_file *>(fileHandle);
    return tinyasr_file_progress(f);
}

JNIEXPORT jfloat JNICALL
Java_com_tinyasr_lab_engine_TinyAsrNative_nativeFilePosition(JNIEnv *, jobject, jlong fileHandle) {
    auto *f = reinterpret_cast<const tinyasr_file *>(fileHandle);
    return tinyasr_file_position(f);
}

JNIEXPORT void JNICALL
Java_com_tinyasr_lab_engine_TinyAsrNative_nativeFileFree(JNIEnv *, jobject, jlong fileHandle) {
    auto *f = reinterpret_cast<tinyasr_file *>(fileHandle);
    if (f != nullptr) tinyasr_file_free(f);
}

// --- TinyLID Spoken Language Identification ---

JNIEXPORT jlong JNICALL
Java_com_tinyasr_lab_engine_TinyAsrNative_nativeLidLoadFile(
    JNIEnv *env, jobject, jstring jLidPath, jstring jVadPath
) {
    JStringUtf lidPath(env, jLidPath);
    std::vector<uint8_t> lidBytes;
    if (!readFileBytes(lidPath.c_str(), lidBytes)) {
        throwRuntime(env, "Failed to read tinylid.bin");
        return 0;
    }
    TinylidModel *m = tinylid_load(lidBytes.data(), lidBytes.size());
    if (m == nullptr) {
        throwRuntime(env, "tinylid_load returned NULL (invalid model)");
        return 0;
    }
    if (jVadPath != nullptr) {
        JStringUtf vadPath(env, jVadPath);
        std::vector<uint8_t> vadBytes;
        if (readFileBytes(vadPath.c_str(), vadBytes)) {
            tinylid_set_vad(m, vadBytes.data(), vadBytes.size());
        }
    }
    LOGI("Loaded TinyLID model (%u languages)", tinylid_num_languages(m));
    return reinterpret_cast<jlong>(m);
}

JNIEXPORT void JNICALL
Java_com_tinyasr_lab_engine_TinyAsrNative_nativeLidSetThreads(
    JNIEnv *, jobject, jlong handle, jint threads
) {
    auto *m = reinterpret_cast<TinylidModel *>(handle);
    if (m != nullptr && threads >= 1) {
        tinylid_set_threads(m, static_cast<uint32_t>(threads));
    }
}

JNIEXPORT jobjectArray JNICALL
Java_com_tinyasr_lab_engine_TinyAsrNative_nativeLidLanguages(JNIEnv *env, jobject, jlong handle) {
    auto *m = reinterpret_cast<const TinylidModel *>(handle);
    uint32_t count = m != nullptr ? tinylid_num_languages(m) : 0;
    jclass strClass = env->FindClass("java/lang/String");
    jobjectArray arr = env->NewObjectArray(static_cast<jsize>(count), strClass, nullptr);
    for (uint32_t i = 0; i < count; ++i) {
        const char *code = tinylid_language(m, i);
        jstring jCode = env->NewStringUTF(code != nullptr ? code : "");
        env->SetObjectArrayElement(arr, static_cast<jsize>(i), jCode);
        env->DeleteLocalRef(jCode);
    }
    return arr;
}

JNIEXPORT jfloatArray JNICALL
Java_com_tinyasr_lab_engine_TinyAsrNative_nativeLidExtractSpeech(
    JNIEnv *env, jobject, jlong handle, jfloatArray jPcm
) {
    auto *m = reinterpret_cast<const TinylidModel *>(handle);
    if (m == nullptr || jPcm == nullptr) return env->NewFloatArray(0);
    jsize len = env->GetArrayLength(jPcm);
    if (len <= 0) return env->NewFloatArray(0);

    jfloat *pcm = env->GetFloatArrayElements(jPcm, nullptr);
    std::vector<float> out(static_cast<size_t>(len));
    int64_t written = tinylid_speech(m, pcm, static_cast<size_t>(len), out.data());
    env->ReleaseFloatArrayElements(jPcm, pcm, JNI_ABORT);

    if (written <= 0) return env->NewFloatArray(0);
    jfloatArray res = env->NewFloatArray(static_cast<jsize>(written));
    env->SetFloatArrayRegion(res, 0, static_cast<jsize>(written), out.data());
    return res;
}

JNIEXPORT jfloatArray JNICALL
Java_com_tinyasr_lab_engine_TinyAsrNative_nativeLidPredict(
    JNIEnv *env, jobject, jlong handle, jfloatArray jPcm, jint sampleRate,
    jboolean exact, jstring jRestrictLangs
) {
    auto *m = reinterpret_cast<const TinylidModel *>(handle);
    if (m == nullptr || jPcm == nullptr) return env->NewFloatArray(0);
    uint32_t numLangs = tinylid_num_languages(m);
    jsize len = env->GetArrayLength(jPcm);
    if (numLangs == 0 || len <= 0) return env->NewFloatArray(0);

    std::vector<float> probs(numLangs, 0.0f);
    jfloat *pcm = env->GetFloatArrayElements(jPcm, nullptr);
    int32_t rc = tinylid_predict_parallel(
        m, pcm, static_cast<size_t>(len),
        static_cast<uint32_t>(sampleRate),
        exact ? 1 : 0,
        probs.data()
    );
    env->ReleaseFloatArrayElements(jPcm, pcm, JNI_ABORT);
    if (rc != 0) return env->NewFloatArray(0);

    if (jRestrictLangs != nullptr) {
        JStringUtf restrictStr(env, jRestrictLangs);
        if (restrictStr.c_str() != nullptr && restrictStr.c_str()[0] != '\0') {
            tinylid_restrict(m, probs.data(), restrictStr.c_str(), probs.data());
        }
    }

    jfloatArray res = env->NewFloatArray(static_cast<jsize>(numLangs));
    env->SetFloatArrayRegion(res, 0, static_cast<jsize>(numLangs), probs.data());
    return res;
}

JNIEXPORT jstring JNICALL
Java_com_tinyasr_lab_engine_TinyAsrNative_nativeLidDetect(
    JNIEnv *env, jobject, jlong handle, jfloatArray jPcm, jstring jCandidates
) {
    auto *m = reinterpret_cast<const TinylidModel *>(handle);
    if (m == nullptr || jPcm == nullptr) return nullptr;
    jsize len = env->GetArrayLength(jPcm);
    if (len <= 0) return nullptr;

    JStringUtf candidates(env, jCandidates);
    char langOut[64] = {0};
    float prob = 0.0f;

    jfloat *pcm = env->GetFloatArrayElements(jPcm, nullptr);
    int32_t rc = tinylid_detect(
        m, pcm, static_cast<size_t>(len),
        candidates.c_str(),
        langOut, sizeof(langOut), &prob
    );
    env->ReleaseFloatArrayElements(jPcm, pcm, JNI_ABORT);

    if (rc != 1) return nullptr;
    char buf[96];
    std::snprintf(buf, sizeof(buf), "%s|%.6f", langOut, prob);
    return env->NewStringUTF(buf);
}

JNIEXPORT void JNICALL
Java_com_tinyasr_lab_engine_TinyAsrNative_nativeLidFree(JNIEnv *, jobject, jlong handle) {
    auto *m = reinterpret_cast<TinylidModel *>(handle);
    if (m != nullptr) tinylid_free(m);
}

} // extern "C"
