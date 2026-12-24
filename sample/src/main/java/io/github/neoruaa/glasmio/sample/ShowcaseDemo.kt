package io.github.neoruaa.glasmio.sample

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.kyant.capsule.ContinuousRoundedRectangle
import io.github.neoruaa.glasmio.core.CjkLatinSpacing
import io.github.neoruaa.glasmio.core.GlassQuality
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.core.GlasmioTypesettingPolicy
import io.github.neoruaa.glasmio.core.IosTextStyle
import io.github.neoruaa.glasmio.core.IosTextVariant
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.core.LocalGlassPerformance
import io.github.neoruaa.glasmio.core.LocalGlasmioTypesettingPolicy
import io.github.neoruaa.glasmio.glass.GlasmioBackdropHost
import io.github.neoruaa.glasmio.glass.GlasmioShaderPrewarmResult
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.NavigationGlassMaterial
import io.github.neoruaa.glasmio.preference.GlasmioPreferenceGroupTitle
import io.github.neoruaa.glasmio.preference.GlasmioSwitchPreference
import io.github.neoruaa.glasmio.scaffold.glasmioHorizontalContentPadding
import io.github.neoruaa.glasmio.scaffold.glasmioHorizontalEdgeToEdge
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioFlingBehavior
import io.github.neoruaa.glasmio.ui.GlasmioCard
import io.github.neoruaa.glasmio.ui.GlasmioEditableText
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl
import io.github.neoruaa.glasmio.ui.GlasmioSlider
import io.github.neoruaa.glasmio.ui.GlasmioText
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val ShowcaseSamples = listOf(
    "使用Glasmio引擎渲染iOS27毛玻璃，🔥热门版本仅需¥128元，稳定度100%达标！",
    "点击「Settings」打开(Performance)，温度24℃以上，👨‍👩‍👧‍👦家庭共享1️⃣键直达🇯🇵东京。",
    "文档见https://github.com/NEORUAA/Glasmio与/data/local/tmp，联系dev@glasmio.io即可。",
)

