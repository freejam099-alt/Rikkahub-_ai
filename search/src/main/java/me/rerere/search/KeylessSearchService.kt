package me.rerere.search

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import me.rerere.ai.core.InputSchema
import me.rerere.search.SearchResult.SearchResultItem
import me.rerere.search.SearchService.Companion.httpClient
import me.rerere.search.SearchService.Companion.json
import okhttp3.Request
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.util.Locale

object KeylessSearchService : SearchService<SearchServiceOptions.KeylessOptions> {
    override val name: String = "Keyless"

    @Composable
    override fun Description() {
        Text(stringResource(R.string.keyless_desc))
    }

    override fun parameters(options: SearchServiceOptions.KeylessOptions): InputSchema? =
        InputSchema.Obj(
            properties = buildJsonObject {
                put("query", buildJsonObject {
                    put("type", "string")
                    put("description", "search keyword")
                })
            },
            required = listOf("query")
        )

    override fun scrapingParameters(options: SearchServiceOptions.KeylessOptions): InputSchema? = null

    override suspend fun search(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.KeylessOptions
    ): Result<SearchResult> = withContext(Dispatchers.IO) {
        runCatching {
            val query = params["query"]?.jsonPrimitive?.content ?: error("query is required")
            require(query.isNotBlank()) { "query is required" }
            val limit = commonOptions.resultSize.coerceAtLeast(1)
            val locale = Locale.getDefault()
            val acceptLanguage = if (locale.country.isBlank()) locale.language else "${locale.language}-${locale.country},${locale.language}"

            val merged = LinkedHashMap<String, SearchResultItem>()
            fun addAll(items: List<SearchResultItem>) {
                items.forEach { item ->
                    val key = item.url.trim().trimEnd('/')
                    if (key.isNotBlank()) merged.putIfAbsent(key, item)
                }
            }

            // Bing via Jsoup (tiru BingSearchService), robust: gagal -> emptyList
            addAll(runCatching { searchBing(query, acceptLanguage) }.getOrDefault(emptyList()))
            // DDG HTML via httpClient (tiru SearXNGService newCall), robust
            addAll(runCatching { searchDuckDuckGoHtml(query, acceptLanguage) }.getOrDefault(emptyList()))
            // Wikipedia via httpClient, robust
            addAll(runCatching { searchWikipedia(query, limit) }.getOrDefault(emptyList()))

            SearchResult(items = merged.values.take(limit))
        }
    }

    override suspend fun scrape(
        params: JsonObject,
        commonOptions: SearchCommonOptions,
        serviceOptions: SearchServiceOptions.KeylessOptions
    ): Result<ScrapedResult> {
        return Result.failure(Exception("Scraping is not supported for Keyless"))
    }

    private fun searchBing(query: String, acceptLanguage: String): List<SearchResultItem> {
        val url = "https://www.bing.com/search?q=" + URLEncoder.encode(query, Charsets.UTF_8)
        val doc = Jsoup.connect(url)
            .userAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
            .header(
                "Accept",
                "text/html,application/xhtml+xml,application/xml;q=0.9,image/webp,*/*;q=0.8"
            )
            .header("Accept-Language", acceptLanguage)
            .header("Accept-Encoding", "gzip, deflate, sdch")
            .header("Accept-Charset", "utf-8")
            .header("Connection", "keep-alive")
            .referrer("https://www.bing.com/")
            .cookie("SRCHHPGUSR", "ULSR=1")
            .timeout(8000)
            .get()
        return doc.select("li.b_algo").mapNotNull { element ->
            val title = element.select("h2").text().trim()
            val link = element.select("h2 > a").attr("href").trim()
            if (title.isBlank() || link.isBlank()) return@mapNotNull null
            val snippet = element.select(".b_caption p").text().trim()
            SearchResultItem(title = title, url = link, text = snippet)
        }
    }

    private suspend fun searchDuckDuckGoHtml(query: String, acceptLanguage: String): List<SearchResultItem> {
        val url = "https://html.duckduckgo.com/html/?q=" + URLEncoder.encode(query, Charsets.UTF_8)
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", KEYLESS_USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", acceptLanguage)
            .get()
            .build()
        val body = httpClient.newCall(request).await().use { response ->
            if (!response.isSuccessful) return emptyList()
            response.body.string()
        }
        if (body.isBlank()) return emptyList()
        val doc = Jsoup.parse(body)
        return doc.select("a.result__a").mapNotNull { anchor ->
            val link = anchor.attr("href").trim()
            val title = anchor.text().trim()
            if (link.isBlank() || title.isBlank()) return@mapNotNull null
            if (link.contains("duckduckgo.com/y.js")) return@mapNotNull null
            val root = anchor.parents().select(".result__snippet").firstOrNull()
                ?: anchor.parent()?.parent()?.select(".result__snippet")?.firstOrNull()
            val snippet = root?.text()?.trim().orEmpty()
            SearchResultItem(title = title, url = link, text = snippet)
        }
    }

    private suspend fun searchWikipedia(query: String, limit: Int): List<SearchResultItem> {
        val srlimit = limit.coerceIn(1, 10)
        val url = "https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=" +
            URLEncoder.encode(query, Charsets.UTF_8) +
            "&utf8=1&format=json&srlimit=$srlimit"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", KEYLESS_USER_AGENT)
            .header("Accept", "application/json")
            .get()
            .build()
        val body = httpClient.newCall(request).await().use { response ->
            if (!response.isSuccessful) return emptyList()
            response.body.string()
        }
        if (body.isBlank()) return emptyList()
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: return emptyList()
        val arr = root["query"]?.jsonObject?.get("search")?.jsonArray ?: return emptyList()
        return arr.mapNotNull { element ->
            val obj = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
            val title = obj["title"]?.jsonPrimitive?.content?.trim().orEmpty()
            if (title.isBlank()) return@mapNotNull null
            val rawSnippet = obj["snippet"]?.jsonPrimitive?.content.orEmpty()
            val snippet = cleanHtml(rawSnippet)
            SearchResultItem(
                title = title,
                url = "https://en.wikipedia.org/wiki/" + title.replace(' ', '_'),
                text = snippet,
            )
        }
    }

    private fun cleanHtml(html: String): String {
        if (html.isBlank()) return ""
        return runCatching { Jsoup.parseBodyFragment(html).text() }
            .getOrDefault(html.replace(Regex("<[^>]+>"), " "))
            .replace('\u00A0', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private const val KEYLESS_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
}
