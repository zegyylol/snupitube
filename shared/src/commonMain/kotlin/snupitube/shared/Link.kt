package snupitube.shared

enum class Platform(val displayName: String, val domains: List<String>) {
    YOUTUBE("YouTube", listOf("youtube.com", "youtu.be")),
    TIKTOK("TikTok", listOf("tiktok.com")),
    INSTAGRAM("Instagram", listOf("instagram.com", "instagr.am")),
    FACEBOOK("Facebook", listOf("facebook.com", "fb.com", "fb.watch")),
    TWITCH("Twitch", listOf("twitch.tv")),
}

enum class ContentKind { VIDEO, TWITCH_VOD, TWITCH_CLIP }

data class Link(val url: String, val platform: Platform, val kind: ContentKind)

object Links {
    /** Acha o primeiro link suportado num texto colado ou compartilhado (o TikTok manda frase + link). */
    fun find(text: String): Link? {
        // Começa no "http": texto grudado antes do link (ex.: "veja:https://...") não pode ir junto para o yt-dlp.
        return URL_IN_TEXT.findAll(text).firstNotNullOfOrNull { parse(it.value.trimEnd('"', '\'', ')', '>', ',', '.')) }
            ?: text.trim().takeIf { it.isNotEmpty() && it.none(Char::isWhitespace) }?.let(::parse)
    }

    private val URL_IN_TEXT = Regex("https?://\\S+", RegexOption.IGNORE_CASE)

    /** Reconhece um link suportado. Retorna null para links de outros sites ou lives da Twitch. */
    fun parse(raw: String): Link? {
        val url = raw.trim()
        val noScheme = url.substringAfter("://", url)
        val hostEnd = noScheme.indexOfFirst { it in "/?#" }
        val authority = if (hostEnd < 0) noScheme else noScheme.substring(0, hostEnd)
        val host = authority.substringAfterLast('@').substringBefore(':').lowercase()
        val path = if (hostEnd < 0) "" else noScheme.substring(hostEnd).substringBefore('?').substringBefore('#')

        val platform = Platform.entries.firstOrNull { p ->
            p.domains.any { host == it || host.endsWith(".$it") }
        } ?: return null

        val kind = when {
            platform != Platform.TWITCH -> ContentKind.VIDEO
            host == "clips.twitch.tv" || "/clip/" in path -> ContentKind.TWITCH_CLIP
            path.startsWith("/videos/") -> ContentKind.TWITCH_VOD
            else -> return null // canal/live: fora do escopo
        }
        return Link(if ("://" in url) url else "https://$url", platform, kind)
    }
}
