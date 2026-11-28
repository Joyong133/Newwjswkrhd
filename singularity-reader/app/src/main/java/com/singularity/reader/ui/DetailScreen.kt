package com.singularity.reader.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.RemoveRedEye
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.SubdirectoryArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import com.singularity.reader.data.Block
import com.singularity.reader.data.Comment
import com.singularity.reader.data.PostDetail

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(vm: MainViewModel, state: DetailState) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    var viewer by remember { mutableStateOf<String?>(null) }

    Scaffold(
        containerColor = cs.background,
        topBar = {
            TopAppBar(
                title = { Text(state.post.source.shortLabel, fontSize = 16.sp) },
                navigationIcon = {
                    IconButton(onClick = vm::closeDetail) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "뒤로") }
                },
                actions = {
                    IconButton(onClick = {
                        val i = Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, "${state.post.title}\n${state.post.url}")
                        ctx.startActivity(Intent.createChooser(i, "공유"))
                    }) { Icon(Icons.Outlined.Share, "공유") }
                    IconButton(onClick = { openUrl(ctx, state.post.url) }) { Icon(Icons.Outlined.OpenInBrowser, "브라우저로 열기") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.background),
            )
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            val d = state.detail
            when {
                d != null -> Content(
                    if (d.author.endsWith("..") && state.post.author.isNotBlank()) d.copy(author = state.post.author) else d,
                    onImage = { viewer = it },
                )
                state.error != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    ErrorBox(state.error, vm::loadDetail)
                }
                else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
        }
    }
    viewer?.let { ImageViewer(it) { viewer = null } }
}

private fun openUrl(ctx: android.content.Context, url: String) {
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}

@Composable
private fun Content(d: PostDetail, onImage: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    LazyColumn(contentPadding = PaddingValues(bottom = 40.dp)) {
        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                CategoryChip(d.category)
                if (d.category.isNotBlank()) Spacer(Modifier.height(10.dp))
                Text(d.title, fontSize = 21.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold, color = cs.onBackground)
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(d.author, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = cs.secondary)
                    Spacer(Modifier.width(8.dp))
                    Text(d.time, fontSize = 13.sp, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f))
                    Stat(Icons.Outlined.RemoveRedEye, d.views, cs.onSurfaceVariant)
                    Stat(Icons.Outlined.ThumbUp, d.likes, cs.tertiary)
                }
                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = cs.outline.copy(alpha = 0.6f))
            }
        }
        items(d.blocks.size) { i ->
            when (val b = d.blocks[i]) {
                is Block.Text -> LinkText(b.text, Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
                is Block.Image -> BodyImage(b.url, onImage)
                is Block.Video -> MediaCard("동영상 재생", b.url) { openUrl(ctx, b.url) }
                is Block.Embed -> MediaCard("외부 콘텐츠 열기", b.url) { openUrl(ctx, b.url) }
            }
        }
        if (d.blocks.isEmpty()) item {
            Text("본문이 비어 있어요", Modifier.padding(20.dp), color = cs.onSurfaceVariant)
        }
        item {
            Spacer(Modifier.height(18.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(cs.surfaceVariant.copy(alpha = 0.5f))
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.ChatBubbleOutline, null, Modifier.size(18.dp), tint = cs.primary)
                Spacer(Modifier.width(8.dp))
                Text("댓글 ${d.commentTotal.ifBlank { d.comments.size.toString() }}", fontWeight = FontWeight.Bold, color = cs.onBackground)
            }
        }
        items(d.comments) { c -> CommentRow(c) }
        if (d.comments.isEmpty()) item {
            Text("아직 댓글이 없어요", Modifier.padding(20.dp), color = cs.onSurfaceVariant)
        }
        val total = d.commentTotal.toIntOrNull() ?: 0
        if (total > d.comments.size) item {
            TextButton(onClick = { openUrl(ctx, d.url) }, modifier = Modifier.padding(horizontal = 12.dp)) {
                Text("나머지 댓글은 브라우저에서 보기")
            }
        }
    }
}

private val urlRegex = Regex("https?://[\\w\\-._~:/?#\\[\\]@!$&'()*+,;=%]+")

@Composable
private fun LinkText(text: String, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val annotated = remember(text) {
        buildAnnotatedString {
            var last = 0
            urlRegex.findAll(text).forEach { m ->
                append(text.substring(last, m.range.first))
                withLink(LinkAnnotation.Url(m.value, TextLinkStyles(SpanStyle(color = Color(0xFF5BA8FF), textDecoration = TextDecoration.Underline)))) {
                    append(m.value)
                }
                last = m.range.last + 1
            }
            append(text.substring(last))
        }
    }
    SelectionContainer(modifier) {
        Text(annotated, style = MaterialTheme.typography.bodyLarge, color = cs.onBackground)
    }
}

@Composable
private fun BodyImage(url: String, onClick: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    SubcomposeAsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.FillWidth,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick(url) },
        loading = {
            Box(Modifier.fillMaxWidth().height(220.dp).background(cs.surfaceVariant), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            }
        },
        error = {
            Box(Modifier.fillMaxWidth().height(90.dp).background(cs.surfaceVariant), contentAlignment = Alignment.Center) {
                Text("이미지를 불러오지 못했어요", color = cs.onSurfaceVariant, fontSize = 13.sp)
            }
        },
    )
}

@Composable
private fun MediaCard(label: String, url: String, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(cs.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.PlayCircle, null, Modifier.size(34.dp), tint = cs.primary)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(label, fontWeight = FontWeight.SemiBold, color = cs.onSurface)
            Text(Uri.parse(url).host ?: url, fontSize = 12.sp, color = cs.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun CommentRow(c: Comment) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = if (c.isReply) 30.dp else 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp)
    ) {
        if (c.isReply) {
            Icon(Icons.Rounded.SubdirectoryArrowRight, null, Modifier.size(16.dp), tint = cs.onSurfaceVariant)
            Spacer(Modifier.width(6.dp))
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(c.author, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = cs.secondary)
                Spacer(Modifier.width(8.dp))
                Text(c.date, fontSize = 11.sp, color = cs.onSurfaceVariant)
            }
            if (c.text.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                LinkText(c.text)
            }
            c.images.forEach { url ->
                AsyncImage(
                    model = url, contentDescription = null,
                    modifier = Modifier.padding(top = 4.dp).size(110.dp).clip(RoundedCornerShape(8.dp)),
                    contentScale = ContentScale.Fit,
                )
            }
            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = cs.outline.copy(alpha = 0.35f))
        }
    }
}

@Composable
private fun ImageViewer(url: String, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        var scale by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 6f)
                        offset = if (scale == 1f) androidx.compose.ui.geometry.Offset.Zero else offset + pan
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { onDismiss() },
                        onDoubleTap = { scale = if (scale > 1f) 1f else 2.5f; offset = androidx.compose.ui.geometry.Offset.Zero },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            AsyncImage(
                model = url, contentDescription = null, contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y
                },
            )
        }
    }
}
