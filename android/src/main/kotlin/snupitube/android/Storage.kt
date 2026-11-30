package snupitube.android

import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.coroutines.resume

/** Arquivo pronto: caminho mostrado ao usuário e o content:// para abrir em outro app. */
data class Published(val displayPath: String, val uri: Uri?, val mime: String)

/**
 * Onde os downloads acontecem e para onde vão.
 *
 * O yt-dlp baixa em Download/Snupitube/.trabalho (o Android 11+ deixa o app criar qualquer arquivo em Download
 * sem permissão). No fim, o resultado é RENOMEADO para Filmes/Música: mesmo armazenamento, sem cópia, então uma
 * VOD de 12 GB precisa de 12 GB livres e não de 24.
 */
object Storage {
    val MIME = mapOf(
        "mp4" to "video/mp4", "mov" to "video/quicktime", "webm" to "video/webm",
        "mp3" to "audio/mpeg", "wav" to "audio/wav", "ogg" to "audio/ogg",
    )

    fun mimeOf(file: File) = MIME[file.extension.lowercase()] ?: "application/octet-stream"

    private val root get() = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Snupitube")

    fun workDir(jobId: String): File {
        val base = File(root, ".trabalho")
        base.mkdirs()
        File(base, ".nomedia").let { if (!it.exists()) it.createNewFile() } // galeria não mostra parciais
        return File(base, jobId)
    }

    /** Move o arquivo pronto para Filmes/Snupitube ou Música/Snupitube e registra na galeria. */
    suspend fun publish(context: Context, file: File, isAudio: Boolean): Published {
        val mime = mimeOf(file)
        val folder = if (isAudio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES
        val dir = File(Environment.getExternalStoragePublicDirectory(folder), "Snupitube").apply { mkdirs() }
        val target = freeName(dir, file.name)
        if (!file.renameTo(target)) {
            // Não deveria acontecer (mesmo volume). Plano B: cópia pelo MediaStore.
            return MediaSaver.save(context, file, isAudio, mime)
        }
        return Published("$folder/Snupitube/${target.name}", scan(context, target, mime), mime)
    }

    /** Indexa na galeria e devolve o content:// do arquivo (null se o scanner não responder a tempo). */
    private suspend fun scan(context: Context, file: File, mime: String): Uri? = withTimeoutOrNull(10_000) {
        suspendCancellableCoroutine { continuation ->
            MediaScannerConnection.scanFile(context, arrayOf(file.path), arrayOf(mime)) { _, uri ->
                if (continuation.isActive) continuation.resume(uri)
            }
        }
    }

    /** Mesmo vídeo baixado de novo: "nome (2).mp4", sem apagar o anterior. */
    private fun freeName(dir: File, name: String): File {
        var candidate = File(dir, name)
        var n = 2
        while (candidate.exists()) {
            candidate = File(dir, "${name.substringBeforeLast('.')} ($n).${name.substringAfterLast('.')}")
            n++
        }
        return candidate
    }
}
