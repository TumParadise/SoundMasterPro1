#include "biquad.hpp"

namespace smp {

static inline float sanitize(float v, float fallback = 0.0f) noexcept {
    return std::isfinite(v) ? v : fallback;
}

void BiquadFilter::configure(BiquadType type, float sampleRate, float freqHz, float q, float gainDb) {
    const float sr = std::clamp(sanitize(sampleRate, 48000.0f), 8000.0f, 192000.0f);
    const float f0 = std::clamp(sanitize(freqHz, 1000.0f), 10.0f, sr * 0.49f);
    const float safeQ = std::clamp(sanitize(q, 1.414f), 0.1f, 20.0f);
    const float safeGain = std::clamp(sanitize(gainDb, 0.0f), -24.0f, 24.0f);

    constexpr float kPi = 3.14159265358979323846f;
    const float A = std::pow(10.0f, safeGain / 40.0f);
    const float w = 2.0f * kPi * f0 / sr;
    const float sn = std::sin(w);
    const float cs = std::cos(w);
    const float alpha = sn / (2.0f * safeQ);

    float b0 = 1, b1 = 0, b2 = 0, a0 = 1, a1 = 0, a2 = 0;

    switch (type) {
        case BiquadType::Peaking:
            b0 = 1.0f + alpha * A;
            b1 = -2.0f * cs;
            b2 = 1.0f - alpha * A;
            a0 = 1.0f + alpha / A;
            a1 = -2.0f * cs;
            a2 = 1.0f - alpha / A;
            break;
        case BiquadType::LowShelf: {
            const float sA = std::sqrt(A);
            const float t = 2.0f * sA * alpha;
            b0 = A * ((A + 1.0f) - (A - 1.0f) * cs + t);
            b1 = 2.0f * A * ((A - 1.0f) - (A + 1.0f) * cs);
            b2 = A * ((A + 1.0f) - (A - 1.0f) * cs - t);
            a0 = (A + 1.0f) + (A - 1.0f) * cs + t;
            a1 = -2.0f * ((A - 1.0f) + (A + 1.0f) * cs);
            a2 = (A + 1.0f) + (A - 1.0f) * cs - t;
            break;
        }
        case BiquadType::HighShelf: {
            const float sA = std::sqrt(A);
            const float t = 2.0f * sA * alpha;
            b0 = A * ((A + 1.0f) + (A - 1.0f) * cs + t);
            b1 = -2.0f * A * ((A - 1.0f) + (A + 1.0f) * cs);
            b2 = A * ((A + 1.0f) + (A - 1.0f) * cs - t);
            a0 = (A + 1.0f) - (A - 1.0f) * cs + t;
            a1 = 2.0f * ((A - 1.0f) - (A + 1.0f) * cs);
            a2 = (A + 1.0f) - (A - 1.0f) * cs - t;
            break;
        }
        case BiquadType::LowPass:
            b0 = (1.0f - cs) * 0.5f; b1 = 1.0f - cs; b2 = b0;
            a0 = 1.0f + alpha; a1 = -2.0f * cs; a2 = 1.0f - alpha;
            break;
        case BiquadType::HighPass:
            b0 = (1.0f + cs) * 0.5f; b1 = -(1.0f + cs); b2 = b0;
            a0 = 1.0f + alpha; a1 = -2.0f * cs; a2 = 1.0f - alpha;
            break;
        case BiquadType::BandPass:
            b0 = alpha; b1 = 0.0f; b2 = -alpha;
            a0 = 1.0f + alpha; a1 = -2.0f * cs; a2 = 1.0f - alpha;
            break;
        case BiquadType::Notch:
            b0 = 1.0f; b1 = -2.0f * cs; b2 = 1.0f;
            a0 = 1.0f + alpha; a1 = -2.0f * cs; a2 = 1.0f - alpha;
            break;
    }

    const float inv = (std::fabs(a0) > 1e-12f) ? (1.0f / a0) : 1.0f;
    c_.b0 = sanitize(b0 * inv, 1.0f);
    c_.b1 = sanitize(b1 * inv, 0.0f);
    c_.b2 = sanitize(b2 * inv, 0.0f);
    c_.a1 = sanitize(a1 * inv, 0.0f);
    c_.a2 = sanitize(a2 * inv, 0.0f);
}

float BiquadFilter::processSample(float x, int ch) noexcept {
    const int idx = (ch == 1) ? 1 : 0;
    const float in = sanitize(x, 0.0f);
    float y = c_.b0 * in + z1_[idx];
    z1_[idx] = c_.b1 * in - c_.a1 * y + z2_[idx];
    z2_[idx] = c_.b2 * in - c_.a2 * y;
    // Prevent subnormal CPU spikes
    if (std::fabs(z1_[idx]) < 1e-20f) z1_[idx] = 0.0f;
    if (std::fabs(z2_[idx]) < 1e-20f) z2_[idx] = 0.0f;
    return sanitize(y, 0.0f);
}

void BiquadFilter::resetState() noexcept {
    z1_[0] = z1_[1] = z2_[0] = z2_[1] = 0.0f;
}

} // namespace smp
