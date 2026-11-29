#include <android/log.h>
#include <dlfcn.h>
#include <jni.h>

#include <algorithm>
#include <array>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <memory>
#include <new>
#include <vector>

#include "third_party/open-svpflow/open_svpflow.h"

namespace {

// These rates define a grid between two source frames. Media3 owns the MP4 timestamps.
constexpr int SOURCE_RATE = 30;
constexpr int PHASES = 120;
constexpr int PHASE_RATE = SOURCE_RATE * PHASES;

int padded(int size, int blockSize) {
    // Leave enough room for two search levels after halving the YUV420 frame.
    return std::max(blockSize * 8, (size + 3) & ~3);
}

uint8_t byte(int value) {
    return static_cast<uint8_t>(std::clamp(value, 0, 255));
}

bool reportError(const char* stage) {
    __android_log_print(ANDROID_LOG_ERROR, "OpenSVPFlow", "%s: %s", stage, osvp_error());
    return false;
}

struct FramePair {
    int width;
    int height;
    std::array<std::vector<uint8_t>, 2> frames;

    static int32_t read(void* user, int32_t index, uint8_t* const planes[3], const ptrdiff_t strides[3]) {
        if (index < 0 || index >= 2) return -1;
        const auto& pair = *static_cast<const FramePair*>(user);
        const uint8_t* input = pair.frames[index].data();
        for (int plane = 0; plane < 3; ++plane) {
            const int columns = plane == 0 ? pair.width : pair.width / 2;
            const int rows = plane == 0 ? pair.height : pair.height / 2;
            for (int row = 0; row < rows; ++row) {
                std::memcpy(planes[plane] + row * strides[plane], input, columns);
                input += columns;
            }
        }
        return 0;
    }

    static void release(void* user) { delete static_cast<FramePair*>(user); }
};

struct Engine {
    int width;
    int height;
    osvp_context* context = nullptr;
    osvp_clip* output = nullptr;
    int blockSize = 16;
    bool half = true;
    void* renderer = nullptr;
    std::array<char, 96> superOptions{};
    std::array<char, 128> analyseOptions{};
    std::array<char, 256> smoothOptions{};

    ~Engine() {
        osvp_clip_free(output);
        osvp_destroy(context);
        if (renderer) dlclose(renderer);
    }

    std::vector<uint8_t> toYuv(const uint8_t* rgba, int columns, int rows) const {
        const int area = columns * rows;
        std::vector<uint8_t> frame(area * 3 / 2);
        uint8_t* luma = frame.data();
        uint8_t* u = luma + area;
        uint8_t* v = u + area / 4;
        // Full-range BT.709. Average RGB over each 2x2 block before sampling chroma.
        for (int y = 0; y < rows; y += 2) {
            for (int x = 0; x < columns; x += 2) {
                int red = 0;
                int green = 0;
                int blue = 0;
                for (int dy = 0; dy < 2; ++dy) {
                    const uint8_t* row = rgba + std::min(y + dy, height - 1) * width * 4;
                    for (int dx = 0; dx < 2; ++dx) {
                        const uint8_t* pixel = row + std::min(x + dx, width - 1) * 4;
                        luma[(y + dy) * columns + x + dx] = (54 * pixel[0] + 183 * pixel[1] + 19 * pixel[2] + 128) >> 8;
                        red += pixel[0];
                        green += pixel[1];
                        blue += pixel[2];
                    }
                }
                *u++ = byte(128 + ((-29 * red - 99 * green + 128 * blue + 512) >> 10));
                *v++ = byte(128 + ((128 * red - 116 * green - 12 * blue + 512) >> 10));
            }
        }
        return frame;
    }

    bool prepare(const uint8_t* before, const uint8_t* after) {
        osvp_clip_free(output);
        output = nullptr;
        const int columns = padded(width, blockSize);
        const int rows = padded(height, blockSize);
        auto pair = std::make_unique<FramePair>(FramePair{
            columns, rows, {toYuv(before, columns, rows), toYuv(after, columns, rows)},
        });
        const osvp_video_info info{OSVP_YUV420P8, columns, rows, SOURCE_RATE, 1, 2};
        auto* input = osvp_source(context, &info, FramePair::read, FramePair::release, pair.get());
        if (!input) return reportError("Source");
        pair.release();  // The native graph owns the frames while its workers can read them.

        output = osvp_smooth_fps(context, input, superOptions.data(), analyseOptions.data(), smoothOptions.data(), half);
        osvp_clip_free(input);
        if (!output) return reportError("SmoothFps");
        if (renderer) {
            const auto contextLookup = reinterpret_cast<void* (*)()>(dlsym(renderer, "osvp_cl_context_any_v1"));
            if (!contextLookup || !contextLookup()) {
                __android_log_print(ANDROID_LOG_ERROR, "OpenSVPFlow", "GPU renderer did not initialize");
                return false;
            }
        }
        return true;
    }

