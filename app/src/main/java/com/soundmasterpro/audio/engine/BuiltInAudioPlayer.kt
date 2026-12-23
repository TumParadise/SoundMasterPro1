package com.soundmasterpro.audio.engine

import android.content.Context
import android.media.*
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.Process
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.*
import kotlin.random.Random

/**
 * Real-time Android AudioTrack + MediaExtractor/MediaCodec decoder + Studio Test Generators.
 * Routes every PCM block through C++ NativeDspBridge (31-band EQ, Bass Processor, Loudness, Limiter, FFT).
 */
class BuiltInAudioPlayer(private val context: Context) {
    private val running = AtomicBoolean(false)
    private var workerThread: Thread? = null
    private var currentSource: SignalSource = SignalSource.STUDIO_BEAT
    private var fileUri: Uri? = null
    private var currentSampleRate = 48000
    private var audioSessionId = 0

    @Volatile
    private var lastGainFallback = 0.8f

    fun setFallbackGain(gain: Float) {
        lastGainFallback = gain.coerceIn(0f, 1.5f)
    }

    fun getSampleRate(): Int = currentSampleRate
    fun getAudioSessionId(): Int = audioSessionId
    fun isPlaying(): Boolean = running.get()

    fun checkSystemEqualizerSupport(): Boolean {
        return try {
            val eq = Equalizer(0, 0)
            eq.release()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun setLocalFile(uri: Uri) {
        fileUri = uri
        currentSource = SignalSource.LOCAL_FILE
    }

    fun start(source: SignalSource, onError: (String) -> Unit, onSessionReady: (Int, Int) -> Unit) {
        stop()
        currentSource = source
        running.set(true)

        workerThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            try {
                if (source == SignalSource.LOCAL_FILE && fileUri != null) {
                    playDecodedFile(fileUri!!, onSessionReady, onError)
                } else {
                    playGeneratedSignal(source, onSessionReady)
                }
            } catch (e: Exception) {
                onError(e.message ?: "ไม่สามารถเล่นเสียงผ่าน AudioTrack ได้")
            } finally {
                running.set(false)
            }
        }, "SMP-AudioEngine").apply { start() }
    }

    fun stop() {
        running.set(false)
        try {
            workerThread?.join(400)
        } catch (_: InterruptedException) {
            // ignore
        }
        workerThread = null
    }

    private fun createTrack(sampleRate: Int): AudioTrack {
        currentSampleRate = sampleRate.coerceIn(8000, 192000)
        if (NativeDspBridge.isAvailable) {
            NativeDspBridge.nativeInit(currentSampleRate.toFloat())
        }
        val minBytes = AudioTrack.getMinBufferSize(
            currentSampleRate,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_FLOAT
        ).coerceAtLeast(4096)
        val bufferBytes = max(minBytes * 2, 16384)
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setSampleRate(currentSampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .build()
            )
            .setBufferSizeInBytes(bufferBytes)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        audioSessionId = track.audioSessionId
        return track
    }

    private fun processAndWrite(track: AudioTrack, buffer: FloatArray, frames: Int) {
        if (NativeDspBridge.isAvailable) {
            NativeDspBridge.nativeProcessStereo(buffer, frames)
        } else {
            val g = lastGainFallback
            for (i in 0 until frames * 2) {
                buffer[i] = (buffer[i] * g).coerceIn(-1f, 1f)
            }
        }
        track.write(buffer, 0, frames * 2, AudioTrack.WRITE_BLOCKING)
    }

