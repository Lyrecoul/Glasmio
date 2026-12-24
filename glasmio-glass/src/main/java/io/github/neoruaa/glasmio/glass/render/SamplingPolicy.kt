package io.github.neoruaa.glasmio.glass.render

import androidx.annotation.RestrictTo

/** Invalid policies retain full resolution; supported source textures span 1/4x through 1x. */
internal fun resolveBackdropSamplingScale(requestedScale: Float): Float =
    if (requestedScale.isFinite()) requestedScale.coerceIn(0.25f, 1f) else 1f

/** Multiplies a surface's sampling scale by the app's global render scale within 1/4x..1x. */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
fun resolveEffectiveBackdropSamplingScale(
    surfaceScale: Float,
    globalRenderScale: Float,
): Float = resolveBackdropSamplingScale(
    resolveBackdropSamplingScale(surfaceScale) * resolveBackdropSamplingScale(globalRenderScale),
)
