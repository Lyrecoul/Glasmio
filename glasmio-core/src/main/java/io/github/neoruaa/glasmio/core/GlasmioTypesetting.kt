package io.github.neoruaa.glasmio.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.isUnspecified
import androidx.compose.ui.unit.sp

/** Render-layer spacing preset inserted optically between CJK and Latin/numeric/Emoji runs. */
sealed interface CjkLatinSpacing {
    /** Disable automatic CJK-Latin boundary spacing. */
    data object None : CjkLatinSpacing

    /** iOS-aligned CJK-Latin spacing (`0.16em` leading CJK→Latin, `0.10em` trailing Latin→CJK). */
    data object AppleAuto : CjkLatinSpacing

    /** Traditional half-width space feel (`0.25em`). */
    data object HalfSpace : CjkLatinSpacing

    /** Custom relative em spacing in `[0f, 0.5f]`. */
    @JvmInline
    value class Custom(val em: Float) : CjkLatinSpacing {
        init {
            require(em.isFinite() && em in 0f..0.5f) { "em must be finite and in [0f, 0.5f]." }
        }
    }
}

/**
 * Policy controlling Glasmio's Phase 1 non-destructive typography engine.
 *
 * Spacing is rendered using virtual scaled ASCII spaces (`' '` styled with `letterSpacing = 0.sp`
 * and [TextGeometricTransform]`(scaleX)`) paired with an exact [OffsetMapping]. Real Latin,
 * numeric, unit, Emoji, and CJK boundary characters never receive positive `letterSpacing`,
 * avoiding Android Minikin's symmetric glyph-tearing bug.
 */
@Immutable
data class GlasmioTypesettingPolicy(
    val enabled: Boolean = true,
    val cjkLatinSpacing: CjkLatinSpacing = CjkLatinSpacing.AppleAuto,
    /** Strips negative SF Pro tracking on CJK runs so Han/Kana/Hangul glyphs are not squeezed. */
    val neutralizeNegativeCjkTracking: Boolean = true,
    /** Enables OpenType `chws` contextual half-width punctuation spacing when supported by the font. */
    val contextualHalfWidthSpacing: Boolean = true,
    /** Prefers [LineBreak.Heading] for heading text when unspecified (off by default to avoid mid-word CJK splits). */
    val balancedHeadings: Boolean = false,
    /** Exempts internal boundaries inside URLs, emails, Unix file paths, and monospace spans. */
    val exemptTechnicalTokens: Boolean = true,
    /** Enables OpenType `tnum` tabular figures for aligned prices, timers, and counters. */
    val tabularNumbers: Boolean = false,
    /** Adds spacing across CJK and full Emoji grapheme-cluster boundaries (incl. VS16/skin/ZWJ). */
    val spaceBetweenCjkAndEmoji: Boolean = false,
    /**
     * Raises tight line heights to at least `1.48 * fontSize` with fixed proportional
     * [LineHeightStyle] (`Trim.None`, `Mode.Fixed`) so Latin, empty, mixed, and CJK fallback
     * lines share identical height and baseline on Android `StaticLayout`.
     */
    val stabilizeCjkLineHeight: Boolean = true,
) {
    val resolvedSpacingEm: Float
        get() = when (val mode = cjkLatinSpacing) {
            CjkLatinSpacing.None -> 0f
            CjkLatinSpacing.AppleAuto -> 0.16f
            CjkLatinSpacing.HalfSpace -> 0.25f
            is CjkLatinSpacing.Custom -> mode.em
        }

    val resolvedTrailingSpacingEm: Float
        get() = when (val mode = cjkLatinSpacing) {
            CjkLatinSpacing.None -> 0f
            CjkLatinSpacing.AppleAuto -> 0.10f
            CjkLatinSpacing.HalfSpace -> 0.25f
            is CjkLatinSpacing.Custom -> mode.em
        }

    companion object {
        val Disabled: GlasmioTypesettingPolicy = GlasmioTypesettingPolicy(enabled = false)
        val Apple: GlasmioTypesettingPolicy = GlasmioTypesettingPolicy()
        val HalfWidth: GlasmioTypesettingPolicy = GlasmioTypesettingPolicy(cjkLatinSpacing = CjkLatinSpacing.HalfSpace)
    }
}

/** Result of [GlasmioTypesetter.typeset], pairing rendered text with an exact [OffsetMapping]. */
@Immutable
data class GlasmioTypesetResult(
    val text: AnnotatedString,
    val offsetMapping: OffsetMapping,
)

/** Composition-local typesetting policy; defaults to [GlasmioTypesettingPolicy.Disabled] (opt-in). */
val LocalGlasmioTypesettingPolicy = staticCompositionLocalOf { GlasmioTypesettingPolicy.Disabled }

/**
 * Pure Kotlin non-destructive CJK-Latin typesetting engine.
 *
 * Uses a single-pass, regex-free Unicode code-point & grapheme cluster scanner with zero-allocation
 * fast paths. Boundary gaps are rendered via virtual `' '` characters scaled with Android's
 * `ScaleXSpan` (`TextGeometricTransform(scaleX)`) and `letterSpacing = 0.sp`, so words, numbers,
 * units, and Emoji clusters stay intact and line-end spaces collapse naturally in `StaticLayout`.
 */
