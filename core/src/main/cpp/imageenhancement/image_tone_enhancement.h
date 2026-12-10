#pragma once

#include <algorithm>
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
    std::vector<float> result{static_cast<float>(input.width), static_cast<float>(input.height)};
    result.insert(result.end(), filteredSlope.data.begin(), filteredSlope.data.end());
    result.insert(result.end(), filteredOffset.data.begin(), filteredOffset.data.end());
    result.push_back(shadows * (0.65f + 0.7f * (1.f - meanLuma)));
    result.push_back(highlights * (0.65f + 0.7f * meanLuma));
    return result;
}

} // namespace image_tone
