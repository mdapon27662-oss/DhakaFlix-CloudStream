package com.example

import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import java.net.URI
import java.net.URLDecoder

class ExampleProvider : MainAPI() {
    override var mainUrl = "http://172.16.50.14"
    override var name = "DhakaFlix"
    override var lang = "bn"
    override val hasMainPage = true
    override val supportedTypes = setOf(TvType.Movie)

    private val base = "http://172.16.50.14/DHAKA-FLIX-14/Hindi%20Movies/"

    // বছর অনুযায়ী ফোল্ডার: (2026) থেকে (1996), এবং "(1995) & Before"
    private val yearPages = (2026 downTo 1996).map {
        "$base%28$it%29/" to "Hindi Movies ($it)"
    } + listOf(
        "${base}%281995%29%20%26%20Before/" to "Hindi Movies (1995 & Before)"
    )

    override val mainPage = mainPageOf(*yearPages.toTypedArray())

    // h5ai ডিরেক্টরি পেজ থেকে (লিংক, নাম) তালিকা বের করে
    private suspend fun listDir(url: String): List<Pair<String, String>> {
        val doc = app.get(url).document
        return doc.select("td.fb-n a").mapNotNull { a ->
            val href = a.attr("href")
            if (href.isBlank() || href == "..") null
            else URI(url).resolve(href).toString() to a.text().trim()
        }
    }

    private fun parseName(folderName: String): Pair<String, Int?> {
        val m = Regex("""^(.*?)\s*\((\d{4})\)""").find(folderName)
        val title = m?.groupValues?.get(1)?.ifBlank { null } ?: folderName
        return title to m?.groupValues?.get(2)?.toIntOrNull()
    }

    private fun folderToCard(url: String, folderName: String): SearchResponse {
        val (title, year) = parseName(folderName)
        return newMovieSearchResponse(title, url, TvType.Movie) {
            // প্রতিটি ফোল্ডারে পোস্টারের নাম a_AL_.jpg ধরা হয়েছে
            this.posterUrl = url + "a_AL_.jpg"
            this.year = year
        }
    }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val items = listDir(request.data)
            .filter { it.first.endsWith("/") }
            .map { folderToCard(it.first, it.second) }
        return newHomePageResponse(request.name, items)
    }

    override suspend fun search(query: String): List<SearchResponse> {
        val q = query.lowercase()
        return mainPage.amap { req ->
            try {
                listDir(req.data)
                    .filter { it.first.endsWith("/") && it.second.lowercase().contains(q) }
                    .map { folderToCard(it.first, it.second) }
            } catch (e: Exception) {
                emptyList()
            }
        }.flatten()
    }

    override suspend fun load(url: String): LoadResponse? {
        val files = listDir(url)
        val video = files.firstOrNull {
            it.first.endsWith(".mkv", true) || it.first.endsWith(".mp4", true)
        } ?: return null
        val poster = files.firstOrNull { it.first.endsWith(".jpg", true) }?.first
        val folderName = URLDecoder.decode(url.trimEnd('/').substringAfterLast('/'), "UTF-8")
        val (title, year) = parseName(folderName)
        return newMovieLoadResponse(title, url, TvType.Movie, video.first) {
            this.posterUrl = poster
            this.year = year
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val q = Regex("""(2160|1080|720|480)p""").find(data)?.groupValues?.get(1)?.toIntOrNull()
        callback(
            newExtractorLink(name, name, data) {
                this.quality = q ?: Qualities.Unknown.value
            }
        )
        return true
    }
}
