package io.github.neoruaa.glasmio.core

import android.os.Build
import androidx.annotation.RestrictTo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalView

/**
 * Preset quality profiles balancing glass sharpness, animation frame rate, and readback cadence.
 * [Full] matches Glasmio's default uncapped rendering behavior.
 */
enum class GlassQuality(
    val renderScale: Float,
    val maxFrameRate: Float,
    val luminanceSampleRateHz: Float,
) {
    /** Full per-surface texture resolution, uncapped frame rate, and 30 Hz luminance sampling. */
    Full(renderScale = 1f, maxFrameRate = 0f, luminanceSampleRateHz = 30f),

    /** 0.75x global effect texture scale, 60 fps cap, and 20 Hz luminance sampling. */
    Balanced(renderScale = 0.75f, maxFrameRate = 60f, luminanceSampleRateHz = 20f),

    /** 0.5x global effect texture scale, 30 fps cap, and 15 Hz luminance sampling. */
    Light(renderScale = 0.5f, maxFrameRate = 30f, luminanceSampleRateHz = 15f),
}

/**
 * Runtime performance controls for Liquid Glass surfaces and animations.
 *
 * [renderScale] multiplies each surface's own sampling scale (clamped to `[0.25f, 1f]`);
 * shape clipping, SDF edge rings, highlights, shadows, and foreground content stay full-resolution.
 * [maxFrameRate] caps animation loops, backdrop invalidation cadence, and platform frame-rate hints
 * (`0f` disables the cap). [luminanceSampleRateHz] bounds adaptive luminance readbacks.
 */
@Immutable
data class GlassPerformance(
    val renderScale: Float = 1f,
    val maxFrameRate: Float = 0f,
    val luminanceSampleRateHz: Float = 30f,
) {
    val resolvedRenderScale: Float
        get() = if (renderScale.isFinite()) renderScale.coerceIn(0.25f, 1f) else 1f

    val resolvedMaxFrameRate: Float
        get() = if (maxFrameRate.isFinite() && maxFrameRate > 0f) maxFrameRate.coerceIn(1f, 240f) else 0f

    val resolvedLuminanceSampleRateHz: Float
        get() {
            val base = (luminanceSampleRateHz.takeIf { it.isFinite() && it > 0f } ?: 30f).coerceIn(1f, 60f)
            val fpsCap = resolvedMaxFrameRate
            return if (fpsCap > 0f) minOf(base, fpsCap) else base
        }

    val minFrameIntervalNanos: Long
        get() {
            val fps = resolvedMaxFrameRate
            return if (fps > 0f) (1_000_000_000.0 / fps).toLong() else 0L
        }

    val minLuminanceIntervalNanos: Long
        get() = (1_000_000_000.0 / resolvedLuminanceSampleRateHz).toLong()

    companion object {
        val Default: GlassPerformance = GlassPerformance()
        val Full: GlassPerformance = fromQuality(GlassQuality.Full)
        val Balanced: GlassPerformance = fromQuality(GlassQuality.Balanced)
        val Light: GlassPerformance = fromQuality(GlassQuality.Light)

        fun fromQuality(quality: GlassQuality): GlassPerformance = GlassPerformance(
            renderScale = quality.renderScale,
            maxFrameRate = quality.maxFrameRate,
            luminanceSampleRateHz = quality.luminanceSampleRateHz,
        )
    }
}

val LocalGlassPerformance = compositionLocalOf { GlassPerformance.Default }

/**
 * Waits for the next VSync frame that satisfies [minIntervalNanos] since [previousFrameNanos].
 * Uses a 12% VSync-jitter tolerance so divisors (e.g., 30 fps on 60 Hz) lock cleanly without slipping.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
suspend fun awaitThrottledFrameNanos(
    previousFrameNanos: Long,
    minIntervalNanos: Long,
): Long {
    if (minIntervalNanos <= 0L || previousFrameNanos <= 0L) return withFrameNanos { it }
    val threshold = (minIntervalNanos * 88L) / 100L
    while (true) {
        val now = withFrameNanos { it }
        val elapsed = now - previousFrameNanos
        if (elapsed >= threshold || elapsed < 0L) return now
    }
}

@Composable
internal fun ApplyGlassViewFrameRate(maxFrameRate: Float) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM || maxFrameRate <= 0f) return
    val view = LocalView.current
    DisposableEffect(view, maxFrameRate) {
        val previous = view.requestedFrameRate
        view.setRequestedFrameRate(maxFrameRate)
        onDispose {
            view.setRequestedFrameRate(previous)
        }
    }
}