@Composable
internal fun ShowcaseDemo(
    listState: LazyListState,
    contentPadding: PaddingValues,
    largeTitle: @Composable () -> Unit,
    glassQuality: GlassQuality,
    onGlassQuality: (GlassQuality) -> Unit,
    fpsCounter: Boolean,
    onFpsCounter: (Boolean) -> Unit,
    cjkTypesetting: Boolean,
    onCjkTypesetting: (Boolean) -> Unit,
    prewarmTelemetry: Pair<GlasmioShaderPrewarmResult, Long>?,
) {
    val colors = LocalGlassColors.current
    val performance = LocalGlassPerformance.current
    val textStyles = GlasmioTheme.textStyles

    var animateBackdrop by rememberSaveable { mutableStateOf(true) }
    var slider1 by rememberSaveable { mutableFloatStateOf(0.30f) }
    var slider2 by rememberSaveable { mutableFloatStateOf(0.65f) }
    var slider3 by rememberSaveable { mutableFloatStateOf(0.50f) }
    var slider4 by rememberSaveable { mutableFloatStateOf(0.80f) }

    var spacingMode by rememberSaveable { mutableIntStateOf(1) }
    var neutralizeTracking by rememberSaveable { mutableStateOf(true) }
    var emojiSpacing by rememberSaveable { mutableStateOf(false) }
    var stabilizeLineHeight by rememberSaveable { mutableStateOf(true) }
    var tabularNumbers by rememberSaveable { mutableStateOf(false) }
    var editValue by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(
            TextFieldValue("输入Glasmio测试iOS27排版🔥100%零字符插入，复制粘贴不含多余空格！"),
        )
    }

    val activePolicy = remember(spacingMode, neutralizeTracking, emojiSpacing, stabilizeLineHeight, tabularNumbers) {
        when (spacingMode) {
            0 -> GlasmioTypesettingPolicy.Disabled
            2 -> GlasmioTypesettingPolicy(
                cjkLatinSpacing = CjkLatinSpacing.HalfSpace,
                neutralizeNegativeCjkTracking = neutralizeTracking,
                spaceBetweenCjkAndEmoji = emojiSpacing,
                stabilizeCjkLineHeight = stabilizeLineHeight,
                tabularNumbers = tabularNumbers,
            )
            else -> GlasmioTypesettingPolicy(
                cjkLatinSpacing = CjkLatinSpacing.AppleAuto,
                neutralizeNegativeCjkTracking = neutralizeTracking,
                spaceBetweenCjkAndEmoji = emojiSpacing,
                stabilizeCjkLineHeight = stabilizeLineHeight,
                tabularNumbers = tabularNumbers,
            )
        }
    }

    val qualityItems = remember { GlassQuality.entries.map { it to it.name } }
    val spacingModeItems = remember { listOf(0 to "Off", 1 to "Apple", 2 to "0.25em") }

    LazyColumn(
        state = listState,
        flingBehavior = rememberGlasmioFlingBehavior(),
        modifier = Modifier
            .fillMaxSize()
            .glasmioHorizontalEdgeToEdge()
            .consumeWindowInsets(contentPadding),
        contentPadding = glasmioHorizontalContentPadding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(key = "sample-large-title") { largeTitle() }

        item(key = "perf-lab-header") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                GlasmioPreferenceGroupTitle("Performance & Frame-Rate Lab")
                GlasmioSegmentedControl(
                    items = qualityItems,
                    selected = glassQuality,
                    onSelected = onGlassQuality,
                    modifier = Modifier.fillMaxWidth().testTag("showcase-glass-quality"),
                )
                GlasmioGroupedList {
                    GlasmioSwitchPreference(
                        title = { Text("FPS Counter HUD") },
                        switchContentDescription = "FPS Counter HUD",
                        checked = fpsCounter,
                        onCheckedChange = onFpsCounter,
                        showTopSeparator = false,
                    )
                    GlasmioSwitchPreference(
                        title = { Text("Animate Glass Backdrop") },
                        switchContentDescription = "Animate Glass Backdrop",
                        checked = animateBackdrop,
                        onCheckedChange = { animateBackdrop = it },
                        showTopSeparator = true,
                    )
                }
            }
        }

        item(key = "perf-telemetry-card") {
            GlasmioCard(Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val scaleLabel = "%.2fx".format(performance.resolvedRenderScale)
                    val fpsLabel = if (performance.resolvedMaxFrameRate > 0f) {
                        "${performance.resolvedMaxFrameRate.roundToInt()} fps"
                    } else {
                        "Uncapped"
                    }
                    val lumLabel = "${performance.resolvedLuminanceSampleRateHz.roundToInt()} Hz"
                    Text(
                        "Live Policy Telemetry",
                        style = textStyles[IosTextStyle.Footnote, IosTextVariant.Emphasized],
                        color = colors.secondaryContent,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        MetricChip("Render Scale", scaleLabel)
                        MetricChip("FPS Cap", fpsLabel)
                        MetricChip("Luminance", lumLabel)
                    }
                    val prewarmSummary = prewarmTelemetry?.let { (result, elapsedMs) ->
                        "Prewarm: ${result.compiledShaderCount} shaders · native=${result.nativeFieldWarmed} · ${elapsedMs} ms"
                    } ?: "Prewarm: running…"
                    Text(
                        prewarmSummary,
                        style = textStyles.caption1.copy(fontFeatureSettings = "tnum"),
                        color = colors.secondaryContent,
                    )
                }
            }
        }

        item(key = "perf-stress-box") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AnimatedGlassStressBox(
                    animated = animateBackdrop,
                    minFrameIntervalNanos = performance.minFrameIntervalNanos,
                )
                GlasmioCard(Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            "Resting vs Active Sliders (Zero resting capture)",
                            style = textStyles.footnote,
                            color = colors.secondaryContent,
                        )
                        GlasmioSlider(slider1, { slider1 = it }, Modifier.fillMaxWidth())
                        GlasmioSlider(slider2, { slider2 = it }, Modifier.fillMaxWidth())
                        GlasmioSlider(slider3, { slider3 = it }, Modifier.fillMaxWidth())
                        GlasmioSlider(slider4, { slider4 = it }, Modifier.fillMaxWidth())
                    }
                }
            }
        }

        item(key = "typesetting-lab-controls") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                GlasmioPreferenceGroupTitle("Apple-Style CJK-Latin Typesetting Lab")
                GlasmioSegmentedControl(
                    items = spacingModeItems,
                    selected = spacingMode,
                    onSelected = { spacingMode = it },
                    modifier = Modifier.fillMaxWidth().testTag("showcase-typesetting-mode"),
                )
                GlasmioGroupedList {
                    GlasmioSwitchPreference(
                        title = { Text("Neutralize Negative CJK Tracking") },
                        switchContentDescription = "Neutralize Negative CJK Tracking",
                        checked = neutralizeTracking,
                        onCheckedChange = { neutralizeTracking = it },
                        showTopSeparator = false,
                    )
                    GlasmioSwitchPreference(
                        title = { Text("Emoji Auto-Spacing") },
                        switchContentDescription = "Emoji Auto-Spacing",
                        checked = emojiSpacing,
                        onCheckedChange = { emojiSpacing = it },
                        showTopSeparator = true,
                    )
                    GlasmioSwitchPreference(
                        title = { Text("Stabilize CJK Line Height") },
                        switchContentDescription = "Stabilize CJK Line Height",
                        checked = stabilizeLineHeight,
                        onCheckedChange = { stabilizeLineHeight = it },
                        showTopSeparator = true,
                    )
                    GlasmioSwitchPreference(
                        title = { Text("Tabular Numbers (tnum)") },
                        switchContentDescription = "Tabular Numbers",
                        checked = tabularNumbers,
                        onCheckedChange = { tabularNumbers = it },
                        showTopSeparator = true,
                    )
                    GlasmioSwitchPreference(
                        title = { Text("Apply Apple Auto App-Wide") },
                        switchContentDescription = "Apply Apple Auto App-Wide",
                        checked = cjkTypesetting,
                        onCheckedChange = onCjkTypesetting,
                        showTopSeparator = true,
                    )
                }
            }
        }

        item(key = "typesetting-ab-card") {
            GlasmioCard(Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        "A/B Comparison · Original (Off)",
                        style = textStyles[IosTextStyle.Caption1, IosTextVariant.Emphasized],
                        color = colors.secondaryContent,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("全新Liquid Glass标题与iOS27设计语言", style = textStyles.title3)
                        ShowcaseSamples.forEach { sample ->
                            Text(sample, style = textStyles.body)
                        }
                    }

                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(colors.separator),
                    )

                    val activeLabel = when (spacingMode) {
                        0 -> "Off"
                        2 -> "Half 0.25em"
                        else -> "Apple (0.16 / 0.10em)"
                    }
                    Text(
                        "Active Policy · $activeLabel",
                        style = textStyles[IosTextStyle.Caption1, IosTextVariant.Emphasized],
                        color = colors.accent,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlasmioText(
                            text = "全新Liquid Glass标题与iOS27设计语言",
                            style = textStyles.title3,
                            policy = activePolicy,
                            isHeading = true,
                        )
                        ShowcaseSamples.forEach { sample ->
                            GlasmioText(
                                text = sample,
                                style = textStyles.body,
                                policy = activePolicy,
                            )
                        }
                    }
                }
            }
        }

        item(key = "typesetting-editor-card") {
            GlasmioCard(Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "Zero-Insertion Live Editor (Copy/Paste Test)",
                        style = textStyles[IosTextStyle.Footnote, IosTextVariant.Emphasized],
                        color = colors.secondaryContent,
                    )
                    CompositionLocalProvider(LocalGlasmioTypesettingPolicy provides activePolicy) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(ContinuousRoundedRectangle(12.dp))
                                .background(colors.groupedBackground)
                                .padding(12.dp),
                        ) {
                            GlasmioEditableText(
                                value = editValue,
                                onValueChange = { editValue = it },
                                textStyle = textStyles.body.copy(color = colors.content),
                                singleLine = false,
                                maxLines = 5,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 64.dp, max = 128.dp)
                                    .testTag("showcase-editor"),
                            )
                        }
                    }
                    Text(
                        "Raw length: ${editValue.text.length} chars · Contains ASCII space: ${' ' in editValue.text}",
                        style = textStyles.caption1.copy(fontFeatureSettings = "tnum"),
                        color = colors.secondaryContent,
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricChip(label: String, value: String) {
    val colors = LocalGlassColors.current
    val textStyles = GlasmioTheme.textStyles
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = textStyles.caption2, color = colors.secondaryContent)
        Text(
            value,
            style = textStyles.subheadline.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = colors.content,
        )
    }
}

