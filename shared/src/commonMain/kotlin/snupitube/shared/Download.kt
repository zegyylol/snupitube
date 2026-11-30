package snupitube.shared

enum class OutputFormat(val extension: String, val isAudio: Boolean) {
    MP4("mp4", false),
    MOV("mov", false),
    WEBM("webm", false),
    MP3("mp3", true),
    WAV("wav", true),
    OGG("ogg", true);

    companion object {
        fun fromExtension(ext: String): OutputFormat? =
            entries.firstOrNull { it.extension == ext.trim().lowercase().removePrefix(".") }
    }
}

/** Trecho de um vídeo, em segundos. */
data class TimeRange(val startSeconds: Long, val endSeconds: Long) {
    init {
        require(startSeconds >= 0 && endSeconds > startSeconds) { "Trecho inválido: $startSeconds-$endSeconds" }
    }

    companion object {
        /** Aceita "inicio-fim", com cada lado em SS, MM:SS ou HH:MM:SS. */
        fun parse(text: String): TimeRange? {
            val parts = text.trim().split('-')
            if (parts.size != 2) return null
            val start = parseTime(parts[0]) ?: return null
            val end = parseTime(parts[1]) ?: return null
            return if (end > start) TimeRange(start, end) else null
        }

        private fun parseTime(text: String): Long? {
            val fields = text.trim().split(':')
            if (fields.size !in 1..3) return null
            val numbers = fields.map { it.toLongOrNull()?.takeIf { n -> n >= 0 } ?: return null }
            if (numbers.drop(1).any { it >= 60 }) return null
            return numbers.fold(0L) { acc, n -> acc * 60 + n }
        }
    }
}

/** Teto de resolução, pela menor dimensão (funciona com vídeo vertical). Sem vídeo abaixo, usa o mais próximo acima. */
enum class Quality(val label: String, val maxRes: Int?) {
    BEST("Melhor", null),
    P1080("1080p", 1080),
    P720("720p", 720),
    P480("480p", 480),
}

enum class Warning(val message: String) {
    SLOW_REENCODE("WEBM fora do YouTube exige recodificar o vídeo: vai demorar."),
    VERY_SLOW_REENCODE("WEBM em VOD completa recodifica horas de vídeo: prefira MP4 ou MOV."),
    LARGE_FILE("Arquivo grande (VOD 1080p60: ~3,3 GB por hora). Confira o espaço livre."),
}

data class DownloadRequest(
    val link: Link,
    val format: OutputFormat,
    val section: TimeRange? = null,
    /** Ignorada nos formatos de áudio. */
    val quality: Quality = Quality.BEST,
) {
    val isFullVod: Boolean get() = link.kind == ContentKind.TWITCH_VOD && section == null

    private val effectiveQuality get() = if (format.isAudio) Quality.BEST else quality

    /** Estável: o mesmo pedido usa a mesma pasta de trabalho, e um download interrompido continua de onde parou. */
    val jobId: String
        get() = "${format.extension}-${"${link.url}|$section|$effectiveQuality".hashCode().toUInt().toString(16)}"

    fun warnings(): List<Warning> = buildList {
        if (format == OutputFormat.WEBM && link.platform != Platform.YOUTUBE) {
            add(if (isFullVod) Warning.VERY_SLOW_REENCODE else Warning.SLOW_REENCODE)
        }
        if (format == OutputFormat.WAV || isFullVod) add(Warning.LARGE_FILE)
    }
}
