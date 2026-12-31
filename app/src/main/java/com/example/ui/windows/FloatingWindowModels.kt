package com.example.ui.windows

import android.net.Uri
import java.util.Locale

enum class InAppWindowKind {
    YOUTUBE,
    APP,
    WEB
}

data class FloatingWindowState(
    val id: String,
    val title: String,
    val url: String,
    val kind: InAppWindowKind,
    val appKey: String = kind.name.lowercase(Locale.ROOT),
    val xDp: Float = 8f,
    val yDp: Float = 56f,
    val widthDp: Float = 0f,
    val heightDp: Float = 0f,
    val isMinimized: Boolean = false,
    val isMaximized: Boolean = false,
    val zIndex: Int = 1,
    val autoPlay: Boolean = false,
    val loadSeq: Int = 1
)

data class WindowGridRect(
    val xDp: Float,
    val yDp: Float,
    val widthDp: Float,
    val heightDp: Float
)

object WindowLayoutSolver {
    const val MIN_SPLIT = 0.28f
    const val MAX_SPLIT = 0.72f

    /**
     * Computes strictly non-overlapping bounds for 1..4 visible panes.
     * Supports live resizing via shared [splitX] and [splitY] ratios so enlarging one pane
     * shrinks its neighbors cleanly without ever overlapping, even on compact phone widths.
     */
    fun computeTiledRects(
        count: Int,
        containerWidthDp: Float,
        containerHeightDp: Float,
        topInsetDp: Float = 56f,
        bottomInsetDp: Float = 66f,
        sideInsetDp: Float = 6f,
        gapDp: Float = 6f,
        splitX: Float = 0.5f,
        splitY: Float = 0.5f
    ): List<WindowGridRect> {
        val n = count.coerceIn(0, 4)
        if (n == 0) return emptyList()

        val sx = splitX.coerceIn(MIN_SPLIT, MAX_SPLIT)
        val sy = splitY.coerceIn(MIN_SPLIT, MAX_SPLIT)
        val areaW = (containerWidthDp - sideInsetDp * 2f).coerceAtLeast(160f)
        val areaH = (containerHeightDp - topInsetDp - bottomInsetDp).coerceAtLeast(160f)
        val x0 = sideInsetDp
        val y0 = topInsetDp

        return when (n) {
            1 -> listOf(
                WindowGridRect(x0, y0, areaW, areaH)
            )
            2 -> {
                // On wide screens (tablets/landscape) split side-by-side; on portrait phones stack vertically.
                if (containerWidthDp >= 640f) {
                    val leftW = ((areaW - gapDp) * sx).coerceAtLeast(120f)
                    val rightW = (areaW - gapDp - leftW).coerceAtLeast(120f)
                    listOf(
                        WindowGridRect(x0, y0, leftW, areaH),
                        WindowGridRect(x0 + leftW + gapDp, y0, rightW, areaH)
                    )
                } else {
                    val topH = ((areaH - gapDp) * sy).coerceAtLeast(110f)
                    val botH = (areaH - gapDp - topH).coerceAtLeast(110f)
                    listOf(
                        WindowGridRect(x0, y0, areaW, topH),
                        WindowGridRect(x0, y0 + topH + gapDp, areaW, botH)
                    )
                }
            }
            3 -> {
                val topH = ((areaH - gapDp) * sy).coerceAtLeast(110f)
                val botH = (areaH - gapDp - topH).coerceAtLeast(110f)
                val botY = y0 + topH + gapDp
                val leftW = ((areaW - gapDp) * sx).coerceAtLeast(100f)
                val rightW = (areaW - gapDp - leftW).coerceAtLeast(100f)
                listOf(
                    WindowGridRect(x0, y0, areaW, topH),
                    WindowGridRect(x0, botY, leftW, botH),
                    WindowGridRect(x0 + leftW + gapDp, botY, rightW, botH)
                )
            }
            else -> {
                val leftW = ((areaW - gapDp) * sx).coerceAtLeast(100f)
                val rightW = (areaW - gapDp - leftW).coerceAtLeast(100f)
                val topH = ((areaH - gapDp) * sy).coerceAtLeast(100f)
                val botH = (areaH - gapDp - topH).coerceAtLeast(100f)
                val rightX = x0 + leftW + gapDp
                val botY = y0 + topH + gapDp
                listOf(
                    WindowGridRect(x0, y0, leftW, topH),
                    WindowGridRect(rightX, y0, rightW, topH),
                    WindowGridRect(x0, botY, leftW, botH),
                    WindowGridRect(rightX, botY, rightW, botH)
                )
            }
        }
    }
}

