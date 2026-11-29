package snupitube.poc

import snupitube.shared.DownloadRequest
import snupitube.shared.Links
import snupitube.shared.OutputFormat
import snupitube.shared.TimeRange
import snupitube.shared.YtDlpArgs
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.system.exitProcess

private const val USAGE = """Uso: <link> <formato> [inicio-fim] [--simular]
  formato: mp4, mov, webm, mp3, wav, ogg
  trecho:  00:10:00-00:12:30 (opcional)"""

fun main(args: Array<String>) {
    val simulate = "--simular" in args
    val rest = args.filter { it != "--simular" }
    if (rest.size !in 2..3) fail(USAGE)

    val link = Links.parse(rest[0]) ?: fail("Link não suportado: ${rest[0]}")
    val format = OutputFormat.fromExtension(rest[1]) ?: fail("Formato inválido: ${rest[1]}\n$USAGE")
    val section = rest.getOrNull(2)?.let { TimeRange.parse(it) ?: fail("Trecho inválido: $it") }

    val request = DownloadRequest(link, format, section)
    println("Plataforma: ${link.platform} (${link.kind})")
    request.warnings().forEach { println("AVISO: ${it.message}") }

    val outputDir = File("downloads")
    val workDir = File(outputDir, ".trabalho/${request.jobId}")
    val ytDlp = System.getenv("YTDLP") ?: "yt-dlp"
    // --newline: progresso linha a linha, senão o Gradle não mostra nada até o fim.
    val command = listOf(ytDlp, "--newline") + YtDlpArgs.build(request, workDir.path)
    println("> " + command.joinToString(" ") { if (' ' in it) "\"$it\"" else it })
    if (simulate) return

    workDir.mkdirs()
    val process = try {
        ProcessBuilder(command).redirectErrorStream(true).start()
    } catch (e: IOException) {
        fail("Não consegui executar '$ytDlp'. Instale o yt-dlp ou defina a variável YTDLP. (${e.message})")
    }
    process.inputStream.bufferedReader().forEachLine(::println)
    val exitCode = process.waitFor()
    // Em caso de falha, a pasta de trabalho fica: rodar de novo continua o download.
    if (exitCode == 0) {
        workDir.listFiles().orEmpty().filter { it.isFile }.forEach { file ->
            val target = File(outputDir, file.name)
            Files.move(file.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            println("Salvo: ${target.path}")
        }
        workDir.deleteRecursively()
    }
    exitProcess(exitCode)
}

private fun fail(message: String): Nothing {
    System.err.println(message)
    exitProcess(1)
}
