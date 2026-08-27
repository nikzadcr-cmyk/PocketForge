package com.pocketforge.app

import com.google.common.truth.Truth.assertThat
import com.pocketforge.app.data.search.WebSearchEngine
import org.junit.Test

class WebSearchParserTest {

    private val engine = WebSearchEngine(kotlinx.coroutines.Dispatchers.Unconfined)

    @Test
    fun `parses ddg result links`() {
        val html = """
            <div class="result">
            <a rel="nofollow" class="result__a" href="https://example.com/1&amp;x=2">First <b>Result</b></a>
            <a class="result__snippet" href="#">The first snippet</a>
            </div>
            <div class="result">
            <a rel="nofollow" class="result__a" href="https://duckduckgo.com/l/?uddg=https%3A%2F%2Freal.example%2F2&amp;rut=abc">Second Result</a>
            <a class="result__snippet" href="#">The second snippet</a>
            </div>
        """.trimIndent()
        val hits = engine.parseDuckDuckGo(html)
        assertThat(hits).hasSize(2)
        assertThat(hits[0].title).isEqualTo("First Result")
        assertThat(hits[0].url).isEqualTo("https://example.com/1&x=2")
        assertThat(hits[1].url).isEqualTo("https://real.example/2")
        assertThat(hits[0].snippet).isEqualTo("The first snippet")
    }

    @Test
    fun `empty html yields empty list`() {
        assertThat(engine.parseDuckDuckGo("")).isEmpty()
    }
}
