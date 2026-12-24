package com.example.loopsynth

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

/**
 * Data class representing a lightweight DSP sound patch configuration per instrument track (0..10).
 *
 * @param pitchOffsetSemitones Semitone pitch adjustment offset (-12.0f to +12.0f).
 * @param lengthMultiplier Scale multiplier for envelope decay / sound duration (0.3f to 2.5f).
 * @param chorus Chorus effect mix level (0.0f to 1.0f).
 * @param reverb Feedback delay reverb mix level (0.0f to 1.0f).
 * @param brightness 1-pole low-pass filter cutoff control (0.0f = dark/muffled, 1.0f = wide open/bright).
 * @param drive Soft-clipping distortion intensity (0.0f to 1.0f).
 */
data class SynthPatch(
    val pitchOffsetSemitones: Float = 0f,
    val lengthMultiplier: Float = 1.0f,
    val chorus: Float = 0f,
    val reverb: Float = 0f,
    val brightness: Float = 0.8f,
    val drive: Float = 0f,
)

/**
 * Lightweight real-time audio synthesizer engine using AudioTrack.
 * Designed for maximum dynamic response, pitch responsiveness, filter opening, and per-track DSP effects.
 *
 * Supported instrument types:
 * - 0: Kick/Sub (deep sub-bass punch to snappy high kick)
 * - 1: Snare/Percussion (low thud tom to bright high snare snap)
 * - 2: Hi-Hat (crisp high-pass noise with pitch-controlled decay & openness)
 * - 3: Warm Bass (2-octave switchable scale with dynamic LPF)
 * - 4: Pluck-Synth (2-octave switchable scale shimmer pluck with upper overtones)
 * - 5: Marimba / Xylophon (warm sine fundamental + 4th overtone wooden attack)
 * - 6: Space-Pad / Bell (soft floating FM/chorus pad with dual detuned sine/triangle waves)
 * - 7..10: Custom Microphone Samples 1..4 (with exact auto-trimming and pitch-shifted playback)
 *
 * Supported scale modes (currentScaleMode: 0 to 2):
 * - 0: Happy / Dur-Pentatonik ([0, 2, 4, 7, 9, 12, 14, 16, 19, 21])
 * - 1: Mystisch / Moll-Pentatonik ([0, 3, 5, 7, 10, 12, 15, 17, 19, 22])
 * - 2: Space / Japanische Hirajoshi-Skala ([0, 2, 3, 7, 8, 12, 14, 15, 19, 20])
 */
class AudioEngine(filesDir: File? = null) {

    companion object {
        const val SAMPLE_RATE = 44100
        const val BUFFER_SIZE_SAMPLES = 256
        private const val MIN_TRACK_BUFFER_BYTES = 8192
        private const val TIMESTAMP_REFRESH_NANOS = 500_000_000L
        private const val TWO_PI = (2.0 * PI).toFloat()
    }

    // DSP patch settings array for instruments 0..10
    val patches = Array(11) { SynthPatch() }

    /** Lautstärke je Spur 0..10 (1 = 100 %), gilt für neu gestartete Töne. */
    val volumes = FloatArray(11) { 1f }

    private var storageDir: File? = filesDir

    private var audioTrack: AudioTrack? = null
    private var audioThread: Thread? = null

    @Volatile
    private var isRunning = false

    /**
     * Wird im Audio-Thread vor jedem Block aufgerufen (Startframe seit [start], Blocklänge).
     * Hier gestartete Töne erklingen noch in diesem Block. Darf nicht blockieren.
     */
    @Volatile
    var onRenderBlock: ((startFrame: Long, frames: Int) -> Unit)? = null

    @Volatile
    private var writtenFrames = 0L
    private var heardFrames = 0L
    private val timestamp = AudioTimestamp()
    private var hasTimestamp = false
    private var timestampReadNanos = 0L

    @Volatile
    var currentScaleMode: Int = 0

    @Volatile
    var masterUnderwaterFilter: Boolean = false

    @Volatile
    var masterTapePitchFactor: Float = 1.0f

    // Custom microphone sample storage (slots 0..3 for instrument types 7..10)
    private val customSamples = Array<FloatArray?>(4) { null }

    @Volatile
    private var isRecording = false

    private var currentAudioRecord: AudioRecord? = null
    private var recordingJob: Job? = null
    private val engineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val activeVoices = ConcurrentLinkedQueue<Voice>()

    private var isOffline = false
    private val offlineMixer by lazy { Mixer() }

    /** Kopie mit denselben Klängen, die nichts abspielt, sondern über [renderBlock] gerendert wird. */
    fun offlineCopy(): AudioEngine = AudioEngine().also { copy ->
        patches.copyInto(copy.patches)
        volumes.copyInto(copy.volumes)
        customSamples.copyInto(copy.customSamples)
        copy.currentScaleMode = currentScaleMode
        copy.isOffline = true
    }

    /** Rendert den nächsten Block ([BUFFER_SIZE_SAMPLES] Samples) einer [offlineCopy]. */
    fun renderBlock(pcm: ShortArray) = offlineMixer.renderBlock(pcm)

    init {
        filesDir?.let { dir ->
            initStorage(dir)
        }
    }

    /**
     * Initializes storage directory for custom microphone sample persistence.
     * Loads any previously saved PCM samples from disk into [customSamples].
     */
    fun initStorage(filesDir: File) {
        storageDir = filesDir
        loadSamplesFromDisk(filesDir)
    }

