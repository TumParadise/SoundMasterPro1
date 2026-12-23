#pragma once
#include <algorithm>
#include <cmath>

namespace smp {

class BrickwallLimiter {
public:
    void prepare(float sampleRate) noexcept { sampleRate_ = std::max(8000.0f, sampleRate); }

    void configure(bool enabled, float ceilingDb, float releaseMs) noexcept {
        enabled_ = enabled;
        ceiling_ = std::pow(10.0f, std::clamp(ceilingDb, -12.0f, -0.1f) / 20.0f);
        releaseCoeff_ = std::exp(-1.0f / (std::max(10.0f, releaseMs) * 0.001f * sampleRate_));
    }

    float lastReductionDb() const noexcept { return lastReductionDb_; }

    void processStereoBlock(float* interleaved, int frames) noexcept {
        if (!enabled_ || !interleaved || frames <= 0) {
            lastReductionDb_ = 0.0f;
            return;
        }
        float minGain = 1.0f;
        for (int n = 0; n < frames; ++n) {
            const float peak = std::max(std::fabs(interleaved[n * 2]), std::fabs(interleaved[n * 2 + 1]));
            const float desiredGain = (peak > ceiling_) ? (ceiling_ / peak) : 1.0f;
            if (desiredGain < gain_) {
                gain_ = desiredGain;
            } else {
                gain_ = releaseCoeff_ * gain_ + (1.0f - releaseCoeff_) * desiredGain;
            }
            if (gain_ < minGain) minGain = gain_;
            interleaved[n * 2] = std::clamp(interleaved[n * 2] * gain_, -ceiling_, ceiling_);
            interleaved[n * 2 + 1] = std::clamp(interleaved[n * 2 + 1] * gain_, -ceiling_, ceiling_);
        }
        lastReductionDb_ = 20.0f * std::log10(std::max(1e-6f, minGain));
    }

private:
    float sampleRate_ = 48000.0f;
    bool enabled_ = true;
    float ceiling_ = 0.944f; // -0.5 dBFS
    float releaseCoeff_ = 0.999f;
    float gain_ = 1.0f;
    float lastReductionDb_ = 0.0f;
};

} // namespace smp
