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
