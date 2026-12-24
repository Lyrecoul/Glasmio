package io.github.neoruaa.glasmio.glass

import androidx.compose.ui.geometry.Rect
import io.github.neoruaa.glasmio.core.GlassQuality
import io.github.neoruaa.glasmio.glass.render.RuntimeShaderPool
import io.github.neoruaa.glasmio.glass.render.resolveEffectiveBackdropSamplingScale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassPerformanceGlassTest {
    @Test
    fun effectiveSamplingScaleComposesAndClampsProperly() {
        assertEquals(0.5f, resolveEffectiveBackdropSamplingScale(0.5f, GlassQuality.Full.renderScale), 0f)
        assertEquals(0.375f, resolveEffectiveBackdropSamplingScale(0.5f, GlassQuality.Balanced.renderScale), 0.0001f)
        assertEquals(0.25f, resolveEffectiveBackdropSamplingScale(0.5f, GlassQuality.Light.renderScale), 0f)
        assertEquals(0.25f, resolveEffectiveBackdropSamplingScale(0.25f, GlassQuality.Light.renderScale), 0f)
        assertEquals(0.5f, resolveEffectiveBackdropSamplingScale(1f, GlassQuality.Light.renderScale), 0f)
        assertEquals(0.5f, resolveEffectiveBackdropSamplingScale(0.5f, Float.NaN), 0f)
        assertEquals(1f, resolveEffectiveBackdropSamplingScale(Float.POSITIVE_INFINITY, 2f), 0f)
    }

    @Test
    fun prewarmShareableShaderSourcesAreAllPoolSafeAndDeduplicated() {
        for (colorManaged in listOf(false, true)) {
            for (sdk in listOf(33, 36)) {
                val options = GlasmioShaderPrewarmOptions(
                    includeRegularGlass = true,
                    includeProgressiveBlur = true,
                    includeControlLenses = true,
                    includeMenus = true,
                    colorManaged = colorManaged,
                )
                val sources = prewarmShareableShaderSources(options, sdkInt = sdk)
                assertTrue("Expected non-empty prewarm list for managed=$colorManaged sdk=$sdk", sources.isNotEmpty())
                assertEquals("Expected deduplicated sources", sources.size, sources.toSet().size)
                for (source in sources) {
                    assertNotNull(
                        "Prewarm source must be safely resettable by RuntimeShaderPool (managed=$colorManaged sdk=$sdk)",
                        RuntimeShaderPool.uniformSlots(source),
                    )
                }
            }
        }
        val emptyOptions = GlasmioShaderPrewarmOptions(
            includeRegularGlass = false,
            includeProgressiveBlur = false,
            includeControlLenses = false,
            includeMenus = false,
        )
        assertTrue(prewarmShareableShaderSources(emptyOptions, sdkInt = 36).isEmpty())
    }

    @Test
    fun liquidMenuMorphMotionConvergesEquallyAt30And60Fps() {
        fun runAtFps(fps: Int): LiquidMenuMorphFrame {
            val motion = LiquidMenuMorphMotion()
            motion.initialize(
                source = Rect(20f, 20f, 64f, 64f),
                target = Rect(20f, 80f, 260f, 360f),
                targetRadius = 24f,
                density = 3f,
            )
            motion.retarget(expanded = true)
            val dt = 1f / fps
            repeat(fps * 2) {
                motion.advanceBy(dt)
            }
            return motion.frame
        }
        val at60 = runAtFps(60)
        val at30 = runAtFps(30)
        assertEquals(at60.bounds.left, at30.bounds.left, 0.5f)
        assertEquals(at60.bounds.top, at30.bounds.top, 0.5f)
        assertEquals(at60.bounds.right, at30.bounds.right, 0.5f)
        assertEquals(at60.bounds.bottom, at30.bounds.bottom, 0.5f)
        assertEquals(at60.contentProgress, at30.contentProgress, 0.01f)
        assertEquals(at60.lensProgress, at30.lensProgress, 0.01f)
    }
}
