#include <jni.h>

#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <memory>
#include <mutex>
#include <vector>

#include "gpu.h"
#include "rife.h"

namespace {
std::mutex engineMutex;
std::unique_ptr<RIFE> engine;
std::vector<uint8_t> previousRgb;
std::vector<uint8_t> currentRgb;
std::vector<uint8_t> generatedRgb;
bool skipPair = false;
bool pairHasVisibleFrames = false;

bool isSceneCut(const uint8_t* previous, const uint8_t* current, int pixels) {
    int difference = 0;
    int samples = 0;
    for (int pixel = 0; pixel < pixels; pixel += 29) {
        for (int channel = 0; channel < 3; ++channel) {
            const int index = pixel * 4 + channel;
            difference += std::abs(int(previous[index]) - int(current[index]));
        }
        ++samples;
    }
    return difference > 3 * 42 * samples;
}

bool belowRgbLevel(const uint8_t* frame, int pixels, int stride, int level) {
    int64_t total = 0;
    int samples = 0;
    for (int pixel = 0; pixel < pixels; pixel += 29) {
        const auto* rgb = frame + pixel * stride;
        total += rgb[0] + rgb[1] + rgb[2];
        ++samples;
    }
    return total <= 3LL * level * samples;
}

void unpackRgb(const uint8_t* rgba, std::vector<uint8_t>& rgb, int pixels) {
    rgb.resize(pixels * 3);
    for (int pixel = 0; pixel < pixels; ++pixel) {
        for (int channel = 0; channel < 3; ++channel) {
            rgb[pixel * 3 + channel] = rgba[pixel * 4 + channel];
        }
    }
}
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_client_xvideos_r_common_export_RifeEngine_load(
    JNIEnv* env, jobject, jstring modelDirectory, jint padding) {
    std::lock_guard lock(engineMutex);
    if (engine) return JNI_TRUE;
    if (padding != 64 && padding != 128) return JNI_FALSE;
    if (ncnn::create_gpu_instance() != 0 || ncnn::get_gpu_count() == 0) return JNI_FALSE;

    const char* directory = env->GetStringUTFChars(modelDirectory, nullptr);
    if (!directory) return JNI_FALSE;
    const std::string path(directory);
    env->ReleaseStringUTFChars(modelDirectory, directory);
    auto model = std::make_unique<RIFE>(ncnn::get_default_gpu_index(), false, false, false, 1, false, true, padding);
    if (model->load(path) != 0) return JNI_FALSE;
    engine = std::move(model);
    return JNI_TRUE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_client_xvideos_r_common_export_RifeEngine_unload(JNIEnv*, jobject) {
    std::lock_guard lock(engineMutex);
    engine.reset();
    std::vector<uint8_t>().swap(previousRgb);
    std::vector<uint8_t>().swap(currentRgb);
    std::vector<uint8_t>().swap(generatedRgb);
    ncnn::destroy_gpu_instance();
}

extern "C" JNIEXPORT jint JNICALL
Java_com_client_xvideos_r_common_export_RifeEngine_interpolate(
    JNIEnv* env, jobject, jobject previous, jobject current, jobject generated,
    jint width, jint height, jfloat fraction, jboolean newPair) {
    std::unique_lock lock(engineMutex, std::try_to_lock);
    if (!lock.owns_lock() || !engine || width < 1 || height < 1 || width > 1920 || height > 1920
        || width * height > 1920 * 1080 || !(fraction > 0.f && fraction < 1.f)) {
        return -1;
    }
    const int pixels = width * height;
    const int rgbaBytes = pixels * 4;
    if (env->GetDirectBufferCapacity(previous) < rgbaBytes
        || env->GetDirectBufferCapacity(current) < rgbaBytes
        || env->GetDirectBufferCapacity(generated) < rgbaBytes) return -1;
    const auto* first = static_cast<const uint8_t*>(env->GetDirectBufferAddress(previous));
    const auto* second = static_cast<const uint8_t*>(env->GetDirectBufferAddress(current));
    auto* output = static_cast<uint8_t*>(env->GetDirectBufferAddress(generated));
    if (!first || !second || !output) return -1;
    if (newPair) {
        skipPair = isSceneCut(first, second, pixels) || std::memcmp(first, second, rgbaBytes) == 0;
        if (!skipPair) {
            pairHasVisibleFrames = !belowRgbLevel(first, pixels, 4, 24) && !belowRgbLevel(second, pixels, 4, 24);
            unpackRgb(first, previousRgb, pixels);
            unpackRgb(second, currentRgb, pixels);
            generatedRgb.resize(pixels * 3);
        }
    }
    if (skipPair) return 0;

    const ncnn::Mat before(width, height, previousRgb.data(), size_t{3}, 1);
    const ncnn::Mat after(width, height, currentRgb.data(), size_t{3}, 1);
    ncnn::Mat midpoint(width, height, generatedRgb.data(), size_t{3}, 1);
    if (engine->process(before, after, fraction, midpoint) != 0) return -1;
    if (pairHasVisibleFrames && belowRgbLevel(generatedRgb.data(), pixels, 3, 4)) return -2;
    for (int pixel = 0; pixel < pixels; ++pixel) {
        for (int channel = 0; channel < 3; ++channel) {
            output[pixel * 4 + channel] = generatedRgb[pixel * 3 + channel];
        }
        output[pixel * 4 + 3] = 255;
    }
    return 1;
}
