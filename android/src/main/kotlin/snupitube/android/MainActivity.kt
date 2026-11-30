package snupitube.android

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    /** Texto recebido pelo menu "Compartilhar" de outro app. */
    private val sharedText = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        sharedText.value = intent.sharedText()

        // Android 13+: sem essa permissão a notificação de progresso não aparece (o download funciona igual).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
                .launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        Notifications.createChannels(this)
        Updater.schedulePeriodicCheck(this)
        lifecycleScope.launch { Updater.checkOnOpen(applicationContext) }

        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                DownloadScreen(sharedText = sharedText.value, onSharedTextConsumed = { sharedText.value = null })
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Voltou da tela "instalar apps desconhecidos" com a permissão liberada: segue a atualização.
        val state = Updater.state.value
        if (state is UpdateState.NeedsPermission && packageManager.canRequestPackageInstalls()) {
            lifecycleScope.launch { Updater.downloadAndInstall(applicationContext, state.info) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.sharedText()?.let { sharedText.value = it }
    }

    private fun Intent.sharedText(): String? =
        if (action == Intent.ACTION_SEND) getStringExtra(Intent.EXTRA_TEXT) else null
}
