// JNI calls shared by Android and desktop. The output backend supplies activeSynth().
#pragma once

#include <algorithm>
#include <jni.h>
#include "synth.h"

extern "C" {

JNIEXPORT void JNICALL
Java_com_rm_interchange_audio_Synth_nativeScene(JNIEnv* env, jobject, jint count, jintArray keys, jintArray recipes,
                                                 jintArray flags, jfloatArray params) {
    if (!activeSynth()) return;
    interchange::Scene scene;
    scene.count = std::min(static_cast<int>(count), interchange::kMaxSceneEntries);
    // Copy only the entries in use onto the stack, not the whole arrays.
    jint k[interchange::kMaxSceneEntries];
    jint r[interchange::kMaxSceneEntries];
    jint f[interchange::kMaxSceneEntries];
    jfloat p[interchange::kMaxSceneEntries * interchange::kParams];
    if (scene.count > 0) {
        env->GetIntArrayRegion(keys, 0, scene.count, k);
        env->GetIntArrayRegion(recipes, 0, scene.count, r);
        env->GetIntArrayRegion(flags, 0, scene.count, f);
        env->GetFloatArrayRegion(params, 0, scene.count * interchange::kParams, p);
    }
    for (int i = 0; i < scene.count; ++i) {
        scene.entries[i].key = k[i];
        scene.entries[i].recipe = r[i];
        scene.entries[i].flags = f[i];
        for (int j = 0; j < interchange::kParams; ++j) scene.entries[i].p[j] = p[i * interchange::kParams + j];
    }
    activeSynth()->publishScene(scene);
}

JNIEXPORT void JNICALL
Java_com_rm_interchange_audio_Synth_nativeEvent(JNIEnv* env, jobject, jint recipe, jint flags, jint seed, jfloat delay,
                                                 jfloatArray params) {
    if (!activeSynth()) return;
    interchange::Event event;
    event.recipe = recipe;
    event.flags = flags;
    event.seed = static_cast<uint32_t>(seed);
    event.delay = delay;
    jfloat* p = env->GetFloatArrayElements(params, nullptr);
    for (int j = 0; j < interchange::kParams; ++j) event.p[j] = p[j];
    env->ReleaseFloatArrayElements(params, p, JNI_ABORT);
    activeSynth()->pushEvent(event);
}

JNIEXPORT void JNICALL
Java_com_rm_interchange_audio_Synth_nativeBusGains(JNIEnv* env, jobject, jfloatArray gains) {
    if (!activeSynth()) return;
    jfloat* g = env->GetFloatArrayElements(gains, nullptr);
    float copy[interchange::bus::COUNT];
    for (int b = 0; b < interchange::bus::COUNT; ++b) copy[b] = g[b];
    env->ReleaseFloatArrayElements(gains, g, JNI_ABORT);
    activeSynth()->setBusGains(copy);
}

JNIEXPORT jboolean JNICALL
Java_com_rm_interchange_audio_Synth_nativeMusicData(JNIEnv* env, jobject, jint track, jbyteArray data) {
    auto* synth = activeSynth();
    if (!synth) return false;
    const auto length = env->GetArrayLength(data);
    jbyte* bytes = env->GetByteArrayElements(data, nullptr);
    if (!bytes) return false;
    const bool installed = synth->recordings().install(track, reinterpret_cast<const unsigned char*>(bytes), length);
    env->ReleaseByteArrayElements(data, bytes, JNI_ABORT);
    return installed;
}

JNIEXPORT void JNICALL
Java_com_rm_interchange_audio_Synth_nativeMusic(JNIEnv*, jobject, jint track) {
    if (auto* synth = activeSynth()) synth->recordings().select(track);
}

JNIEXPORT jint JNICALL
Java_com_rm_interchange_audio_Synth_nativeActiveVoices(JNIEnv*, jobject) {
    return activeSynth() ? activeSynth()->activeVoices() : 0;
}

JNIEXPORT void JNICALL
Java_com_rm_interchange_audio_Synth_nativeRoom(JNIEnv*, jobject, jfloat amount) {
    if (activeSynth()) activeSynth()->setRoom(amount);
}

}  // extern "C"