    private fun playGeneratedSignal(source: SignalSource, onSessionReady: (Int, Int) -> Unit) {
        val sr = 48000
        val track = createTrack(sr)
        onSessionReady(track.sampleRate, track.audioSessionId)
        track.play()

        val framesPerBlock = 512
        val pcm = FloatArray(framesPerBlock * 2)
        var sampleCounter = 0L

        // Pink noise state (Paul Kellet filter)
        var b0 = 0f; var b1 = 0f; var b2 = 0f; var b3 = 0f; var b4 = 0f; var b5 = 0f; var b6 = 0f
        var sweepPhase = 0.0
        val chordFreqs = doubleArrayOf(55.0, 110.0, 164.81, 220.0, 277.18, 329.63)
        val chordPhases = DoubleArray(chordFreqs.size)

        try {
            while (running.get()) {
                for (n in 0 until framesPerBlock) {
                    val t = sampleCounter.toDouble() / sr
                    var l = 0f
                    var r = 0f

                    when (source) {
                        SignalSource.PINK_NOISE -> {
                            val w = Random.nextFloat() * 2f - 1f
                            b0 = 0.99886f * b0 + w * 0.0555179f
                            b1 = 0.99332f * b1 + w * 0.0750759f
                            b2 = 0.96900f * b2 + w * 0.1538520f
                            b3 = 0.86650f * b3 + w * 0.3104856f
                            b4 = 0.55000f * b4 + w * 0.5329522f
                            b5 = -0.7616f * b5 - w * 0.0168980f
                            val p = (b0 + b1 + b2 + b3 + b4 + b5 + b6 + w * 0.5362f) * 0.045f
                            b6 = w * 0.115926f
                            l = p; r = p
                        }

                        SignalSource.SINE_SWEEP -> {
                            val cycle = (t % 5.5) / 5.5
                            val freq = 25.0 * (18000.0 / 25.0).pow(cycle)
                            sweepPhase += (2.0 * PI * freq) / sr
                            if (sweepPhase > 2.0 * PI) sweepPhase -= 2.0 * PI
                            val s = (sin(sweepPhase) * 0.32).toFloat()
                            l = s; r = s
                        }

                        SignalSource.CHORD_PAD -> {
                            for (i in chordFreqs.indices) {
                                chordPhases[i] += (2.0 * PI * chordFreqs[i]) / sr
                                if (chordPhases[i] > 2.0 * PI) chordPhases[i] -= 2.0 * PI
                                val amp = if (i == 0) 0.18f else 0.07f
                                val s = sin(chordPhases[i]).toFloat() * amp
                                val pan = (i - 2.5f) * 0.28f
                                l += s * (1f - max(0f, pan))
                                r += s * (1f + min(0f, pan))
                            }
                        }

                        else -> {
                            // Studio Beat (kick + sub + saw bass + snare + hi-hat + chord)
                            val beatPos = (t % 0.5) // 120 BPM eighth-note grid
                            val step = ((t / 0.25).toInt()) % 8
                            val stepT = t % 0.25

                            // Punchy kick
                            if (step == 0 || step == 3 || step == 4 || step == 6) {
                                val kickFreq = 45.0 + 100.0 * exp(-stepT * 26.0)
                                val kickEnv = exp(-stepT * 10.0)
                                val kick = sin(2.0 * PI * kickFreq * stepT) * kickEnv * 0.52
                                l += kick.toFloat(); r += kick.toFloat()
                            }

                            // Bassline
                            val bassHz = when (step) { 0,1 -> 55.0; 2 -> 65.41; 3 -> 73.42; 4,5 -> 49.0; else -> 61.74 }
                            val bSaw = ((bassHz * t) % 1.0) * 2.0 - 1.0
                            val bEnv = exp(-stepT * 6.0)
                            val bass = (bSaw * 0.16 + sin(2.0 * PI * bassHz * t) * 0.22) * bEnv
                            l += bass.toFloat(); r += bass.toFloat()

                            // Crisp Hi-hat
                            val hatEnv = exp(-stepT * 48.0).toFloat()
                            val hat = (Random.nextFloat() * 2f - 1f) * hatEnv * 0.12f
                            l += hat * 0.9f; r += hat

                            // Snare hit
                            if (step == 2 || step == 6) {
                                val snEnv = exp(-stepT * 22.0).toFloat()
                                val sn = (Random.nextFloat() * 2f - 1f) * snEnv * 0.22f
                                l += sn; r += sn * 0.92f
                            }

                            // Warm stereo pad
                            val padEnv = exp(-beatPos * 2.2).toFloat() * 0.08f
                            val p1 = sin(2.0 * PI * 220.0 * t).toFloat() * padEnv
                            val p2 = sin(2.0 * PI * 261.63 * t).toFloat() * padEnv
                            val p3 = sin(2.0 * PI * 329.63 * t).toFloat() * padEnv
                            l += p1 + p2 * 0.7f + p3 * 0.4f
                            r += p1 * 0.8f + p2 * 0.5f + p3
                        }
                    }

                    pcm[n * 2] = l
                    pcm[n * 2 + 1] = r
                    sampleCounter++
                }
                processAndWrite(track, pcm, framesPerBlock)
            }
        } finally {
            try { track.stop() } catch (_: Exception) {}
            track.release()
        }
    }

