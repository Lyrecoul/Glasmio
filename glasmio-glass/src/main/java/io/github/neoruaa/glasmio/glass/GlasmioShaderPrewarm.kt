package io.github.neoruaa.glasmio.glass

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.core.LocalGlassAppearance
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.render.AndroidRuntimeShader
import io.github.neoruaa.glasmio.glass.render.RuntimeShaderPool
import io.github.neoruaa.glasmio.glass.render.SharedRuntimeShaderPool
import io.github.neoruaa.glasmio.glass.render.backdrops.emptyBackdrop
import io.github.neoruaa.glasmio.glass.render.drawPlainBackdrop
import io.github.neoruaa.glasmio.glass.render.isRuntimeShaderSupported
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Selects which shader families [prewarmGlasmioShaders] compiles ahead of first interaction. */
@Immutable
data class GlasmioShaderPrewarmOptions(
    val includeRegularGlass: Boolean = true,
    val includeProgressiveBlur: Boolean = true,
    val includeControlLenses: Boolean = true,
    val includeMenus: Boolean = true,
    val colorManaged: Boolean = false,
)

/** Summary returned by [prewarmGlasmioShaders]. */
data class GlasmioShaderPrewarmResult(
    val compiledShaderCount: Int,
    val nativeFieldWarmed: Boolean,
)

internal fun prewarmShareableShaderSources(
    options: GlasmioShaderPrewarmOptions,
    sdkInt: Int = Build.VERSION.SDK_INT,
): List<String> {
    val sources = LinkedHashSet<String>()
    if (options.includeRegularGlass) {
        sources += NativeGlassMipKernel.Compute13Tap.textureProgram(options.colorManaged, hardwareLinear = true)
        sources += nativeMipQuarter8TapShader(colorManaged = options.colorManaged, flushSmallRgb = true)
        if (sdkInt >= 36) {
            sources += if (options.colorManaged) NativeRetainedCompletionProgramManaged
            else NativeRetainedCompletionProgram
        }
    }
    if (options.includeProgressiveBlur) {
        sources += ProgressiveBlurShortHorizontalShader
        sources += ProgressiveBlurShortVerticalFadeShader
        sources += ProgressiveBlurMediumHorizontalShader
        sources += ProgressiveBlurMediumVerticalFadeShader
    }
    if (options.includeControlLenses) {
        sources += nativeControlLensShareablePrewarmSources(options.colorManaged)
    }
    // Keep only programs verified safe to reset and reuse via RuntimeShaderPool.
    return sources.filter { RuntimeShaderPool.uniformSlots(it) != null }
}

/**
 * Compiles shareable AGSL shaders off the UI thread and deposits them into the UI thread's
 * [SharedRuntimeShaderPool], optionally warming the native liquid-menu field library.
 *
 * Safe to invoke on API 31+; returns immediately with zero work when RuntimeShaders are unavailable.
 */
suspend fun prewarmGlasmioShaders(
    options: GlasmioShaderPrewarmOptions = GlasmioShaderPrewarmOptions(),
): GlasmioShaderPrewarmResult {
    if (!isRuntimeShaderSupported()) return GlasmioShaderPrewarmResult(0, false)
    val candidates = prewarmShareableShaderSources(options)
    val missing = withContext(Dispatchers.Main.immediate) {
        val pool = SharedRuntimeShaderPool.current()
        candidates.filterNot { pool.contains(it) }
    }
    val (compiled, nativeWarmed) = withContext(Dispatchers.Default) {
        val fieldWarmed = if (options.includeMenus) LiquidMenuNativeField.warmUp() else false
        val shaders = ArrayList<Pair<String, io.github.neoruaa.glasmio.glass.render.RuntimeShader>>(missing.size)
        for (source in missing) {
            runCatching { AndroidRuntimeShader(RuntimeShader(source)) }
                .getOrNull()
                ?.let { shaders += source to it }
        }
        shaders to fieldWarmed
    }
    var deposited = 0
    if (compiled.isNotEmpty()) {
        withContext(Dispatchers.Main.immediate) {
            val pool = SharedRuntimeShaderPool.current()
            for ((source, shader) in compiled) {
                if (!pool.contains(source)) {
                    pool.release(source, shader)
                    deposited++
                }
            }
        }
    }
    return GlasmioShaderPrewarmResult(compiledShaderCount = deposited, nativeFieldWarmed = nativeWarmed)
}

/**
 * Prewarms shareable AGSL shaders in the background and optionally runs a two-frame invisible draw
 * to warm GPU pipelines for regular glass surfaces.
 */
@Composable
fun GlasmioShaderPrewarm(
    enabled: Boolean = true,
    options: GlasmioShaderPrewarmOptions = GlasmioShaderPrewarmOptions(),
    warmGpuPipelines: Boolean = false,
) {
    LaunchedEffect(enabled, options) {
        if (enabled) prewarmGlasmioShaders(options)
    }
    if (!enabled || !warmGpuPipelines || !isRuntimeShaderSupported() || !LocalGlassAppearance.current.usesBackdrop) {
        return
    }
    val isDark = LocalGlassColors.current.isDark
    val diffusion = LocalGlassAppearance.current.resolvedGlassDiffusion
    var warmed by remember(isDark, diffusion) { mutableStateOf(false) }
    if (warmed) return
    LaunchedEffect(isDark, diffusion) {
        withFrameNanos { }
        withFrameNanos { warmed = true }
    }
    Box(
        Modifier
            .size(8.dp, 8.dp)
            .clearAndSetSemantics { }
            .graphicsLayer { alpha = 0.004f }
            .drawPlainBackdrop(
                backdrop = emptyBackdrop(),
                shape = { RectangleShape },
                effects = {
                    warmupNativeSheetGlass(isDark = isDark, glassDiffusion = diffusion)
                },
            ),
    )
}
