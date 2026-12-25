package io.github.neoruaa.glasmio.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.neoruaa.glasmio.core.GlassAppearance
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.glass.render.Backdrop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SliderDisabledRenderingTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun disabledSliderThumbIsOpaqueAndDoesNotSampleBackdrop() {
        var backdropDraws = 0
        val spyBackdrop = object : Backdrop {
            override val isCoordinatesDependent = true

            override fun DrawScope.drawBackdrop(
                density: Density,
                coordinates: LayoutCoordinates?,
                layerBlock: (GraphicsLayerScope.() -> Unit)?,
            ) {
                backdropDraws++
                drawRect(Color.Magenta)
            }
        }
        rule.setContent {
            GlasmioTheme(isDark = false, appearance = GlassAppearance()) {
                Column(Modifier.background(Color.White).padding(16.dp)) {
                    Box(Modifier.testTag("enabled-slider")) {
                        GlasmioSlider(
                            value = 0.5f,
                            onValueChange = {},
                            modifier = Modifier.width(240.dp),
                            enabled = true,
                            minimumTrackTintColor = Color(0xFF007AFF),
                        )
                    }
                    Box(Modifier.testTag("disabled-slider")) {
                        GlasmioSlider(
                            value = 0.5f,
                            onValueChange = {},
                            modifier = Modifier.width(240.dp),
                            enabled = false,
                            backdrop = spyBackdrop,
                            minimumTrackTintColor = Color(0xFF007AFF),
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
        assertEquals("Disabled slider must not draw its backdrop", 0, backdropDraws)

        val enabledBitmap = rule.onNodeWithTag("enabled-slider").captureToImage().asAndroidBitmap()
        val disabledBitmap = rule.onNodeWithTag("disabled-slider").captureToImage().asAndroidBitmap()

        // The thumb center must stay opaque white rather than letting the blue track bleed through.
        val thumbCenterPixel = disabledBitmap.getPixel(disabledBitmap.width / 2, disabledBitmap.height / 2)
        val thumbR = android.graphics.Color.red(thumbCenterPixel)
        val thumbG = android.graphics.Color.green(thumbCenterPixel)
        val thumbB = android.graphics.Color.blue(thumbCenterPixel)
        assertTrue("Expected opaque white thumb center, got rgb($thumbR, $thumbG, $thumbB)", thumbR >= 250 && thumbG >= 250 && thumbB >= 250)

        // The filled track to the left of the thumb must be dimmed relative to the enabled slider.
        val trackX = disabledBitmap.width / 4
        val trackY = disabledBitmap.height / 2
        val enabledTrackPixel = enabledBitmap.getPixel(trackX, trackY)
        val disabledTrackPixel = disabledBitmap.getPixel(trackX, trackY)
        val enabledR = android.graphics.Color.red(enabledTrackPixel)
        val disabledR = android.graphics.Color.red(disabledTrackPixel)
        assertTrue(
            "Expected dimmed minimum track (disabled red=$disabledR > enabled red=$enabledR)",
            disabledR > enabledR + 60,
        )
    }

    @Test
    fun disabledSliderInReducedTransparencyAndDarkModeHasOpaqueThumb() {
        rule.setContent {
            GlasmioTheme(isDark = true, appearance = GlassAppearance(reduceTransparency = true)) {
                Box(Modifier.background(Color(0xFF1C1C1E)).padding(16.dp).testTag("disabled-dark-slider")) {
                    GlasmioSlider(
                        value = 0.5f,
                        onValueChange = {},
                        modifier = Modifier.width(240.dp),
                        enabled = false,
                        minimumTrackTintColor = Color(0xFF0A84FF),
                    )
                }
            }
        }
        rule.waitForIdle()
        val bitmap = rule.onNodeWithTag("disabled-dark-slider").captureToImage().asAndroidBitmap()
        val center = bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
        val r = android.graphics.Color.red(center)
        val g = android.graphics.Color.green(center)
        val b = android.graphics.Color.blue(center)
        // Neutral muted gray-white (~#8E8E8F), NOT tinted blue by the track underneath.
        assertTrue("Expected neutral muted gray thumb center, got rgb($r, $g, $b)", r in 130..155 && g in 130..155 && b in 130..155)
        assertTrue("Track blue must not bleed into thumb center: rgb($r, $g, $b)", kotlin.math.abs(b - r) <= 8)
    }
}