    private fun playDecodedFile(uri: Uri, onSessionReady: (Int, Int) -> Unit, onError: (String) -> Unit) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var track: AudioTrack? = null
        try {
            extractor.setDataSource(context, uri, null)
            var audioTrackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    format = f
                    break
                }
            }
            if (audioTrackIndex < 0 || format == null) {
                onError("ไม่พบแทร็กเสียงในไฟล์ที่เลือก")
                return
            }

            extractor.selectTrack(audioTrackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            val sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceIn(8000, 192000)
            } else 48000
            var channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            } else 2
            var isFloatPcm = false

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val audioTrack = createTrack(sampleRate)
            track = audioTrack
            onSessionReady(audioTrack.sampleRate, audioTrack.audioSessionId)
            audioTrack.play()

            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var stereoOut = FloatArray(4096)

            while (running.get() && !outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)!!
                        val read = extractor.readSampleData(inBuf, 0)
                        if (read < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, read, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            isFloatPcm = outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                        }
                    }
                    outIdx >= 0 -> {
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            outBuf.order(ByteOrder.LITTLE_ENDIAN)

                            val safeChannels = channels.coerceAtLeast(1)
                            val rawFrames = if (isFloatPcm) {
                                bufferInfo.size / (4 * safeChannels)
                            } else {
                                bufferInfo.size / (2 * safeChannels)
                            }
                            if (rawFrames > 0) {
                                if (isFloatPcm) {
                                    val fb = outBuf.asFloatBuffer()
                                    val frames = minOf(rawFrames, fb.remaining() / safeChannels)
                                    if (frames > 0) {
                                        if (stereoOut.size < frames * 2) stereoOut = FloatArray(frames * 2)
                                        for (n in 0 until frames) {
                                            val l = fb.get(n * safeChannels)
                                            val r = if (safeChannels >= 2) fb.get(n * safeChannels + 1) else l
                                            stereoOut[n * 2] = l
                                            stereoOut[n * 2 + 1] = r
                                        }
                                        processAndWrite(audioTrack, stereoOut, frames)
                                    }
                                } else {
                                    val sb = outBuf.asShortBuffer()
                                    val frames = minOf(rawFrames, sb.remaining() / safeChannels)
                                    if (frames > 0) {
                                        if (stereoOut.size < frames * 2) stereoOut = FloatArray(frames * 2)
                                        for (n in 0 until frames) {
                                            val l = sb.get(n * safeChannels) / 32768f
                                            val r = if (safeChannels >= 2) sb.get(n * safeChannels + 1) / 32768f else l
                                            stereoOut[n * 2] = l
                                            stereoOut[n * 2 + 1] = r
                                        }
                                        processAndWrite(audioTrack, stereoOut, frames)
                                    }
                                }
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                    }
                }
            }
        } finally {
            try { codec?.stop(); codec?.release() } catch (_: Exception) {}
            try { extractor.release() } catch (_: Exception) {}
            try { track?.stop(); track?.release() } catch (_: Exception) {}
        }
    }
}
