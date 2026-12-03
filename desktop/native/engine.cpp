// The desktop output calls the synth in blocks and writes stereo samples to Java Sound.
#include <algorithm>
#include <cstdint>
#include <memory>

#include "synth/synth.h"

namespace {

std::unique_ptr<interchange::Synth> synth;

interchange::Synth* activeSynth() { return synth.get(); }

}  // namespace

#include "synth/synth_jni.h"

extern "C" {

JNIEXPORT void JNICALL
Java_com_rm_interchange_audio_Synth_create(JNIEnv*, jobject, jint rate, jint voiceBudget) {
    if (!synth) synth = std::make_unique<interchange::Synth>(static_cast<float>(rate), voiceBudget);
    else synth->setSampleRate(static_cast<float>(rate));
}

JNIEXPORT void JNICALL
Java_com_rm_interchange_audio_Synth_render(JNIEnv* env, jobject, jbyteArray bytes) {
    constexpr int frames = 512;
    float samples[frames * 2];
    jbyte pcm[frames * 4];
    activeSynth()->render(samples, frames);
    for (int i = 0; i < frames * 2; ++i) {
        const auto sample = static_cast<int16_t>(std::clamp(samples[i], -1.0f, 1.0f) * 32767.0f);
        pcm[i * 2] = static_cast<jbyte>(sample & 0xff);
        pcm[i * 2 + 1] = static_cast<jbyte>(static_cast<uint16_t>(sample) >> 8);
    }
    env->SetByteArrayRegion(bytes, 0, frames * 4, pcm);
}

}  // extern "C"

#ifdef __linux__
#include <dlfcn.h>

namespace {

// Load the PulseAudio client at runtime so the same build can run with Java Sound alone.
struct PulseStream;
struct PulseSampleSpec { int format; uint32_t rate; uint8_t channels; };
struct PulseBufferAttr { uint32_t maxlength, tlength, prebuf, minreq, fragsize; };
constexpr int PulsePlayback = 1;
constexpr int PulseSigned16LE = 3;
constexpr uint32_t PulseDefault = UINT32_MAX;

struct PulseApi {
    void* library = dlopen("libpulse-simple.so.0", RTLD_NOW | RTLD_LOCAL);
    using Open = PulseStream* (*)(const char*, const char*, int, const char*, const char*,
                                  const PulseSampleSpec*, const void*, const PulseBufferAttr*, int*);
    using Write = int (*)(PulseStream*, const void*, size_t, int*);
    using Close = void (*)(PulseStream*);
    Open open = library ? reinterpret_cast<Open>(dlsym(library, "pa_simple_new")) : nullptr;
    Write write = library ? reinterpret_cast<Write>(dlsym(library, "pa_simple_write")) : nullptr;
    Close close = library ? reinterpret_cast<Close>(dlsym(library, "pa_simple_free")) : nullptr;
};

PulseApi& pulseApi() {
    static PulseApi api;
    return api;
}

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_rm_interchange_audio_Synth_openPulse(JNIEnv* env, jobject, jstring sink) {
    auto& api = pulseApi();
    if (!api.open || !api.write || !api.close) return 0;
    const PulseSampleSpec format{PulseSigned16LE, 48000, 2};
    const PulseBufferAttr buffer{PulseDefault, 8192, PulseDefault, PulseDefault, PulseDefault};
    const char* name = sink ? env->GetStringUTFChars(sink, nullptr) : nullptr;
    if (sink && !name) return 0;
    auto* stream = api.open(nullptr, "Interchange", PulsePlayback, name, "Game audio",
                            &format, nullptr, &buffer, nullptr);
    if (name) env->ReleaseStringUTFChars(sink, name);
    return reinterpret_cast<jlong>(stream);
}

JNIEXPORT jboolean JNICALL
Java_com_rm_interchange_audio_Synth_writePulse(JNIEnv* env, jobject, jlong handle, jbyteArray samples) {
    jbyte bytes[512 * 4];
    env->GetByteArrayRegion(samples, 0, sizeof(bytes), bytes);
    return pulseApi().write(reinterpret_cast<PulseStream*>(handle), bytes, sizeof(bytes), nullptr) == 0;
}

JNIEXPORT void JNICALL
Java_com_rm_interchange_audio_Synth_closePulse(JNIEnv*, jobject, jlong handle) {
    pulseApi().close(reinterpret_cast<PulseStream*>(handle));
}

}  // extern "C"
#endif
