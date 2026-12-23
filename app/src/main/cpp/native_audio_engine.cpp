#include <jni.h>
#include <algorithm>
#include <cmath>
#include <cstring>
#include <mutex>
#include <vector>
#include "biquad.hpp"
#include "equalizer.cpp"
#include "compressor.cpp"
#include "limiter.cpp"
#include "fft.cpp"

namespace {

constexpr int kFftSize = 1024;
constexpr int kSpectrumBins = kFftSize / 2;

std::mutex gDspMutex;
smp::GraphicEqualizer31 gEq;
smp::Compressor gComp;
smp::BrickwallLimiter gLimiter;

// Bass processor (parallel LowShelf + Punch Peaking)
smp::BiquadFilter gBassLowShelf;
smp::BiquadFilter gBassPunch;
bool gBassEnabled = false;
float gBassBoostDb = 0.0f;
float gBassSubDb = 0.0f;
float gBassPunchDb = 0.0f;
float gBassFreqHz = 80.0f;
float gBassQ = 1.0f;
float gBassVolLin = 1.0f;
float gBassMix = 1.0f;

// Tone / Effects Biquad stages
smp::BiquadFilter gTrebleShelf;
smp::BiquadFilter gHpfFilter;
smp::BiquadFilter gLpfFilter;
smp::BiquadFilter gVocalFilter;
smp::BiquadFilter gDynBassFilter;
smp::BiquadFilter gTrebleEnhFilter;

bool gHpfEnabled = false;
bool gLpfEnabled = false;
bool gVocalEnabled = false;
bool gDynBassEnabled = false;
bool gTrebleEnhEnabled = false;
float gTrebleDb = 0.0f;

// Gains & Routing
float gSampleRate = 48000.0f;
float gPreampLin = 1.0f;
float gHeadroomLin = 1.0f;
float gLoudnessLin = 1.0f;
float gMasterLin = 0.8f;
float gLeftGainLin = 1.0f;
float gRightGainLin = 1.0f;
float gStereoWidth = 1.0f;
bool gMuted = false;
bool gDspEnabled = true;

// Real-time Metering & FFT ring buffer
float gRingMono[kFftSize] = {0.0f};
int gRingWritePos = 0;
float gFftScratch[kFftSize] = {0.0f};
float gFftMags[kSpectrumBins] = {0.0f};

float gLastLeftRmsDb = -96.0f;
float gLastRightRmsDb = -96.0f;
float gLastLeftPeakDb = -96.0f;
float gLastRightPeakDb = -96.0f;
float gLastClipping = 0.0f;

inline float dbToLin(float db) noexcept {
    return std::pow(10.0f, std::clamp(std::isfinite(db) ? db : 0.0f, -60.0f, 24.0f) / 20.0f);
}

inline float linToDb(float lin) noexcept {
    if (!std::isfinite(lin) || lin <= 1e-5f) return -96.0f;
    return std::max(-96.0f, 20.0f * std::log10(lin));
}

void reconfigureBassLocked() {
    const float shelfDb = std::clamp(gBassBoostDb * 0.65f + gBassSubDb, -18.0f, 18.0f);
    const float punchDb = std::clamp(gBassPunchDb + gBassBoostDb * 0.35f, -18.0f, 18.0f);
    gBassLowShelf.configure(smp::BiquadType::LowShelf, gSampleRate, std::clamp(gBassFreqHz * 0.85f, 35.0f, 160.0f), 0.707f, shelfDb);
    gBassPunch.configure(smp::BiquadType::Peaking, gSampleRate, std::clamp(gBassFreqHz, 35.0f, 180.0f), std::clamp(gBassQ, 0.4f, 3.5f), punchDb);
}

} // namespace

