package snupitube.android

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import snupitube.shared.Updates
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class UpdateInfo(val version: String, val apkName: String, val apkUrl: String, val sha256: String?, val size: Long)

sealed interface UpdateState {
    data object None : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class Downloading(val info: UpdateInfo, val percent: Int) : UpdateState
    /** O Android exige que o usuário libere "instalar apps desconhecidos" para o Snupitube uma vez. */
    data class NeedsPermission(val info: UpdateInfo) : UpdateState
    data class Installing(val info: UpdateInfo) : UpdateState
    data class Failed(val info: UpdateInfo?, val message: String) : UpdateState
}

/**
 * Atualização pelo próprio app, a partir do GitHub Releases: verifica, baixa o APK da arquitetura do celular,
 * confere o SHA-256 publicado pelo GitHub e entrega ao instalador do Android. O Android só aceita a atualização se
 * o APK for assinado com a mesma chave do app instalado.
 */
object Updater {
    private const val PREFS = "updater"
    private const val LAST_CHECK = "last_check"
    private const val NOTIFIED = "notified_version"
    private const val CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L

    private val _state = MutableStateFlow<UpdateState>(UpdateState.None)
    val state: StateFlow<UpdateState> = _state

    /** Debug compara com 0.0.0 para dar para testar o fluxo inteiro instalando a versão publicada. */
    private lateinit var currentVersion: String

    private fun init(context: Context) {
        if (::currentVersion.isInitialized) return
        val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        currentVersion = if (debuggable) "0.0.0"
        else context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.0.0"
    }

    fun schedulePeriodicCheck(context: Context) {
        val work = PeriodicWorkRequestBuilder<UpdateCheckWorker>(12, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("update-check", ExistingPeriodicWorkPolicy.KEEP, work)
    }

    /** Ao abrir o app: verifica no máximo a cada 6 h (a API do GitHub limita 60 consultas por hora por IP). */
    suspend fun checkOnOpen(context: Context) {
        init(context)
        if (_state.value !is UpdateState.None) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - prefs.getLong(LAST_CHECK, 0) < CHECK_INTERVAL_MS) return
        runCatching { fetchLatest() }.onSuccess { info ->
            prefs.edit().putLong(LAST_CHECK, now).apply()
            if (info != null) _state.value = UpdateState.Available(info)
        }
    }

    /** Usado pelo [UpdateCheckWorker]: notifica uma vez por versão. */
    suspend fun checkInBackground(context: Context) {
        init(context)
        val info = fetchLatest() ?: return
        _state.value = UpdateState.Available(info)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getString(NOTIFIED, null) != info.version) {
            Notifications.updateAvailable(context, info.version)
            prefs.edit().putString(NOTIFIED, info.version).apply()
        }
    }

    /** Release publicada (não rascunho) mais nova que a instalada, com APK para este celular. */
    private suspend fun fetchLatest(): UpdateInfo? = withContext(Dispatchers.IO) {
        val releases = JSONArray(fetch(Updates.RELEASES_API) { it.inputStream.bufferedReader().readText() })
        (0 until releases.length()).map { releases.getJSONObject(it) }
            .filter { !it.optBoolean("draft") && Updates.isNewer(it.optString("tag_name"), currentVersion) }
            .sortedWith { a, b ->
                when {
                    Updates.isNewer(a.optString("tag_name"), b.optString("tag_name")) -> -1
                    Updates.isNewer(b.optString("tag_name"), a.optString("tag_name")) -> 1
                    else -> 0
                }
            }
            .firstNotNullOfOrNull { release ->
                val assets = release.optJSONArray("assets") ?: return@firstNotNullOfOrNull null
                val byName = (0 until assets.length()).map { assets.getJSONObject(it) }.associateBy { it.optString("name") }
                val name = Updates.pickApk(byName.keys.toList(), Build.SUPPORTED_ABIS.toList()) ?: return@firstNotNullOfOrNull null
                val asset = byName.getValue(name)
                UpdateInfo(
                    version = release.optString("tag_name").removePrefix("v"),
                    apkName = name,
                    apkUrl = asset.optString("browser_download_url"),
                    sha256 = asset.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:"),
                    size = asset.optLong("size"),
                )
            }
    }

    /** Botão "Atualizar": baixa, confere e abre o instalador do Android. */
    suspend fun downloadAndInstall(context: Context, info: UpdateInfo) {
        if (!context.packageManager.canRequestPackageInstalls()) {
            _state.value = UpdateState.NeedsPermission(info)
            return
        }
        try {
            val apk = download(context, info)
            _state.value = UpdateState.Installing(info)
            install(context, apk)
        } catch (e: Exception) {
            _state.value = UpdateState.Failed(info, e.message ?: e.toString())
        }
    }

    private suspend fun download(context: Context, info: UpdateInfo): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "atualizacao").apply { deleteRecursively(); mkdirs() }
        val file = File(dir, info.apkName)
        val digest = MessageDigest.getInstance("SHA-256")
        fetch(info.apkUrl) { connection ->
            val total = connection.contentLengthLong.takeIf { it > 0 } ?: info.size
            connection.inputStream.use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(1 shl 16)
                    var done = 0L
                    var lastPercent = -1
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        digest.update(buffer, 0, n)
                        done += n
                        val percent = if (total > 0) (done * 100 / total).toInt() else 0
                        if (percent != lastPercent) {
                            lastPercent = percent
                            _state.value = UpdateState.Downloading(info, percent)
                        }
                    }
                }
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        if (info.sha256 != null && !actual.equals(info.sha256, ignoreCase = true)) {
            file.delete()
            error("O arquivo baixado não confere com o publicado (SHA-256). Atualização cancelada.")
        }
        file
    }

    private fun install(context: Context, apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            session.openWrite("base.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            // MUTABLE: o sistema preenche o resultado nos extras.
            val callback = PendingIntent.getBroadcast(
                context, sessionId, Intent(context, InstallResultReceiver::class.java),
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            session.commit(callback.intentSender)
        }
    }

    internal fun onInstallFailed(message: String) {
        val info = (_state.value as? UpdateState.Installing)?.info
        _state.value = UpdateState.Failed(info, message)
    }

    fun dismiss() {
        _state.value = UpdateState.None
    }

    private fun <T> fetch(url: String, read: (HttpURLConnection) -> T): T {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "Snupitube-Android")
        }
        try {
            if (connection.responseCode !in 200..299) error("GitHub respondeu ${connection.responseCode}")
            return read(connection)
        } finally {
            connection.disconnect()
        }
    }
}

class UpdateCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result =
        runCatching { Updater.checkInBackground(applicationContext) }.fold({ Result.success() }, { Result.retry() })
}