data class InAppAppEntry(
    val key: String,
    val displayName: String,
    val aliases: List<String>,
    val homeUrl: String,
    val searchUrlTemplate: String,
    val kind: InAppWindowKind = InAppWindowKind.APP,
    val supportsAutoPlay: Boolean = false
)

object InAppAppCatalog {
    val entries: List<InAppAppEntry> = listOf(
        InAppAppEntry(
            key = "youtube",
            displayName = "YouTube",
            aliases = listOf("youtube", "yt", "youtu.be", "yutub", "you tube"),
            homeUrl = "https://m.youtube.com",
            searchUrlTemplate = "https://m.youtube.com/results?search_query=%s",
            kind = InAppWindowKind.YOUTUBE,
            supportsAutoPlay = true
        ),
        InAppAppEntry(
            key = "youtube_music",
            displayName = "YouTube Music",
            aliases = listOf("youtube music", "yt music", "music youtube", "música youtube"),
            homeUrl = "https://music.youtube.com",
            searchUrlTemplate = "https://music.youtube.com/search?q=%s",
            kind = InAppWindowKind.YOUTUBE,
            supportsAutoPlay = true
        ),
        InAppAppEntry(
            key = "spotify",
            displayName = "Spotify",
            aliases = listOf("spotify", "espotify", "spoti"),
            homeUrl = "https://open.spotify.com",
            searchUrlTemplate = "https://open.spotify.com/search/%s",
            kind = InAppWindowKind.APP,
            supportsAutoPlay = true
        ),
        InAppAppEntry(
            key = "soundcloud",
            displayName = "SoundCloud",
            aliases = listOf("soundcloud", "sound cloud"),
            homeUrl = "https://m.soundcloud.com",
            searchUrlTemplate = "https://m.soundcloud.com/search?q=%s",
            kind = InAppWindowKind.APP,
            supportsAutoPlay = true
        ),
        InAppAppEntry(
            key = "deezer",
            displayName = "Deezer",
            aliases = listOf("deezer"),
            homeUrl = "https://www.deezer.com",
            searchUrlTemplate = "https://www.deezer.com/search/%s",
            kind = InAppWindowKind.APP,
            supportsAutoPlay = true
        ),
        InAppAppEntry(
            key = "apple_music",
            displayName = "Apple Music",
            aliases = listOf("apple music"),
            homeUrl = "https://music.apple.com",
            searchUrlTemplate = "https://music.apple.com/us/search?term=%s",
            kind = InAppWindowKind.APP,
            supportsAutoPlay = true
        ),
        InAppAppEntry(
            key = "twitch",
            displayName = "Twitch",
            aliases = listOf("twitch"),
            homeUrl = "https://m.twitch.tv",
            searchUrlTemplate = "https://m.twitch.tv/search?term=%s",
            kind = InAppWindowKind.APP,
            supportsAutoPlay = true
        ),
        InAppAppEntry(
            key = "tiktok",
            displayName = "TikTok",
            aliases = listOf("tiktok", "tik tok"),
            homeUrl = "https://www.tiktok.com",
            searchUrlTemplate = "https://www.tiktok.com/search?q=%s",
            kind = InAppWindowKind.APP,
            supportsAutoPlay = true
        ),
        InAppAppEntry(
            key = "instagram",
            displayName = "Instagram",
            aliases = listOf("instagram", "insta", "ig"),
            homeUrl = "https://www.instagram.com",
            searchUrlTemplate = "https://www.instagram.com/explore/tags/%s/",
            kind = InAppWindowKind.APP
        ),
        InAppAppEntry(
            key = "facebook",
            displayName = "Facebook",
            aliases = listOf("facebook", "fb"),
            homeUrl = "https://m.facebook.com",
            searchUrlTemplate = "https://m.facebook.com/search/top/?q=%s",
            kind = InAppWindowKind.APP
        ),
        InAppAppEntry(
            key = "x",
            displayName = "X",
            aliases = listOf("twitter", "x.com", "twiter"),
            homeUrl = "https://x.com",
            searchUrlTemplate = "https://x.com/search?q=%s",
            kind = InAppWindowKind.APP
        ),
        InAppAppEntry(
            key = "reddit",
            displayName = "Reddit",
            aliases = listOf("reddit"),
            homeUrl = "https://www.reddit.com",
            searchUrlTemplate = "https://www.reddit.com/search/?q=%s",
            kind = InAppWindowKind.APP
        ),
        InAppAppEntry(
            key = "pinterest",
            displayName = "Pinterest",
            aliases = listOf("pinterest"),
            homeUrl = "https://www.pinterest.com",
            searchUrlTemplate = "https://www.pinterest.com/search/pins/?q=%s",
            kind = InAppWindowKind.APP
        ),
        InAppAppEntry(
            key = "netflix",
            displayName = "Netflix",
            aliases = listOf("netflix"),
            homeUrl = "https://www.netflix.com",
            searchUrlTemplate = "https://www.netflix.com/search?q=%s",
            kind = InAppWindowKind.APP,
            supportsAutoPlay = true
        ),
        InAppAppEntry(
            key = "prime_video",
            displayName = "Prime Video",
            aliases = listOf("prime video", "amazon prime"),
            homeUrl = "https://www.primevideo.com",
            searchUrlTemplate = "https://www.primevideo.com/search/ref=atv_nb_sr?phrase=%s",
            kind = InAppWindowKind.APP,
            supportsAutoPlay = true
        ),
        InAppAppEntry(
            key = "disney_plus",
            displayName = "Disney+",
            aliases = listOf("disney plus", "disney+", "disney"),
            homeUrl = "https://www.disneyplus.com",
            searchUrlTemplate = "https://www.disneyplus.com/search?q=%s",
            kind = InAppWindowKind.APP,
            supportsAutoPlay = true
        ),
        InAppAppEntry(
            key = "telegram",
            displayName = "Telegram",
            aliases = listOf("telegram", "telegram web"),
            homeUrl = "https://web.telegram.org",
            searchUrlTemplate = "https://web.telegram.org",
            kind = InAppWindowKind.APP
        ),
        InAppAppEntry(
            key = "whatsapp",
            displayName = "WhatsApp",
            aliases = listOf("whatsapp", "whatsapp web", "wasap"),
            homeUrl = "https://web.whatsapp.com",
            searchUrlTemplate = "https://web.whatsapp.com",
            kind = InAppWindowKind.APP
        ),
        InAppAppEntry(
            key = "gmail",
            displayName = "Gmail",
            aliases = listOf("gmail", "correo", "mail"),
            homeUrl = "https://mail.google.com",
            searchUrlTemplate = "https://mail.google.com/mail/u/0/#search/%s",
            kind = InAppWindowKind.APP
        ),
        InAppAppEntry(
            key = "wikipedia",
            displayName = "Wikipedia",
            aliases = listOf("wikipedia", "wiki"),
            homeUrl = "https://es.m.wikipedia.org",
            searchUrlTemplate = "https://es.m.wikipedia.org/w/index.php?search=%s",
            kind = InAppWindowKind.APP
        ),
        InAppAppEntry(
            key = "google",
            displayName = "Google",
            aliases = listOf("google", "navegador", "browser", "chrome", "buscador"),
            homeUrl = "https://www.google.com",
            searchUrlTemplate = "https://www.google.com/search?q=%s",
            kind = InAppWindowKind.WEB
        ),
        InAppAppEntry(
            key = "duckduckgo",
            displayName = "DuckDuckGo",
            aliases = listOf("duckduckgo", "duck duck go"),
            homeUrl = "https://lite.duckduckgo.com/lite/",
            searchUrlTemplate = "https://lite.duckduckgo.com/lite/?q=%s",
            kind = InAppWindowKind.WEB
        ),
        InAppAppEntry(
            key = "github",
            displayName = "GitHub",
            aliases = listOf("github", "git hub"),
            homeUrl = "https://github.com",
            searchUrlTemplate = "https://github.com/search?q=%s",
            kind = InAppWindowKind.APP
        ),
        InAppAppEntry(
            key = "maps",
            displayName = "Maps",
            aliases = listOf("google maps", "maps", "mapas"),
            homeUrl = "https://maps.google.com",
            searchUrlTemplate = "https://maps.google.com/?q=%s",
            kind = InAppWindowKind.APP
        ),
        InAppAppEntry(
            key = "amazon",
            displayName = "Amazon",
            aliases = listOf("amazon"),
            homeUrl = "https://www.amazon.com",
            searchUrlTemplate = "https://www.amazon.com/s?k=%s",
            kind = InAppWindowKind.APP
        ),
        InAppAppEntry(
            key = "mercadolibre",
            displayName = "Mercado Libre",
            aliases = listOf("mercado libre", "mercadolibre"),
            homeUrl = "https://www.mercadolibre.com",
            searchUrlTemplate = "https://listado.mercadolibre.com.mx/%s",
            kind = InAppWindowKind.APP
        ),
        InAppAppEntry(
            key = "linkedin",
            displayName = "LinkedIn",
            aliases = listOf("linkedin"),
            homeUrl = "https://www.linkedin.com",
            searchUrlTemplate = "https://www.linkedin.com/search/results/all/?keywords=%s",
            kind = InAppWindowKind.APP
        ),
        InAppAppEntry(
            key = "discord",
            displayName = "Discord",
            aliases = listOf("discord"),
            homeUrl = "https://discord.com/app",
            searchUrlTemplate = "https://discord.com/app",
            kind = InAppWindowKind.APP
        ),
        InAppAppEntry(
            key = "notion",
            displayName = "Notion",
            aliases = listOf("notion"),
            homeUrl = "https://www.notion.so",
            searchUrlTemplate = "https://www.notion.so",
            kind = InAppWindowKind.APP
        ),
        InAppAppEntry(
            key = "chatgpt",
            displayName = "ChatGPT",
            aliases = listOf("chatgpt", "chat gpt"),
            homeUrl = "https://chatgpt.com",
            searchUrlTemplate = "https://chatgpt.com",
            kind = InAppWindowKind.APP
        )
    )

