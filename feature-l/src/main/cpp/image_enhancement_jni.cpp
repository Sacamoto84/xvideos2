// SPDX-License-Identifier: Apache-2.0
// SVDLUT interpolation follows Kim, Lee and Cho (ICCV 2025).
#include <jni.h>

#include <algorithm>
#include <array>
#include <cmath>
#include <cstdint>

namespace {
constexpr int lutSide = 33;
constexpr int gridSide = 17;
constexpr int tiles = 8;
constexpr int levels = 256;
constexpr int adaptiveSize = 3 * lutSide * lutSide * lutSide;
constexpr int spatialSize = 9 * lutSide * lutSide + 12 + 18 * gridSide * gridSide + 24;
constexpr int claheSize = tiles * tiles * levels + levels;

struct Location {
    int start;
    float fraction;
};

float mix(float a, float b, float t) { return a + (b - a) * t; }

Location location(float position, int side) {
    position = std::clamp(position, 0.f, 1.f) * (side - 1);
    const int start = std::min(static_cast<int>(position), side - 2);
    return {start, position - start};
}

float interpolate(const float* table, int side, Location x, Location y) {
    const float* p = table + y.start * side + x.start;
    return mix(mix(p[0], p[1], x.fraction), mix(p[side], p[side + 1], x.fraction), y.fraction);
}

using Rgb = std::array<float, 3>;

Rgb unpack(uint32_t color) {
    return {((color >> 16) & 255) / 255.f, ((color >> 8) & 255) / 255.f, (color & 255) / 255.f};
}

float luminance(const Rgb& c) { return .2126f * c[0] + .7152f * c[1] + .0722f * c[2]; }

int level(float value) {
    return static_cast<int>(std::clamp(value, 0.f, 1.f) * (levels - 1) + .5f);
}

Rgb adaptive(const float* p, const Rgb& color) {
    const auto r = location(color[0], lutSide);
    const auto g = location(color[1], lutSide);
    const auto b = location(color[2], lutSide);
    constexpr int planeSize = lutSide * lutSide;
    Rgb result;
    for (int c = 0; c < 3; ++c) {
        const float* plane = p + (c * lutSide + b.start) * planeSize;
        result[c] = mix(interpolate(plane, lutSide, r, g),
                        interpolate(plane + planeSize, lutSide, r, g), b.fraction);
    }
    return result;
}

Rgb spatial(const float* lut, const Rgb& color, float x, float y, float amount) {
    constexpr int lutArea = lutSide * lutSide;
    constexpr int gridArea = gridSide * gridSide;
    const float* lutWeights = lut + 9 * lutArea;
    const float* lutBias = lutWeights + 9;
    const float* grid = lutBias + 3;
    const float* gridWeights = grid + 18 * gridArea;
    const float* gridBias = gridWeights + 18;
    const auto col = location(mix(.5f, x, amount), gridSide);
    const auto row = location(mix(.5f, y, amount), gridSide);
    const Location rgb[] = {location(color[0], lutSide), location(color[1], lutSide), location(color[2], lutSide)};
    Rgb result;
    for (int c = 0; c < 3; ++c) {
        const float* table = lut + c * 3 * lutArea;
        result[c] = lutBias[c] + lutWeights[c * 3] * interpolate(table, lutSide, rgb[0], rgb[1])
                    + lutWeights[c * 3 + 1] * interpolate(table + lutArea, lutSide, rgb[0], rgb[2])
                    + lutWeights[c * 3 + 2] * interpolate(table + 2 * lutArea, lutSide, rgb[1], rgb[2]);
        const auto channel = location(color[c], gridSide);
        for (int component = 0; component < 2; ++component) {
            const int index = 2 * c + component;
            const float* map = grid + index * 3 * gridArea;
            const float* weights = gridWeights + index * 3;
            result[c] += gridBias[index] + weights[0] * interpolate(map, gridSide, col, row)
                         + weights[1] * interpolate(map + gridArea, gridSide, col, channel)
                         + weights[2] * interpolate(map + 2 * gridArea, gridSide, row, channel);
        }
    }
    return result;
}

Rgb localContrast(const float* p, const Rgb& color, float x, float y, float vibrance) {
    const auto col = location((x * tiles - .5f) / (tiles - 1), tiles);
    const auto row = location((y * tiles - .5f) / (tiles - 1), tiles);
    const float luma = luminance(color);
    const int bin = level(luma);
    const float* map = p + (row.start * tiles + col.start) * levels + bin;
    const float local = mix(mix(map[0], map[levels], col.fraction),
                            mix(map[tiles * levels], map[(tiles + 1) * levels], col.fraction), row.fraction);
    const float global = p[tiles * tiles * levels + bin];
    const float delta = std::clamp(.65f * (local - luma) + .35f * (global - luma), -.25f, .25f);
    const auto [low, high] = std::minmax_element(color.begin(), color.end());
    const float saturation = *high - *low;
    const float vivid = vibrance * std::min(1.f, 12.f * saturation) * (1.f - saturation);
    return {color[0] + delta + vivid * (color[0] - luma),
            color[1] + delta + vivid * (color[1] - luma),
            color[2] + delta + vivid * (color[2] - luma)};
}
}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_client_xvideos_l_ui_screens_screenFullScreen_model_LImageEnhancementNative_clahe(
        JNIEnv* env, jobject, jintArray preview, jfloat clipLimit) {
    constexpr int side = 256;
    constexpr int tileSide = side / tiles;
    constexpr int tilePixels = tileSide * tileSide;
    if (!preview || env->GetArrayLength(preview) != side * side || clipLimit < 1.f) return nullptr;
    jint* pixels = env->GetIntArrayElements(preview, nullptr);
    if (!pixels) return nullptr;
    std::array<float, claheSize> result{};
    std::array<int, levels> global{};
    const int limit = static_cast<int>(clipLimit * tilePixels / levels);
    for (int row = 0; row < tiles; ++row) {
        for (int col = 0; col < tiles; ++col) {
            std::array<int, levels> hist{};
            for (int y = row * tileSide; y < (row + 1) * tileSide; ++y) {
                for (int x = col * tileSide; x < (col + 1) * tileSide; ++x) {
                    const int bin = level(luminance(unpack(pixels[y * side + x])));
                    ++hist[bin];
                    ++global[bin];
                }
            }
            int excess = 0;
            for (int& count : hist) {
                excess += std::max(0, count - limit);
                count = std::min(count, limit);
            }
            const int uniform = excess / levels;
            const int residual = excess % levels;
            const int step = residual > 0 ? levels / residual : levels;
            int sum = 0;
            float* curve = result.data() + (row * tiles + col) * levels;
            for (int i = 0; i < levels; ++i) {
                sum += hist[i] + uniform + (i % step == 0 && i / step < residual ? 1 : 0);
                curve[i] = static_cast<float>(sum) / tilePixels;
            }
        }
    }
    env->ReleaseIntArrayElements(preview, pixels, JNI_ABORT);
    constexpr int tail = side * side / 40;
    int low = 0;
    for (int count = 0; low < levels - 1 && count + global[low] < tail; ++low) count += global[low];
    int high = levels - 1;
    for (int count = 0; high > 0 && count + global[high] < tail; --high) count += global[high];
    for (int i = 0; i < levels; ++i) {
        const float original = i / 255.f;
        const float stretched = high - low > 16
            ? std::clamp(static_cast<float>(i - low) / std::max(high - low, 64), 0.f, 1.f)
            : original;
        result[tiles * tiles * levels + i] = mix(original, stretched, .5f);
    }
    jfloatArray output = env->NewFloatArray(claheSize);
    if (output) env->SetFloatArrayRegion(output, 0, claheSize, result.data());
    return output;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_client_xvideos_l_ui_screens_screenFullScreen_model_LImageEnhancementNative_applyRows(
        JNIEnv* env, jobject, jint mode, jintArray rows, jfloatArray parameters, jint width,
        jint height, jint startRow, jint rowCount, jfloat strength, jboolean protect,
        jfloat extra) {
    if (!rows || !parameters || width < 1 || height < 1 || startRow < 0 ||
        rowCount < 1 || rowCount > height - startRow ||
        static_cast<int64_t>(width) * rowCount > env->GetArrayLength(rows)) return JNI_FALSE;
    const int expected = mode == 1 ? claheSize : mode == 2 ? adaptiveSize : mode == 3 ? spatialSize : 0;
    if (expected == 0 || env->GetArrayLength(parameters) != expected) return JNI_FALSE;
    jfloat* p = env->GetFloatArrayElements(parameters, nullptr);
    if (!p) return JNI_FALSE;
    jint* pixels = env->GetIntArrayElements(rows, nullptr);
    if (!pixels) {
        env->ReleaseFloatArrayElements(parameters, p, JNI_ABORT);
        return JNI_FALSE;
    }
    for (int y = 0; y < rowCount; ++y) {
        const float ny = static_cast<float>(y + startRow) / std::max(1, height - 1);
        for (int x = 0; x < width; ++x) {
            const int i = y * width + x;
            const auto argb = static_cast<uint32_t>(pixels[i]);
            if ((argb >> 24) == 0) continue;
            const auto rgb = unpack(argb);
            const float nx = static_cast<float>(x) / std::max(1, width - 1);
            const auto corrected = mode == 1 ? localContrast(p, rgb, nx, ny, extra)
                                 : mode == 2 ? adaptive(p, rgb) : spatial(p, rgb, nx, ny, extra);
            const auto luma = luminance(rgb);
            const float weight = protect ? strength * std::min({1.f, 10.f * luma, 10.f * (1.f - luma)}) : strength;
            uint32_t result = argb & 0xff000000u;
            for (int c = 0; c < 3; ++c) {
                const float value = std::isfinite(corrected[c]) ? std::clamp(corrected[c], 0.f, 1.f) : rgb[c];
                result |= static_cast<uint32_t>(level(mix(rgb[c], value, weight))) << (16 - 8 * c);
            }
            pixels[i] = static_cast<jint>(result);
        }
    }
    env->ReleaseIntArrayElements(rows, pixels, 0);
    env->ReleaseFloatArrayElements(parameters, p, JNI_ABORT);
    return JNI_TRUE;
}