object GlasmioTypesetter {
    private const val CLASS_OTHER = 0
    private const val CLASS_CJK = 1
    private const val CLASS_LATIN = 2
    private const val CLASS_FW_OPEN = 3
    private const val CLASS_FW_CLOSE = 4
    private const val CLASS_FW_MID = 5
    private const val CLASS_HW_OPEN = 6
    private const val CLASS_HW_CLOSE = 7
    private const val CLASS_UNIT_SUFFIX = 8
    private const val CLASS_CURRENCY_PREFIX = 9
    private const val CLASS_SPACE = 10
    private const val CLASS_EMOJI = 11
    private const val CLASS_RTL = 12

    /** Nominal advance width of ASCII space `U+0020` in typical proportional Latin/CJK UI fonts. */
    private const val NOMINAL_SPACE_EM = 0.25f

    /** Minimum line-height ratio enclosing NotoSansCJK (`~1.448em`) and Emoji fallback metrics. */
    private const val MIN_CJK_LINE_HEIGHT_EM = 1.48f

    private const val CACHE_LIMIT = 256
    private const val MAX_CACHED_TEXT_LENGTH = 2048

    private data class CacheKey(
        val text: String,
        val policy: GlasmioTypesettingPolicy,
        val negativeTracking: Boolean,
    )

