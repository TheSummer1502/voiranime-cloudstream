package com.voiranime.cloudstream

import com.lagradost.cloudstream3.Episode
import com.lagradost.cloudstream3.ErrorLoadingException
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.ShowStatus
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.mainPageOf
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newHomePageResponse
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import com.lagradost.cloudstream3.newTvSeriesSearchResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.M3u8Helper
import com.lagradost.cloudstream3.utils.Qualities
import com.lagradost.cloudstream3.utils.loadExtractor
import com.lagradost.cloudstream3.utils.newExtractorLink
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.net.URI
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicBoolean

class VoirAnimeProvider : MainAPI() {
    override var name = "VoirAnime"
    override var mainUrl = DEFAULT_BASE_URL
    override var lang = "fr"
    override val hasMainPage = true
    override val usesWebView = false
    override val hasDownloadSupport = true
    override val hasChromecastSupport = true
    override val supportedTypes = setOf(TvType.Anime, TvType.AnimeMovie)

    override val mainPage = mainPageOf(
        "subbed" to "Derniers VOSTFR",
        "dubbed" to "Derniers VF",
        "popular" to "Les plus populaires",
        "new" to "Nouveaux animés",
        "scifi" to "Sci-Fi",
        "thriller" to "Thriller",
        "fantasy" to "Fantasy",
        "action" to "Action (récents)",
    )

    private val domainMutex = Mutex()
    @Volatile
    private var resolvedAtMs: Long = 0L

    companion object {
        private const val VOIRINDEX_URL = "https://voirindex.com/"
        private const val DEFAULT_BASE_URL = "https://voiranime.cx"
        private const val DOMAIN_CACHE_TTL_MS = 30 * 60 * 1000L // 30 minutes
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        private val DIRECTORY_REGEX = Regex(
            """window\.__DIRECTORY__\s*=\s*(\{[\s\S]*?\})\s*;\s*</script>""",
        )
        private val EPISODE_NUM_REGEX = Regex("""(?:-\s*|\bep(?:isode)?\.?\s*)(\d+(?:\.\d+)?)\b""", RegexOption.IGNORE_CASE)
        private val TRAILING_DUP_NUM_REGEX = Regex("""\s*-\s*(\d+)\s*$""")
        private val M3U8_OR_MP4_REGEX = Regex(
            """https?://[^"'\\\s<>]+\.(?:m3u8|mp4)(?:\?[^"'\\\s<>]*)?""",
            RegexOption.IGNORE_CASE,
        )
        private val WP_THUMB_SIZE_REGEX = Regex("""-\d+x\d+(?=\.[a-zA-Z]{3,4}(?:\?|$))""")
    }

    private fun posterHeadersFor(base: String): Map<String, String> = mapOf(
        "Referer" to "$base/",
        "User-Agent" to USER_AGENT,
    )

    private fun browserHeaders(referer: String? = null): Map<String, String> {
        val map = mutableMapOf(
            "User-Agent" to USER_AGENT,
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Accept-Language" to "fr-FR,fr;q=0.9,en;q=0.5",
        )
        if (!referer.isNullOrBlank()) {
            map["Referer"] = referer
        }
        return map
    }

    /**
     * Resolves the current VoirAnime domain dynamically from https://voirindex.com/
     * (window.__DIRECTORY__ JSON) and caches it for 30 minutes.
     */
    suspend fun prepareDomain(): String = resolveBaseUrl()

    private suspend fun resolveBaseUrl(): String {
        val now = System.currentTimeMillis()
        if (resolvedAtMs > 0L && (now - resolvedAtMs) < DOMAIN_CACHE_TTL_MS) {
            return mainUrl
        }
        return domainMutex.withLock {
            val innerNow = System.currentTimeMillis()
            if (resolvedAtMs > 0L && (innerNow - resolvedAtMs) < DOMAIN_CACHE_TTL_MS) {
                return@withLock mainUrl
            }
            val fetched = runCatching {
                val html = app.get(
                    VOIRINDEX_URL,
                    headers = browserHeaders(),
                    timeout = 10L,
                ).text
                extractVoirAnimeUrlFromVoirIndex(html)
            }.getOrNull()

            if (!fetched.isNullOrBlank()) {
                mainUrl = fetched.trimEnd('/')
            }
            resolvedAtMs = System.currentTimeMillis()
            mainUrl
        }
    }

