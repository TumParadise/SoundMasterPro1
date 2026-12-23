#pragma once
#include <algorithm>
#include <cmath>

namespace smp {

class Compressor {
public:
    void prepare(float sampleRate) noexcept { sampleRate_ = std::max(8000.0f, sampleRate); }

    void configure(bool enabled, float thresholdDb, float ratio, float attackMs, float releaseMs) noexcept {
        enabled_ = enabled;
        thresholdDb_ = std::clamp(thresholdDb, -50.0f, 0.0f);
        ratio_ = std::clamp(ratio, 1.0f, 20.0f);
        attackCoeff_ = std::exp(-1.0f / (std::max(1.0f, attackMs) * 0.001f * sampleRate_));
        releaseCoeff_ = std::exp(-1.0f / (std::max(10.0f, releaseMs) * 0.001f * sampleRate_));
    }

    void processStereoBlock(float* interleaved, int frames) noexcept {
        if (!enabled_ || !interleaved || frames <= 0) return;
        for (int n = 0; n < frames; ++n) {
            const float peak = std::max(std::fabs(interleaved[n * 2]), std::fabs(interleaved[n * 2 + 1]));
            const float coeff = (peak > env_) ? attackCoeff_ : releaseCoeff_;
            env_ = coeff * env_ + (1.0f - coeff) * peak;

            const float levelDb = 20.0f * std::log10(std::max(1e-6f, env_));
            float gainDb = 0.0f;
            if (levelDb > thresholdDb_) {
                gainDb = (thresholdDb_ - levelDb) * (1.0f - 1.0f / ratio_);
            }
            const float gain = std::pow(10.0f, gainDb / 20.0f);
            interleaved[n * 2] *= gain;
            interleaved[n * 2 + 1] *= gain;
        }
    }

private:
    float sampleRate_ = 48000.0f;
    bool enabled_ = false;
    float thresholdDb_ = -18.0f;
    float ratio_ = 3.5f;
    float attackCoeff_ = 0.99f;
    float releaseCoeff_ = 0.999f;
    float env_ = 0.0f;
};

} // namespace smp