extern "C" {

JNIEXPORT void JNICALL
Java_com_soundmasterpro_audio_engine_NativeDspBridge_nativeInit(
    JNIEnv*, jobject, jfloat sampleRate) {
    std::lock_guard<std::mutex> lock(gDspMutex);
    gSampleRate = std::clamp(std::isfinite(sampleRate) ? sampleRate : 48000.0f, 8000.0f, 192000.0f);
    gEq.prepare(gSampleRate);
    gComp.prepare(gSampleRate);
    gLimiter.prepare(gSampleRate);
    gLimiter.configure(true, -0.5f, 80.0f);
    gBassLowShelf.resetState();
    gBassPunch.resetState();
    reconfigureBassLocked();
    gTrebleShelf.configure(smp::BiquadType::HighShelf, gSampleRate, 8000.0f, 0.707f, gTrebleDb);
    gTrebleShelf.resetState();
    gHpfFilter.configure(smp::BiquadType::HighPass, gSampleRate, 30.0f, 0.707f, 0.0f);
    gLpfFilter.configure(smp::BiquadType::LowPass, gSampleRate, 14000.0f, 0.707f, 0.0f);
    gVocalFilter.configure(smp::BiquadType::Peaking, gSampleRate, 3000.0f, 1.2f, 0.0f);
    gDynBassFilter.configure(smp::BiquadType::LowShelf, gSampleRate, 90.0f, 0.8f, 0.0f);
    gTrebleEnhFilter.configure(smp::BiquadType::HighShelf, gSampleRate, 10000.0f, 0.7f, 0.0f);
    std::memset(gRingMono, 0, sizeof(gRingMono));
    std::memset(gFftMags, 0, sizeof(gFftMags));
    gRingWritePos = 0;
}

JNIEXPORT void JNICALL
Java_com_soundmasterpro_audio_engine_NativeDspBridge_nativeSetEqBand(
    JNIEnv*, jobject, jint bandIndex, jfloat gainDb) {
    std::lock_guard<std::mutex> lock(gDspMutex);
    gEq.setBandGain(bandIndex, gainDb);
}

JNIEXPORT void JNICALL
Java_com_soundmasterpro_audio_engine_NativeDspBridge_nativeSetEqBypass(
    JNIEnv*, jobject, jboolean bypass) {
    std::lock_guard<std::mutex> lock(gDspMutex);
    gEq.setBypass(bypass == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_soundmasterpro_audio_engine_NativeDspBridge_nativeSetBassParams(
    JNIEnv*, jobject,
    jboolean enabled, jfloat boostDb, jfloat subBassDb, jfloat punchDb,
    jfloat freqHz, jfloat q, jfloat volumeDb, jfloat mixPct) {
    std::lock_guard<std::mutex> lock(gDspMutex);
    gBassEnabled = (enabled == JNI_TRUE);
    gBassBoostDb = std::clamp(boostDb, 0.0f, 12.0f);
    gBassSubDb = std::clamp(subBassDb, -6.0f, 12.0f);
    gBassPunchDb = std::clamp(punchDb, -6.0f, 12.0f);
    gBassFreqHz = std::clamp(freqHz, 35.0f, 180.0f);
    gBassQ = std::clamp(q, 0.4f, 3.5f);
    gBassVolLin = dbToLin(std::clamp(volumeDb, -18.0f, 6.0f));
    gBassMix = std::clamp(mixPct / 100.0f, 0.0f, 1.0f);
    reconfigureBassLocked();
}

JNIEXPORT void JNICALL
Java_com_soundmasterpro_audio_engine_NativeDspBridge_nativeSetToneAndEffects(
    JNIEnv*, jobject,
    jfloat trebleDb,
    jboolean hpfEnabled, jfloat hpfHz,
    jboolean lpfEnabled, jfloat lpfHz,
    jboolean vocalEnabled, jfloat vocalDb,
    jboolean dynBassEnabled, jfloat dynBassDb,
    jboolean trebleEnhEnabled, jfloat trebleEnhDb,
    jfloat stereoWidthPct) {
    std::lock_guard<std::mutex> lock(gDspMutex);
    gTrebleDb = std::clamp(trebleDb, -12.0f, 12.0f);
    gTrebleShelf.configure(smp::BiquadType::HighShelf, gSampleRate, 8000.0f, 0.707f, gTrebleDb);

    gHpfEnabled = (hpfEnabled == JNI_TRUE);
    gHpfFilter.configure(smp::BiquadType::HighPass, gSampleRate, std::clamp(hpfHz, 20.0f, 2000.0f), 0.707f, 0.0f);

    gLpfEnabled = (lpfEnabled == JNI_TRUE);
    gLpfFilter.configure(smp::BiquadType::LowPass, gSampleRate, std::clamp(lpfHz, 800.0f, 20000.0f), 0.707f, 0.0f);

    gVocalEnabled = (vocalEnabled == JNI_TRUE);
    gVocalFilter.configure(smp::BiquadType::Peaking, gSampleRate, 3000.0f, 1.2f, std::clamp(vocalDb, -6.0f, 12.0f));

    gDynBassEnabled = (dynBassEnabled == JNI_TRUE);
    gDynBassFilter.configure(smp::BiquadType::LowShelf, gSampleRate, 90.0f, 0.8f, std::clamp(dynBassDb, 0.0f, 12.0f));

    gTrebleEnhEnabled = (trebleEnhEnabled == JNI_TRUE);
    gTrebleEnhFilter.configure(smp::BiquadType::HighShelf, gSampleRate, 10000.0f, 0.7f, std::clamp(trebleEnhDb, 0.0f, 12.0f));

    gStereoWidth = std::clamp(stereoWidthPct / 100.0f, 0.0f, 2.0f);
}

JNIEXPORT void JNICALL
Java_com_soundmasterpro_audio_engine_NativeDspBridge_nativeSetCompressor(
    JNIEnv*, jobject, jboolean enabled, jfloat thresholdDb, jfloat ratio, jfloat attackMs, jfloat releaseMs) {
    std::lock_guard<std::mutex> lock(gDspMutex);
    gComp.configure(enabled == JNI_TRUE, thresholdDb, ratio, attackMs, releaseMs);
}

JNIEXPORT void JNICALL
Java_com_soundmasterpro_audio_engine_NativeDspBridge_nativeSetLimiter(
    JNIEnv*, jobject, jboolean enabled, jfloat ceilingDb, jfloat releaseMs) {
    std::lock_guard<std::mutex> lock(gDspMutex);
    gLimiter.configure(enabled == JNI_TRUE, ceilingDb, releaseMs);
}

JNIEXPORT void JNICALL
Java_com_soundmasterpro_audio_engine_NativeDspBridge_nativeSetGains(
    JNIEnv*, jobject,
    jboolean dspEnabled, jfloat preampDb, jfloat headroomDb, jfloat loudnessDb,
    jfloat masterLinear, jfloat leftGainDb, jfloat rightGainDb, jfloat balance, jboolean muted) {
    std::lock_guard<std::mutex> lock(gDspMutex);
    gDspEnabled = (dspEnabled == JNI_TRUE);
    gPreampLin = dbToLin(std::clamp(preampDb, -12.0f, 12.0f));
    gHeadroomLin = dbToLin(std::clamp(headroomDb, -18.0f, 0.0f));
    gLoudnessLin = dbToLin(std::clamp(loudnessDb, 0.0f, 9.0f));
    gMasterLin = std::clamp(masterLinear, 0.0f, 2.0f);

    const float b = std::clamp(balance, -1.0f, 1.0f);
    const float balL = (b > 0.0f) ? (1.0f - b) : 1.0f;
    const float balR = (b < 0.0f) ? (1.0f + b) : 1.0f;
    gLeftGainLin = dbToLin(std::clamp(leftGainDb, -12.0f, 6.0f)) * balL;
    gRightGainLin = dbToLin(std::clamp(rightGainDb, -12.0f, 6.0f)) * balR;
    gMuted = (muted == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_soundmasterpro_audio_engine_NativeDspBridge_nativeProcessStereo(
    JNIEnv* env, jobject, jfloatArray pcmArray, jint frames) {
    if (!pcmArray || frames <= 0) return;
    jfloat* data = env->GetFloatArrayElements(pcmArray, nullptr);
    if (!data) return;

    std::lock_guard<std::mutex> lock(gDspMutex);
    const int totalSamples = frames * 2;

    if (gDspEnabled) {
        const float pre = gPreampLin * gHeadroomLin;
        for (int i = 0; i < totalSamples; ++i) {
            data[i] = std::isfinite(data[i]) ? data[i] * pre : 0.0f;
        }

        // 31-Band Graphic EQ
        gEq.processStereoBlock(data, frames);

        // Parallel Bass Processor + Tone + Filter Effects
        for (int n = 0; n < frames; ++n) {
            float l = data[n * 2];
            float r = data[n * 2 + 1];

            if (gBassEnabled) {
                float bl = gBassPunch.processSample(gBassLowShelf.processSample(l, 0), 0) * gBassVolLin;
                float br = gBassPunch.processSample(gBassLowShelf.processSample(r, 1), 1) * gBassVolLin;
                l = l * (1.0f - gBassMix) + bl * gBassMix;
                r = r * (1.0f - gBassMix) + br * gBassMix;
            }

            if (std::fabs(gTrebleDb) >= 0.05f) {
                l = gTrebleShelf.processSample(l, 0);
                r = gTrebleShelf.processSample(r, 1);
            }
            if (gHpfEnabled) {
                l = gHpfFilter.processSample(l, 0);
                r = gHpfFilter.processSample(r, 1);
            }
            if (gLpfEnabled) {
                l = gLpfFilter.processSample(l, 0);
                r = gLpfFilter.processSample(r, 1);
            }
            if (gVocalEnabled) {
                l = gVocalFilter.processSample(l, 0);
                r = gVocalFilter.processSample(r, 1);
            }
            if (gDynBassEnabled) {
                l = gDynBassFilter.processSample(l, 0);
                r = gDynBassFilter.processSample(r, 1);
            }
            if (gTrebleEnhEnabled) {
                l = gTrebleEnhFilter.processSample(l, 0);
                r = gTrebleEnhFilter.processSample(r, 1);
            }

            // Mid-Side Stereo Width
            if (std::fabs(gStereoWidth - 1.0f) >= 0.01f) {
                const float mid = 0.5f * (l + r);
                const float side = 0.5f * (l - r) * gStereoWidth;
                l = mid + side;
                r = mid - side;
            }

            data[n * 2] = l;
            data[n * 2 + 1] = r;
        }

        // Compressor
        gComp.processStereoBlock(data, frames);

        // One-Touch Loudness Gain
        if (std::fabs(gLoudnessLin - 1.0f) >= 0.005f) {
            for (int i = 0; i < totalSamples; ++i) {
                data[i] *= gLoudnessLin;
            }
        }

        // Brickwall Peak Limiter
        gLimiter.processStereoBlock(data, frames);
    }

    // Master Volume, Balance, L/R Gain, Mute + Metering + FFT Ring Buffer
    float sumSqL = 0.0f, sumSqR = 0.0f;
    float peakL = 0.0f, peakR = 0.0f;
    bool clipped = false;
    const float outScaleL = gMuted ? 0.0f : (gMasterLin * gLeftGainLin);
    const float outScaleR = gMuted ? 0.0f : (gMasterLin * gRightGainLin);

    for (int n = 0; n < frames; ++n) {
        float l = std::isfinite(data[n * 2]) ? data[n * 2] * outScaleL : 0.0f;
        float r = std::isfinite(data[n * 2 + 1]) ? data[n * 2 + 1] * outScaleR : 0.0f;

        if (std::fabs(l) >= 0.98f || std::fabs(r) >= 0.98f) clipped = true;
        l = std::clamp(l, -1.0f, 1.0f);
        r = std::clamp(r, -1.0f, 1.0f);

        data[n * 2] = l;
        data[n * 2 + 1] = r;

        sumSqL += l * l;
        sumSqR += r * r;
        peakL = std::max(peakL, std::fabs(l));
        peakR = std::max(peakR, std::fabs(r));

        gRingMono[gRingWritePos] = 0.5f * (l + r);
        gRingWritePos = (gRingWritePos + 1) % kFftSize;
    }

    gLastLeftRmsDb = linToDb(std::sqrt(sumSqL / frames));
    gLastRightRmsDb = linToDb(std::sqrt(sumSqR / frames));
    gLastLeftPeakDb = linToDb(peakL);
    gLastRightPeakDb = linToDb(peakR);
    gLastClipping = clipped ? 1.0f : 0.0f;

    env->ReleaseFloatArrayElements(pcmArray, data, 0);
}

JNIEXPORT void JNICALL
Java_com_soundmasterpro_audio_engine_NativeDspBridge_nativeGetTelemetry(
    JNIEnv* env, jobject, jfloatArray outTelemetry) {
    if (!outTelemetry || env->GetArrayLength(outTelemetry) < 6) return;
    std::lock_guard<std::mutex> lock(gDspMutex);
    float vals[6] = {
        gLastLeftRmsDb,
        gLastRightRmsDb,
        gLastLeftPeakDb,
        gLastRightPeakDb,
        gLimiter.lastReductionDb(),
        gLastClipping
    };
    env->SetFloatArrayRegion(outTelemetry, 0, 6, vals);
}

JNIEXPORT void JNICALL
Java_com_soundmasterpro_audio_engine_NativeDspBridge_nativeGetSpectrum(
    JNIEnv* env, jobject, jfloatArray outBins) {
    if (!outBins) return;
    const jsize len = env->GetArrayLength(outBins);
    if (len <= 0) return;

    std::lock_guard<std::mutex> lock(gDspMutex);
    // Linearize ring buffer for FFT
    for (int i = 0; i < kFftSize; ++i) {
        gFftScratch[i] = gRingMono[(gRingWritePos + i) % kFftSize];
    }
    smp::computeMagnitudeSpectrum(gFftScratch, kFftSize, gFftMags);

    const int copyCount = std::min<int>(len, kSpectrumBins);
    env->SetFloatArrayRegion(outBins, 0, copyCount, gFftMags);
}

JNIEXPORT jfloat JNICALL
Java_com_soundmasterpro_audio_engine_NativeDspBridge_nativeGetLimiterReductionDb(
    JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(gDspMutex);
    return gLimiter.lastReductionDb();
}

} // extern "C"