    private val cacheLock = Any()
    private val cache = object : LinkedHashMap<CacheKey, GlasmioTypesetResult>(CACHE_LIMIT, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<CacheKey, GlasmioTypesetResult>?): Boolean =
            size > CACHE_LIMIT
    }

    internal fun clearCache() {
        synchronized(cacheLock) { cache.clear() }
    }

    /**
     * Resolves OpenType feature settings (`chws`, `tnum`), CJK-stable line height, and optional
     * balanced heading line-breaking for [baseStyle] under [policy]. Returns [baseStyle] unchanged
     * when [policy] is disabled.
     */
    fun resolveTextStyle(
        baseStyle: TextStyle,
        policy: GlasmioTypesettingPolicy,
        isHeading: Boolean = false,
    ): TextStyle {
        if (!policy.enabled) return baseStyle
        val features = mergeFontFeatures(
            existing = baseStyle.fontFeatureSettings,
            addChws = policy.contextualHalfWidthSpacing,
            addTnum = policy.tabularNumbers,
        )
        val lineBreak = if (isHeading && policy.balancedHeadings && baseStyle.lineBreak == LineBreak.Unspecified) {
            LineBreak.Heading
        } else {
            baseStyle.lineBreak
        }
        val lineHeight = if (policy.stabilizeCjkLineHeight) {
            when {
                baseStyle.fontSize.isSp -> {
                    val minSp = baseStyle.fontSize.value * MIN_CJK_LINE_HEIGHT_EM
                    when {
                        baseStyle.lineHeight.isUnspecified -> minSp.sp
                        baseStyle.lineHeight.isSp && baseStyle.lineHeight.value < minSp -> minSp.sp
                        baseStyle.lineHeight.isEm && baseStyle.lineHeight.value < MIN_CJK_LINE_HEIGHT_EM -> MIN_CJK_LINE_HEIGHT_EM.em
                        else -> baseStyle.lineHeight
                    }
                }
                baseStyle.lineHeight.isEm && baseStyle.lineHeight.value < MIN_CJK_LINE_HEIGHT_EM -> MIN_CJK_LINE_HEIGHT_EM.em
                else -> baseStyle.lineHeight
            }
        } else {
            baseStyle.lineHeight
        }
        val lineHeightStyle = if (policy.stabilizeCjkLineHeight) {
            val alignment = baseStyle.lineHeightStyle?.alignment ?: LineHeightStyle.Alignment.Proportional
            LineHeightStyle(
                alignment = alignment,
                trim = LineHeightStyle.Trim.None,
                mode = LineHeightStyle.Mode.Fixed,
            )
        } else {
            baseStyle.lineHeightStyle
        }
        if (features == baseStyle.fontFeatureSettings &&
            lineBreak == baseStyle.lineBreak &&
            lineHeight == baseStyle.lineHeight &&
            lineHeightStyle == baseStyle.lineHeightStyle
        ) {
            return baseStyle
        }
        return baseStyle.copy(
            fontFeatureSettings = features,
            lineBreak = lineBreak,
            lineHeight = lineHeight,
            lineHeightStyle = lineHeightStyle,
        )
    }

    /**
     * Returns the rendered [AnnotatedString] paired with an exact [OffsetMapping] back to [text].
     */
    fun typeset(
        text: CharSequence,
        baseStyle: TextStyle = TextStyle.Default,
        policy: GlasmioTypesettingPolicy,
        compositionRange: TextRange? = null,
    ): GlasmioTypesetResult {
        val source = text as? AnnotatedString
        if (!policy.enabled || text.isEmpty()) {
            return GlasmioTypesetResult(source ?: AnnotatedString(text.toString()), OffsetMapping.Identity)
        }
        val leadingSpacingEm = policy.resolvedSpacingEm
        val trailingSpacingEm = policy.resolvedTrailingSpacingEm
        val neutralizeNegative = policy.neutralizeNegativeCjkTracking && hasNegativeTracking(baseStyle)
        if (leadingSpacingEm <= 0f && trailingSpacingEm <= 0f && !neutralizeNegative) {
            return GlasmioTypesetResult(source ?: AnnotatedString(text.toString()), OffsetMapping.Identity)
        }
        val hasExistingMarkup = source != null && (
            source.spanStyles.isNotEmpty() ||
                source.paragraphStyles.isNotEmpty() ||
                source.getStringAnnotations(0, source.length).isNotEmpty() ||
                source.getLinkAnnotations(0, source.length).isNotEmpty()
            )
        val raw = source?.text ?: text.toString()
        val hasComposition = compositionRange != null && !compositionRange.collapsed
        val cacheKey = if (!hasExistingMarkup && !hasComposition && raw.length <= MAX_CACHED_TEXT_LENGTH) {
            CacheKey(raw, policy, neutralizeNegative).also { key ->
                synchronized(cacheLock) { cache[key] }?.let { return it }
            }
        } else {
            null
        }

        // Fast zero-allocation pre-scan: bail out when no CJK code point exists.
        if (!containsCjk(raw)) {
            val untouched = GlasmioTypesetResult(source ?: AnnotatedString(raw), OffsetMapping.Identity)
            if (cacheKey != null) {
                synchronized(cacheLock) { cache[cacheKey] = untouched }
            }
            return untouched
        }

        val result = transform(
            raw = raw,
            source = source,
            leadingSpacingEm = leadingSpacingEm,
            trailingSpacingEm = trailingSpacingEm,
            neutralizeNegative = neutralizeNegative,
            policy = policy,
            compositionRange = if (hasComposition) compositionRange else null,
        )
        if (cacheKey != null) {
            synchronized(cacheLock) { cache[cacheKey] = result }
        }
        return result
    }

    /** Convenience helper returning only the typeset [AnnotatedString]. */
    fun apply(
        text: CharSequence,
        baseStyle: TextStyle = TextStyle.Default,
        policy: GlasmioTypesettingPolicy,
        compositionRange: TextRange? = null,
    ): AnnotatedString = typeset(text, baseStyle, policy, compositionRange).text

    private fun transform(
        raw: String,
        source: AnnotatedString?,
        leadingSpacingEm: Float,
        trailingSpacingEm: Float,
        neutralizeNegative: Boolean,
        policy: GlasmioTypesettingPolicy,
        compositionRange: TextRange?,
    ): GlasmioTypesetResult {
        val len = raw.length
        val compMin = compositionRange?.min?.coerceIn(0, len) ?: -1
        val compMax = compositionRange?.max?.coerceIn(0, len) ?: -1

        val explicitTrackingRanges = source?.let { collectExplicitTrackingRanges(it) } ?: EMPTY_RANGES
        val exemptRanges = if (policy.exemptTechnicalTokens) {
            collectExemptRanges(raw, source)
        } else {
            EMPTY_RANGES
        }

        // Pass 1: collect boundary insertion indices and neutral CJK runs in original coordinates.
        var insertions = EMPTY_RANGES
        var insertionIsTrailing = EMPTY_FLAGS
        var insertionCount = 0
        var cjkRuns = EMPTY_RANGES
        var cjkRunCount = 0
        var pendingCjkStart = -1
        var pendingCjkEnd = -1

        fun addInsertion(index: Int, trailing: Boolean) {
            if (insertions === EMPTY_RANGES) {
                insertions = IntArray(8)
                insertionIsTrailing = BooleanArray(8)
            }
            if (insertionCount == insertions.size) {
                insertions = insertions.copyOf(insertions.size * 2)
                insertionIsTrailing = insertionIsTrailing.copyOf(insertionIsTrailing.size * 2)
            }
            insertions[insertionCount] = index
            insertionIsTrailing[insertionCount] = trailing
            insertionCount++
        }

        fun flushCjkRun() {
            if (pendingCjkStart >= 0 && pendingCjkEnd > pendingCjkStart) {
                if (cjkRuns === EMPTY_RANGES) cjkRuns = IntArray(8)
                cjkRuns = appendRange(cjkRuns, cjkRunCount, pendingCjkStart, pendingCjkEnd)
                cjkRunCount += 2
            }
            pendingCjkStart = -1
            pendingCjkEnd = -1
        }

        var leftStart = 0
        var leftEnd = nextClusterEnd(raw, 0)
        var leftClass = classifyCluster(raw, leftStart, leftEnd)

        while (leftStart < len) {
            val rightStart = leftEnd
            val hasRight = rightStart < len
            val rightEnd = if (hasRight) nextClusterEnd(raw, rightStart) else len
            val rightClass = if (hasRight) classifyCluster(raw, rightStart, rightEnd) else CLASS_OTHER

            val leftInComposition = compMin >= 0 && leftEnd > compMin && leftStart < compMax
            val touchesComposition = compMin >= 0 && (
                leftInComposition || (hasRight && rightEnd > compMin && rightStart < compMax)
                )
            val leftHasExplicitTracking = explicitTrackingRanges.isNotEmpty() &&
                coversRange(explicitTrackingRanges, leftStart, leftEnd)
            val boundaryHasExplicitTracking = explicitTrackingRanges.isNotEmpty() &&
                hasRight && coversRange(explicitTrackingRanges, leftStart, rightEnd)

            if (neutralizeNegative && leftClass == CLASS_CJK && !leftInComposition && !leftHasExplicitTracking) {
                if (pendingCjkStart < 0) {
                    pendingCjkStart = leftStart
                    pendingCjkEnd = leftEnd
                } else if (pendingCjkEnd == leftStart) {
                    pendingCjkEnd = leftEnd
                } else {
                    flushCjkRun()
                    pendingCjkStart = leftStart
                    pendingCjkEnd = leftEnd
                }
            } else {
                flushCjkRun()
            }

            val isUnixPathLeading = hasRight &&
                leftClass == CLASS_CJK &&
                raw[rightStart] == '/' &&
                exemptRanges.isNotEmpty() &&
                startsExemptRange(exemptRanges, rightStart)

            val boundaryMatches = hasRight &&
                !touchesComposition &&
                !boundaryHasExplicitTracking &&
                !(exemptRanges.isNotEmpty() && isInsideSingleRange(exemptRanges, leftStart, rightEnd)) &&
                (shouldSpaceBoundary(leftClass, rightClass, policy.spaceBetweenCjkAndEmoji) || isUnixPathLeading)

            val isTrailingBoundary = leftClass != CLASS_CJK
            val boundarySpacingEm = if (isTrailingBoundary) trailingSpacingEm else leadingSpacingEm
            val shouldInsertSpace = boundaryMatches && boundarySpacingEm > 0f

            if (shouldInsertSpace) {
                // Split CJK neutral tracking runs across virtual spaces so spans stay disjoint.
                flushCjkRun()
                addInsertion(rightStart, isTrailingBoundary)
            }

            leftStart = rightStart
            leftEnd = rightEnd
            leftClass = rightClass
        }
        flushCjkRun()

        if (insertionCount == 0 && cjkRunCount == 0) {
            return GlasmioTypesetResult(source ?: AnnotatedString(raw), OffsetMapping.Identity)
        }

        val finalInsertions = if (insertionCount == 0) EMPTY_RANGES else insertions.copyOf(insertionCount)
        val transLen = len + insertionCount
        val builder = AnnotatedString.Builder(transLen)

        if (insertionCount == 0) {
            builder.append(raw)
        } else {
            val leadingScaleX = (leadingSpacingEm / NOMINAL_SPACE_EM).coerceIn(0.05f, 2.5f)
            val trailingScaleX = (trailingSpacingEm / NOMINAL_SPACE_EM).coerceIn(0.05f, 2.5f)
            val leadingSpaceStyle = SpanStyle(
                letterSpacing = 0.sp,
                textGeometricTransform = TextGeometricTransform(scaleX = leadingScaleX),
            )
            val trailingSpaceStyle = if (trailingScaleX == leadingScaleX) {
                leadingSpaceStyle
            } else {
                SpanStyle(
                    letterSpacing = 0.sp,
                    textGeometricTransform = TextGeometricTransform(scaleX = trailingScaleX),
                )
            }
            var cursor = 0
            for (j in 0 until insertionCount) {
                val ins = finalInsertions[j]
                if (ins > cursor) builder.append(raw, cursor, ins)
                val spaceStart = builder.length
                builder.append(' ')
                val spaceStyle = if (insertionIsTrailing[j]) trailingSpaceStyle else leadingSpaceStyle
                builder.addStyle(spaceStyle, spaceStart, spaceStart + 1)
                cursor = ins
            }
            if (cursor < len) builder.append(raw, cursor, len)
        }

        // Preserve and remap existing AnnotatedString markup without bleeding onto virtual spaces.
        if (source != null) {
            val spans = source.spanStyles
            for (i in spans.indices) {
                val range = spans[i]
                val mStart = mapSpanStart(finalInsertions, range.start)
                val mEnd = mapSpanEnd(finalInsertions, range.end)
                if (mEnd > mStart) builder.addStyle(range.item, mStart, mEnd)
            }
            val paragraphs = source.paragraphStyles
            for (i in paragraphs.indices) {
                val range = paragraphs[i]
                val mStart = mapOffsetLessThan(finalInsertions, range.start)
                val mEnd = if (range.end == len) transLen else mapOffsetLessThan(finalInsertions, range.end)
                if (mEnd > mStart) builder.addStyle(range.item, mStart, mEnd)
            }
            val stringAnnotations = source.getStringAnnotations(0, len)
            for (i in stringAnnotations.indices) {
                val range = stringAnnotations[i]
                val mStart = mapSpanStart(finalInsertions, range.start)
                val mEnd = mapSpanEnd(finalInsertions, range.end)
                if (mEnd > mStart) builder.addStringAnnotation(range.tag, range.item, mStart, mEnd)
            }
            val linkAnnotations = source.getLinkAnnotations(0, len)
            for (i in linkAnnotations.indices) {
                val range = linkAnnotations[i]
                val mStart = mapSpanStart(finalInsertions, range.start)
                val mEnd = mapSpanEnd(finalInsertions, range.end)
                if (mEnd > mStart) {
                    when (val link = range.item) {
                        is LinkAnnotation.Url -> builder.addLink(link, mStart, mEnd)
                        is LinkAnnotation.Clickable -> builder.addLink(link, mStart, mEnd)
                    }
                }
            }
        }

        // Neutralize negative base tracking on CJK runs in transformed coordinates.
        var r = 0
        while (r < cjkRunCount) {
            val mStart = mapSpanStart(finalInsertions, cjkRuns[r])
            val mEnd = mapSpanEnd(finalInsertions, cjkRuns[r + 1])
            if (mEnd > mStart) builder.addStyle(ZERO_TRACKING_STYLE, mStart, mEnd)
            r += 2
        }

        val mapping = if (finalInsertions.isEmpty()) {
            OffsetMapping.Identity
        } else {
            BoundaryOffsetMapping(origLen = len, transLen = transLen, insertions = finalInsertions)
        }
        return GlasmioTypesetResult(builder.toAnnotatedString(), mapping)
    }

    private fun mapOffsetLessThan(insertions: IntArray, offset: Int): Int =
        if (insertions.isEmpty()) offset else offset + countLessThan(insertions, offset)

    private fun mapSpanStart(insertions: IntArray, start: Int): Int =
        if (insertions.isEmpty()) start else start + countLessOrEqual(insertions, start)

    private fun mapSpanEnd(insertions: IntArray, end: Int): Int =
        if (insertions.isEmpty()) end else end + countLessThan(insertions, end)

    private fun countLessThan(sorted: IntArray, target: Int): Int {
        var lo = 0
        var hi = sorted.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (sorted[mid] < target) lo = mid + 1 else hi = mid
        }
        return lo
    }

    private fun countLessOrEqual(sorted: IntArray, target: Int): Int {
        var lo = 0
        var hi = sorted.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (sorted[mid] <= target) lo = mid + 1 else hi = mid
        }
        return lo
    }

    private fun countTransformedLessThan(sorted: IntArray, target: Int): Int {
        var lo = 0
        var hi = sorted.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (sorted[mid] + mid < target) lo = mid + 1 else hi = mid
        }
        return lo
    }

    private class BoundaryOffsetMapping(
        private val origLen: Int,
        private val transLen: Int,
        private val insertions: IntArray,
    ) : OffsetMapping {
        override fun originalToTransformed(offset: Int): Int {
            val o = offset.coerceIn(0, origLen)
            return o + countLessThan(insertions, o)
        }

        override fun transformedToOriginal(offset: Int): Int {
            val t = offset.coerceIn(0, transLen)
            return t - countTransformedLessThan(insertions, t)
        }
    }

    private fun shouldSpaceBoundary(
        leftClass: Int,
        rightClass: Int,
        spaceBetweenCjkAndEmoji: Boolean,
    ): Boolean = when (leftClass) {
        CLASS_CJK -> rightClass == CLASS_LATIN ||
            rightClass == CLASS_HW_OPEN ||
            rightClass == CLASS_CURRENCY_PREFIX ||
            (spaceBetweenCjkAndEmoji && rightClass == CLASS_EMOJI)
        CLASS_LATIN, CLASS_HW_CLOSE, CLASS_UNIT_SUFFIX -> rightClass == CLASS_CJK
        CLASS_EMOJI -> spaceBetweenCjkAndEmoji && rightClass == CLASS_CJK
        else -> false
    }

    private fun hasNegativeTracking(style: TextStyle): Boolean {
        val tracking = style.letterSpacing
        return !tracking.isUnspecified && (tracking.isSp || tracking.isEm) && tracking.value < 0f
    }

    private fun containsCjk(text: String): Boolean {
        var i = 0
        val len = text.length
        while (i < len) {
            val cp = Character.codePointAt(text, i)
            if (isCjkCodePoint(cp)) return true
            i += Character.charCount(cp)
        }
        return false
    }

    private fun nextClusterEnd(text: String, start: Int): Int {
        val len = text.length
        if (start >= len) return len
        val firstCp = Character.codePointAt(text, start)
        var i = start + Character.charCount(firstCp)

        // Regional indicator flag pair (e.g., 🇯🇵).
        if (isRegionalIndicator(firstCp) && i < len) {
            val secondCp = Character.codePointAt(text, i)
            if (isRegionalIndicator(secondCp)) {
                return i + Character.charCount(secondCp)
            }
        }

        // Keycap sequence: [0-9#*] + optional VS16 + U+20E3.
        if (isKeycapBase(firstCp)) {
            var probe = i
            if (probe < len && text[probe] == '\uFE0F') probe++
            if (probe < len && text[probe] == '\u20E3') return probe + 1
        }

        // Consume trailing variation selectors, skin-tone modifiers, and combining marks.
        i = consumeClusterModifiers(text, i)

        // Consume ZWJ emoji chains (e.g., 👨‍👩‍👧‍👦).
        while (i < len && text[i] == '\u200D') {
            val afterZwj = i + 1
            if (afterZwj >= len) break
            val nextCp = Character.codePointAt(text, afterZwj)
            i = consumeClusterModifiers(text, afterZwj + Character.charCount(nextCp))
        }
        return i
    }

    private fun consumeClusterModifiers(text: String, index: Int): Int {
        var i = index
        val len = text.length
        while (i < len) {
            val cp = Character.codePointAt(text, i)
            val charCount = Character.charCount(cp)
            if (cp == 0xFE0F || cp == 0xFE0E || isSkinToneModifier(cp) || isCombiningMark(cp)) {
                i += charCount
            } else {
                break
            }
        }
        return i
    }

    private fun classifyCluster(text: String, start: Int, end: Int): Int {
        val firstCp = Character.codePointAt(text, start)
        if (end > start + Character.charCount(firstCp)) {
            var i = start + Character.charCount(firstCp)
            while (i < end) {
                val cp = Character.codePointAt(text, i)
                if (cp == 0xFE0F || cp == 0x20E3 || cp == 0x200D || isSkinToneModifier(cp)) {
                    return CLASS_EMOJI
                }
                i += Character.charCount(cp)
            }
            if (isRegionalIndicator(firstCp)) return CLASS_EMOJI
        }
        return classifyCodePoint(firstCp)
    }

    private fun classifyCodePoint(cp: Int): Int = when {
        isCjkCodePoint(cp) -> CLASS_CJK
        isLatinOrDigit(cp) -> CLASS_LATIN
        isSpaceCodePoint(cp) -> CLASS_SPACE
        isFullwidthOpen(cp) -> CLASS_FW_OPEN
        isFullwidthClose(cp) -> CLASS_FW_CLOSE
        isFullwidthMid(cp) -> CLASS_FW_MID
        cp == '('.code || cp == '['.code || cp == '{'.code -> CLASS_HW_OPEN
        cp == ')'.code || cp == ']'.code || cp == '}'.code -> CLASS_HW_CLOSE
        isUnitSuffix(cp) -> CLASS_UNIT_SUFFIX
        isCurrencyPrefix(cp) -> CLASS_CURRENCY_PREFIX
        isEmojiCodePoint(cp) -> CLASS_EMOJI
        isRtlCodePoint(cp) -> CLASS_RTL
        else -> CLASS_OTHER
    }

    private fun isCjkCodePoint(cp: Int): Boolean =
        cp in 0x4E00..0x9FFF ||
            cp in 0x3400..0x4DBF ||
            cp in 0xF900..0xFAFF ||
            cp in 0x20000..0x323AF ||
            cp in 0x3040..0x30FF ||
            cp in 0x31F0..0x31FF ||
            cp in 0x3100..0x312F ||
            cp in 0xAC00..0xD7AF ||
            cp in 0x1100..0x11FF ||
            cp in 0x3130..0x318F

    private fun isLatinOrDigit(cp: Int): Boolean =
        cp in 'a'.code..'z'.code ||
            cp in 'A'.code..'Z'.code ||
            cp in '0'.code..'9'.code ||
            cp in 0x00C0..0x024F

    private fun isSpaceCodePoint(cp: Int): Boolean =
        cp == ' '.code ||
            cp == '\t'.code ||
            cp == '\n'.code ||
            cp == '\r'.code ||
            cp == 0x00A0 ||
            cp in 0x2000..0x200A ||
            cp == 0x202F ||
            cp == 0x205F ||
            cp == 0x3000 ||
            Character.isWhitespace(cp)

    private fun isFullwidthOpen(cp: Int): Boolean = when (cp) {
        '（'.code, '【'.code, '《'.code, '「'.code, '『'.code,
        '“'.code, '‘'.code, '〈'.code, '〔'.code,
        -> true
        else -> false
    }

    private fun isFullwidthClose(cp: Int): Boolean = when (cp) {
        '）'.code, '】'.code, '》'.code, '」'.code, '』'.code,
        '”'.code, '’'.code, '〉'.code, '〕'.code,
        '、'.code, '。'.code, '，'.code, '．'.code,
        '；'.code, '：'.code, '！'.code, '？'.code, '～'.code,
        -> true
        else -> false
    }

    private fun isFullwidthMid(cp: Int): Boolean = when (cp) {
        '・'.code, '·'.code, '—'.code, '…'.code, '／'.code -> true
        else -> false
    }

    private fun isUnitSuffix(cp: Int): Boolean = when (cp) {
        '%'.code, '‰'.code, '°'.code, '℃'.code, '℉'.code -> true
        else -> false
    }

    private fun isCurrencyPrefix(cp: Int): Boolean = when (cp) {
        '$'.code, '¥'.code, '€'.code, '£'.code, '¢'.code -> true
        else -> false
    }

    private fun isEmojiCodePoint(cp: Int): Boolean =
        cp in 0x1F000..0x1FAFF ||
            cp in 0x2600..0x27BF ||
            cp in 0x2194..0x2199 ||
            cp in 0x21A9..0x21AA ||
            cp in 0x23E9..0x23F3 ||
            cp in 0x23F8..0x23FA ||
            cp in 0x25AA..0x25AB ||
            cp in 0x25FB..0x25FE ||
            cp in 0x2934..0x2935 ||
            cp in 0x2B05..0x2B07 ||
            cp in 0x2B1B..0x2B1C ||
            cp == 0x203C || cp == 0x2049 || cp == 0x2122 || cp == 0x2139 ||
            cp == 0x231A || cp == 0x231B || cp == 0x2328 || cp == 0x23CF ||
            cp == 0x24C2 || cp == 0x25B6 || cp == 0x25C0 ||
            cp == 0x2B50 || cp == 0x2B55 || cp == 0x3030 || cp == 0x303D ||
            cp == 0x3297 || cp == 0x3299

    private fun isRtlCodePoint(cp: Int): Boolean =
        cp in 0x0590..0x05FF ||
            cp in 0x0600..0x06FF ||
            cp in 0x0750..0x077F ||
            cp in 0x08A0..0x08FF ||
            cp in 0xFB50..0xFDFF ||
            cp in 0xFE70..0xFEFF

    private fun isRegionalIndicator(cp: Int): Boolean = cp in 0x1F1E6..0x1F1FF

    private fun isSkinToneModifier(cp: Int): Boolean = cp in 0x1F3FB..0x1F3FF

    private fun isKeycapBase(cp: Int): Boolean = cp in '0'.code..'9'.code || cp == '#'.code || cp == '*'.code

    private fun isCombiningMark(cp: Int): Boolean = when (Character.getType(cp).toByte()) {
        Character.NON_SPACING_MARK,
        Character.ENCLOSING_MARK,
        Character.COMBINING_SPACING_MARK,
        -> true
        else -> false
    }

    private fun collectExplicitTrackingRanges(source: AnnotatedString): IntArray {
        val spans = source.spanStyles
        if (spans.isEmpty()) return EMPTY_RANGES
        var out: IntArray? = null
        var count = 0
        for (i in spans.indices) {
            val range = spans[i]
            if (!range.item.letterSpacing.isUnspecified && range.end > range.start) {
                val arr = out ?: IntArray(minOf(spans.size * 2, 16)).also { out = it }
                out = appendRange(arr, count, range.start, range.end)
                count += 2
            }
        }
        val finalArr = out ?: return EMPTY_RANGES
        return if (count == finalArr.size) finalArr else finalArr.copyOf(count)
    }

    private fun collectExemptRanges(text: String, source: AnnotatedString?): IntArray {
        var out = EMPTY_RANGES
        var count = 0
        fun add(start: Int, end: Int) {
            if (end <= start) return
            if (out === EMPTY_RANGES) out = IntArray(8)
            out = appendRange(out, count, start, end)
            count += 2
        }

        if (source != null) {
            val spans = source.spanStyles
            for (i in spans.indices) {
                val range = spans[i]
                if (range.item.fontFamily == FontFamily.Monospace) {
                    add(range.start, range.end)
                }
            }
        }

        val len = text.length
        var i = 0
        while (i < len) {
            // 1. URLs
            val urlLen = matchUrlPrefix(text, i)
            if (urlLen > 0) {
                var end = i + urlLen
                while (end < len && !isTechnicalStopChar(text, end)) {
                    end += Character.charCount(Character.codePointAt(text, end))
                }
                add(i, end)
                i = end
                continue
            }

            // 2. Emails (scan from '@')
            val c = text[i]
            if (c == '@') {
                var localStart = i
                while (localStart > 0 && isEmailLocalChar(text[localStart - 1])) localStart--
                var domainEnd = i + 1
                var hasDot = false
                while (domainEnd < len && isEmailDomainChar(text[domainEnd])) {
                    if (text[domainEnd] == '.') hasDot = true
                    domainEnd++
                }
                if (localStart < i && hasDot && domainEnd > i + 2 && text[domainEnd - 1] != '.') {
                    add(localStart, domainEnd)
                    i = domainEnd
                    continue
                }
            }

            // 3. Unix file paths (/seg/seg)
            if (c == '/' && (i == 0 || text[i - 1] != ':') && i + 2 < len && isPathStartAllowed(text, i)) {
                var end = i + 1
                var slashCount = 0
                while (end < len && !isTechnicalStopChar(text, end)) {
                    val cp = Character.codePointAt(text, end)
                    if (cp == '/'.code) slashCount++
                    end += Character.charCount(cp)
                }
                if (slashCount >= 1 && end > i + 3) {
                    add(i, end)
                    i = end
                    continue
                }
            }
            i++
        }

        return if (count == 0) EMPTY_RANGES else if (count == out.size) out else out.copyOf(count)
    }

    private fun matchUrlPrefix(text: String, index: Int): Int {
        if (text.startsWith("https://", index, ignoreCase = true)) return 8
        if (text.startsWith("http://", index, ignoreCase = true)) return 7
        if (text.startsWith("ftp://", index, ignoreCase = true)) return 6
        if (text.startsWith("mailto:", index, ignoreCase = true)) return 7
        if (text.startsWith("file://", index, ignoreCase = true)) return 7
        if (text.startsWith("www.", index, ignoreCase = true) &&
            (index == 0 || !isLatinOrDigit(Character.codePointBefore(text, index)))
        ) {
            return 4
        }
        return 0
    }

    private fun isPathStartAllowed(text: String, index: Int): Boolean {
        if (index == 0) return true
        val prevCp = Character.codePointBefore(text, index)
        return isSpaceCodePoint(prevCp) ||
            isCjkCodePoint(prevCp) ||
            isFullwidthOpen(prevCp) ||
            isFullwidthClose(prevCp) ||
            prevCp == '('.code || prevCp == '['.code || prevCp == '{'.code ||
            prevCp == ':'.code || prevCp == '='.code || prevCp == '"'.code || prevCp == '\''.code
    }

    private fun isTechnicalStopChar(text: String, index: Int): Boolean {
        val cp = Character.codePointAt(text, index)
        return isCjkCodePoint(cp) ||
            isSpaceCodePoint(cp) ||
            isFullwidthOpen(cp) ||
            isFullwidthClose(cp) ||
            cp == ')'.code || cp == ']'.code || cp == '}'.code ||
            cp == '<'.code || cp == '>'.code || cp == '"'.code || cp == '\''.code
    }

    private fun isEmailLocalChar(c: Char): Boolean =
        c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' ||
            c == '.' || c == '_' || c == '%' || c == '+' || c == '-'

    private fun isEmailDomainChar(c: Char): Boolean =
        c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '.' || c == '-'

    private fun appendRange(target: IntArray, count: Int, start: Int, end: Int): IntArray {
        val arr = if (count + 2 <= target.size) target else target.copyOf(target.size * 2)
        arr[count] = start
        arr[count + 1] = end
        return arr
    }

    private fun coversRange(ranges: IntArray, start: Int, end: Int): Boolean {
        var i = 0
        while (i < ranges.size) {
            if (ranges[i] < end && ranges[i + 1] > start) return true
            i += 2
        }
        return false
    }

    private fun isInsideSingleRange(ranges: IntArray, leftStart: Int, rightEnd: Int): Boolean {
        var i = 0
        while (i < ranges.size) {
            if (leftStart >= ranges[i] && rightEnd <= ranges[i + 1]) return true
            i += 2
        }
        return false
    }

    private fun startsExemptRange(ranges: IntArray, start: Int): Boolean {
        var i = 0
        while (i < ranges.size) {
            if (ranges[i] == start) return true
            i += 2
        }
        return false
    }

    private fun mergeFontFeatures(
        existing: String?,
        addChws: Boolean,
        addTnum: Boolean,
    ): String? {
        if (!addChws && !addTnum) return existing
        val needsChws = addChws && !hasFontFeature(existing, "chws")
        val needsTnum = addTnum && !hasFontFeature(existing, "tnum")
        if (!needsChws && !needsTnum) return existing
        val sb = StringBuilder()
        if (!existing.isNullOrBlank()) sb.append(existing.trim())
        if (needsChws) {
            if (sb.isNotEmpty()) sb.append(", ")
            sb.append("chws")
        }
        if (needsTnum) {
            if (sb.isNotEmpty()) sb.append(", ")
            sb.append("tnum")
        }
        return sb.toString()
    }

    private fun hasFontFeature(settings: String?, tag: String): Boolean {
        if (settings.isNullOrBlank()) return false
        var i = 0
        val len = settings.length
        while (i < len) {
            while (i < len && (settings[i] == ' ' || settings[i] == ',' || settings[i] == '\t')) i++
            if (i >= len) break
            val start = i
            while (i < len && settings[i] != ',' && settings[i] != ' ' && settings[i] != '=' && settings[i] != '\t') i++
            val name = settings.substring(start, i).trim('\'', '"')
            if (name.equals(tag, ignoreCase = true)) return true
            while (i < len && settings[i] != ',') i++
        }
        return false
    }

    private val EMPTY_RANGES = IntArray(0)
    private val EMPTY_FLAGS = BooleanArray(0)
    private val ZERO_TRACKING_STYLE = SpanStyle(letterSpacing = 0.sp)
}