    fun findByNameOrKey(raw: String): InAppAppEntry? {
        val clean = raw.trim().lowercase(Locale.ROOT)
        if (clean.isBlank()) return null
        return entries
            .sortedByDescending { entry -> entry.aliases.maxOfOrNull { it.length } ?: 0 }
            .firstOrNull { entry ->
                entry.key == clean ||
                    entry.displayName.lowercase(Locale.ROOT) == clean ||
                    entry.aliases.any { alias -> alias == clean }
            }
    }

    fun inferFromUrl(url: String): InAppAppEntry? {
        val host = runCatching { Uri.parse(url).host?.lowercase(Locale.ROOT).orEmpty() }.getOrDefault("")
        if (host.isBlank()) return null
        return entries.firstOrNull { entry ->
            val entryHost = runCatching { Uri.parse(entry.homeUrl).host?.lowercase(Locale.ROOT).orEmpty() }.getOrDefault("")
            entryHost.isNotBlank() && (host == entryHost || host.endsWith(".$entryHost") || host.contains(entry.key.replace("_", "")))
        }
    }
}

data class ResolvedInAppTarget(
    val url: String,
    val title: String,
    val kind: InAppWindowKind,
    val appKey: String
)

object InAppUrlResolver {
    private val youtubeIdRegex = Regex("""(?:youtu\.be/|youtube\.com/(?:watch\?v=|embed/|shorts/|live/))([A-Za-z0-9_-]{6,15})""")
    private val bareDomainRegex = Regex("""^[a-z0-9-]+(?:\.[a-z0-9-]+)+(?:/\S*)?$""", RegexOption.IGNORE_CASE)

