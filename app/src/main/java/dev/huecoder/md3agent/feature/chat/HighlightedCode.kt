package dev.huecoder.md3agent.feature.chat

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mikepenz.markdown.compose.LocalMarkdownColors
import com.mikepenz.markdown.compose.LocalMarkdownDimens
import com.mikepenz.markdown.compose.LocalMarkdownPadding
import com.mikepenz.markdown.compose.components.MarkdownComponentModel
import com.mikepenz.markdown.compose.elements.MarkdownCodeBackground
import com.mikepenz.markdown.compose.elements.MarkdownCodeBlock
import com.mikepenz.markdown.compose.elements.MarkdownCodeFence
import com.mikepenz.markdown.compose.elements.material.MarkdownBasicText
import dev.snipme.highlights.Highlights
import dev.snipme.highlights.model.BoldHighlight
import dev.snipme.highlights.model.ColorHighlight
import dev.snipme.highlights.model.SyntaxLanguage
import dev.snipme.highlights.model.SyntaxThemes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun HighlightedCodeFence(model: MarkdownComponentModel) {
    MarkdownCodeFence(model.content, model.node, model.typography.code) { code, language, style -> HighlightedCode(code, language, style) }
}

@Composable
internal fun HighlightedCodeBlock(model: MarkdownComponentModel) {
    MarkdownCodeBlock(model.content, model.node, model.typography.code) { code, language, style -> HighlightedCode(code, language, style) }
}

@Composable
private fun HighlightedCode(code: String, language: String?, style: TextStyle) {
    val dark = isSystemInDarkTheme()
    val highlighted by produceState(AnnotatedString(code), code, language, dark) {
        value = withContext(Dispatchers.Default) { highlightCode(code, language, dark) }
    }
    MarkdownCodeBackground(
        color = LocalMarkdownColors.current.codeBackground,
        shape = RoundedCornerShape(LocalMarkdownDimens.current.codeBackgroundCornerSize),
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        showHeader = false,
        language = language,
        code = code,
    ) {
        MarkdownBasicText(
            text = highlighted,
            style = style,
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(LocalMarkdownPadding.current.codeBlock),
        )
    }
}

internal fun highlightCode(code: String, language: String?, dark: Boolean): AnnotatedString = try {
    val builder = Highlights.Builder().theme(SyntaxThemes.default(darkMode = dark)).code(code)
    language?.let { SyntaxLanguage.getByName(it) }?.let { builder.language(it) }
    val highlights = builder.build().getHighlights()
    buildAnnotatedString {
        append(code)
        highlights.forEach { highlight ->
            val start = highlight.location.start
            val end = highlight.location.end
            if (start < 0 || end > code.length || start >= end) return@forEach
            val span = when (highlight) {
                is ColorHighlight -> SpanStyle(color = Color(highlight.rgb).copy(alpha = 1f))
                is BoldHighlight -> SpanStyle(fontWeight = FontWeight.Bold)
            }
            addStyle(span, start, end)
        }
    }
} catch (_: RuntimeException) {
    AnnotatedString(code)
}