/**
 * [VisualTransformation] applying [GlasmioTypesetter.typeset] for editable text fields.
 * Uses virtual scaled spaces paired with an exact [OffsetMapping] so selection handles,
 * loupe, IME, and clipboard stay bound to the raw unspaced text.
 */
@Immutable
data class GlasmioTypesettingVisualTransformation(
    val policy: GlasmioTypesettingPolicy,
    val baseStyle: TextStyle = TextStyle.Default,
    val compositionRange: TextRange? = null,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val result = GlasmioTypesetter.typeset(text, baseStyle, policy, compositionRange)
        return TransformedText(result.text, result.offsetMapping)
    }
}

/** Remembers the typeset [AnnotatedString] for [text] under [style] and [policy]. */
@Composable
fun rememberTypesetText(
    text: String,
    style: TextStyle,
    policy: GlasmioTypesettingPolicy = LocalGlasmioTypesettingPolicy.current,
): AnnotatedString = remember(text, style.letterSpacing, policy) {
    GlasmioTypesetter.apply(text, style, policy)
}

/** Remembers the typeset [AnnotatedString] for an existing annotated [text] under [style] and [policy]. */
@Composable
fun rememberTypesetText(
    text: AnnotatedString,
    style: TextStyle,
    policy: GlasmioTypesettingPolicy = LocalGlasmioTypesettingPolicy.current,
): AnnotatedString = remember(text, style.letterSpacing, policy) {
    GlasmioTypesetter.apply(text, style, policy)
}
