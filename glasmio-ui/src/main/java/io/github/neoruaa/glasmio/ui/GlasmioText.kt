package io.github.neoruaa.glasmio.ui

import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text as semanticsText
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import io.github.neoruaa.glasmio.core.GlasmioTypesetter
import io.github.neoruaa.glasmio.core.GlasmioTypesettingPolicy
import io.github.neoruaa.glasmio.core.LocalGlasmioTypesettingPolicy
import io.github.neoruaa.glasmio.core.rememberTypesetText

/**
 * Text component applying Glasmio's Phase 1 non-destructive CJK-Latin typesetting engine.
 *
 * Uses virtual scaled spaces for visual rhythm while exposing the raw unspaced text via Compose
 * semantics so TalkBack and UI tests always see the original string. When [policy] is
 * [GlasmioTypesettingPolicy.Disabled] (the default on `GlasmioTheme`), output matches [Text].
 */
@Composable
fun GlasmioText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    style: TextStyle = LocalTextStyle.current,
    policy: GlasmioTypesettingPolicy = LocalGlasmioTypesettingPolicy.current,
    isHeading: Boolean = false,
) {
    val mergedStyle = LocalTextStyle.current.merge(style).let { base ->
        if (fontSize.isSpecified || letterSpacing.isSpecified) {
            base.copy(
                fontSize = if (fontSize.isSpecified) fontSize else base.fontSize,
                letterSpacing = if (letterSpacing.isSpecified) letterSpacing else base.letterSpacing,
            )
        } else {
            base
        }
    }
    val resolvedStyle = remember(mergedStyle, policy, isHeading) {
        GlasmioTypesetter.resolveTextStyle(mergedStyle, policy, isHeading = isHeading)
    }
    val renderedText = rememberTypesetText(text, resolvedStyle, policy)
    val semanticsModifier = if (renderedText.text != text) {
        val rawAnnotated = remember(text) { AnnotatedString(text) }
        modifier.semantics { semanticsText = rawAnnotated }
    } else {
        modifier
    }
    Text(
        text = renderedText,
        modifier = semanticsModifier,
        color = color,
        fontSize = fontSize,
        fontStyle = fontStyle,
        fontWeight = fontWeight,
        fontFamily = fontFamily,
        letterSpacing = letterSpacing,
        textDecoration = textDecoration,
        textAlign = textAlign,
        lineHeight = lineHeight,
        overflow = overflow,
        softWrap = softWrap,
        maxLines = maxLines,
        minLines = minLines,
        onTextLayout = onTextLayout ?: {},
        style = resolvedStyle,
    )
}

/**
 * Annotated overload of [GlasmioText], preserving existing spans, links, explicit tracking,
 * and raw accessibility semantics.
 */
@Composable
fun GlasmioText(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    inlineContent: Map<String, InlineTextContent> = emptyMap(),
    onTextLayout: (TextLayoutResult) -> Unit = {},
    style: TextStyle = LocalTextStyle.current,
    policy: GlasmioTypesettingPolicy = LocalGlasmioTypesettingPolicy.current,
    isHeading: Boolean = false,
) {
    val mergedStyle = LocalTextStyle.current.merge(style).let { base ->
        if (fontSize.isSpecified || letterSpacing.isSpecified) {
            base.copy(
                fontSize = if (fontSize.isSpecified) fontSize else base.fontSize,
                letterSpacing = if (letterSpacing.isSpecified) letterSpacing else base.letterSpacing,
            )
        } else {
            base
        }
    }
    val resolvedStyle = remember(mergedStyle, policy, isHeading) {
        GlasmioTypesetter.resolveTextStyle(mergedStyle, policy, isHeading = isHeading)
    }
    val renderedText = rememberTypesetText(text, resolvedStyle, policy)
    val semanticsModifier = if (renderedText.text != text.text) {
        modifier.semantics { semanticsText = text }
    } else {
        modifier
    }
    Text(
        text = renderedText,
        modifier = semanticsModifier,
        color = color,
        fontSize = fontSize,
        fontStyle = fontStyle,
        fontWeight = fontWeight,
        fontFamily = fontFamily,
        letterSpacing = letterSpacing,
        textDecoration = textDecoration,
        textAlign = textAlign,
        lineHeight = lineHeight,
        overflow = overflow,
        softWrap = softWrap,
        maxLines = maxLines,
        minLines = minLines,
        inlineContent = inlineContent,
        onTextLayout = onTextLayout,
        style = resolvedStyle,
    )
}
