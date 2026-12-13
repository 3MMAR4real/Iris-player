package com.example.musicplayer

import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Hears the decoded music on its way to the speaker (no microphone permission needed) and keeps a few seconds of
 * how loud four frequency bands were (bass, low mids, high mids, treble), so the island's bars move with the song.
 *
 * Audio is decoded ahead of what you hear, so each reading is stamped with its place in the stream, and [levels]
 * looks up the reading for what is playing right now instead of the newest one.
 */
class LevelMeter(private val wanted: () -> Boolean = { true }) : TeeAudioProcessor.AudioBufferSink {
    private val lock = Any()

    // Writer side: the playback thread.
    private var sampleRate = 0
    private var channels = 0
    private var encoding = C.ENCODING_INVALID
    private var framesSinceFlush = 0L
    private val filters = BANDS.map { Band(it.first, it.second) }
    private val energy = DoubleArray(BANDS.size)
    private var peak = 1e-4 // shared by all bands, so the bars show the balance between bass and treble
    private var windowFrames = 0

    // Shared history, oldest first.
    private val stampsUs = LongArray(HISTORY)
    private val readings = Array(HISTORY) { FloatArray(BANDS.size) }
    private var newest = -1
    private var count = 0
    @Volatile private var generation = 0

    override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int): Unit = synchronized(lock) {
        sampleRate = sampleRateHz
        channels = channelCount
        this.encoding = encoding
        framesSinceFlush = 0
        windowFrames = 0
        energy.fill(0.0)
        filters.forEach { it.setUp(sampleRateHz) }
        count = 0
        generation++
    }

    override fun handleBuffer(buffer: ByteBuffer) {
        val bytes = when (encoding) {
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_FLOAT -> 4
            else -> return
        }
        if (sampleRate <= 0 || channels <= 0) return
        val b = buffer.duplicate().order(ByteOrder.nativeOrder()) // duplicate() forgets the byte order
        val frames = b.remaining() / (bytes * channels)
        // Nobody is watching the bars (island hidden, screen off): skip the filters but keep the stream clock right.
        if (!wanted()) {
            framesSinceFlush += frames
            return
        }
        repeat(frames) {
            var sample = 0f
            repeat(channels) { sample += if (bytes == 2) b.short / 32768f else b.float }
            sample /= channels
            for (i in filters.indices) {
                val y = filters[i].process(sample)
                energy[i] += (y * y).toDouble()
            }
            framesSinceFlush++
            if (++windowFrames == WINDOW) record()
        }
    }

    private fun record() {
        val rms = DoubleArray(BANDS.size) { i -> sqrt(energy[i] / WINDOW) * GAINS[i] }
        // Measured against the loudest band's recent peak, so quiet passages still move and the reference
        // follows each song's overall loudness.
        peak = maxOf(rms.max(), peak * PEAK_DECAY)
        val reading = FloatArray(BANDS.size) { i ->
            val db = 20 * log10(rms[i] / peak + 1e-9)
            ((db + RANGE_DB) / RANGE_DB).toFloat().coerceIn(0f, 1f)
        }
        energy.fill(0.0)
        windowFrames = 0
        synchronized(lock) {
            newest = (newest + 1) % HISTORY
            stampsUs[newest] = framesSinceFlush * 1_000_000L / sampleRate
            reading.copyInto(readings[newest])
            if (count < HISTORY) count++
        }
    }

    /** The reading at [streamUs] into the stream since the last flush, or null if there's none yet. */
    fun levelsAt(streamUs: Long): FloatArray? = synchronized(lock) {
        for (k in 0 until count) {
            val i = (newest - k + HISTORY) % HISTORY
            if (stampsUs[i] <= streamUs) return readings[i].copyOf()
        }
        null
    }

    // Reader side: the main thread. It follows how far playback has got since the stream was last flushed.
    private var seenGeneration = -1
    private var playedUs = 0L
    private var lastPositionMs = 0L
    private var lastItem: String? = null
    private var flushedAtMs = 0L

    /** Band levels (0..1) for what [player] is playing right now. */
    fun levels(player: Player): FloatArray? {
        val position = player.currentPosition
        val item = player.currentMediaItem?.mediaId
        val now = System.currentTimeMillis()
        when {
            generation != seenGeneration -> { // a seek, a skip or a new format: the stream starts again here
                seenGeneration = generation
                playedUs = 0
                flushedAtMs = now
            }
            // A new song in the same stream. Right after a flush (a skip, or a format change that flushed a moment
            // before the switch), the stream started with this song; otherwise it carries on gaplessly.
            item != lastItem -> playedUs = if (now - flushedAtMs < 1500) position * 1000 else playedUs + position * 1000
            position - lastPositionMs in 0..2000 -> playedUs += (position - lastPositionMs) * 1000
        }
        lastPositionMs = position
        lastItem = item
        return levelsAt(playedUs)
    }

    /** A band-pass filter (RBJ biquad, 0 dB peak). */
    private class Band(private val centerHz: Double, private val q: Double) {
        private var b0 = 0.0
        private var b2 = 0.0
        private var a1 = 0.0
        private var a2 = 0.0
        private var x1 = 0.0
        private var x2 = 0.0
        private var y1 = 0.0
        private var y2 = 0.0

        fun setUp(sampleRate: Int) {
            val w0 = 2 * PI * centerHz / sampleRate
            val alpha = sin(w0) / (2 * q)
            val a0 = 1 + alpha
            b0 = alpha / a0
            b2 = -alpha / a0
            a1 = -2 * cos(w0) / a0
            a2 = (1 - alpha) / a0
            x1 = 0.0; x2 = 0.0; y1 = 0.0; y2 = 0.0
        }

        fun process(x: Float): Float {
            val y = b0 * x + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1; x1 = x.toDouble()
            y2 = y1; y1 = y
            return y.toFloat()
        }
    }

    companion object {
        /** Centre frequency and Q of each bar, left to right. */
        val BANDS = listOf(90.0 to 0.8, 400.0 to 0.9, 1600.0 to 0.9, 6000.0 to 0.9)
        // Music carries less energy higher up, so the upper bars get a lift to move as much as the bass.
        private val GAINS = doubleArrayOf(1.0, 1.2, 2.0, 4.0)
        private const val WINDOW = 1024 // frames per reading: about 23 ms
        private const val HISTORY = 512 // readings kept: about 12 s, far more than the decoder runs ahead
        private const val PEAK_DECAY = 0.996 // a band's reference peak halves in about 4 s
        private const val RANGE_DB = 30.0
    }
}