    fun resolve(rawInput: String, preferredKind: InAppWindowKind = InAppWindowKind.WEB): Pair<String, InAppWindowKind> {
        val full = resolveDetailed(rawInput, preferredKind.name.lowercase(Locale.ROOT))
        return full.url to full.kind
    }

    fun resolveDetailed(
        rawInput: String,
        kindOrAppHint: String = "web",
        preferredTitle: String = ""
    ): ResolvedInAppTarget {
        val trimmed = rawInput.trim()
        val hintLower = kindOrAppHint.trim().lowercase(Locale.ROOT)

        // Direct YouTube video link/ID
        val ytMatch = youtubeIdRegex.find(trimmed)
        if (ytMatch != null) {
            val videoId = ytMatch.groupValues[1]
            return ResolvedInAppTarget(
                url = "https://m.youtube.com/watch?v=$videoId",
                title = preferredTitle.ifBlank { "YouTube" },
                kind = InAppWindowKind.YOUTUBE,
                appKey = "youtube"
            )
        }

        // Full HTTPS/HTTP URL
        if (trimmed.startsWith("https://", ignoreCase = true) || trimmed.startsWith("http://", ignoreCase = true)) {
            val safeUrl = if (trimmed.startsWith("http://", ignoreCase = true)) {
                trimmed.replaceFirst("http://", "https://", ignoreCase = true)
            } else {
                trimmed
            }
            val matchedApp = InAppAppCatalog.inferFromUrl(safeUrl)
            val resolvedKind = matchedApp?.kind ?: when {
                safeUrl.contains("youtube.com", ignoreCase = true) || safeUrl.contains("youtu.be", ignoreCase = true) -> InAppWindowKind.YOUTUBE
                hintLower == "app" -> InAppWindowKind.APP
                else -> InAppWindowKind.WEB
            }
            val appKey = matchedApp?.key ?: runCatching { Uri.parse(safeUrl).host.orEmpty() }.getOrDefault("web").ifBlank { "web" }
            val title = preferredTitle.ifBlank { matchedApp?.displayName ?: appKey }
            return ResolvedInAppTarget(safeUrl, title, resolvedKind, appKey)
        }

        // Known app hint (youtube, spotify, tiktok, instagram, wikipedia, etc.)
        val catalogByHint = InAppAppCatalog.findByNameOrKey(hintLower)
        if (catalogByHint != null) {
            val cleanedQuery = stripAppPrefix(trimmed, catalogByHint)
            val url = if (cleanedQuery.isBlank()) {
                catalogByHint.homeUrl
            } else {
                String.format(catalogByHint.searchUrlTemplate, Uri.encode(cleanedQuery))
            }
            val title = preferredTitle.ifBlank {
                if (cleanedQuery.isBlank()) catalogByHint.displayName
                else "${catalogByHint.displayName} · ${cleanedQuery.take(22)}"
            }
            return ResolvedInAppTarget(url, title, catalogByHint.kind, catalogByHint.key)
        }

        // Known app directly named in rawInput
        val catalogByText = InAppAppCatalog.findByNameOrKey(trimmed)
        if (catalogByText != null) {
            return ResolvedInAppTarget(
                url = catalogByText.homeUrl,
                title = preferredTitle.ifBlank { catalogByText.displayName },
                kind = catalogByText.kind,
                appKey = catalogByText.key
            )
        }

        // Bare domain like "openai.com" or "github.com/user"
        if (bareDomainRegex.matches(trimmed) && !trimmed.contains(' ')) {
            val url = "https://$trimmed"
            val matchedApp = InAppAppCatalog.inferFromUrl(url)
            val key = matchedApp?.key ?: trimmed.substringBefore('/').lowercase(Locale.ROOT)
            return ResolvedInAppTarget(
                url = url,
                title = preferredTitle.ifBlank { matchedApp?.displayName ?: trimmed.substringBefore('/') },
                kind = matchedApp?.kind ?: InAppWindowKind.WEB,
                appKey = key
            )
        }

        // Any unknown app name / query stays inside C.A.P.I.T.A.I.N. via fast search window
        val fallbackKey = if (hintLower.isNotBlank() && hintLower != "web") hintLower else "web_${trimmed.lowercase(Locale.ROOT).take(16).replace(Regex("[^a-z0-9]+"), "_")}"
        val fallbackTitle = preferredTitle.ifBlank { trimmed.take(26) }
        return ResolvedInAppTarget(
            url = "https://www.google.com/search?q=${Uri.encode(trimmed)}",
            title = fallbackTitle,
            kind = if (hintLower == "app") InAppWindowKind.APP else InAppWindowKind.WEB,
            appKey = fallbackKey
        )
    }

    private fun stripAppPrefix(raw: String, app: InAppAppEntry): String {
        var result = raw.trim()
        val lower = result.lowercase(Locale.ROOT)
        if (lower == app.key || lower == app.displayName.lowercase(Locale.ROOT) || app.aliases.any { it == lower }) {
            return ""
        }
        val names = (app.aliases + app.key + app.displayName.lowercase(Locale.ROOT))
            .distinct()
            .sortedByDescending { it.length }
        for (name in names) {
            val rx = Regex("^${Regex.escape(name)}\\s+", RegexOption.IGNORE_CASE)
            if (rx.containsMatchIn(result)) {
                result = result.replaceFirst(rx, "").trim()
                break
            }
        }
        return result
    }
}
