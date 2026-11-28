package com.singularity.reader.data

import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/** 게시글 본문 DOM 을 텍스트/이미지/영상 블록 목록으로 바꾼다. */
object HtmlBody {
    private val blockTags = setOf(
        "p", "div", "li", "ul", "ol", "h1", "h2", "h3", "h4", "h5", "h6",
        "blockquote", "table", "tr", "section", "article", "figure", "pre", "hr",
    )

    fun isPlaceholder(url: String): Boolean =
        url.isBlank() || url.startsWith("data:") || url.contains("loading", ignoreCase = true) ||
            url.contains("/dc/m/img/") && !url.contains("dccon")

    fun absolute(url: String, base: String): String = when {
        url.startsWith("//") -> "https:$url"
        url.startsWith("/") -> base.trimEnd('/') + url
        else -> url
    }

    /** img 태그에서 실제 이미지 주소를 고른다 (지연 로딩 속성 우선). */
    fun imageUrl(img: Element, base: String): String? {
        val candidates = listOf("data-gif", "data-original", "data-src", "src")
        for (attr in candidates) {
            val v = img.attr(attr).trim()
            if (v.isNotEmpty() && !isPlaceholder(v)) return absolute(v, base)
        }
        return null
    }

    fun parse(root: Element?, base: String): List<Block> {
        if (root == null) return emptyList()
        val out = mutableListOf<Block>()
        val sb = StringBuilder()

        fun flush() {
            val t = sb.toString()
                .replace(' ', ' ')
                .replace(Regex("[ \\t]+\\n"), "\n")
                .replace(Regex("\\n{3,}"), "\n\n")
                .trim()
            if (t.isNotEmpty()) out += Block.Text(t)
            sb.clear()
        }

        fun newline() {
            if (sb.isNotEmpty() && sb.last() != '\n') sb.append('\n')
        }

        fun walk(node: Node) {
            when (node) {
                is TextNode -> {
                    val t = node.wholeText.replace(Regex("[\\r\\n\\t]+"), " ")
                    if (t.isNotBlank() || (sb.isNotEmpty() && sb.last() != ' ' && sb.last() != '\n')) {
                        sb.append(if (sb.isEmpty() || sb.last() == '\n') t.trimStart() else t)
                    }
                }
                is Element -> {
                    val tag = node.normalName()
                    when (tag) {
                        "script", "style", "noscript", "template", "button" -> return
                        "br" -> { sb.append('\n'); return }
                        "img" -> {
                            imageUrl(node, base)?.let { flush(); out += Block.Image(it) }
                            return
                        }
                        "video" -> {
                            val src = node.attr("data-src").ifBlank { node.attr("src") }
                                .ifBlank { node.selectFirst("source")?.attr("src").orEmpty() }
                            if (src.isNotBlank()) {
                                flush()
                                // 움짤(mp4 로 변환된 gif)은 포스터가 있으면 같이 보여 준다
                                out += Block.Video(absolute(src, base))
                            }
                            return
                        }
                        "iframe" -> {
                            val src = node.attr("src").ifBlank { node.attr("data-src") }
                            if (src.isNotBlank()) { flush(); out += Block.Embed(absolute(src, base)) }
                            return
                        }
                    }
                    val isBlock = tag in blockTags
                    if (isBlock) newline()
                    node.childNodes().forEach { walk(it) }
                    if (isBlock) newline()
                }
            }
        }

        root.childNodes().forEach { walk(it) }
        flush()
        return out
    }
}