    private fun loadSamplesFromDisk(dir: File) {
        for (slotIndex in 0..3) {
            val file = File(dir, "custom_slot_$slotIndex.pcm")
            if (!file.exists() || (file.length() <= 0)) continue
            try {
                val sampleCount = (file.length() / 2).toInt()
                if (sampleCount <= 0) continue
                val floatArray = FloatArray(sampleCount)
                val dis = DataInputStream(BufferedInputStream(FileInputStream(file)))
                for (i in 0 until sampleCount) {
                    val pcm16 = dis.readShort()
                    floatArray[i] = pcm16.toFloat() / 32768.0f
                }
                dis.close()
                customSamples[slotIndex] = floatArray
            } catch (_: Exception) {
            }
        }
    }

    /** Slot-Indizes (0..3), für die eine Aufnahme geladen ist. */
    fun recordedSlots(): Set<Int> = customSamples.indices.filter { customSamples[it] != null }.toSet()

    private fun saveSampleToDisk(slotIndex: Int, sample: FloatArray, dir: File) {
        try {
            if (!dir.exists()) {
                dir.mkdirs()
            }
            val file = File(dir, "custom_slot_$slotIndex.pcm")
            val dos = DataOutputStream(BufferedOutputStream(FileOutputStream(file)))
            for (f in sample) {
                val pcm16 = (f * 32767.0f).toInt().coerceIn(-32768, 32767).toShort()
                dos.writeShort(pcm16.toInt())
            }
            dos.flush()
            dos.close()
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun start() {
        if (isRunning) return

        val minBufferSize = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )

        val bufferSize = maxOf(minBufferSize * 2, MIN_TRACK_BUFFER_BYTES)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val audioFormat = AudioFormat.Builder()
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .build()

        audioTrack = AudioTrack.Builder()
            .setAudioAttributes(audioAttributes)
            .setAudioFormat(audioFormat)
            .setBufferSizeInBytes(bufferSize)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()

        writtenFrames = 0L
        heardFrames = 0L
        hasTimestamp = false
        timestampReadNanos = 0L
        audioTrack?.play()
        isRunning = true

        audioThread = Thread {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO)
            audioLoop()
        }.apply {
            name = "AudioEngineThread"
            start()
        }
    }

    /** Anzahl der Frames seit [start], die bereits zu hören waren (für die Anzeige). */
    @Synchronized
    fun playedFrames(): Long {
        val track = audioTrack ?: return heardFrames
        val now = System.nanoTime()
        if (!hasTimestamp || now - timestampReadNanos > TIMESTAMP_REFRESH_NANOS) {
            hasTimestamp = track.getTimestamp(timestamp)
            timestampReadNanos = now
        }
        val position = if (hasTimestamp) {
            timestamp.framePosition + (now - timestamp.nanoTime) * SAMPLE_RATE / 1_000_000_000L
        } else {
            track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
        }
        heardFrames = maxOf(heardFrames, minOf(position, writtenFrames))
        return heardFrames
    }

