package com.singularity.reader.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.RemoveRedEye
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.singularity.reader.data.PostSummary
import com.singularity.reader.data.Source

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListScreen(vm: MainViewModel) {
    val tab = vm.tab
    val feed = vm.feeds[tab]!!
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Header(tab, onTab = vm::selectTab)
        if (tab == Source.ARCA) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !vm.arcaBest, onClick = { vm.toggleArcaBest(false) }, label = { Text("전체글") })
                FilterChip(selected = vm.arcaBest, onClick = { vm.toggleArcaBest(true) }, label = { Text("개념글") })
            }
        }
        // 탭마다 스크롤 위치를 따로 기억한다
        val listState = key(tab) { rememberLazyListState() }
        val nearEnd by remember(listState) {
            derivedStateOf {
                val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                last >= listState.layoutInfo.totalItemsCount - 5
            }
        }
        LaunchedEffect(nearEnd, tab, feed.items.size) {
            if (nearEnd && feed.items.isNotEmpty() && feed.error == null) vm.loadMore(tab)
        }
        PullToRefreshBox(
            isRefreshing = feed.refreshing,
            onRefresh = { vm.refresh(tab) },
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(feed.items, key = { it.source.name + it.id }) { p ->
                    PostCard(p, read = vm.isRead(p), onClick = { vm.open(p) })
                }
                item(key = "footer") {
                    Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                        when {
                            feed.loading && !feed.refreshing -> CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
                            feed.error != null -> ErrorBox(feed.error) {
                                if (feed.items.isEmpty()) vm.refresh(tab) else vm.loadMore(tab)
                            }
                            feed.endReached -> Text("마지막 글이에요", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(tab: Source, onTab: (Source) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(cs.primary.copy(alpha = 0.18f), Color.Transparent)))
            .statusBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (tab == Source.DC) Icons.Rounded.AutoAwesome else Icons.AutoMirrored.Rounded.TrendingUp,
                null, tint = if (tab == Source.DC) cs.primary else cs.secondary, modifier = Modifier.size(26.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(tab.label, style = MaterialTheme.typography.titleLarge, color = cs.onBackground)
        }
        Spacer(Modifier.height(12.dp))
        // 직접 만든 알약 모양 탭 전환기
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(50))
                .background(cs.surfaceVariant)
                .padding(4.dp)
        ) {
            Source.entries.forEach { s ->
                val selected = s == tab
                val bg by animateColorAsState(if (selected) cs.primary else Color.Transparent, label = "tab")
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50))
                        .background(bg)
                        .clickable { onTab(s) }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        s.shortLabel,
                        color = if (selected) cs.onPrimary else cs.onSurfaceVariant,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 14.sp,
                    )
                }
            }
        }
    }
}

@Composable
fun CategoryChip(text: String) {
    if (text.isBlank()) return
    val cs = MaterialTheme.colorScheme
    Text(
        text,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        color = cs.primary,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(cs.primary.copy(alpha = 0.12f))
            .padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

@Composable
private fun PostCard(p: PostSummary, read: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(cs.surface)
            .border(1.dp, cs.outline.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CategoryChip(p.category)
            if (p.category.isNotBlank()) Spacer(Modifier.width(8.dp))
            if (p.hasImage) Icon(Icons.Outlined.Image, null, Modifier.size(15.dp), tint = cs.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            Text(p.time, fontSize = 12.sp, color = cs.onSurfaceVariant)
        }
        Spacer(Modifier.height(7.dp))
        Text(
            p.title,
            style = MaterialTheme.typography.titleMedium,
            color = if (read) cs.onSurface.copy(alpha = 0.5f) else cs.onSurface,
            maxLines = 3, overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(9.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(cs.secondary))
            Spacer(Modifier.width(6.dp))
            Text(
                p.author, fontSize = 12.sp, color = cs.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            Stat(Icons.Outlined.RemoveRedEye, p.views, cs.onSurfaceVariant)
            Stat(Icons.Outlined.ThumbUp, p.likes, cs.tertiary)
            Stat(Icons.Outlined.ChatBubbleOutline, p.comments, cs.primary)
        }
    }
}

@Composable
fun Stat(icon: ImageVector, value: String, tint: Color) {
    if (value.isBlank()) return
    Spacer(Modifier.width(10.dp))
    Icon(icon, null, Modifier.size(14.dp), tint = tint)
    Spacer(Modifier.width(3.dp))
    Text(value, fontSize = 12.sp, color = tint, fontWeight = FontWeight.Medium)
}

@Composable
fun ErrorBox(msg: String, onRetry: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(msg, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        FilledTonalButton(onClick = onRetry) { Text("다시 시도") }
    }
}