@Composable
private fun AnimatedGlassStressBox(
    animated: Boolean,
    minFrameIntervalNanos: Long,
) {
    var phase by remember { mutableFloatStateOf(0f) }
    var measuredFps by remember { mutableIntStateOf(0) }
    LaunchedEffect(animated, minFrameIntervalNanos) {
        if (!animated) {
            measuredFps = 0
            return@LaunchedEffect
        }
        var lastFrameNs = 0L
        var windowStartNs = 0L
        var renderedFrames = 0
        val thresholdNs = (minFrameIntervalNanos * 88L) / 100L
        while (true) {
            val now = withFrameNanos { it }
            if (lastFrameNs != 0L && minFrameIntervalNanos > 0L) {
                val elapsed = now - lastFrameNs
                if (elapsed in 0L until thresholdNs) continue
            }
            val dtSec = if (lastFrameNs == 0L) 0f else ((now - lastFrameNs) / 1_000_000_000.0).toFloat().coerceIn(0f, 0.1f)
            lastFrameNs = now
            phase += dtSec * 1.15f
            if (windowStartNs == 0L) windowStartNs = now
            renderedFrames++
            val windowElapsed = now - windowStartNs
            if (windowElapsed >= 500_000_000L) {
                measuredFps = ((renderedFrames * 1_000_000_000.0) / windowElapsed).roundToInt()
                renderedFrames = 0
                windowStartNs = now
            }
        }
    }

    GlasmioBackdropHost(
        modifier = Modifier
            .fillMaxWidth()
            .height(176.dp)
            .clip(ContinuousRoundedRectangle(26.dp)),
        sampledContent = {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                drawRect(
                    Brush.linearGradient(
                        colors = listOf(Color(0xFF0A1931), Color(0xFF1F4E79), Color(0xFF6B2D5C)),
                        start = Offset.Zero,
                        end = Offset(w, h),
                    ),
                )
                val cx1 = w * (0.28f + 0.18f * cos(phase))
                val cy1 = h * (0.40f + 0.22f * sin(phase * 1.3f))
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFFFF8C42), Color(0x00FF8C42)),
                        center = Offset(cx1, cy1),
                        radius = w * 0.36f,
                    ),
                    radius = w * 0.36f,
                    center = Offset(cx1, cy1),
                )
                val cx2 = w * (0.72f + 0.18f * sin(phase * 0.9f + PI.toFloat() * 0.3f))
                val cy2 = h * (0.60f + 0.22f * cos(phase * 1.1f))
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF32D7FF), Color(0x0032D7FF)),
                        center = Offset(cx2, cy2),
                        radius = w * 0.38f,
                    ),
                    radius = w * 0.38f,
                    center = Offset(cx2, cy2),
                )
                val cx3 = w * (0.50f + 0.24f * cos(phase * 1.7f + 1.2f))
                val cy3 = h * (0.50f + 0.26f * sin(phase * 0.8f))
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFFA7FF83), Color(0x00A7FF83)),
                        center = Offset(cx3, cy3),
                        radius = w * 0.28f,
                    ),
                    radius = w * 0.28f,
                    center = Offset(cx3, cy3),
                )
            }
        },
        overlayContent = {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassSurface(
                    modifier = Modifier.weight(1f).height(110.dp),
                    material = NavigationGlassMaterial.RegularMedium,
                    shape = ContinuousRoundedRectangle(22.dp),
                ) {
                    Column(
                        Modifier.fillMaxSize().padding(14.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            "Regular Glass",
                            style = GlasmioTheme.textStyles[IosTextStyle.Subheadline, IosTextVariant.Emphasized],
                            color = Color.White,
                        )
                        Text(
                            if (animated) "Backdrop ~$measuredFps fps" else "Paused",
                            style = GlasmioTheme.textStyles.caption1.copy(fontFeatureSettings = "tnum"),
                            color = Color.White.copy(alpha = 0.88f),
                        )
                    }
                }
                GlassSurface(
                    modifier = Modifier.weight(1f).height(110.dp),
                    material = NavigationGlassMaterial.Clear,
                    shape = ContinuousRoundedRectangle(22.dp),
                ) {
                    Column(
                        Modifier.fillMaxSize().padding(14.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            "Clear Glass",
                            style = GlasmioTheme.textStyles[IosTextStyle.Subheadline, IosTextVariant.Emphasized],
                            color = Color.White,
                        )
                        Text(
                            "Compare edges at 1x / 0.75x / 0.5x",
                            style = GlasmioTheme.textStyles.caption2,
                            color = Color.White.copy(alpha = 0.88f),
                        )
                    }
                }
            }
        },
    )
}
