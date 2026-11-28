package com.singularity.reader

import com.singularity.reader.data.ArcaParser
import com.singularity.reader.data.Block
import com.singularity.reader.data.DcRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class ParserTest {
    /** 실제 DC 서버에 접속해 개념글 목록/본문이 파싱되는지 확인 (네트워크 필요: -Dlive=true) */
    @Test fun dcLive() = runBlocking {
        assumeTrue(System.getProperty("live") == "true")
        val list = DcRepository.list(1)
        println("목록 ${list.size}개")
        list.take(5).forEach { println(it) }
        assertTrue(list.size >= 10)
        val page2 = DcRepository.list(2)
        println("2페이지 ${page2.size}개, 첫 글: ${page2.firstOrNull()?.title}")
        assertTrue(page2.isNotEmpty() && page2.first().id != list.first().id)
        for (p in list.take(3)) {
            val d = DcRepository.detail(p.url)
            println("== ${d.category} | ${d.title} | ${d.author} | ${d.time} | 조회 ${d.views} 추천 ${d.likes} 댓글 ${d.commentTotal}")
            d.blocks.take(6).forEach { println("  ${it.toString().take(140)}") }
            d.comments.take(4).forEach { println("  💬 $it".take(160)) }
            assertTrue(d.title.isNotEmpty())
            assertTrue(d.blocks.isNotEmpty())
        }
    }

    @Test fun arcaSample() {
        val list = """
            <div class="list-table table">
              <a class="vrow column notice" href="/b/namuhotnow/1"><span class="title">공지</span></a>
              <a class="vrow column" href="/b/namuhotnow/12345?p=1">
                <div class="vrow-inner"><div class="vrow-top">
                  <span class="vcol col-title"><span class="badges"><span class="badge">실검</span></span>
                  <span class="title">홍길동 실검 이유</span><span class="comment-count">[7]</span></span></div>
                  <div class="vrow-bottom"><span class="vcol col-author"><span class="user-info"><span data-filter="익명">익명</span></span></span>
                  <span class="vcol col-time"><time datetime="2026-11-28T09:12:00.000Z">18:12</time></span>
                  <span class="vcol col-view">321</span><span class="vcol col-rate">5</span></div></div>
              </a>
            </div>""".trimIndent()
        val items = ArcaParser.parseList(list)
        println(items)
        assertTrue(items.size == 1 && items[0].title == "홍길동 실검 이유" && items[0].comments == "7" && items[0].category == "실검")

        val detail = """
            <div class="article-head"><div class="title-row"><div class="title"><span class="badge">실검</span> 홍길동 실검 이유 </div></div>
            <div class="info-row"><div class="member-info"><span class="user-info"><span data-filter="익명">익명</span></span></div>
            <div class="article-info"><span class="head">추천</span><span class="body">5</span><span class="head">댓글</span><span class="body">2</span>
            <span class="head">조회수</span><span class="body">321</span><span class="date"><time datetime="2026-11-28T09:12:00.000Z">x</time></span></div></div></div>
            <div class="article-body"><div class="fr-view article-content"><p>첫 줄<br>둘째 줄 https://namu.wiki/w/test</p><p><img src="//ac-p1.namu.la/a.png?type=orig"></p><video src="//ac-p1.namu.la/b.mp4"></video></div></div>
            <div class="article-comment"><div class="list-area"><div class="comment-wrapper"><div class="comment-item"><div class="info-row"><span class="user-info"><span data-filter="a">a</span></span><time datetime="2026-11-28T09:13:00.000Z"></time></div><div class="message"><div class="text"><pre>ㅋㅋ</pre></div></div></div>
            <div class="comment-wrapper"><div class="comment-item"><div class="info-row"><span class="user-info"><span data-filter="b">b</span></span></div><div class="message"><div class="text"><pre>답글</pre></div></div></div></div></div></div></div>
        """.trimIndent()
        val d = ArcaParser.parseDetail("https://arca.live/b/namuhotnow/12345", detail)
        println(d)
        assertTrue(d.title == "홍길동 실검 이유" && d.views == "321" && d.likes == "5")
        assertTrue(d.blocks.any { it is Block.Image && (it as Block.Image).url.startsWith("https://ac-p1.namu.la") })
        assertTrue(d.comments.size == 2 && !d.comments[0].isReply && d.comments[1].isReply)
    }
}
