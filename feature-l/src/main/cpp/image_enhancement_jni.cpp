// SPDX-License-Identifier: Apache-2.0
// SVDLUT interpolation follows Kim, Lee and Cho (ICCV 2025).
#include <jni.h>

#include <algorithm>
#include <array>
#include <cmath>
#include <cstdint>
#include <new>
#include "image_tone_enhancement.h"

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

Rgb spatial(const float* lut, const Rgb& color, float x, float y) {
    constexpr int lutArea = lutSide * lutSide;
    constexpr int gridArea = gridSide * gridSide;
    const float* lutWeights = lut + 9 * lutArea;
    const float* lutBias = lutWeights + 9;
    const float* grid = lutBias + 3;
    const float* gridWeights = grid + 18 * gridArea;
    const float* gridBias = gridWeights + 18;
    const auto col = location(x, gridSide);
    const auto row = location(y, gridSide);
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

Location centeredLocation(float value, int side) {
    const float position = std::clamp(value * side - .5f, 0.f, static_cast<float>(side - 1));
    const int lower = std::min(static_cast<int>(position), std::max(0, side - 2));
    return {lower, position - lower};
}

struct ParameterMap {
    int width;
    int height;
    const float* planes;

    int area() const { return width * height; }

    float sample(int plane, float x, float y) const {
        const auto col = centeredLocation(x, width);
        const auto row = centeredLocation(y, height);
        const int right = std::min(col.start + 1, width - 1);
        const int bottom = std::min(row.start + 1, height - 1);
        const float* values = planes + plane * area();
        return mix(mix(values[row.start * width + col.start], values[row.start * width + right], col.fraction),
                   mix(values[bottom * width + col.start], values[bottom * width + right], col.fraction), row.fraction);
    }
};

Rgb matchLuminance(const Rgb& rgb, float luminance, float delta) {
    const float target = std::clamp(luminance + delta, 0.f, 1.f);
    if (target >= luminance) {
        const float t = (target - luminance) / std::max(1e-6f, 1.f - luminance);
        return {mix(rgb[0], 1.f, t), mix(rgb[1], 1.f, t), mix(rgb[2], 1.f, t)};
    }
    const float t = target / std::max(1e-6f, luminance);
    return {rgb[0] * t, rgb[1] * t, rgb[2] * t};
}

Rgb guidedTone(const ParameterMap& map, const Rgb& rgb, float luma, float x, float y) {
    const float base = std::clamp(map.sample(0, x, y) * luma + map.sample(1, x, y), 0.f, 1.f);
    const float dark = 1.f - base;
    const float* controls = map.planes + 2 * map.area();
    const float delta = base * dark * (controls[0] * dark * dark - controls[1] * base * base);
    return matchLuminance(rgb, luma, delta);
}

Rgb zeroDce(const ParameterMap& map, Rgb color, float x, float y) {
    const float alignedX = (x * (map.width - 1) + .5f) / map.width;
    const float alignedY = (y * (map.height - 1) + .5f) / map.height;
    for (int c = 0; c < 3; ++c) {
        const float curve = map.sample(c, alignedX, alignedY);
        for (int pass = 0; pass < 8; ++pass) color[c] += curve * (color[c] * color[c] - color[c]);
    }
    return color;
}

struct BilateralGrid {
    int width;
    int height;
    int depth;
    const float* cells;
    const float* guide;
};

Rgb hdrNet(const BilateralGrid& grid, const Rgb& rgb, float x, float y) {
    const auto r = location(rgb[0], lutSide);
    const auto g = location(rgb[1], lutSide);
    const auto b = location(rgb[2], lutSide);
    const int planeSize = lutSide * lutSide;
    const float* light = grid.guide + b.start * planeSize;
    const float guide = std::clamp(mix(
        interpolate(light, lutSide, r, g), interpolate(light + planeSize, lutSide, r, g), b.fraction), 0.f, 1.f);
    const auto col = centeredLocation(x, grid.width);
    const auto row = centeredLocation(y, grid.height);
    const auto range = centeredLocation(guide, grid.depth);
    Rgb result{};
    for (int dy = 0; dy < 2; ++dy) {
        for (int dx = 0; dx < 2; ++dx) {
            for (int dz = 0; dz < 2; ++dz) {
                const float weight = (dx ? col.fraction : 1.f - col.fraction) *
                    (dy ? row.fraction : 1.f - row.fraction) * (dz ? range.fraction : 1.f - range.fraction);
                const int cell = ((row.start + dy) * grid.width + col.start + dx) * grid.depth + range.start + dz;
                const float* coefficients = grid.cells + cell * 12;
                for (int c = 0; c < 3; ++c) {
                    const float* a = coefficients + 4 * c;
                    result[c] += weight * (a[0] * rgb[0] + a[1] * rgb[1] + a[2] * rgb[2] + a[3]);
                }
            }
        }
    }
    return result;
}
}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_client_xvideos_l_ui_screens_screenFullScreen_model_LImageEnhancementNative_prepareTone(
        JNIEnv* env, jobject, jint mode, jintArray preview, jint width, jint height, jfloat first, jfloat second) {
    if (!preview || width < 1 || height < 1 || width > 512 || height > 512 ||
        env->GetArrayLength(preview) != width * height || (mode != 4 && mode != 5)) return nullptr;
    try {
        image_tone::Plane luminancePreview(width, height);
        jint* pixels = env->GetIntArrayElements(preview, nullptr);
        if (!pixels) return nullptr;
        for (int i = 0; i < width * height; ++i) luminancePreview.data[i] = luminance(unpack(pixels[i]));
        env->ReleaseIntArrayElements(preview, pixels, JNI_ABORT);
        const auto data = mode == 4 ? image_tone::localLaplacian(luminancePreview, first, second)
                                   : image_tone::guidedTone(luminancePreview, first, second);
        jfloatArray output = env->NewFloatArray(static_cast<jsize>(data.size()));
        if (output) env->SetFloatArrayRegion(output, 0, static_cast<jsize>(data.size()), data.data());
        return output;
    } catch (const std::bad_alloc&) {
        if (jclass error = env->FindClass("java/lang/OutOfMemoryError")) env->ThrowNew(error, "Tone analysis");
        return nullptr;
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
        jfloat vibrance) {
    if (!rows || !parameters || width < 1 || height < 1 || startRow < 0 ||
        rowCount < 1 || rowCount > height - startRow ||
        static_cast<int64_t>(width) * rowCount > env->GetArrayLength(rows)) return JNI_FALSE;
    const int length = env->GetArrayLength(parameters);
    const bool usesMap = mode == 4 || mode == 5 || mode == 7;
    const int expected = mode == 1 ? claheSize : mode == 2 ? adaptiveSize : mode == 3 ? spatialSize : 0;
    if (usesMap || mode == 6) {
        if (length < 3) return JNI_FALSE;
    } else if (expected == 0 || length != expected) {
        return JNI_FALSE;
    }
    jfloat* p = env->GetFloatArrayElements(parameters, nullptr);
    if (!p) return JNI_FALSE;
    ParameterMap map{};
    BilateralGrid hdrGrid{};
    if (usesMap) {
        if (!(p[0] >= 1.f && p[0] <= 512.f && p[1] >= 1.f && p[1] <= 512.f)) {
            env->ReleaseFloatArrayElements(parameters, p, JNI_ABORT);
            return JNI_FALSE;
        }
        map = {static_cast<int>(p[0]), static_cast<int>(p[1]), p + 2};
        const int mapLength = 2 + (mode == 4 ? map.area() : mode == 5 ? 2 * map.area() + 2 : 3 * map.area());
        if (length != mapLength) {
            env->ReleaseFloatArrayElements(parameters, p, JNI_ABORT);
            return JNI_FALSE;
        }
    }
    if (mode == 6) {
        if (!(p[0] >= 2.f && p[0] <= 64.f && p[1] >= 2.f && p[1] <= 64.f && p[2] >= 2.f && p[2] <= 32.f)) {
            env->ReleaseFloatArrayElements(parameters, p, JNI_ABORT);
            return JNI_FALSE;
        }
        const int gridWidth = static_cast<int>(p[0]);
        const int gridHeight = static_cast<int>(p[1]);
        const int gridDepth = static_cast<int>(p[2]);
        const int coefficientCount = gridWidth * gridHeight * gridDepth * 12;
        if (length != 3 + coefficientCount + lutSide * lutSide * lutSide) {
            env->ReleaseFloatArrayElements(parameters, p, JNI_ABORT);
            return JNI_FALSE;
        }
        hdrGrid = {gridWidth, gridHeight, gridDepth, p + 3, p + 3 + coefficientCount};
    }
    jint* pixels = env->GetIntArrayElements(rows, nullptr);
    if (!pixels) {
        env->ReleaseFloatArrayElements(parameters, p, JNI_ABORT);
        return JNI_FALSE;
    }
    for (int y = 0; y < rowCount; ++y) {
        const float ny = static_cast<float>(y + startRow) / std::max(1, height - 1);
        const float cy = (y + startRow + .5f) / height;
        for (int x = 0; x < width; ++x) {
            const int i = y * width + x;
            const auto argb = static_cast<uint32_t>(pixels[i]);
            if ((argb >> 24) == 0) continue;
            const auto rgb = unpack(argb);
            const auto luma = luminance(rgb);
            const float nx = static_cast<float>(x) / std::max(1, width - 1);
            const float cx = (x + .5f) / width;
            Rgb corrected;
            switch (mode) {
                case 1: corrected = localContrast(p, rgb, nx, ny, vibrance); break;
                case 2: corrected = adaptive(p, rgb); break;
                // Published SVDLUT weights use integer division in the CUDA kernel.
                case 3: corrected = spatial(p, rgb, x / std::max(1, width - 1), (y + startRow) / std::max(1, height - 1)); break;
                case 4: corrected = matchLuminance(rgb, luma, map.sample(0, cx, cy)); break;
                case 5: corrected = guidedTone(map, rgb, luma, cx, cy); break;
                case 6: corrected = hdrNet(hdrGrid, rgb, cx, cy); break;
                case 7: corrected = zeroDce(map, rgb, nx, ny); break;
                default: corrected = rgb; break;
            }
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
