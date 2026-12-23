#pragma once
#include <vector>
#include <cmath>
#include <complex>
#include <algorithm>

namespace smp {

inline void computeMagnitudeSpectrum(const float* pcmMono, int fftSize, float* outMag) {
    if (!pcmMono || !outMag || fftSize < 16 || (fftSize & (fftSize - 1)) != 0) return;
    constexpr float kPi = 3.14159265358979323846f;

    std::vector<std::complex<float>> a(fftSize);
    for (int i = 0; i < fftSize; ++i) {
        const float hann = 0.5f * (1.0f - std::cos(2.0f * kPi * i / (fftSize - 1)));
        a[i] = { std::isfinite(pcmMono[i]) ? pcmMono[i] * hann : 0.0f, 0.0f };
    }

    // Bit-reversal permutation
    for (int i = 1, j = 0; i < fftSize; ++i) {
        int bit = fftSize >> 1;
        for (; j & bit; bit >>= 1) j ^= bit;
        j ^= bit;
        if (i < j) std::swap(a[i], a[j]);
    }

    for (int len = 2; len <= fftSize; len <<= 1) {
        const float ang = -2.0f * kPi / static_cast<float>(len);
        const std::complex<float> wlen(std::cos(ang), std::sin(ang));
        for (int i = 0; i < fftSize; i += len) {
            std::complex<float> w(1.0f, 0.0f);
            for (int j = 0; j < len / 2; ++j) {
                const auto u = a[i + j];
                const auto v = a[i + j + len / 2] * w;
                a[i + j] = u + v;
                a[i + j + len / 2] = u - v;
                w *= wlen;
            }
        }
    }

    const float norm = 2.0f / static_cast<float>(fftSize);
    for (int i = 0; i < fftSize / 2; ++i) {
        outMag[i] = std::abs(a[i]) * norm;
    }
}

} // namespace smp
