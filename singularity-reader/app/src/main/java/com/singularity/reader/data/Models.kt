package com.singularity.reader.data

enum class Source(val label: String, val shortLabel: String) {
    DC("특이점이 온다 · 개념글", "특갤 개념글"),
    ARCA("나무위키 실검 채널", "나무 실검"),
}

data class PostSummary(
    val source: Source,
    val id: String,
    val url: String,
    val title: String,
    val category: String = "",
    val author: String = "",
    val time: String = "",
    val views: String = "",
    val likes: String = "",
    val comments: String = "",
    val hasImage: Boolean = false,
)

sealed interface Block {
    data class Text(val text: String) : Block
    data class Image(val url: String) : Block
    data class Video(val url: String) : Block
    data class Embed(val url: String) : Block
}

data class Comment(
    val author: String,
    val text: String,
    val date: String,
    val isReply: Boolean,
    val images: List<String> = emptyList(),
)

data class PostDetail(
    val url: String,
    val title: String,
    val category: String,
    val author: String,
    val time: String,
    val views: String,
    val likes: String,
    val blocks: List<Block>,
    val comments: List<Comment>,
    val commentTotal: String = "",
)