    bool render(float fraction, uint8_t* rgba) const {
        if (!output || !(fraction > 0.0f && fraction < 1.0f)) return false;
        const int phase = std::clamp(static_cast<int>(std::round(fraction * PHASES)), 1, PHASES - 1);
        // No speculative reads into the unused phases of this pair.
        osvp_clip_set_end(output, phase);
        const auto* frame = osvp_get_frame(output, phase);
        if (!frame) return reportError("Frame");

        const auto* luma = osvp_frame_data(frame, 0);
        const auto* u = osvp_frame_data(frame, 1);
        const auto* v = osvp_frame_data(frame, 2);
        const auto yStride = osvp_frame_stride(frame, 0);
        const auto uStride = osvp_frame_stride(frame, 1);
        const auto vStride = osvp_frame_stride(frame, 2);
        for (int y = 0; y < height; ++y) {
            const auto* yRow = luma + y * yStride;
            const auto* uRow = u + (y / 2) * uStride;
            const auto* vRow = v + (y / 2) * vStride;
            for (int x = 0; x < width; ++x, rgba += 4) {
                const int cb = uRow[x / 2] - 128;
                const int cr = vRow[x / 2] - 128;
                rgba[0] = byte(yRow[x] + ((403 * cr + 128) >> 8));
                rgba[1] = byte(yRow[x] + ((-48 * cb - 120 * cr + 128) >> 8));
                rgba[2] = byte(yRow[x] + ((475 * cb + 128) >> 8));
                rgba[3] = 255;
            }
        }
        osvp_frame_free(frame);
        return true;
    }
};

uint8_t* pixels(JNIEnv* env, jobject buffer, const Engine& engine) {
    if (!buffer || env->GetDirectBufferCapacity(buffer) < engine.width * engine.height * 4) return nullptr;
    return static_cast<uint8_t*>(env->GetDirectBufferAddress(buffer));
}

}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_client_xvideos_r_common_export_OpenSvpFlow_open(
        JNIEnv* env, jobject, jstring directory, jint width, jint height, jboolean gpu, jint fast,
        jboolean half, jint blockSize, jint overlap, jint pel, jboolean exact, jboolean sceneBlend) {
    if (!directory || width <= 0 || height <= 0 || width > 1920 || height > 1920 || width * height > 1920 * 1080) return 0;
    auto engine = std::unique_ptr<Engine>(new (std::nothrow) Engine{width, height});
    if (!engine) return 0;
    engine->half = half;
    engine->blockSize = blockSize == 8 || blockSize == 32 ? blockSize : 16;
    fast = std::clamp(fast, 0, 3);
    std::snprintf(engine->superOptions.data(), engine->superOptions.size(), "{pel:%d,gpu:%d,lean:%s,fast:%d}",
                  pel == 2 ? 2 : 1, int(gpu), gpu && !exact ? "true" : "false", fast);
    std::snprintf(engine->analyseOptions.data(), engine->analyseOptions.size(), "{exact:%s,block:{w:%d,overlap:%d},fast:%d}",
                  !gpu || exact ? "true" : "false", engine->blockSize, std::clamp(overlap, 0, 3), fast);
    std::snprintf(engine->smoothOptions.data(), engine->smoothOptions.size(),
                  "{rate:{num:%d,den:1,abs:true},algo:23,mask:{cover:80,area:0,area_sharp:1.2},"
                  "scene:{blend:%s,mode:0,limits:{blocks:50}},fast:%d}", PHASE_RATE, sceneBlend ? "true" : "false", fast);
    const char* path = env->GetStringUTFChars(directory, nullptr);
    if (!path) return 0;
    osvp_set_threads(4);
    engine->context = osvp_create(path);
    if (gpu && engine->context) {
        std::array<char, 4096> rendererPath{};
        const int size = std::snprintf(rendererPath.data(), rendererPath.size(), "%s/libsvpflow2_vs.so", path);
        if (size > 0 && size < static_cast<int>(rendererPath.size())) {
            engine->renderer = dlopen(rendererPath.data(), RTLD_NOW | RTLD_NOLOAD);
        }
    }
    env->ReleaseStringUTFChars(directory, path);
    if (!engine->context) {
        reportError("Context");
        return 0;
    }
    if (gpu && !engine->renderer) return 0;
    return reinterpret_cast<jlong>(engine.release());
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_client_xvideos_r_common_export_OpenSvpFlow_canUseGpu(JNIEnv*, jobject) {
    auto* library = dlopen("libOpenCL.so", RTLD_NOW | RTLD_LOCAL);
    if (!library) return JNI_FALSE;
    const auto platforms = reinterpret_cast<int (*)(unsigned, void**, unsigned*)>(dlsym(library, "clGetPlatformIDs"));
    const auto devices = reinterpret_cast<int (*)(void*, uint64_t, unsigned, void**, unsigned*)>(
        dlsym(library, "clGetDeviceIDs"));
    void* platform = nullptr;
    unsigned count = 0;
    constexpr uint64_t CL_DEVICE_TYPE_GPU = 1u << 2;
    const bool available = platforms && devices && platforms(1, &platform, nullptr) == 0 &&
        devices(platform, CL_DEVICE_TYPE_GPU, 0, nullptr, &count) == 0 && count > 0;
    dlclose(library);
    return available;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_client_xvideos_r_common_export_OpenSvpFlow_prepare(JNIEnv* env, jobject, jlong handle, jobject previous, jobject current) {
    const auto engine = reinterpret_cast<Engine*>(handle);
    if (!engine) return JNI_FALSE;
    const auto* before = pixels(env, previous, *engine);
    const auto* after = pixels(env, current, *engine);
    try {
        return before && after && engine->prepare(before, after);
    } catch (const std::bad_alloc&) {
        __android_log_print(ANDROID_LOG_ERROR, "OpenSVPFlow", "Out of memory preparing source frames");
        return JNI_FALSE;
    }
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_client_xvideos_r_common_export_OpenSvpFlow_render(JNIEnv* env, jobject, jlong handle, jfloat fraction, jobject output) {
    const auto engine = reinterpret_cast<Engine*>(handle);
    if (!engine) return JNI_FALSE;
    auto* rgba = pixels(env, output, *engine);
    return rgba && engine->render(fraction, rgba);
}

extern "C" JNIEXPORT void JNICALL
Java_com_client_xvideos_r_common_export_OpenSvpFlow_close(JNIEnv*, jobject, jlong handle) {
    delete reinterpret_cast<Engine*>(handle);
}
