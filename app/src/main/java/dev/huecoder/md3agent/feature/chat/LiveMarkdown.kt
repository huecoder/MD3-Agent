package dev.huecoder.md3agent.feature.chat

import com.mikepenz.markdown.model.State
import com.mikepenz.markdown.model.parseMarkdown
import dev.huecoder.md3agent.ui.markdown.ReferenceLinks
import dev.huecoder.md3agent.ui.math.MathExtractor
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.CompositeASTNode
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.MarkdownParser

class MarkdownSegment(val start: Int, val state: State, val isSettled: Boolean) {
    val isPlain: Boolean by lazy {
        val content = (state as? State.Success)?.content
        content != null && !MathExtractor.slotPattern.containsMatchIn(content) && ReferenceLinks.findAll(content).isEmpty()
    }
}

class LiveMarkdown {
    private val flavour = GFMFlavourDescriptor()
    private val parser = MarkdownParser(flavour)
    private val settled = mutableListOf<MarkdownSegment>()
    private var settledText = ""
    private var tail: MarkdownSegment? = null
    private var tailText = ""
    private var hasDefinitions = false

    fun update(text: String, settleBefore: Int): List<MarkdownSegment> {
        if (!text.startsWith(settledText)) reset()
        var live = parseTail(text)
        if (!hasDefinitions && live.node?.hasDefinition() == true) {
            reset()
            hasDefinitions = true
            live = parseTail(text)
        }
        if (!hasDefinitions && settle(live, settleBefore)) live = parseTail(text)
        return settled + live
    }

    private fun reset() {
        settled.clear()
        settledText = ""
        tail = null
        hasDefinitions = false
    }

    private fun parseTail(text: String): MarkdownSegment {
        val start = settledText.length
        val rest = text.substring(start)
        tail?.takeIf { it.start == start && tailText == rest }?.let { return it }
        tailText = rest
        return MarkdownSegment(start, parseMarkdown(rest, flavour = flavour, parser = parser), isSettled = false).also { tail = it }
    }

    private fun settle(live: MarkdownSegment, settleBefore: Int): Boolean {
        val parsed = live.state as? State.Success ?: return false
        val content = parsed.content
        val blocks = parsed.node.children
        val next = blocks.indexOfLast { block ->
            val at = block.startOffset
            block.type != MarkdownTokenTypes.EOL && block.type != MarkdownTokenTypes.WHITE_SPACE &&
                at >= MIN_SEGMENT_CHARS && live.start + at <= settleBefore &&
                content[at - 1] == '\n' && content.indexOf('\n', at) >= 0
        }
        if (next <= 0) return false
        val finished = content.substring(0, blocks[next].startOffset)
        settled += MarkdownSegment(live.start, parsed.copy(node = CompositeASTNode(parsed.node.type, blocks.subList(0, next).toList()), content = finished), isSettled = true)
        settledText += finished
        return true
    }

    private val MarkdownSegment.node: ASTNode? get() = (state as? State.Success)?.node

    private fun ASTNode.hasDefinition(): Boolean = type == MarkdownElementTypes.LINK_DEFINITION || children.any { it.hasDefinition() }

    private companion object {
        const val MIN_SEGMENT_CHARS = 400
    }
}
