#include <jni.h>
#include <android/log.h>
#include <algorithm>
#include <cstdint>
#include <cstring>
#include <string>
#include <vector>

#include "net.h"
#include "gpu.h"

namespace {

constexpr const char* kTag = "NcnnEnhancer";

struct NcnnContext {
    ncnn::Net net;
    std::string inputName;
    std::string outputName;
    bool usingVulkan = false;
    std::vector<uint8_t> tileInRgba;
    std::vector<uint8_t> tileOutRgba;
};

bool loadModel(NcnnContext* ctx, const char* paramPath, const char* binPath, bool tryVulkan) {
    ctx->net.clear();
    ctx->net.opt = ncnn::Option();
    ctx->net.opt.num_threads = 4;
    ctx->net.opt.use_fp16_packed = true;
    ctx->net.opt.use_fp16_storage = true;
    ctx->net.opt.use_fp16_arithmetic = true;

    const int gpuCount = tryVulkan ? ncnn::get_gpu_count() : 0;
    ctx->usingVulkan = gpuCount > 0;
    ctx->net.opt.use_vulkan_compute = ctx->usingVulkan;

    if (ctx->net.load_param(paramPath) != 0) {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "Failed to load param: %s", paramPath);
        return false;
    }
    if (ctx->net.load_model(binPath) != 0) {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "Failed to load bin: %s", binPath);
        return false;
    }

    const auto& inNames = ctx->net.input_names();
    const auto& outNames = ctx->net.output_names();
    ctx->inputName = inNames.empty() ? "data" : inNames[0];
    ctx->outputName = outNames.empty() ? "output" : outNames[outNames.size() - 1];
    return true;
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_client_xvideos_common_videoplayer_export_NcnnUpscaler_nativeCreate(
    JNIEnv* env,
    jobject /* thiz */,
    jstring jParamPath,
    jstring jBinPath,
    jboolean tryVulkan
) {
    const char* paramPath = env->GetStringUTFChars(jParamPath, nullptr);
    const char* binPath = env->GetStringUTFChars(jBinPath, nullptr);

    auto* ctx = new NcnnContext();
    bool ok = loadModel(ctx, paramPath, binPath, tryVulkan == JNI_TRUE);
    if (!ok && tryVulkan == JNI_TRUE) {
        ok = loadModel(ctx, paramPath, binPath, false);
    }

    env->ReleaseStringUTFChars(jParamPath, paramPath);
    env->ReleaseStringUTFChars(jBinPath, binPath);

    if (!ok) {
        delete ctx;
        return 0;
    }
    return reinterpret_cast<jlong>(ctx);
}

JNIEXPORT jboolean JNICALL
Java_com_client_xvideos_common_videoplayer_export_NcnnUpscaler_nativeIsVulkan(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    auto* ctx = reinterpret_cast<NcnnContext*>(handle);
    return (ctx != nullptr && ctx->usingVulkan) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_client_xvideos_common_videoplayer_export_NcnnUpscaler_nativeProcessRgba(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jobject inputBuffer,
    jint width,
    jint height,
    jobject outputBuffer,
    jint outputCapacityBytes,
    jint tileSize,
    jint pad
) {
    auto* ctx = reinterpret_cast<NcnnContext*>(handle);
    if (ctx == nullptr || width <= 0 || height <= 0 || tileSize <= 0) {
        return -1;
    }

    const auto* src = static_cast<const uint8_t*>(env->GetDirectBufferAddress(inputBuffer));
    auto* dst = static_cast<uint8_t*>(env->GetDirectBufferAddress(outputBuffer));
    if (src == nullptr || dst == nullptr) {
        return -2;
    }

    const float normVals[3] = {1.0f / 255.0f, 1.0f / 255.0f, 1.0f / 255.0f};
    const float denormVals[3] = {255.0f, 255.0f, 255.0f};

    int detectedScale = 0;

    for (int y = 0; y < height; y += tileSize) {
        const int validH = std::min(tileSize, height - y);
        const int inY0 = std::max(0, y - pad);
        const int inY1 = std::min(height, y + validH + pad);
        const int inH = inY1 - inY0;

        for (int x = 0; x < width; x += tileSize) {
            const int validW = std::min(tileSize, width - x);
            const int inX0 = std::max(0, x - pad);
            const int inX1 = std::min(width, x + validW + pad);
            const int inW = inX1 - inX0;

            ctx->tileInRgba.resize(static_cast<size_t>(inW) * inH * 4);
            for (int row = 0; row < inH; ++row) {
                const uint8_t* srcRow = src + (static_cast<size_t>(inY0 + row) * width + inX0) * 4;
                uint8_t* dstRow = ctx->tileInRgba.data() + static_cast<size_t>(row) * inW * 4;
                std::memcpy(dstRow, srcRow, static_cast<size_t>(inW) * 4);
            }

            ncnn::Mat in = ncnn::Mat::from_pixels(
                ctx->tileInRgba.data(),
                ncnn::Mat::PIXEL_RGBA2RGB,
                inW,
                inH
            );
            in.substract_mean_normalize(nullptr, normVals);

            ncnn::Extractor ex = ctx->net.create_extractor();
            if (ex.input(ctx->inputName.c_str(), in) != 0) {
                return -3;
            }

            ncnn::Mat out;
            if (ex.extract(ctx->outputName.c_str(), out) != 0) {
                return -4;
            }

            if (out.empty() || out.w < inW || out.h < inH) {
                return -5;
            }

            const int scale = std::max(1, out.w / inW);
            if (detectedScale == 0) {
                detectedScale = scale;
                const int64_t requiredBytes = static_cast<int64_t>(width) * scale * height * scale * 4;
                if (requiredBytes > outputCapacityBytes) {
                    return -6;
                }
            }

            out.substract_mean_normalize(nullptr, denormVals);
            ctx->tileOutRgba.resize(static_cast<size_t>(out.w) * out.h * 4);
            out.to_pixels(ctx->tileOutRgba.data(), ncnn::Mat::PIXEL_RGB2RGBA);

            const int outPadLeft = (x - inX0) * scale;
            const int outPadTop = (y - inY0) * scale;
            const int outValidW = validW * scale;
            const int outValidH = validH * scale;
            const int outFullW = width * scale;

            for (int row = 0; row < outValidH; ++row) {
                const uint8_t* tileRow = ctx->tileOutRgba.data() +
                    (static_cast<size_t>(outPadTop + row) * out.w + outPadLeft) * 4;
                uint8_t* finalRow = dst +
                    (static_cast<size_t>(y * scale + row) * outFullW + x * scale) * 4;
                std::memcpy(finalRow, tileRow, static_cast<size_t>(outValidW) * 4);
            }
        }
    }

    return detectedScale;
}

JNIEXPORT void JNICALL
Java_com_client_xvideos_common_videoplayer_export_NcnnUpscaler_nativeRelease(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    auto* ctx = reinterpret_cast<NcnnContext*>(handle);
    delete ctx;
}

} // extern "C"
