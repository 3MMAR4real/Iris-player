package com.example.musicplayer

import androidx.media3.common.C
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

class LevelMeterTest {
    private val rate = 44_100

    /** Feeds [seconds] of a stereo 16-bit tone, louder for the first half to set the band peaks. */
    private fun feed(meter: LevelMeter, hz: Double, seconds: Double) {
        val frames = (rate * seconds).toInt()
        val buf = ByteBuffer.allocate(frames * 4).order(ByteOrder.nativeOrder())
        repeat(frames) { n ->
            val s = (sin(2 * PI * hz * n / rate) * 12_000).toInt().toShort()
            buf.putShort(s).putShort(s)
        }
        buf.flip()
        meter.handleBuffer(buf)
    }

    @Test
    fun bassToneLightsTheBassBar() {
        val meter = LevelMeter().apply { flush(rate, 2, C.ENCODING_PCM_16BIT) }
        feed(meter, 90.0, 1.0)
        val l = meter.levelsAt(900_000)!!
        assertTrue("bass ${l[0]} vs treble ${l[3]}", l[0] > l[3] + 0.3f)
    }

    @Test
    fun trebleToneLightsTheTrebleBar() {
        val meter = LevelMeter().apply { flush(rate, 2, C.ENCODING_PCM_16BIT) }
        feed(meter, 6000.0, 1.0)
        val l = meter.levelsAt(900_000)!!
        assertTrue("treble ${l[3]} vs bass ${l[0]}", l[3] > l[0] + 0.3f)
    }

    @Test
    fun readingsAreLookedUpByStreamTimeAndClearedByFlush() {
        val meter = LevelMeter().apply { flush(rate, 2, C.ENCODING_PCM_16BIT) }
        feed(meter, 440.0, 0.5)
        assertNull("nothing is known before the first window", meter.levelsAt(1_000))
        assertNotNull(meter.levelsAt(400_000))
        meter.flush(rate, 2, C.ENCODING_PCM_16BIT)
        assertNull(meter.levelsAt(400_000))
    }

    @Test
    fun skipsTheWorkWhileNobodyWatchesButKeepsTime() {
        var watching = false
        val meter = LevelMeter { watching }.apply { flush(rate, 2, C.ENCODING_PCM_16BIT) }
        feed(meter, 90.0, 1.0)
        assertNull("no readings while unwatched", meter.levelsAt(900_000))
        watching = true
        feed(meter, 90.0, 1.0)
        assertNull("readings resume after the skipped second, not at the start", meter.levelsAt(1_000_000))
        assertNotNull(meter.levelsAt(1_900_000))
    }
}
