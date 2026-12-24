package io.github.neoruaa.glasmio.core

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isUnspecified
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class GlasmioTypesettingTest {
    @Before
    fun setUp() {
        GlasmioTypesetter.clearCache()
    }

    private fun assertMappingInvariants(raw: String, result: GlasmioTypesetResult) {
        val origLen = raw.length
        val transLen = result.text.length
        var prevT = -1
        for (o in 0..origLen) {
            val t = result.offsetMapping.originalToTransformed(o)
            assertTrue("originalToTransformed($o)=$t out of [0, $transLen]", t in 0..transLen)
            assertTrue("originalToTransformed not monotonic at $o: $prevT -> $t", t >= prevT)
            prevT = t
            assertEquals("round-trip failed at o=$o (t=$t)", o, result.offsetMapping.transformedToOriginal(t))
        }
        var prevO = -1
        for (t in 0..transLen) {
            val o = result.offsetMapping.transformedToOriginal(t)
            assertTrue("transformedToOriginal($t)=$o out of [0, $origLen]", o in 0..origLen)
            assertTrue("transformedToOriginal not monotonic at $t: $prevO -> $o", o >= prevO)
            prevO = o
        }
    }

    private fun assertNoPositiveLetterSpacing(result: GlasmioTypesetResult) {
        for (range in result.text.spanStyles) {
            val ls = range.item.letterSpacing
            if (!ls.isUnspecified) {
                assertEquals(
                    "Unexpected non-zero letterSpacing $ls on '${result.text.text.substring(range.start, range.end)}'",
                    0.sp,
                    ls,
                )
            }
        }
    }

    @Test
    fun policyDefaultsMatchConfirmedDesignDecisions() {
        assertEquals(0.16f, GlasmioTypesettingPolicy.Apple.resolvedSpacingEm, 0f)
        assertEquals(0.10f, GlasmioTypesettingPolicy.Apple.resolvedTrailingSpacingEm, 0f)
        assertEquals(0.25f, GlasmioTypesettingPolicy.HalfWidth.resolvedSpacingEm, 0f)
        assertEquals(0.25f, GlasmioTypesettingPolicy.HalfWidth.resolvedTrailingSpacingEm, 0f)
        assertEquals(0f, GlasmioTypesettingPolicy(cjkLatinSpacing = CjkLatinSpacing.None).resolvedSpacingEm, 0f)
        assertEquals(0f, GlasmioTypesettingPolicy(cjkLatinSpacing = CjkLatinSpacing.None).resolvedTrailingSpacingEm, 0f)
        assertEquals(0.2f, GlasmioTypesettingPolicy(cjkLatinSpacing = CjkLatinSpacing.Custom(0.2f)).resolvedSpacingEm, 0f)
        assertEquals(0.2f, GlasmioTypesettingPolicy(cjkLatinSpacing = CjkLatinSpacing.Custom(0.2f)).resolvedTrailingSpacingEm, 0f)
        assertTrue(!GlasmioTypesettingPolicy.Apple.spaceBetweenCjkAndEmoji)
        assertTrue(!GlasmioTypesettingPolicy.Apple.balancedHeadings)
        assertTrue(!GlasmioTypesettingPolicy.Disabled.enabled)
        assertThrows(IllegalArgumentException::class.java) { CjkLatinSpacing.Custom(-0.01f) }
        assertThrows(IllegalArgumentException::class.java) { CjkLatinSpacing.Custom(0.51f) }
        assertThrows(IllegalArgumentException::class.java) { CjkLatinSpacing.Custom(Float.NaN) }
    }

    @Test
    fun fastPathsReturnIdentityAndZeroSpans() {
        val ascii = AnnotatedString("Hello Glasmio 2026!")
        val asciiResult = GlasmioTypesetter.typeset(ascii, glasmioTextStyles().body, GlasmioTypesettingPolicy.Apple)
        assertSame(ascii, asciiResult.text)
        assertSame(OffsetMapping.Identity, asciiResult.offsetMapping)

        val disabled = AnnotatedString("你好Glasmio")
        val disabledResult = GlasmioTypesetter.typeset(disabled, glasmioTextStyles().body, GlasmioTypesettingPolicy.Disabled)
        assertSame(disabled, disabledResult.text)
        assertSame(OffsetMapping.Identity, disabledResult.offsetMapping)

        val pureCjkNonNegative = AnnotatedString("你好世界")
        val pureCjkResult = GlasmioTypesetter.typeset(pureCjkNonNegative, glasmioTextStyles().largeTitle, GlasmioTypesettingPolicy.Apple)
        assertSame(pureCjkNonNegative, pureCjkResult.text)
        assertSame(OffsetMapping.Identity, pureCjkResult.offsetMapping)
    }

    @Test
    fun virtualScaledSpacesKeepWordsNumbersAndUnitsCompletelyIntact() {
        val apple = GlasmioTypesettingPolicy.Apple
        val half = GlasmioTypesettingPolicy.HalfWidth
        val cases = listOf(
            "你好Glasmio" to "你好 Glasmio",
            "iOS27系统" to "iOS27 系统",
            "使用(Glasmio)引擎" to "使用 (Glasmio) 引擎",
            "共¥128元" to "共 ¥128 元",
            "100%完成" to "100% 完成",
            "24℃以上" to "24℃ 以上",
            "使用Glasmio，体验更好。" to "使用 Glasmio，体验更好。",
            "点击「Settings」按钮" to "点击「Settings」按钮",
            "你好 World" to "你好 World",
            "男/女" to "男/女",
            "中文/English" to "中文/English",
            "全新Liquid Glass标题与iOS27设计语言" to "全新 Liquid Glass 标题与 iOS27 设计语言",
            "使用Glasmio引擎渲染iOS27毛玻璃，🔥热门版本仅需¥128元，稳定度100%达标！" to
                "使用 Glasmio 引擎渲染 iOS27 毛玻璃，🔥热门版本仅需 ¥128 元，稳定度 100% 达标！",
            "点击「Settings」打开(Performance)，温度24℃以上，👨‍👩‍👧‍👦家庭共享1️⃣键直达🇯🇵东京。" to
                "点击「Settings」打开 (Performance)，温度 24℃ 以上，👨‍👩‍👧‍👦家庭共享1️⃣键直达🇯🇵东京。",
            "文档见https://github.com/NEORUAA/Glasmio与/data/local/tmp，联系dev@glasmio.io即可。" to
                "文档见 https://github.com/NEORUAA/Glasmio 与 /data/local/tmp，联系 dev@glasmio.io 即可。",
        )
        for ((raw, expected) in cases) {
            val outApple = GlasmioTypesetter.typeset(raw, glasmioTextStyles().body, apple)
            assertEquals(expected, outApple.text.text)
            assertNoPositiveLetterSpacing(outApple)
            assertMappingInvariants(raw, outApple)

            val spaceSpans = outApple.text.spanStyles.filter { it.item.textGeometricTransform != null }
            for (s in spaceSpans) {
                assertEquals(" ", outApple.text.text.substring(s.start, s.end))
                assertEquals(0.sp, s.item.letterSpacing)
                val sx = s.item.textGeometricTransform?.scaleX
                assertTrue("Unexpected scaleX $sx on '$raw'", sx == 0.64f || sx == 0.40f)
            }

            val outHalf = GlasmioTypesetter.typeset(raw, glasmioTextStyles().body, half)
            assertEquals(expected, outHalf.text.text)
            assertNoPositiveLetterSpacing(outHalf)
            outHalf.text.spanStyles.filter { it.item.textGeometricTransform != null }.forEach { s ->
                assertEquals(TextGeometricTransform(scaleX = 1.0f), s.item.textGeometricTransform)
            }
        }

        val asym = GlasmioTypesetter.typeset("使用Glasmio引擎", glasmioTextStyles().body, apple)
        val asymSpaces = asym.text.spanStyles.filter { it.item.textGeometricTransform != null }.sortedBy { it.start }
        assertEquals(2, asymSpaces.size)
        assertEquals(TextGeometricTransform(scaleX = 0.64f), asymSpaces[0].item.textGeometricTransform)
        assertEquals(TextGeometricTransform(scaleX = 0.40f), asymSpaces[1].item.textGeometricTransform)

        val tempSpace = GlasmioTypesetter.typeset("24℃以上", glasmioTextStyles().body, apple)
            .text.spanStyles.single { it.item.textGeometricTransform != null }
        assertEquals(TextGeometricTransform(scaleX = 0.40f), tempSpace.item.textGeometricTransform)

        val pathSpace = GlasmioTypesetter.typeset("与/data/local/tmp", glasmioTextStyles().body, apple)
            .text.spanStyles.single { it.item.textGeometricTransform != null }
        assertEquals(TextGeometricTransform(scaleX = 0.64f), pathSpace.item.textGeometricTransform)
    }

    @Test
    fun negativeTrackingIsNeutralizedOnCjkRunsAndVirtualSpacesOnly() {
        val bodyStyle = glasmioTextStyles().body // -0.43.sp
        val out = GlasmioTypesetter.typeset("你好Glasmio世界", bodyStyle, GlasmioTypesettingPolicy.Apple)
        assertEquals("你好 Glasmio 世界", out.text.text)
        assertNoPositiveLetterSpacing(out)
        assertMappingInvariants("你好Glasmio世界", out)

        // Check CJK runs got 0.sp while Latin "Glasmio" ([3, 10)) keeps base negative tracking.
        val cjkZeroRuns = out.text.spanStyles
            .filter { it.item.textGeometricTransform == null && it.item.letterSpacing == 0.sp }
            .map { out.text.text.substring(it.start, it.end) }
        assertEquals(listOf("你好", "世界"), cjkZeroRuns)

        val pureCjk = GlasmioTypesetter.typeset("排版引擎", bodyStyle, GlasmioTypesettingPolicy.Apple)
        assertSame(OffsetMapping.Identity, pureCjk.offsetMapping)
        assertEquals(1, pureCjk.text.spanStyles.size)
        assertEquals(0.sp, pureCjk.text.spanStyles[0].item.letterSpacing)
    }

    @Test
    fun emojiAndSurrogateClustersStayUnbrokenWithVirtualSpaceOutside() {
        val apple = GlasmioTypesettingPolicy.Apple
        val withEmoji = apple.copy(spaceBetweenCjkAndEmoji = true)

        assertEquals("\uD840\uDC00 A", GlasmioTypesetter.apply("\uD840\uDC00A", TextStyle.Default, apple).text)
        val emojiOnlyCases = listOf(
            "🔥热门" to "🔥 热门",
            "点击🔥" to "点击 🔥",
            "❤️中文" to "❤️ 中文",
            "👍🏽测试" to "👍🏽 测试",
            "👨‍👩‍👧‍👦家庭" to "👨‍👩‍👧‍👦 家庭",
            "1️⃣首页" to "1️⃣ 首页",
            "🇯🇵日本" to "🇯🇵 日本",
        )
        for ((raw, expected) in emojiOnlyCases) {
            // Default Apple policy leaves Emoji boundaries unspaced.
            assertEquals(raw, GlasmioTypesetter.apply(raw, TextStyle.Default, apple).text)

            // Opting into spaceBetweenCjkAndEmoji inserts scaled virtual spaces outside full clusters.
            val out = GlasmioTypesetter.typeset(raw, TextStyle.Default, withEmoji)
            assertEquals(expected, out.text.text)
            assertNoPositiveLetterSpacing(out)
            assertMappingInvariants(raw, out)
            val spaceSpan = out.text.spanStyles.single { it.item.textGeometricTransform != null }
            val expectedScaleX = if (raw == "点击🔥") 0.64f else 0.40f
            assertEquals(TextGeometricTransform(scaleX = expectedScaleX), spaceSpan.item.textGeometricTransform)
        }
    }

    @Test
    fun technicalTokensAndMonospaceSpansExemptInternalBoundaries() {
        val apple = GlasmioTypesettingPolicy.Apple

        val url = "打开https://example.com/path继续"
        assertEquals("打开 https://example.com/path 继续", GlasmioTypesetter.apply(url, TextStyle.Default, apple).text)

        val email = "联系alex@example.com即可"
        assertEquals("联系 alex@example.com 即可", GlasmioTypesetter.apply(email, TextStyle.Default, apple).text)

        val mono = buildAnnotatedString {
            append("代码")
            pushStyle(SpanStyle(fontFamily = FontFamily.Monospace))
            append("val名=1")
            pop()
            append("完成")
        }
        val monoOut = GlasmioTypesetter.typeset(mono, TextStyle.Default, apple)
        assertEquals("代码 val名=1 完成", monoOut.text.text)
        assertMappingInvariants(mono.text, monoOut)
    }

    @Test
    fun existingAnnotationsAndExplicitTrackingRemapWithoutBleedingOntoSpaces() {
        val annotated = buildAnnotatedString {
            append("打开")
            pushStringAnnotation("URL", "https://example.com")
            pushStyle(SpanStyle(color = Color.Blue))
            append("Glasmio")
            pop()
            pop()
            append("应用")
        }
        val out = GlasmioTypesetter.typeset(annotated, glasmioTextStyles().body, GlasmioTypesettingPolicy.Apple)
        assertEquals("打开 Glasmio 应用", out.text.text)
        assertMappingInvariants(annotated.text, out)

        val link = out.text.getStringAnnotations("URL", 0, out.text.length).single()
        assertEquals("Glasmio", out.text.text.substring(link.start, link.end))
        assertEquals("https://example.com", link.item)

        val blue = out.text.spanStyles.first { it.item.color == Color.Blue }
        assertEquals("Glasmio", out.text.text.substring(blue.start, blue.end))

        val explicitOnBoundary = buildAnnotatedString {
            pushStyle(SpanStyle(letterSpacing = 2.sp))
            append("你好")
            pop()
            append("Glasmio")
        }
        val explicitOut = GlasmioTypesetter.typeset(explicitOnBoundary, TextStyle.Default, GlasmioTypesettingPolicy.Apple)
        assertEquals("你好Glasmio", explicitOut.text.text)
        assertSame(OffsetMapping.Identity, explicitOut.offsetMapping)
    }

    @Test
    fun compositionRangeAndRtlBoundariesAreProtected() {
        val composing = GlasmioTypesetter.typeset(
            text = "你好zhongwen世界",
            baseStyle = glasmioTextStyles().body,
            policy = GlasmioTypesettingPolicy.Apple,
            compositionRange = TextRange(2, 10),
        )
        assertEquals("你好zhongwen世界", composing.text.text)
        assertSame(OffsetMapping.Identity, composing.offsetMapping)
        assertTrue(composing.text.spanStyles.none { it.start < 10 && it.end > 2 })

        val rtl = GlasmioTypesetter.typeset("العربية中文English", TextStyle.Default, GlasmioTypesettingPolicy.Apple)
        assertEquals("العربية中文 English", rtl.text.text)
        assertMappingInvariants("العربية中文English", rtl)
    }

    @Test
    fun visualTransformationMatchesTypesetResultAndOffsetMapping() {
        val transformation = GlasmioTypesettingVisualTransformation(GlasmioTypesettingPolicy.Apple)
        val input = AnnotatedString("使用Glasmio引擎")
        val transformed = transformation.filter(input)
        assertEquals("使用 Glasmio 引擎", transformed.text.text)
        assertEquals(0, transformed.offsetMapping.originalToTransformed(0))
        assertEquals(2, transformed.offsetMapping.originalToTransformed(2))
        assertEquals(4, transformed.offsetMapping.originalToTransformed(3))
        assertEquals(2, transformed.offsetMapping.transformedToOriginal(2))
        assertEquals(2, transformed.offsetMapping.transformedToOriginal(3))
    }

    @Test
    fun resolveTextStyleMergesOpenTypeFeaturesAndKeepsBalancedHeadingsOptIn() {
        val base = TextStyle(fontFeatureSettings = "smcp, chws")
        val defaultResolved = GlasmioTypesetter.resolveTextStyle(
            baseStyle = base,
            policy = GlasmioTypesettingPolicy.Apple.copy(tabularNumbers = true),
            isHeading = true,
        )
        assertEquals("smcp, chws, tnum", defaultResolved.fontFeatureSettings)
        assertEquals(LineBreak.Unspecified, defaultResolved.lineBreak)

        val balancedResolved = GlasmioTypesetter.resolveTextStyle(
            baseStyle = base,
            policy = GlasmioTypesettingPolicy.Apple.copy(balancedHeadings = true),
            isHeading = true,
        )
        assertEquals(LineBreak.Heading, balancedResolved.lineBreak)

        val disabled = GlasmioTypesetter.resolveTextStyle(base, GlasmioTypesettingPolicy.Disabled, isHeading = true)
        assertSame(base, disabled)

        val explicitBreak = base.copy(lineBreak = LineBreak.Simple)
        val preserved = GlasmioTypesetter.resolveTextStyle(
            explicitBreak,
            GlasmioTypesettingPolicy.Apple.copy(balancedHeadings = true),
            isHeading = true,
        )
        assertEquals(LineBreak.Simple, preserved.lineBreak)

        // Tight 20.sp / 22.sp body line heights rise to >= 1.48 * 17 = 25.16.sp.
        val tight = TextStyle(fontSize = 17.sp, lineHeight = 20.sp)
        val stabilizedTight = GlasmioTypesetter.resolveTextStyle(tight, GlasmioTypesettingPolicy.Apple)
        assertEquals(17f * 1.48f, stabilizedTight.lineHeight.value, 0.001f)
        assertEquals(androidx.compose.ui.text.style.LineHeightStyle.Alignment.Proportional, stabilizedTight.lineHeightStyle?.alignment)
        assertEquals(androidx.compose.ui.text.style.LineHeightStyle.Trim.None, stabilizedTight.lineHeightStyle?.trim)
        assertEquals(androidx.compose.ui.text.style.LineHeightStyle.Mode.Fixed, stabilizedTight.lineHeightStyle?.mode)

        val body = glasmioTextStyles().body
        val stabilizedBody = GlasmioTypesetter.resolveTextStyle(body, GlasmioTypesettingPolicy.Apple)
        assertTrue(stabilizedBody.lineHeight.value >= 25.16f - 0.001f)

        val taller = TextStyle(fontSize = 17.sp, lineHeight = 30.sp)
        assertEquals(30.sp, GlasmioTypesetter.resolveTextStyle(taller, GlasmioTypesettingPolicy.Apple).lineHeight)

        val optOut = GlasmioTypesetter.resolveTextStyle(
            tight,
            GlasmioTypesettingPolicy.Apple.copy(stabilizeCjkLineHeight = false),
        )
        assertEquals(20.sp, optOut.lineHeight)
        assertSame(tight, GlasmioTypesetter.resolveTextStyle(tight, GlasmioTypesettingPolicy.Disabled))
    }
}
