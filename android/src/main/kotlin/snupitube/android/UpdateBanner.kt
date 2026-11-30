package snupitube.android

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Aviso de nova versão no topo da tela. Some quando não há atualização. */
@Composable
fun UpdateBanner() {
    val state by Updater.state.collectAsState()
    if (state is UpdateState.None) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (val s = state) {
                is UpdateState.Available -> {
                    Text("Nova versão ${s.info.version} disponível", style = MaterialTheme.typography.titleSmall)
                    Text("%.0f MB · instala por cima, sem perder nada".format(s.info.size / 1e6))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = { scope.launch { Updater.downloadAndInstall(context.applicationContext, s.info) } }) {
                            Text("Atualizar")
                        }
                        TextButton(onClick = Updater::dismiss) { Text("Agora não") }
                    }
                }
                is UpdateState.Downloading -> {
                    Text("Baixando a versão ${s.info.version}… ${s.percent}%")
                    LinearProgressIndicator(progress = { s.percent / 100f }, modifier = Modifier.fillMaxWidth())
                }
                is UpdateState.NeedsPermission -> {
                    Text("Para atualizar, permita que o Snupitube instale apps. É pedido só uma vez.")
                    Button(onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")),
                        )
                    }) { Text("Abrir permissão") }
                }
                is UpdateState.Installing -> Text("Confirme a instalação da versão ${s.info.version}…")
                is UpdateState.Failed -> {
                    Text("Não deu para atualizar: ${s.message}", color = MaterialTheme.colorScheme.error)
                    Row {
                        s.info?.let { info ->
                            TextButton(onClick = { scope.launch { Updater.downloadAndInstall(context.applicationContext, info) } }) {
                                Text("Tentar de novo")
                            }
                        }
                        TextButton(onClick = Updater::dismiss) { Text("Fechar") }
                    }
                }
                UpdateState.None -> {}
            }
        }
    }
}
