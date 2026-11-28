#include <jni.h>

#include <algorithm>
#include <cstdlib>
#include <cstdint>
#include <cstring>
#include <vector>

namespace {
constexpr int modelSide = 384;
constexpr int blockSize = 8;

struct Match {
    int x = 0;
    int y = 0;
};

class AnvilMotion {
public:
    AnvilMotion(int width, int height) : width(width), height(height),
        beforeGray(width * height), afterGray(width * height) {}

    bool estimate(const uint8_t* before, const uint8_t* after, float* grid) {
        const int count = width * height;
        int difference = 0;
        for (int i = 0; i < count; ++i) {
            beforeGray[i] = luma(before + i * 4);
            afterGray[i] = luma(after + i * 4);
            difference += std::abs(int(beforeGray[i]) - afterGray[i]);
        }
        if (difference > 42 * count) return false;
        if (difference == 0 && std::memcmp(before, after, size_t(count) * 4) == 0) return false;

        for (int y = 0; y < height; y += blockSize) {
            for (int x = 0; x < width; x += blockSize) {
                const int centerX = std::min(x + blockSize / 2, width - 1);
                const int centerY = std::min(y + blockSize / 2, height - 1);
                const auto forward = search(beforeGray, afterGray, centerX, centerY);
                const auto backward = search(afterGray, beforeGray, centerX, centerY);
                *grid++ = float(forward.x);
                *grid++ = float(forward.y);
                *grid++ = float(backward.x);
                *grid++ = float(backward.y);
            }
        }
        return true;
    }

private:
    const int width;
    const int height;
    std::vector<uint8_t> beforeGray;
    std::vector<uint8_t> afterGray;

    static uint8_t luma(const uint8_t* pixel) {
        return (pixel[0] * 77 + pixel[1] * 150 + pixel[2] * 29) >> 8;
    }

    int pixel(const std::vector<uint8_t>& image, int x, int y) const {
        return image[std::clamp(y, 0, height - 1) * width + std::clamp(x, 0, width - 1)];
    }

    int cost(const std::vector<uint8_t>& from, const std::vector<uint8_t>& to,
             int x, int y, Match delta) const {
        int error = 2 * (std::abs(delta.x) + std::abs(delta.y));
        for (int iy = -4; iy < 4; iy += 2) {
            for (int ix = -4; ix < 4; ix += 2) {
                const int ax = x + ix;
                const int ay = y + iy;
                error += std::abs(pixel(from, ax, ay) - pixel(to, ax + delta.x, ay + delta.y));
            }
        }
        return error;
    }

    Match search(const std::vector<uint8_t>& from, const std::vector<uint8_t>& to, int x, int y) const {
        Match best;
        int bestCost = cost(from, to, x, y, best);
        if (bestCost == 0) return best;
        for (int step : {1, 8, 4, 2, 1}) {
            const auto seed = best;
            for (int dy = -step; dy <= step; dy += step) {
                for (int dx = -step; dx <= step; dx += step) {
                    if (dx == 0 && dy == 0) continue;
                    const Match candidate{seed.x + dx, seed.y + dy};
                    const int candidateCost = cost(from, to, x, y, candidate);
                    if (candidateCost < bestCost) {
                        best = candidate;
                        bestCost = candidateCost;
                    }
                }
            }
        }
        return best;
    }
};

const uint8_t* pixels(JNIEnv* env, jobject buffer) {
    return static_cast<const uint8_t*>(env->GetDirectBufferAddress(buffer));
}
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_client_xvideos_r_common_export_AnvilMotion_create(JNIEnv*, jobject, jint width, jint height) {
    return reinterpret_cast<jlong>(new AnvilMotion(width, height));
}

extern "C" JNIEXPORT void JNICALL
Java_com_client_xvideos_r_common_export_AnvilMotion_destroy(JNIEnv*, jobject, jlong handle) {
    delete reinterpret_cast<AnvilMotion*>(handle);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_client_xvideos_r_common_export_AnvilMotion_estimate(JNIEnv* env, jobject, jlong handle,
    jobject before, jobject after, jobject vectors) {
    auto* grid = static_cast<float*>(env->GetDirectBufferAddress(vectors));
    return reinterpret_cast<AnvilMotion*>(handle)->estimate(pixels(env, before), pixels(env, after), grid);
}

extern "C" JNIEXPORT void JNICALL
Java_com_client_xvideos_r_common_export_AnvilMotion_packInput(JNIEnv* env, jobject, jobject atlas, jbyteArray input) {
    const auto* rgba = pixels(env, atlas);
    auto* data = env->GetByteArrayElements(input, nullptr);
    if (!data) return;
    auto* tensor = data;
    for (int y = 0; y < modelSide; ++y) {
        const auto* before = rgba + y * modelSide * 8;
        const auto* after = before + modelSide * 4;
        for (int x = 0; x < modelSide; ++x) {
            for (int c = 0; c < 3; ++c) {
                tensor[c] = jbyte(int(before[c]) - 128);
                tensor[c + 3] = jbyte(int(after[c]) - 128);
            }
            tensor += 6;
            before += 4;
            after += 4;
        }
    }
    env->ReleaseByteArrayElements(input, data, 0);
}

extern "C" JNIEXPORT void JNICALL
Java_com_client_xvideos_r_common_export_AnvilMotion_packResidual(JNIEnv* env, jobject, jbyteArray residual,
    jobject texture) {
    auto* data = env->GetByteArrayElements(residual, nullptr);
    if (!data) return;
    auto* rgba = static_cast<uint8_t*>(env->GetDirectBufferAddress(texture));
    for (int i = 0; i < modelSide * modelSide; ++i) {
        rgba[i * 4] = uint8_t(int(data[i * 3]) + 128);
        rgba[i * 4 + 1] = uint8_t(int(data[i * 3 + 1]) + 128);
        rgba[i * 4 + 2] = uint8_t(int(data[i * 3 + 2]) + 128);
        rgba[i * 4 + 3] = 255;
    }
    env->ReleaseByteArrayElements(residual, data, JNI_ABORT);
}
