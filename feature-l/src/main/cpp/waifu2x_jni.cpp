#include <android/asset_manager_jni.h>
#include <jni.h>
#include <gpu.h>
#include <net.h>

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

namespace {
constexpr int padding = 7; // UpConv7: шесть свёрток и выходная деконволюция.
constexpr int scale = 2;
constexpr int maxTile = 128;
std::once_flag gpuInitialization;

int channelByte(float value) {
    if (!std::isfinite(value)) return 0;
    return static_cast<int>(std::clamp(value, 0.f, 1.f) * 255.f + 0.5f);
}

int alphaAt(const std::vector<jint>& pixels, int stride, int x, int y) {
    const int left = x / scale + padding - (x % scale == 0 ? 1 : 0);
    const int top = y / scale + padding - (y % scale == 0 ? 1 : 0);
    const int wx = x % scale == 0 ? 3 : 1;
    const int wy = y % scale == 0 ? 3 : 1;
    const auto alpha = [&](int px, int py) {
        return static_cast<int>(static_cast<uint32_t>(pixels[py * stride + px]) >> 24);
    };
    const int upper = alpha(left, top) * (4 - wx) + alpha(left + 1, top) * wx;
    const int lower = alpha(left, top + 1) * (4 - wx) + alpha(left + 1, top + 1) * wx;
    return (upper * (4 - wy) + lower * wy + 8) / 16;
}
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_client_xvideos_l_ui_screens_screenFullScreen_model_LWaifu2xNative_create(
        JNIEnv* env, jobject, jobject assets, jint noiseLevel, jboolean useGpu) {
    AAssetManager* manager = AAssetManager_fromJava(env, assets);
    if (!manager || noiseLevel < -1 || noiseLevel > 3) return 0;

    auto net = std::make_unique<ncnn::Net>();
    net->opt.num_threads = 2;
    net->opt.use_vulkan_compute = useGpu;
    if (useGpu) {
        std::call_once(gpuInitialization, [] { ncnn::create_gpu_instance(); });
        if (ncnn::get_gpu_count() == 0) return 0;
        const int gpuIndex = ncnn::get_default_gpu_index();
        if (ncnn::get_gpu_info(gpuIndex).vendor_id() == 0x13b5) {
            // На Mali этот путь может вернуть повреждённые пиксели без ошибки Vulkan.
            net->opt.use_cooperative_matrix = false;
        }
        net->set_vulkan_device(gpuIndex);
    }
    const std::string weights = noiseLevel < 0
        ? "waifu2x/anime-x2.bin"
        : "waifu2x/anime-noise" + std::to_string(noiseLevel) + "-x2.bin";
    if (net->load_param(manager, "waifu2x/anime-noise1-x2.param") != 0 ||
        net->load_model(manager, weights.c_str()) != 0) return 0;

    return reinterpret_cast<jlong>(net.release());
}

extern "C" JNIEXPORT void JNICALL
Java_com_client_xvideos_l_ui_screens_screenFullScreen_model_LWaifu2xNative_destroy(
        JNIEnv*, jobject, jlong handle) {
    delete reinterpret_cast<ncnn::Net*>(handle);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_client_xvideos_l_ui_screens_screenFullScreen_model_LWaifu2xNative_upscaleTile(
        JNIEnv* env, jobject, jlong handle, jintArray source, jint width, jint height, jintArray target) {
    if (!handle || !source || !target || width < 1 || height < 1 ||
        width > maxTile || height > maxTile) return JNI_FALSE;

    const int inputWidth = width + 2 * padding;
    const int inputHeight = height + 2 * padding;
    const int inputSize = inputWidth * inputHeight;
    const int outputWidth = width * scale;
    const int outputHeight = height * scale;
    const int outputSize = outputWidth * outputHeight;
    if (env->GetArrayLength(source) < inputSize || env->GetArrayLength(target) < outputSize) return JNI_FALSE;

    std::vector<jint> pixels(inputSize);
    env->GetIntArrayRegion(source, 0, inputSize, pixels.data());
    ncnn::Mat input(inputWidth, inputHeight, 3);
    if (input.empty()) return JNI_FALSE;
    float* red = input.channel(0);
    float* green = input.channel(1);
    float* blue = input.channel(2);
    for (int i = 0; i < inputSize; ++i) {
        const auto color = static_cast<uint32_t>(pixels[i]);
        red[i] = ((color >> 16) & 255) / 255.f;
        green[i] = ((color >> 8) & 255) / 255.f;
        blue[i] = (color & 255) / 255.f;
    }

    auto extractor = reinterpret_cast<ncnn::Net*>(handle)->create_extractor();
    ncnn::Mat output;
    if (extractor.input("Input1", input) != 0 || extractor.extract("Eltwise4", output) != 0 ||
        output.w != outputWidth || output.h != outputHeight || output.c != 3 ||
        output.elempack != 1 || output.elemsize != sizeof(float)) return JNI_FALSE;

    const float* outRed = output.channel(0);
    const float* outGreen = output.channel(1);
    const float* outBlue = output.channel(2);
    std::vector<jint> result(outputSize);
    for (int y = 0; y < outputHeight; ++y) {
        for (int x = 0; x < outputWidth; ++x) {
            const int i = y * outputWidth + x;
            const auto alpha = static_cast<uint32_t>(alphaAt(pixels, inputWidth, x, y));
            result[i] = static_cast<jint>((alpha << 24) | (channelByte(outRed[i]) << 16) |
                                         (channelByte(outGreen[i]) << 8) | channelByte(outBlue[i]));
        }
    }
    env->SetIntArrayRegion(target, 0, outputSize, result.data());
    return JNI_TRUE;
}
