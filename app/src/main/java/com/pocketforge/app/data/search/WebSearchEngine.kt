package com.pocketforge.app.data.search

import com.pocketforge.app.core.common.AppError
import com.pocketforge.app.core.common.AppErrorException
import com.pocketforge.app.core.common.AppResult
import com.pocketforge.app.domain.model.WebSearchHit
import com.pocketforge.app.domain.repo.WebSearchRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Real web search with no API key required (spec §30).
 *
 * Default engine: DuckDuckGo HTML endpoint. The response is parsed into
 * [WebSearchHit] records that are returned to the Agent as tool output and
 * shown to the user with visible sources.
 *
 * A custom OpenAI-compatible key-based search API can be configured later in
 * Settings; the repository interface makes the engine pluggable.
 */
@Singleton
class WebSearchEngine @Inject constructor(
    @com.pocketforge.app.core.common.IoDispatcher private val io: CoroutineDispatcher,
) : WebSearchRepository {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    override suspend fun search(query: String, maxResults: Int): AppResult<List<WebSearchHit>> =
        withContext(io) {
            if (query.isBlank()) return@withContext AppResult.success(emptyList())
            runCatching {
                val form = FormBody.Builder().add("q", query).add("kl", REGION).build()
                val request = Request.Builder()
                    .url(ENDPOINT)
                    .header("Accept-Language", "en-US,en;q=0.9")
                    .header("User-Agent", USER_AGENT)
                    .post(form)
                    .build()
                client.newCall(request).execute().use { response ->
                    when {
                        response.code == 429 -> throw AppErrorException(AppError(AppError.Kind.RATE_LIMITED, debugMessage = "DDG rate limited"))
                        !response.isSuccessful -> throw AppErrorException(
                            AppError(AppError.Kind.NETWORK, debugMessage = "HTTP ${response.code}")
                        )
                        else -> {
                            val body = response.body?.string().orEmpty()
                            parseDuckDuckGo(body).take(maxResults)
                        }
                    }
                }
            }.fold(
                { AppResult.success(it) },
                { e ->
                    val err = e as? AppError ?: AppError(AppError.Kind.NETWORK, debugMessage = e.message, cause = e)
                    AppResult.failure(err)
                },
            )
        }

    /** Parses result links/snippets from the DDG HTML page. */
    internal fun parseDuckDuckGo(html: String): List<WebSearchHit> {
        val hits = mutableListOf<WebSearchHit>()
        val resultRegex = Regex("""<a[^>]+class="result__a"[^>]+href="([^"]+)"[^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
        val snippetRegex = Regex("""class="result__snippet"[^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
        val snippets = snippetRegex.findAll(html).map { stripTags(it.groupValues[1]) }.toList()

        for ((idx, m) in resultRegex.findAll(html).withIndex()) {
            val rawUrl = decodeAmp(stripTags(m.groupValues[1]))
            val url = unwrapRedirect(rawUrl)
            val title = stripTags(m.groupValues[2])
            if (url.startsWith("http") && title.isNotBlank()) {
                hits += WebSearchHit(title, url, snippets.getOrNull(idx).orEmpty())
            }
        }
        return hits.distinctBy { it.url }
    }

    /** DDG wraps links in /l/?uddg=<encoded>; unwrap to the real target. */
    private fun unwrapRedirect(url: String): String {
        if (!url.contains("duckduckgo.com/l/")) return url
        val marker = "uddg="
        val idx = url.indexOf(marker)
        if (idx < 0) return url
        val encoded = url.substring(idx + marker.length).substringBefore('&')
        return java.net.URLDecoder.decode(encoded, "UTF-8")
    }

    private fun stripTags(s: String) = s.replace(Regex("<[^>]*>"), "").trim()

    private fun decodeAmp(s: String) = s.replace("&amp;", "&")

    companion object {
        private const val ENDPOINT = "https://html.duckduckgo.com/html/"
        private const val REGION = "wt-wt"
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124 Mobile Safari/537.36"
    }
}
