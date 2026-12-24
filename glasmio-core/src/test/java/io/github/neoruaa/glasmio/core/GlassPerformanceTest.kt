package io.github.neoruaa.glasmio.core

import androidx.compose.runtime.MonotonicFrameClock
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Test

class GlassPerformanceTest {
    private class FakeFrameClock(private val stepNanos: Long) : MonotonicFrameClock {
        var nowNanos: Long = 0L
        var tickCount: Int = 0

        override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R {
            nowNanos += stepNanos
            tickCount++
            return onFrame(nowNanos)
        }
    }

    @Test
    fun defaultsMatchUncappedFullQuality() {
        assertEquals(GlassQuality.Full.renderScale, GlassPerformance.Default.renderScale, 0f)
        assertEquals(1f, GlassPerformance.Default.resolvedRenderScale, 0f)
        assertEquals(0f, GlassPerformance.Default.resolvedMaxFrameRate, 0f)
        assertEquals(0L, GlassPerformance.Default.minFrameIntervalNanos)
        assertEquals(30f, GlassPerformance.Default.resolvedLuminanceSampleRateHz, 0f)
        assertEquals(33_333_333L, GlassPerformance.Default.minLuminanceIntervalNanos)
        assertEquals(GlassPerformance.Full, GlassPerformance.Default)
    }

    @Test
    fun qualityPresetsExposeExpectedBudgets() {
        assertEquals(0.75f, GlassPerformance.Balanced.resolvedRenderScale, 0f)
        assertEquals(60f, GlassPerformance.Balanced.resolvedMaxFrameRate, 0f)
        assertEquals(20f, GlassPerformance.Balanced.resolvedLuminanceSampleRateHz, 0f)
        assertEquals(0.5f, GlassPerformance.Light.resolvedRenderScale, 0f)
        assertEquals(30f, GlassPerformance.Light.resolvedMaxFrameRate, 0f)
        assertEquals(15f, GlassPerformance.Light.resolvedLuminanceSampleRateHz, 0f)
    }

    @Test
    fun invalidValuesNormalizeAndLuminanceIsCappedByFrameRate() {
        val invalid = GlassPerformance(
            renderScale = Float.NaN,
            maxFrameRate = Float.POSITIVE_INFINITY,
            luminanceSampleRateHz = -5f,
        )
        assertEquals(1f, invalid.resolvedRenderScale, 0f)
        assertEquals(0f, invalid.resolvedMaxFrameRate, 0f)
        assertEquals(30f, invalid.resolvedLuminanceSampleRateHz, 0f)

        val clamped = GlassPerformance(
            renderScale = 0.05f,
            maxFrameRate = 12f,
            luminanceSampleRateHz = 60f,
        )
        assertEquals(0.25f, clamped.resolvedRenderScale, 0f)
        assertEquals(12f, clamped.resolvedMaxFrameRate, 0f)
        assertEquals(12f, clamped.resolvedLuminanceSampleRateHz, 0f)

        val high = GlassPerformance(renderScale = 2f, maxFrameRate = 500f, luminanceSampleRateHz = 120f)
        assertEquals(1f, high.resolvedRenderScale, 0f)
        assertEquals(240f, high.resolvedMaxFrameRate, 0f)
        assertEquals(60f, high.resolvedLuminanceSampleRateHz, 0f)
    }

    @Test
    fun throttledFrameClockLocksCleanlyToDivisorIntervals() = runBlocking {
        // 60 Hz display capped to 30 fps -> every 2nd VSync tick.
        val clock60 = FakeFrameClock(stepNanos = 16_666_667L)
        withContext(clock60) {
            val first = awaitThrottledFrameNanos(0L, 33_333_333L)
            assertEquals(1, clock60.tickCount)
            val second = awaitThrottledFrameNanos(first, 33_333_333L)
            assertEquals(3, clock60.tickCount)
            assertEquals(33_333_334L, second - first)
        }

        // 120 Hz display capped to 60 fps -> every 2nd tick; capped to 30 fps -> every 4th tick.
        val clock120 = FakeFrameClock(stepNanos = 8_333_333L)
        withContext(clock120) {
            val t0 = awaitThrottledFrameNanos(0L, 0L)
            assertEquals(1, clock120.tickCount)
            val t1 = awaitThrottledFrameNanos(t0, 0L)
            assertEquals(2, clock120.tickCount)
            val t2 = awaitThrottledFrameNanos(t1, 16_666_666L)
            assertEquals(4, clock120.tickCount)
            awaitThrottledFrameNanos(t2, 33_333_333L)
            assertEquals(8, clock120.tickCount)
        }
    }
}
