#pragma once
#include <cmath>
#include <algorithm>

namespace smp {

enum class BiquadType { Peaking, LowShelf, HighShelf, LowPass, HighPass, BandPass, Notch };

struct BiquadCoeffs {
    float b0 = 1.0f, b1 = 0.0f, b2 = 0.0f;
    float a1 = 0.0f, a2 = 0.0f;
};

class BiquadFilter {
public:
    void configure(BiquadType type, float sampleRate, float freqHz, float q, float gainDb);
    float processSample(float x, int channel) noexcept;
    void resetState() noexcept;
    BiquadCoeffs coefficients() const noexcept { return c_; }

private:
    BiquadCoeffs c_{};
    float z1_[2] = {0.0f, 0.0f};
    float z2_[2] = {0.0f, 0.0f};
};

} // namespace smp