    private fun extractVoirAnimeUrlFromVoirIndex(html: String): String? {
        val jsonRaw = DIRECTORY_REGEX.find(html)?.groupValues?.getOrNull(1) ?: return null
        val root = JSONObject(jsonRaw)
        val categories = root.optJSONArray("categories") ?: return null
        for (i in 0 until categories.length()) {
            val cat = categories.optJSONObject(i) ?: continue
            val sites = cat.optJSONArray("sites") ?: continue
            for (j in 0 until sites.length()) {
                val site = sites.optJSONObject(j) ?: continue
                val siteName = site.optString("name", "")
                val primaryUrl = site.optString("primary_url", "")
                if (siteName.equals("VOIRANIME", ignoreCase = true) ||
                    primaryUrl.contains("voiranime", ignoreCase = true)
                ) {
                    if (primaryUrl.startsWith("http")) {
                        return primaryUrl.trimEnd('/')
                    }
                    val domains = site.optJSONArray("domains")
                    if (domains != null && domains.length() > 0) {
                        val first = domains.optJSONObject(0)?.optString("url", "")
                        if (!first.isNullOrBlank() && first.startsWith("http")) {
                            return first.trimEnd('/')
                        }
                    }
                }
            }
        }
        return null
    }

    /**
     * Rewrites any older VoirAnime mirror URL (e.g. saved bookmark from a previous domain)
     * to the currently resolved active domain from voirindex.com.
     */
    private fun rewriteToBase(rawUrl: String, base: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.startsWith("/")) {
            return "$base$trimmed"
        }
        return runCatching {
            val uri = URI(trimmed)
            val host = uri.host.orEmpty().lowercase()
            if (host.contains("voiranime")) {
                val path = uri.rawPath.orEmpty()
                val query = uri.rawQuery?.let { "?$it" }.orEmpty()
                "$base$path$query"
            } else {
                trimmed
            }
        }.getOrDefault(trimmed)
    }

    private fun extractImageUrl(img: Element?, base: String): String? {
        if (img == null) return null
        val candidates = listOf(
            img.attr("data-src"),
            img.attr("data-lazy-src"),
            img.attr("src"),
        )
        val raw = candidates.firstOrNull { it.isNotBlank() && !it.startsWith("data:") } ?: return null
        val resolved = when {
            raw.startsWith("//") -> "https:$raw"
            raw.startsWith("/") -> "$base$raw"
            else -> rewriteToBase(raw, base)
        }
        return if (resolved.contains("/wp-content/uploads/")) {
            resolved.replace(WP_THUMB_SIZE_REGEX, "")
        } else {
            resolved
        }
    }

    private fun parseCard(el: Element, base: String): SearchResponse? {
        val link = el.selectFirst("div.item-thumb a[href], div.tab-thumb a[href], h3 a[href], .post-title a[href]")
            ?: return null
        val href = link.attr("href").trim()
        if (href.isBlank() || href.endsWith("/feed/")) return null

        val title = link.attr("title").ifBlank {
            el.selectFirst("h3 a, .post-title a, .post-title h3")?.text().orEmpty()
        }.trim()
        if (title.isBlank()) return null

        val poster = extractImageUrl(el.selectFirst("img"), base)
        val fullUrl = rewriteToBase(href, base)

        return newTvSeriesSearchResponse(title, fullUrl, TvType.Anime) {
            this.posterUrl = poster
            this.posterHeaders = posterHeadersFor(base)
        }
    }

    private fun parseGridDocument(doc: Document, base: String): List<SearchResponse> {
        val seen = LinkedHashSet<String>()
        val results = mutableListOf<SearchResponse>()
        for (card in doc.select("div.page-item-detail, div.c-tabs-item__content")) {
            val item = parseCard(card, base) ?: continue
            if (seen.add(item.url)) {
                results.add(item)
            }
        }
        return results
    }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val base = resolveBaseUrl()

        val url = when (request.data) {
            "subbed" -> if (page == 1) "$base/?filter=subbed" else "$base/page/$page/?filter=subbed"
            "dubbed" -> if (page == 1) "$base/?filter=dubbed" else "$base/page/$page/?filter=dubbed"
            "popular" -> if (page == 1) "$base/anime/?m_orderby=views" else "$base/anime/page/$page/?m_orderby=views"
            "new" -> if (page == 1) "$base/anime/?m_orderby=new-manga" else "$base/anime/page/$page/?m_orderby=new-manga"
            "scifi" -> if (page == 1) "$base/anime-genre/sci-fi/?m_orderby=views" else "$base/anime-genre/sci-fi/page/$page/?m_orderby=views"
            "thriller" -> if (page == 1) "$base/anime-genre/thriller/?m_orderby=views" else "$base/anime-genre/thriller/page/$page/?m_orderby=views"
            "fantasy" -> if (page == 1) "$base/anime-genre/fantasy/?m_orderby=views" else "$base/anime-genre/fantasy/page/$page/?m_orderby=views"
            "action" -> if (page == 1) "$base/anime-genre/action/" else "$base/anime-genre/action/page/$page/"
            else -> "$base/page/$page/"
        }

        val doc = app.get(url, headers = browserHeaders(base), timeout = 15L).document
        val items = parseGridDocument(doc, base)
        val hasNext = doc.selectFirst("a.nextpostslink, a.next.page-numbers, .nav-previous a") != null ||
            items.size >= 10

        return newHomePageResponse(request, items, hasNext = hasNext)
    }

    override suspend fun search(query: String): List<SearchResponse> {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return emptyList()
        val base = resolveBaseUrl()
        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        val doc = app.get(
            "$base/?s=$encoded&post_type=wp-manga",
            headers = browserHeaders(base),
            timeout = 15L,
        ).document
        return parseGridDocument(doc, base)
    }

    override suspend fun load(url: String): LoadResponse {
        val base = resolveBaseUrl()
        val targetUrl = rewriteToBase(url, base)
        val doc = app.get(targetUrl, headers = browserHeaders(base), timeout = 15L).document

        val title = doc.selectFirst("div.post-title h1, h1")?.text()?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: throw ErrorLoadingException("Impossible de lire la fiche VoirAnime")

        val poster = extractImageUrl(doc.selectFirst("div.summary_image img"), base)
        val plot = doc.selectFirst("div.description-summary div.summary__content, div.summary__content")
            ?.text()
            ?.trim()
        val genres = doc.select("div.genres-content a").mapNotNull { it.text().trim().takeIf(String::isNotBlank) }

        val statusText = doc.select("div.post-status div.post-content_item")
            .text()
            .lowercase()
        val showStatus = when {
            statusText.contains("completed") || statusText.contains("termin") -> ShowStatus.Completed
            statusText.contains("ongoing") || statusText.contains("en cours") -> ShowStatus.Ongoing
            else -> null
        }

        val rawChapters = doc.select("li.wp-manga-chapter a[href]")
            .mapNotNull { a ->
                val href = a.attr("href").trim()
                if (href.isBlank() || href.endsWith("/feed/")) return@mapNotNull null
                val rawLabel = a.text().trim()
                rewriteToBase(href, base) to rawLabel
            }
            .distinctBy { it.first }
            .reversed() // VoirAnime lists newest first -> display Episode 1..N

        val episodes: List<Episode> = rawChapters.mapIndexed { idx, (epUrl, rawLabel) ->
            val cleanLabel = rawLabel.replace(TRAILING_DUP_NUM_REGEX, "").trim()
            val parsedNum = EPISODE_NUM_REGEX.find(cleanLabel)
                ?.groupValues?.getOrNull(1)
                ?.toDoubleOrNull()
                ?.toInt()
                ?: (idx + 1)

            newEpisode(epUrl) {
                this.name = cleanLabel.ifBlank { "Épisode $parsedNum" }
                this.episode = parsedNum
                this.posterUrl = poster
            }
        }

        return newTvSeriesLoadResponse(title, targetUrl, TvType.Anime, episodes) {
            this.posterUrl = poster
            this.posterHeaders = posterHeadersFor(base)
            this.plot = plot
            this.tags = genres
            this.showStatus = showStatus
        }
    }

    private fun normalizeUrl(raw: String, base: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isBlank() || trimmed.startsWith("about:") || trimmed.startsWith("javascript:")) {
            return null
        }
        return when {
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("/") -> "$base$trimmed"
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            else -> null
        }
    }

    private fun extractIframes(doc: Document, base: String): List<String> {
        return doc.select("iframe[src], iframe[data-src]")
            .mapNotNull { el ->
                val src = el.attr("src").ifBlank { el.attr("data-src") }
                normalizeUrl(src, base)
            }
            .filterNot { it.contains("facebook.com") || it.contains("disqus.com") || it.contains("google.com") }
            .distinct()
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit,
    ): Boolean {
        val base = resolveBaseUrl()
        val episodeUrl = rewriteToBase(data, base)
        val firstDoc = app.get(episodeUrl, headers = browserHeaders(base), timeout = 15L).document

        val iframeCandidates = LinkedHashSet<String>()
        iframeCandidates.addAll(extractIframes(firstDoc, base))

        // Fetch every host option from <select class="selectpicker host-select"> in parallel
        val hostUrls = firstDoc.select("select.host-select option[data-redirect]")
            .mapNotNull { opt ->
                val redir = opt.attr("data-redirect").trim()
                if (redir.isBlank()) return@mapNotNull null
                val encodedPath = redir.replace(" ", "%20")
                normalizeUrl(encodedPath, base)
            }
            .distinct()
            .filterNot { it == episodeUrl }

        if (hostUrls.isNotEmpty()) {
            val sem = Semaphore(4)
            val extraIframes = coroutineScope {
                hostUrls.map { hUrl ->
                    async {
                        sem.withPermit {
                            withTimeoutOrNull(12_000L) {
                                runCatching {
                                    val hDoc = app.get(
                                        hUrl,
                                        headers = browserHeaders(episodeUrl),
                                        timeout = 10L,
                                    ).document
                                    extractIframes(hDoc, base)
                                }.getOrDefault(emptyList())
                            }.orEmpty()
                        }
                    }
                }.awaitAll().flatten()
            }
            iframeCandidates.addAll(extraIframes)
        }

        if (iframeCandidates.isEmpty()) return false

        val foundAny = AtomicBoolean(false)
        val extractSem = Semaphore(4)
        coroutineScope {
            iframeCandidates.map { iframeUrl ->
                async {
                    extractSem.withPermit {
                        withTimeoutOrNull(15_000L) {
                            runCatching {
                                val isVoe = iframeUrl.contains("voe.", ignoreCase = true)
                                val collected = mutableListOf<ExtractorLink>()
                                val perIframeCallback: (ExtractorLink) -> Unit = { link ->
                                    collected.add(link)
                                }
                                loadExtractor(
                                    iframeUrl,
                                    episodeUrl,
                                    subtitleCallback,
                                    perIframeCallback,
                                )
                                // Fallback for custom embed mirrors (e.g. myTV/voembed) exposing direct m3u8/mp4
                                if (collected.isEmpty()) {
                                    extractDirectStreamFallback(iframeUrl, episodeUrl, perIframeCallback)
                                }
                                for (link in collected) {
                                    foundAny.set(true)
                                    if (isVoe) {
                                        // Deprioritize VOE (often missing audio on Android TV) behind direct streams
                                        callback(
                                            newExtractorLink(
                                                source = link.source,
                                                name = "${link.name} (secours)",
                                                url = link.url,
                                                type = link.type,
                                            ) {
                                                this.referer = link.referer
                                                this.quality = Qualities.P480.value
                                                this.headers = link.headers
                                            },
                                        )
                                    } else {
                                        callback(link)
                                    }
                                }
                            }
                        }
                    }
                }
            }.awaitAll()
        }

        return foundAny.get()
    }

    private suspend fun extractDirectStreamFallback(
        iframeUrl: String,
        referer: String,
        callback: (ExtractorLink) -> Unit,
    ) {
        val html = app.get(iframeUrl, headers = browserHeaders(referer), timeout = 10L).text
        val streamUrl = M3U8_OR_MP4_REGEX.find(html)?.value ?: return
        val isHls = streamUrl.contains(".m3u8", ignoreCase = true)
        val hostLabel = runCatching { URI(iframeUrl).host.orEmpty() }.getOrDefault("myTV")
        val displayName = "$name ($hostLabel)"
        if (isHls) {
            val hlsLinks = runCatching {
                M3u8Helper.generateM3u8(
                    source = name,
                    streamUrl = streamUrl,
                    referer = iframeUrl,
                    headers = browserHeaders(iframeUrl),
                    name = displayName,
                )
            }.getOrDefault(emptyList())
            if (hlsLinks.isNotEmpty()) {
                hlsLinks.forEach(callback)
                return
            }
        }
        callback(
            newExtractorLink(
                source = name,
                name = displayName,
                url = streamUrl,
                type = if (isHls) ExtractorLinkType.M3U8 else ExtractorLinkType.VIDEO,
            ) {
                this.referer = iframeUrl
                this.quality = Qualities.P1080.value
            },
        )
    }
}
