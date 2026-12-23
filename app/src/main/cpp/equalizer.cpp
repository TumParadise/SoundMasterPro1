#pragma once
#include "biquad.hpp"
#include <array>

namespace smp {

constexpr int kBandCount = 31;
constexpr std::array<float, kBandCount> kIsoFreqs = {
    20, 25, 31.5f, 40, 50, 63, 80, 100, 125, 160, 200, 250, 315, 400, 500, 630,
    800, 1000, 1250, 1600, 2000, 2500, 3150, 4000, 5000, 6300, 8000, 10000, 12500, 16000, 20000
};

class GraphicEqualizer31 {
public:
    void prepare(float sampleRate) noexcept {
        sampleRate_ = sampleRate;
        for (int i = 0; i < kBandCount; ++i) {
            filters_[i].configure(BiquadType::Peaking, sampleRate_, kIsoFreqs[i], 4.318f, gainsDb_[i]);
            filters_[i].resetState();
        }
    }

    void setBandGain(int index, float gainDb) noexcept {
        if (index < 0 || index >= kBandCount) return;
        gainsDb_[index] = std::clamp(std::isfinite(gainDb) ? gainDb : 0.0f, -12.0f, 12.0f);
        filters_[index].configure(BiquadType::Peaking, sampleRate_, kIsoFreqs[index], 4.318f, gainsDb_[index]);
    }

    void setBypass(bool bypass) noexcept { bypass_ = bypass; }

    void processStereoBlock(float* interleaved, int frames) noexcept {
        if (bypass_ || !interleaved || frames <= 0) return;
        for (int n = 0; n < frames; ++n) {
            float l = interleaved[n * 2];
            float r = interleaved[n * 2 + 1];
            for (int i = 0; i < kBandCount; ++i) {
                if (std::fabs(gainsDb_[i]) < 0.05f) continue;
                l = filters_[i].processSample(l, 0);
                r = filters_[i].processSample(r, 1);
            }
            interleaved[n * 2] = l;
            interleaved[n * 2 + 1] = r;
        }
    }

private:
    float sampleRate_ = 48000.0f;
    bool bypass_ = false;
    std::array<float, kBandCount> gainsDb_{};
    std::array<BiquadFilter, kBandCount> filters_{};
};

} // namespace smp