    /**
     * Stops any ongoing custom sample recording session early.
     */
    fun stopRecordingEarly() {
        isRecording = false
        try {
            currentAudioRecord?.let { record ->
                if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    record.stop()
                }
            }
        } catch (_: Exception) {
        }
    }

    /**
     * Records a custom microphone sample into the given slot index (0..3).
     * Runs asynchronously on [Dispatchers.IO] using [AudioRecord] (44100 Hz, Mono, PCM_16BIT).
     *
     * @param slotIndex Target slot index (0 to 3, corresponding to instrumentType 7 to 10)
     * @param onComplete Callback invoked on the Main thread when recording and processing complete.
     */
    @SuppressLint("MissingPermission")
    fun recordCustomSample(slotIndex: Int, onComplete: () -> Unit) {
        if (slotIndex !in (0..3)) return

        stopRecordingEarly()
        isRecording = true

        recordingJob = engineScope.launch(Dispatchers.IO) {
            val sampleRate = SAMPLE_RATE
            val minBufferSize = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )

            if (minBufferSize <= 0) {
                isRecording = false
                withContext(Dispatchers.Main) { onComplete() }
                return@launch
            }

            val bufferSize = maxOf(minBufferSize, 2048)
            val audioRecord = try {
                AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize,
                )
            } catch (_: Exception) {
                isRecording = false
                withContext(Dispatchers.Main) { onComplete() }
                return@launch
            }

            if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
                audioRecord.release()
                isRecording = false
                withContext(Dispatchers.Main) { onComplete() }
                return@launch
            }

            currentAudioRecord = audioRecord

            val maxSamples = 2 * sampleRate // Max 2.0 seconds = 88200 samples
            val silenceThresholdSamples = (sampleRate * 0.25f).toInt() // 250ms = 11025 samples
            val rawBuffer = FloatArray(maxSamples)
            var totalRecordedSamples = 0

            var soundDetected = false
            var silenceSampleCount = 0

            val chunkBuffer = ShortArray(512)

            try {
                audioRecord.startRecording()

                while (isRecording && (totalRecordedSamples < maxSamples)) {
                    val readCount = audioRecord.read(chunkBuffer, 0, chunkBuffer.size)
                    if (readCount <= 0) break

                    var stopLoop = false
                    for (i in 0 until readCount) {
                        if ((totalRecordedSamples >= maxSamples) || !isRecording) {
                            stopLoop = true
                            break
                        }

                        val floatVal = chunkBuffer[i] / 32768.0f
                        val amp = abs(floatVal)
                        rawBuffer[totalRecordedSamples++] = floatVal

                        if (!soundDetected) {
                            if (amp > 0.03f) {
                                soundDetected = true
                            }
                        } else {
                            if (amp < 0.03f) {
                                silenceSampleCount++
                                if (silenceSampleCount >= silenceThresholdSamples) {
                                    stopLoop = true
                                    break
                                }
                            } else {
                                silenceSampleCount = 0
                            }
                        }
                    }

                    if (stopLoop) break
                }
            } catch (_: Exception) {
            } finally {
                try {
                    if (audioRecord.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        audioRecord.stop()
                    }
                    audioRecord.release()
                } catch (_: Exception) {
                }
                if (currentAudioRecord == audioRecord) {
                    currentAudioRecord = null
                }
                isRecording = false
            }

            // Post-process, trim, normalize, fade, and save sample
            processAndSaveSample(slotIndex, rawBuffer, totalRecordedSamples, onComplete)
        }
    }

    private suspend fun processAndSaveSample(
        slotIndex: Int,
        rawBuffer: FloatArray,
        totalRecordedSamples: Int,
        onComplete: () -> Unit,
    ) {
        if (totalRecordedSamples <= 0) {
            withContext(Dispatchers.Main) { onComplete() }
            return
        }

        // Search for first sample index where amplitude > 0.025f
        var startIdx = -1
        for (i in 0 until totalRecordedSamples) {
            if (abs(rawBuffer[i]) > 0.025f) {
                startIdx = i
                break
            }
        }

        if (startIdx == -1) {
            // Nothing audible recorded
            withContext(Dispatchers.Main) { onComplete() }
            return
        }

        // Search for last sample index where amplitude > 0.025f
        var endIdx = -1
        for (i in (totalRecordedSamples - 1) downTo startIdx) {
            if (abs(rawBuffer[i]) > 0.025f) {
                endIdx = i
                break
            }
        }

        if (endIdx == -1) {
            withContext(Dispatchers.Main) { onComplete() }
            return
        }

        // 5ms buffer before and after (5ms @ 44100Hz = 220 samples)
        val bufferSamples = (SAMPLE_RATE * 0.005f).toInt()
        val paddedStart = maxOf(0, startIdx - bufferSamples)
        val paddedEnd = minOf(totalRecordedSamples, endIdx + 1 + bufferSamples)

        if (paddedEnd <= paddedStart) {
            withContext(Dispatchers.Main) { onComplete() }
            return
        }

        // Copy active range
        val trimmed = rawBuffer.copyOfRange(paddedStart, paddedEnd)

        // Normalize peak volume to 0.95f
        var maxPeak = 0.0f
        for (sample in trimmed) {
            val amp = abs(sample)
            if (amp > maxPeak) {
                maxPeak = amp
            }
        }

        if (maxPeak > 0.0001f) {
            val scale = 0.95f / maxPeak
            for (i in trimmed.indices) {
                trimmed[i] *= scale
            }
        }

        // Short Fade-In and Fade-Out (150 samples / ~3.5ms) against clicks
        val fadeLength = 150.coerceAtMost(trimmed.size / 2)
        if (fadeLength > 0) {
            for (i in 0 until fadeLength) {
                val factor = i.toFloat() / fadeLength.toFloat()
                trimmed[i] *= factor
                trimmed[trimmed.size - 1 - i] *= factor
            }
        }

        // Save result in RAM
        customSamples[slotIndex] = trimmed

        // Save result to Disk
        storageDir?.let { dir ->
            saveSampleToDisk(slotIndex, trimmed, dir)
        }

        // Call onComplete on Main thread
        withContext(Dispatchers.Main) {
            onComplete()
        }
    }

    /** Startet den Ton eines [LoopNode]. */
    fun trigger(node: LoopNode, frameOffset: Int = 0) = triggerSound(
        instrumentType = node.instrumentType,
        normalizedPitch = (1f - node.y).coerceIn(0f, 1f),
        intensity = node.intensity,
        frameOffset = frameOffset,
    )

    /**
     * Triggers a synthesized or recorded custom sound with full dynamic control and per-track DSP patch settings.
     *
     * @param instrumentType 0 = Kick, 1 = Snare, 2 = Hi-Hat, 3 = Warm Bass, 4 = Pluck-Synth, 5 = Marimba/Xylophon, 6 = Space-Pad/Bell, 7..10 = Custom Samples 1..4
     * @param normalizedPitch Pitch control (0.0f to 1.0f) - continuous pitch for drums/hats/custom samples, 2 octaves scale for tonals
     * @param intensity Dynamic volume and filter brightness control (0.2f to 1.0f)
     * @param frameOffset Startversatz im nächsten Block; nur sinnvoll aus [onRenderBlock]
     */
    fun triggerSound(
        instrumentType: Int,
        normalizedPitch: Float = 0.5f,
        intensity: Float = 0.8f,
        frameOffset: Int = 0,
    ) {
        // Ohne laufenden Audio-Thread würden sich Stimmen ansammeln und später gleichzeitig erklingen
        if (!isRunning && !isOffline) return
        val pitch = normalizedPitch.coerceIn(0.0f, 1.0f)
        val dyn = intensity.coerceIn(0.2f, 1.0f)
        val scaleMode = currentScaleMode
        val validSlot = instrumentType.coerceIn(0, 10)
        val patch = patches[validSlot]

        if (instrumentType in (7..10)) {
            val slotIndex = instrumentType - 7
            val sample = customSamples[slotIndex] ?: return
            activeVoices.add(CustomSampleVoice(sample, pitch, dyn, patch).apply {
                startOffset = frameOffset
                gain = volumes[validSlot]
            })
            return
        }

        val voice: Voice = when (abs(instrumentType) % 7) {
            0 -> KickVoice(pitch, dyn, patch)
            1 -> SnareVoice(pitch, dyn, patch)
            2 -> HiHatVoice(pitch, dyn, patch)
            3 -> WarmBassVoice(pitch, dyn, scaleMode, patch)
            4 -> CosmicPluckVoice(pitch, dyn, scaleMode, patch)
            5 -> MarimbaVoice(pitch, dyn, scaleMode, patch)
            6 -> SpacePadVoice(pitch, dyn, scaleMode, patch)
            else -> KickVoice(pitch, dyn, patch)
        }
        voice.startOffset = frameOffset
        voice.gain = volumes[validSlot]
        activeVoices.add(voice)
    }

    @Synchronized
    fun release() {
        stopRecordingEarly()
        isRunning = false
        audioThread?.let { thread ->
            try {
                thread.join(500)
            } catch (_: InterruptedException) {
            }
        }
        audioThread = null

        audioTrack?.apply {
            try {
                stop()
            } catch (_: Exception) {
            }
            release()
        }
        audioTrack = null
        activeVoices.clear()
    }

    private fun audioLoop() {
        val pcmBuffer = ShortArray(BUFFER_SIZE_SAMPLES)
        val mixer = Mixer()

        while (isRunning) {
            onRenderBlock?.invoke(writtenFrames, BUFFER_SIZE_SAMPLES)
            mixer.renderBlock(pcmBuffer)

            val track = audioTrack ?: break
            val written = track.write(pcmBuffer, 0, BUFFER_SIZE_SAMPLES)
            if (written < 0) {
                break
            }
            writtenFrames += written
        }
    }

    /** Mischt alle klingenden Stimmen mit Hall, Master-Effekt und Limiter. */
    private inner class Mixer {
        private val sampleBuffer = FloatArray(BUFFER_SIZE_SAMPLES)
        private val reverbSendBuffer = FloatArray(BUFFER_SIZE_SAMPLES)
        private val reverbEffect = ReverbEffect()
        private val underwaterFilter = UnderwaterFilter()

        fun renderBlock(pcm: ShortArray) {
            sampleBuffer.fill(0.0f)
            reverbSendBuffer.fill(0.0f)

            val iterator = activeVoices.iterator()
            while (iterator.hasNext()) {
                val voice = iterator.next()
                if (voice.isFinished) {
                    iterator.remove()
                    continue
                }
                val revAmount = voice.patch.reverb
                val firstFrame = voice.startOffset
                voice.startOffset = 0
                for (i in firstFrame until BUFFER_SIZE_SAMPLES) {
                    if (voice.isFinished) break
                    val s = voice.nextSample() * voice.gain
                    sampleBuffer[i] += s
                    if (revAmount > 0.0f) {
                        reverbSendBuffer[i] += s * revAmount
                    }
                }
            }

            for (i in 0 until BUFFER_SIZE_SAMPLES) {
                val revOutput = reverbEffect.process(reverbSendBuffer[i])
                var mixed = sampleBuffer[i] + revOutput
                if (masterUnderwaterFilter) {
                    mixed = underwaterFilter.process(mixed)
                }
                val limited = tanh(mixed * 0.85f)
                pcm[i] = (limited * 32767.0f).toInt().coerceIn(-32768, 32767).toShort()
            }
        }
    }

    // =========================================================================
    // DSP & Reverb / Filter Helper Classes
    // =========================================================================

    private class CombFilter(private val delaySamples: Int, private val feedback: Float = 0.70f) {
        private val buffer = FloatArray(delaySamples)
        private var pos = 0

        fun process(input: Float): Float {
            val out = buffer[pos]
            buffer[pos] = input + (out * feedback)
            pos = (pos + 1) % delaySamples
            return out
        }
    }

    private class ReverbEffect {
        // 3 parallel comb filter delays (~29ms, ~37ms, ~43ms at 44100Hz)
        // 29ms = 1279 samples, 37ms = 1632 samples, 43ms = 1896 samples
        private val comb1 = CombFilter(1279, 0.74f)
        private val comb2 = CombFilter(1632, 0.71f)
        private val comb3 = CombFilter(1896, 0.68f)

        fun process(input: Float): Float {
            val c1 = comb1.process(input)
            val c2 = comb2.process(input)
            val c3 = comb3.process(input)
            return (c1 + c2 + c3) * 0.35f
        }
    }

    /**
     * Smooth 1-pole low-pass filter (cutoff ~350 Hz @ 44100 Hz) with subtle resonance boost for underwater master effect.
     */
    private class UnderwaterFilter {
        private var lpState = 0.0f
        private var prevLpState = 0.0f
        private val alpha = (TWO_PI * 350.0f / SAMPLE_RATE).coerceIn(0.01f, 0.99f)
        private val resonance = 0.25f

        fun process(input: Float): Float {
            val resFeedback = (lpState - prevLpState) * resonance
            prevLpState = lpState
            lpState += alpha * (input - lpState + resFeedback)
            return lpState * 1.15f
        }
    }

    // =========================================================================
    // DSP & Voice Base / Child Classes
    // =========================================================================

    private interface Voice {
        val isFinished: Boolean
        val patch: SynthPatch

        /** Frame im ersten Block, ab dem die Stimme erklingt. */
        var startOffset: Int

        /** Spurlautstärke. */
        var gain: Float
        fun nextSample(): Float
    }

    private abstract inner class BaseVoice(override val patch: SynthPatch) : Voice {
        override var startOffset = 0
        override var gain = 1f
        private var lpState = 0.0f
        private var chorusBuffer: FloatArray? = null
        private var chorusWritePos = 0
        private var chorusLfoPhase = 0.0f

        abstract fun generateRawSample(): Float

        override fun nextSample(): Float {
            if (isFinished) return 0.0f

            var sample = generateRawSample()

            // 1. Soft-clipping Drive
            if (patch.drive > 0.0f) {
                sample = tanh(sample * (1.0f + (patch.drive * 4.0f)))
            }

            // 2. Brightness 1-Pole Low-Pass Filter
            val alpha = (0.04f + (patch.brightness.coerceIn(0.0f, 1.0f) * 0.96f)).coerceIn(0.01f, 1.0f)
            lpState += alpha * (sample - lpState)
            sample = lpState

            // 3. Chorus (15ms delay ~662 samples + 1.5Hz LFO modulation)
            if (patch.chorus > 0.0f) {
                var buf = chorusBuffer
                if (buf == null) {
                    buf = FloatArray(1024)
                    chorusBuffer = buf
                }
                buf[chorusWritePos] = sample

                val tapeSpeed = masterTapePitchFactor.coerceIn(0.05f, 3.0f)
                chorusLfoPhase += (TWO_PI * 1.5f * tapeSpeed) / SAMPLE_RATE
                if (chorusLfoPhase >= TWO_PI) chorusLfoPhase -= TWO_PI

                val lfoMod = sin(chorusLfoPhase) * 15.0f
                val delaySamples = 661.5f + lfoMod

                var readPosFloat = chorusWritePos.toFloat() - delaySamples
                while (readPosFloat < 0f) readPosFloat += 1024f
                val rIdx1 = readPosFloat.toInt() % 1024
                val rIdx2 = (rIdx1 + 1) % 1024
                val frac = readPosFloat - readPosFloat.toInt()
                val delayedSample = buf[rIdx1] + (frac * (buf[rIdx2] - buf[rIdx1]))

                chorusWritePos = (chorusWritePos + 1) % 1024
                sample += delayedSample * patch.chorus * 0.6f
            }

            return sample
        }
    }

    /**
     * Voice playback for recorded custom microphone samples (instruments 7..10).
     * Uses linear interpolation to adjust playback rate based on pitch and pitch offset.
     */
    private inner class CustomSampleVoice(
        private val sample: FloatArray,
        normalizedPitch: Float,
        private val intensity: Float,
        patch: SynthPatch,
    ) : BaseVoice(patch) {

        private val pitchFactor = 2.0f.pow(patch.pitchOffsetSemitones / 12.0f)
        private val basePlaybackRate = (0.5f + (normalizedPitch.coerceIn(0.0f, 1.0f) * 1.5f)) * pitchFactor
        private var position = 0.0f

        private val lenMult = patch.lengthMultiplier.coerceIn(0.3f, 2.5f)
        private val maxPosition = (sample.size * lenMult).coerceAtMost(sample.size.toFloat())

        override val isFinished: Boolean
            get() = (position >= maxPosition) || (position >= sample.size)

        override fun generateRawSample(): Float {
            if (isFinished) return 0.0f

            val index = position.toInt()
            val fraction = position - index

            val currentVal = sample[index]
            val nextVal = if ((index + 1) < sample.size) sample[index + 1] else 0.0f
            val interpolated = currentVal + (fraction * (nextVal - currentVal))

            val tapeSpeed = masterTapePitchFactor.coerceIn(0.05f, 3.0f)
            position += basePlaybackRate * tapeSpeed
            return interpolated * intensity
        }
    }

    /**
     * Instrument 0: Kick / Sub
     */
    private inner class KickVoice(
        normalizedPitch: Float,
        private val intensity: Float,
        patch: SynthPatch,
    ) : BaseVoice(patch) {

        private val pitchFactor = 2.0f.pow(patch.pitchOffsetSemitones / 12.0f)
        private val lenMult = patch.lengthMultiplier.coerceIn(0.3f, 2.5f)

        private val startFreq = (60.0f + (normalizedPitch * 260.0f)) * pitchFactor
        private val endFreq = (30.0f + (normalizedPitch * 50.0f)) * pitchFactor
        private val pitchDecaySpeed = (20.0f + ((1.0f - normalizedPitch) * 12.0f)) / lenMult

        private var phase = 0.0f
        private var timeSeconds = 0.0f
        private val totalDurationSec = (0.35f - (normalizedPitch * 0.12f)) * lenMult

        private val ampDecayRate = (10.0f + ((1.0f - intensity) * 6.0f)) / lenMult

        override val isFinished: Boolean
            get() = timeSeconds >= totalDurationSec

        override fun generateRawSample(): Float {
            if (isFinished) return 0.0f

            val tapeSpeed = masterTapePitchFactor.coerceIn(0.05f, 3.0f)
            val t = timeSeconds
            val progress = (t / totalDurationSec).coerceIn(0.0f, 1.0f)

            val currentFreq = (endFreq + ((startFreq - endFreq) * exp(-t * pitchDecaySpeed))) * tapeSpeed

            phase += (TWO_PI * currentFreq) / SAMPLE_RATE
            if (phase >= TWO_PI) phase -= TWO_PI

            val ampEnvelope = exp(-t * ampDecayRate) * (1.0f - (progress * progress))

            val click = if ((t < 0.0027f) && (intensity > 0.5f)) {
                ((Random.nextFloat() * 2.0f) - 1.0f) * (1.0f - (t / 0.0027f)) * 0.3f * intensity
            } else 0.0f

            val rawSample = (sin(phase) * ampEnvelope * intensity * 1.2f) + click

            val output = if (intensity > 0.7f) {
                tanh(rawSample * (1.0f + ((intensity - 0.7f) * 1.5f)))
            } else {
                rawSample
            }

            timeSeconds += tapeSpeed / SAMPLE_RATE.toFloat()
            return output
        }
    }

    /**
     * Instrument 1: Snare / Percussion
     */
    private inner class SnareVoice(
        normalizedPitch: Float,
        private val intensity: Float,
        patch: SynthPatch,
    ) : BaseVoice(patch) {

        private val pitchFactor = 2.0f.pow(patch.pitchOffsetSemitones / 12.0f)
        private val lenMult = patch.lengthMultiplier.coerceIn(0.3f, 2.5f)

        private val bodyStartFreq = (120.0f + (normalizedPitch * 300.0f)) * pitchFactor
        private val bodyEndFreq = (60.0f + (normalizedPitch * 140.0f)) * pitchFactor

        private var bodyPhase = 0.0f
        private var hpLastInput = 0.0f
        private var hpLastOutput = 0.0f
        private var lpOutput = 0.0f

        private var timeSeconds = 0.0f
        private val totalDurationSec = (0.28f - (normalizedPitch * 0.10f)) * lenMult

        private val hpAlpha = (0.40f + (normalizedPitch * 0.45f)).coerceIn(0.05f, 0.95f)
        private val lpAlpha = (0.15f + (intensity * 0.75f)).coerceIn(0.05f, 0.95f)

        override val isFinished: Boolean
            get() = timeSeconds >= totalDurationSec

        override fun generateRawSample(): Float {
            if (isFinished) return 0.0f

            val tapeSpeed = masterTapePitchFactor.coerceIn(0.05f, 3.0f)
            val t = timeSeconds

            val currentFreq = (bodyEndFreq + ((bodyStartFreq - bodyEndFreq) * exp(-t * (30.0f / lenMult)))) * tapeSpeed
            bodyPhase += (TWO_PI * currentFreq) / SAMPLE_RATE
            if (bodyPhase >= TWO_PI) bodyPhase -= TWO_PI
            val bodySample = sin(bodyPhase) * exp(-t * (22.0f / lenMult)) * 0.6f

            val rawNoise = Random.nextFloat() * 2.0f - 1.0f
            val hpNoise = hpAlpha * (hpLastOutput + rawNoise - hpLastInput)
            hpLastInput = rawNoise
            hpLastOutput = hpNoise

            lpOutput += lpAlpha * (hpNoise - lpOutput)

            val noiseEnvelope = exp(-t * ((16.0f + (1.0f - intensity) * 14.0f) / lenMult))
            val noiseSample = lpOutput * noiseEnvelope * 0.7f * intensity

            timeSeconds += tapeSpeed / SAMPLE_RATE.toFloat()
            return (bodySample * (1.1f - intensity * 0.3f) + noiseSample) * intensity * 0.95f
        }
    }

    /**
     * Instrument 2: Hi-Hat
     */
    private inner class HiHatVoice(
        normalizedPitch: Float,
        private val intensity: Float,
        patch: SynthPatch,
    ) : BaseVoice(patch) {

        private val pitchFactor = 2.0f.pow(patch.pitchOffsetSemitones / 12.0f)
        private val lenMult = patch.lengthMultiplier.coerceIn(0.3f, 2.5f)

        private var hpLastInput = 0.0f
        private var hpLastOutput = 0.0f

        private val durationSec = (0.04f + (normalizedPitch * 0.31f)) * lenMult
        private val decayRate = (75.0f - (normalizedPitch * 58.0f)) / lenMult

        private val hpAlpha = (0.72f + (normalizedPitch * 0.16f) * pitchFactor).coerceIn(0.2f, 0.98f)

        private var timeSeconds = 0.0f

        override val isFinished: Boolean
            get() = timeSeconds >= durationSec

        override fun generateRawSample(): Float {
            if (isFinished) return 0.0f

            val tapeSpeed = masterTapePitchFactor.coerceIn(0.05f, 3.0f)
            val t = timeSeconds

            val rawNoise = Random.nextFloat() * 2.0f - 1.0f

            val hpNoise = hpAlpha * (hpLastOutput + rawNoise - hpLastInput)
            hpLastInput = rawNoise
            hpLastOutput = hpNoise

            val ampEnvelope = exp(-t * decayRate)

            val output = hpNoise * ampEnvelope * intensity * 0.75f

            timeSeconds += tapeSpeed / SAMPLE_RATE.toFloat()
            return output
        }
    }

    /**
     * Instrument 3: Warm Bass
     */
    private inner class WarmBassVoice(
        normalizedPitch: Float,
        private val intensity: Float,
        scaleMode: Int,
        patch: SynthPatch,
    ) : BaseVoice(patch) {

        private val pitchFactor = 2.0f.pow(patch.pitchOffsetSemitones / 12.0f)
        private val lenMult = patch.lengthMultiplier.coerceIn(0.3f, 2.5f)

        private val baseFreq = (Tuning.frequency(scaleMode, normalizedPitch) / 2.0f) * pitchFactor

        private var phase = 0.0f
        private var lpOutput = 0.0f
        private var timeSeconds = 0.0f
        private val totalDurationSec = 0.55f * lenMult

        private val baseCutoffAlpha = (0.03f + intensity * intensity * 0.35f).coerceAtMost(0.8f)

        override val isFinished: Boolean
            get() = timeSeconds >= totalDurationSec

        override fun generateRawSample(): Float {
            if (isFinished) return 0.0f

            val tapeSpeed = masterTapePitchFactor.coerceIn(0.05f, 3.0f)
            val t = timeSeconds
            val currentFreq = baseFreq * tapeSpeed

            phase += TWO_PI * currentFreq / SAMPLE_RATE
            if (phase >= TWO_PI) phase -= TWO_PI

            val sineWave = sin(phase)
            val normPhase = phase / TWO_PI
            val triWave = 2.0f * abs(2.0f * (normPhase - kotlin.math.floor(normPhase + 0.5f))) - 1.0f

            val sineWeight = 0.8f - intensity * 0.4f
            val triWeight = 0.2f + intensity * 0.4f
            val rawSample = sineWave * sineWeight + triWave * triWeight

            val filterEnv = exp(-t * (6.0f / lenMult)) * intensity * 0.25f
            val currentAlpha = (baseCutoffAlpha + filterEnv).coerceIn(0.02f, 0.9f)

            lpOutput += currentAlpha * (rawSample - lpOutput)

            val attack = (t / 0.006f).coerceAtMost(1.0f)
            val decay = exp(-t * ((3.5f + (1.0f - intensity) * 3.0f) / lenMult))
            val ampEnvelope = attack * decay

            timeSeconds += tapeSpeed / SAMPLE_RATE.toFloat()
            return lpOutput * ampEnvelope * intensity * 0.9f
        }
    }

    /**
     * Instrument 4: Pluck-Synth
     */
    private inner class CosmicPluckVoice(
        normalizedPitch: Float,
        private val intensity: Float,
        scaleMode: Int,
        patch: SynthPatch,
    ) : BaseVoice(patch) {

        private val pitchFactor = 2.0f.pow(patch.pitchOffsetSemitones / 12.0f)
        private val lenMult = patch.lengthMultiplier.coerceIn(0.3f, 2.5f)

        private val fundamentalFreq = Tuning.frequency(scaleMode, normalizedPitch) * pitchFactor
        private val detunedFreq = fundamentalFreq * 1.004f

        private var phase1 = 0.0f
        private var phase2 = 0.0f
        private var phase3 = 0.0f
        private var phase4 = 0.0f
        private var phaseDetune = 0.0f

        private var lpOutput = 0.0f
        private var timeSeconds = 0.0f
        private val totalDurationSec = 0.65f * lenMult

        private val filterAlpha = (0.05f + intensity * intensity * 0.80f).coerceIn(0.04f, 0.92f)

        override val isFinished: Boolean
            get() = timeSeconds >= totalDurationSec

        override fun generateRawSample(): Float {
            if (isFinished) return 0.0f

            val tapeSpeed = masterTapePitchFactor.coerceIn(0.05f, 3.0f)
            val t = timeSeconds
            val f1 = fundamentalFreq * tapeSpeed
            val fd = detunedFreq * tapeSpeed

            phase1 += TWO_PI * f1 / SAMPLE_RATE
            if (phase1 >= TWO_PI) phase1 -= TWO_PI

            phase2 += TWO_PI * (f1 * 2.0f) / SAMPLE_RATE
            if (phase2 >= TWO_PI) phase2 -= TWO_PI

            phase3 += TWO_PI * (f1 * 3.0f) / SAMPLE_RATE
            if (phase3 >= TWO_PI) phase3 -= TWO_PI

            phase4 += TWO_PI * (f1 * 4.0f) / SAMPLE_RATE
            if (phase4 >= TWO_PI) phase4 -= TWO_PI

            phaseDetune += TWO_PI * fd / SAMPLE_RATE
            if (phaseDetune >= TWO_PI) phaseDetune -= TWO_PI

            val env1 = exp(-t * (3.0f / lenMult))
            val env2 = exp(-t * (6.0f / lenMult))
            val env3 = exp(-t * (10.0f / lenMult))
            val env4 = exp(-t * (15.0f / lenMult))

            val h1 = sin(phase1) * env1 * 0.55f
            val h2 = sin(phase2) * env2 * 0.25f * intensity
            val h3 = sin(phase3) * env3 * 0.15f * intensity
            val h4 = sin(phase4) * env4 * 0.08f * intensity
            val shimmer = sin(phaseDetune) * env1 * 0.15f * intensity

            val rawSample = h1 + h2 + h3 + h4 + shimmer

            lpOutput += filterAlpha * (rawSample - lpOutput)

            val attack = (t / 0.003f).coerceAtMost(1.0f)
            val output = lpOutput * attack * intensity * 0.85f

            timeSeconds += tapeSpeed / SAMPLE_RATE.toFloat()
            return output
        }
    }

    /**
     * Instrument 5: Marimba / Xylophon
     */
    private inner class MarimbaVoice(
        normalizedPitch: Float,
        private val intensity: Float,
        scaleMode: Int,
        patch: SynthPatch,
    ) : BaseVoice(patch) {

        private val pitchFactor = 2.0f.pow(patch.pitchOffsetSemitones / 12.0f)
        private val lenMult = patch.lengthMultiplier.coerceIn(0.3f, 2.5f)

        private val baseFreq = Tuning.frequency(scaleMode, normalizedPitch) * pitchFactor

        private var phase1 = 0.0f
        private var phase4 = 0.0f

        private var timeSeconds = 0.0f
        private val totalDurationSec = 0.50f * lenMult

        override val isFinished: Boolean
            get() = timeSeconds >= totalDurationSec

        override fun generateRawSample(): Float {
            if (isFinished) return 0.0f

            val tapeSpeed = masterTapePitchFactor.coerceIn(0.05f, 3.0f)
            val t = timeSeconds
            val f1 = baseFreq * tapeSpeed

            phase1 += TWO_PI * f1 / SAMPLE_RATE
            if (phase1 >= TWO_PI) phase1 -= TWO_PI

            phase4 += TWO_PI * (f1 * 4.0f) / SAMPLE_RATE
            if (phase4 >= TWO_PI) phase4 -= TWO_PI

            val envFundamental = exp(-t * ((6.5f + (1.0f - intensity) * 2.0f) / lenMult))
            val envOvertone = exp(-t * (38.0f / lenMult))

            val malletClick = if (t < 0.0025f) {
                (Random.nextFloat() * 2.0f - 1.0f) * (1.0f - t / 0.0025f) * 0.25f
            } else 0.0f

            val fundamental = sin(phase1) * envFundamental * 0.7f
            val overtone4 = sin(phase4) * envOvertone * 0.35f * intensity

            val attack = (t / 0.0015f).coerceAtMost(1.0f)
            val output = (fundamental + overtone4 + malletClick) * attack * intensity * 0.9f

            timeSeconds += tapeSpeed / SAMPLE_RATE.toFloat()
            return output
        }
    }

    /**
     * Instrument 6: Space-Pad / Bell
     */
    private inner class SpacePadVoice(
        normalizedPitch: Float,
        private val intensity: Float,
        scaleMode: Int,
        patch: SynthPatch,
    ) : BaseVoice(patch) {

        private val pitchFactor = 2.0f.pow(patch.pitchOffsetSemitones / 12.0f)
        private val lenMult = patch.lengthMultiplier.coerceIn(0.3f, 2.5f)

        private val baseFreq = Tuning.frequency(scaleMode, normalizedPitch) * pitchFactor
        private val detunedFreq = baseFreq * 1.005f + 0.4f

        private var phase1 = 0.0f
        private var phase2 = 0.0f
        private var lpOutput = 0.0f

        private var timeSeconds = 0.0f
        private val totalDurationSec = 1.50f * lenMult

        override val isFinished: Boolean
            get() = timeSeconds >= totalDurationSec

        override fun generateRawSample(): Float {
            if (isFinished) return 0.0f

            val tapeSpeed = masterTapePitchFactor.coerceIn(0.05f, 3.0f)
            val t = timeSeconds
            val f1 = baseFreq * tapeSpeed
            val fd = detunedFreq * tapeSpeed

            phase1 += TWO_PI * f1 / SAMPLE_RATE
            if (phase1 >= TWO_PI) phase1 -= TWO_PI

            phase2 += TWO_PI * fd / SAMPLE_RATE
            if (phase2 >= TWO_PI) phase2 -= TWO_PI

            val fmModulation = sin(phase2) * 0.25f * intensity
            val sineWave1 = sin(phase1 + fmModulation)

            val normPhase2 = phase2 / TWO_PI
            val triWave2 = 2.0f * abs(2.0f * (normPhase2 - kotlin.math.floor(normPhase2 + 0.5f))) - 1.0f

            val rawMix = sineWave1 * 0.6f + triWave2 * 0.4f

            val lpAlpha = 0.25f + intensity * 0.35f
            lpOutput += lpAlpha * (rawMix - lpOutput)

            val attack = (1.0f - exp(-t * 22.0f))
            val release = exp(-t * (1.75f / lenMult))
            val ampEnvelope = attack * release

            val output = lpOutput * ampEnvelope * intensity * 0.75f

            timeSeconds += tapeSpeed / SAMPLE_RATE.toFloat()
            return output
        }
    }
}
