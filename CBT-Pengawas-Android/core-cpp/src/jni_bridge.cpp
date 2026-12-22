#include <jni.h>
#include <android/log.h>
#include <string>
#include <vector>
#include "bell_synth.hpp"
#include "state_engine.hpp"

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "CBTPengawasCPP", __VA_ARGS__)

namespace {
std::string jstr_to_std(JNIEnv* env, jstring jstr) {
    if (!jstr) return "";
    const char* chars = env->GetStringUTFChars(jstr, nullptr);
    if (!chars) return "";
    std::string s(chars);
    env->ReleaseStringUTFChars(jstr, chars);
    return s;
}
} // namespace

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_exambrow_pengawas_NativeCore_nativeGetEngineVersion(JNIEnv* env, jclass) {
    std::string info = cbt::StateEngine::instance().engine_info();
    LOGI("Initialized: %s", info.c_str());
    return env->NewStringUTF(info.c_str());
}

JNIEXPORT void JNICALL
Java_com_exambrow_pengawas_NativeCore_nativeResetState(JNIEnv*, jclass) {
    cbt::StateEngine::instance().reset();
    LOGI("StateEngine reset.");
}

JNIEXPORT jstring JNICALL
Java_com_exambrow_pengawas_NativeCore_nativeAnalyzeLiveJson(JNIEnv* env, jclass,
                                                            jstring liveJson, jlong localNowMs) {
    std::string input = jstr_to_std(env, liveJson);
    std::string result = cbt::StateEngine::instance().analyze_live_json(input, static_cast<int64_t>(localNowMs));
    return env->NewStringUTF(result.c_str());
}

JNIEXPORT jstring JNICALL
Java_com_exambrow_pengawas_NativeCore_nativeReportNetworkError(JNIEnv* env, jclass, jstring detail) {
    std::string d = jstr_to_std(env, detail);
    std::string result = cbt::StateEngine::instance().report_network_error(d);
    return env->NewStringUTF(result.c_str());
}

JNIEXPORT jlong JNICALL
Java_com_exambrow_pengawas_NativeCore_nativeCalibratedNowMs(JNIEnv*, jclass, jlong localNowMs) {
    return static_cast<jlong>(cbt::StateEngine::instance().calibrated_now_ms(static_cast<int64_t>(localNowMs)));
}

JNIEXPORT jshortArray JNICALL
Java_com_exambrow_pengawas_NativeCore_nativeSynthesizeBellPcm(JNIEnv* env, jclass,
                                                              jint level, jint sampleRate) {
    auto bell_lvl = static_cast<cbt::BellLevel>(level);
    std::vector<int16_t> pcm = cbt::BellSynthesizer::generate_pcm(bell_lvl, static_cast<int>(sampleRate));
    jshortArray arr = env->NewShortArray(static_cast<jsize>(pcm.size()));
    if (arr && !pcm.empty()) {
        env->SetShortArrayRegion(arr, 0, static_cast<jsize>(pcm.size()),
                                 reinterpret_cast<const jshort*>(pcm.data()));
    }
    return arr;
}

} // extern "C"