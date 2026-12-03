#pragma once

#include <algorithm>
#include <array>
#include <cmath>
#include <utility>
#include <vector>

namespace image_tone {

struct Plane {
    int width;
    int height;
    std::vector<float> data;

    Plane(int w, int h) : width(w), height(h), data(w * h) {}

    float at(int x, int y) const {
        return data[std::clamp(y, 0, height - 1) * width + std::clamp(x, 0, width - 1)];
    }
};

inline constexpr std::array<int, 5> gaussian{1, 4, 6, 4, 1};

inline Plane reduce(const Plane& source) {
    Plane rows((source.width + 1) / 2, source.height);
    for (int y = 0; y < rows.height; ++y) {
        for (int x = 0; x < rows.width; ++x) {
            float value = 0;
            for (int k = 0; k < 5; ++k) value += gaussian[k] * source.at(x * 2 + k - 2, y);
            rows.data[y * rows.width + x] = value / 16.f;
        }
    }
    Plane result(rows.width, (rows.height + 1) / 2);
    for (int y = 0; y < result.height; ++y) {
        for (int x = 0; x < result.width; ++x) {
            float value = 0;
            for (int k = 0; k < 5; ++k) value += gaussian[k] * rows.at(x, y * 2 + k - 2);
            result.data[y * result.width + x] = value / 16.f;
        }
    }
    return result;
}

inline Plane expand(const Plane& source, int width, int height) {
    Plane rows(width, source.height);
    for (int y = 0; y < rows.height; ++y) {
        for (int x = 0; x < rows.width; ++x) {
            float value = 0;
            for (int k = x % 2; k < 5; k += 2) value += gaussian[k] * source.at((x + k - 2) / 2, y);
            rows.data[y * width + x] = value / 8.f;
        }
    }
    Plane result(width, height);
    for (int y = 0; y < height; ++y) {
        for (int x = 0; x < width; ++x) {
            float value = 0;
            for (int k = y % 2; k < 5; k += 2) value += gaussian[k] * rows.at(x, (y + k - 2) / 2);
            result.data[y * width + x] = value / 8.f;
        }
    }
    return result;
}

inline std::vector<Plane> pyramid(Plane image, size_t depth) {
    std::vector<Plane> result;
    result.push_back(std::move(image));
    while (result.size() < depth && std::min(result.back().width, result.back().height) >= 4) {
        result.push_back(reduce(result.back()));
    }
    return result;
}

inline std::vector<float> pack(const Plane& first, const Plane* second = nullptr) {
    std::vector<float> result{static_cast<float>(first.width), static_cast<float>(first.height)};
    result.insert(result.end(), first.data.begin(), first.data.end());
    if (second) result.insert(result.end(), second->data.begin(), second->data.end());
    return result;
}

// Sample the intensity axis and interpolate the remapped Laplacian bands.
inline std::vector<float> localLaplacian(const Plane& input, float detail, float contrast) {
    const auto levels = pyramid(input, 6);
    std::vector<Plane> originalBands;
    std::vector<Plane> corrections;
    for (size_t i = 0; i + 1 < levels.size(); ++i) {
        const auto& base = levels[i];
        auto band = expand(levels[i + 1], base.width, base.height);
        for (size_t j = 0; j < band.data.size(); ++j) band.data[j] = base.data[j] - band.data[j];
        originalBands.push_back(std::move(band));
        corrections.emplace_back(base.width, base.height);
    }
    constexpr int intervals = 10;
    for (int sample = 0; sample <= intervals; ++sample) {
        const float reference = static_cast<float>(sample) / intervals;
        Plane remapped(input.width, input.height);
        for (size_t j = 0; j < input.data.size(); ++j) {
            const float distance = input.data[j] - reference;
            const float near = std::exp(-38.f * distance * distance);
            remapped.data[j] = input.data[j] + distance * (0.85f * detail * near + 0.30f * contrast * (1.f - near));
        }
        const auto remappedLevels = pyramid(std::move(remapped), levels.size());
        for (size_t i = 0; i < corrections.size(); ++i) {
            auto& delta = corrections[i];
            const auto broad = expand(remappedLevels[i + 1], delta.width, delta.height);
            for (size_t j = 0; j < delta.data.size(); ++j) {
                const float weight = std::max(0.f, 1.f - std::abs(levels[i].data[j] * intervals - sample));
                const float band = remappedLevels[i].data[j] - broad.data[j];
                delta.data[j] += weight * (band - originalBands[i].data[j]);
            }
        }
    }
    Plane correction(levels.back().width, levels.back().height);
    for (size_t i = corrections.size(); i > 0; --i) {
        const auto& band = corrections[i - 1];
        correction = expand(correction, band.width, band.height);
        for (size_t j = 0; j < band.data.size(); ++j) correction.data[j] += band.data[j];
    }
    return pack(correction);
}

inline Plane boxMean(const Plane& input, int radius) {
    Plane rows(input.width, input.height);
    for (int y = 0; y < input.height; ++y) {
        float sum = 0;
        for (int k = -radius; k <= radius; ++k) sum += input.at(k, y);
        for (int x = 0; x < input.width; ++x) {
            rows.data[y * input.width + x] = sum / (2 * radius + 1);
            sum += input.at(x + radius + 1, y) - input.at(x - radius, y);
        }
    }
    Plane result(input.width, input.height);
    for (int x = 0; x < input.width; ++x) {
        float sum = 0;
        for (int k = -radius; k <= radius; ++k) sum += rows.at(x, k);
        for (int y = 0; y < input.height; ++y) {
            result.data[y * input.width + x] = sum / (2 * radius + 1);
            sum += rows.at(x, y + radius + 1) - rows.at(x, y - radius);
        }
    }
    return result;
}

inline std::vector<float> guidedTone(const Plane& input, float shadows, float highlights) {
    const int radius = std::clamp(std::min(input.width, input.height) / 20, 1, 24);
    const auto mean = boxMean(input, radius);
    Plane squared(input.width, input.height);
    for (size_t i = 0; i < input.data.size(); ++i) squared.data[i] = input.data[i] * input.data[i];
    const auto meanSquared = boxMean(squared, radius);
    Plane slope(input.width, input.height);
    Plane offset(input.width, input.height);
    float meanLuma = 0;
    for (size_t i = 0; i < input.data.size(); ++i) {
        const float variance = std::max(0.f, meanSquared.data[i] - mean.data[i] * mean.data[i]);
        slope.data[i] = variance / (variance + 0.004f);
        offset.data[i] = (1.f - slope.data[i]) * mean.data[i];
        meanLuma += input.data[i];
    }
    meanLuma /= input.data.size();
    const auto filteredSlope = boxMean(slope, radius);
    const auto filteredOffset = boxMean(offset, radius);
    auto result = pack(filteredSlope, &filteredOffset);
    result.push_back(shadows * (0.65f + 0.7f * (1.f - meanLuma)));
    result.push_back(highlights * (0.65f + 0.7f * meanLuma));
    return result;
}

} // namespace image_tone
