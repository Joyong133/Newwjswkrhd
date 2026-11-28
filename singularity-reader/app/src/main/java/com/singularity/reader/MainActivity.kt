package com.singularity.reader

import android.os.Bundle
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import com.singularity.reader.ui.DetailScreen
import com.singularity.reader.ui.ListScreen
import com.singularity.reader.ui.MainViewModel
import com.singularity.reader.ui.ReaderTheme

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            ReaderTheme {
                val challenge by vm.fetcher.challengeVisible.collectAsState()
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    // 아카라이브용 WebView: 평소엔 앱 화면 뒤에 숨어 HTML 만 받아 오고,
                    // Cloudflare 보안 확인이 필요할 때만 맨 앞으로 나와 사용자가 확인을 마칠 수 있게 한다.
                    Column(
                        Modifier.fillMaxSize().zIndex(if (challenge) 2f else 0f)
                            .background(MaterialTheme.colorScheme.background).systemBarsPadding()
                    ) {
                        if (challenge) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Shield, null, tint = MaterialTheme.colorScheme.secondary)
                                Spacer(Modifier.width(8.dp))
                                Text("아카라이브 보안 확인을 완료해 주세요", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                IconButton(onClick = vm.fetcher::cancelChallenge) { Icon(Icons.Rounded.Close, "닫기") }
                            }
                        }
                        AndroidView(
                            factory = {
                                (vm.fetcher.webView.parent as? ViewGroup)?.removeView(vm.fetcher.webView)
                                vm.fetcher.webView
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Box(Modifier.fillMaxSize().zIndex(1f).background(MaterialTheme.colorScheme.background)) {
                        val detail = vm.detail
                        BackHandler(enabled = detail != null) { vm.closeDetail() }
                        AnimatedContent(
                            targetState = detail,
                            contentKey = { it?.post?.let { p -> p.source.name + p.id } },
                            transitionSpec = {
                                if (targetState != null) (slideInHorizontally { it / 3 } + fadeIn()) togetherWith fadeOut()
                                else fadeIn() togetherWith (slideOutHorizontally { it / 3 } + fadeOut())
                            },
                            label = "nav",
                        ) { d ->
                            if (d == null) ListScreen(vm) else DetailScreen(vm, vm.detail ?: d)
                        }
                    }
                }
            }
        }
    }
}
