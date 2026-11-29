package snupitube.android

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/** Copia o resultado para Filmes/Snupitube ou Música/Snupitube, onde aparece na galeria e nos players. */
object MediaSaver {
    private val MIME = mapOf(
        "mp4" to "video/mp4", "mov" to "video/quicktime", "webm" to "video/webm",
        "mp3" to "audio/mpeg", "wav" to "audio/wav", "ogg" to "audio/ogg",
    )

    /** Retorna a pasta onde o arquivo ficou, para mostrar ao usuário. */
    fun save(context: Context, file: File, isAudio: Boolean): String {
        val folder = (if (isAudio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES) + "/Snupitube"
        val collection = if (isAudio) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
            put(MediaStore.MediaColumns.MIME_TYPE, MIME[file.extension.lowercase()] ?: "application/octet-stream")
            put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(collection, values) ?: error("Não consegui criar o arquivo em $folder")
        try {
            // shortcut: copiar exige 2x de espaço (12 GB numa VOD completa). Fase 2: pasta escolhida via SAF.
            resolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out, 1 shl 20) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        file.delete()
        return "$folder/${file.name}"
    }
}
