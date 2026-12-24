package io.github.neoruaa.glasmio.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.core.GlasmioTypesettingPolicy
import io.github.neoruaa.glasmio.core.GlasmioTypesettingVisualTransformation
import io.github.neoruaa.glasmio.core.glasmioTextStyles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class GlasmioTypesettingIntegrationTest {
    @Test
    fun editableVisualTransformationRemapsLinksStylesAndRoundTripsEveryOffset() {
        val bodyStyle = glasmioTextStyles().body
        val input = buildAnnotatedString {
            append("打开")
            pushStringAnnotation("URL", "https://example.com")
            pushStyle(SpanStyle(color = Color.Blue, textDecoration = TextDecoration.Underline))
            append("Glasmio")
            pop()
            pop()
            append("编辑器")
        }
        val transformation = GlasmioTypesettingVisualTransformation(
            policy = GlasmioTypesettingPolicy.Apple,
            baseStyle = bodyStyle,
        )
        val transformed = transformation.filter(input)

        assertEquals("打开 Glasmio 编辑器", transformed.text.text)

        val link = transformed.text.getStringAnnotations("URL", 0, transformed.text.length).single()
        assertEquals("Glasmio", transformed.text.text.substring(link.start, link.end))
        assertEquals("https://example.com", link.item)

        val styleRange = transformed.text.spanStyles.first {
            it.item.color == Color.Blue && it.item.textDecoration == TextDecoration.Underline
        }
        assertEquals("Glasmio", transformed.text.text.substring(styleRange.start, styleRange.end))

        // Virtual spaces carry letterSpacing = 0.sp and asymmetric ScaleX (0.64f leading, 0.40f trailing).
        val virtualSpaces = transformed.text.spanStyles
            .filter { it.item.textGeometricTransform != null }
            .sortedBy { it.start }
        assertEquals(2, virtualSpaces.size)
        virtualSpaces.forEach {
            assertEquals(" ", transformed.text.text.substring(it.start, it.end))
            assertEquals(0.sp, it.item.letterSpacing)
        }
        assertEquals(TextGeometricTransform(scaleX = 0.64f), virtualSpaces[0].item.textGeometricTransform)
        assertEquals(TextGeometricTransform(scaleX = 0.40f), virtualSpaces[1].item.textGeometricTransform)

        // Exact cursor round-trip across the entire input.
        for (o in 0..input.length) {
            val t = transformed.offsetMapping.originalToTransformed(o)
            assertTrue(t in 0..transformed.text.length)
            assertEquals(o, transformed.offsetMapping.transformedToOriginal(t))
        }
    }

    @Test
    fun editableVisualTransformationSkipsActiveImeCompositionWithIdentityMapping() {
        val input = buildAnnotatedString { append("输入pinyin文字") }
        val composition = TextRange(2, 8)
        val transformation = GlasmioTypesettingVisualTransformation(
            policy = GlasmioTypesettingPolicy.Apple,
            baseStyle = TextStyle(letterSpacing = (-0.43).sp),
            compositionRange = composition,
        )
        val transformed = transformation.filter(input)

        assertEquals(input.text, transformed.text.text)
        assertSame(OffsetMapping.Identity, transformed.offsetMapping)
        assertTrue(transformed.text.spanStyles.none { it.start < 8 && it.end > 2 })
    }
}
