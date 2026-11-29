package snupitube.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.work.WorkInfo
import androidx.work.WorkManager
import snupitube.shared.DownloadRequest
import snupitube.shared.Links
import snupitube.shared.OutputFormat

@Composable
fun DownloadScreen(sharedText: String?, onSharedTextConsumed: () -> Unit) {
    val context = LocalContext.current
    val workManager = remember { WorkManager.getInstance(context) }
    var text by rememberSaveable { mutableStateOf("") }
    var format by rememberSaveable { mutableStateOf(OutputFormat.MP4) }

    LaunchedEffect(sharedText) {
        if (sharedText != null) {
            text = sharedText
            onSharedTextConsumed()
        }
    }

    val link = Links.find(text)
    val request = link?.let { DownloadRequest(it, format) }
    val downloads by workManager.getWorkInfosByTagFlow(DownloadWorker.TAG).collectAsState(emptyList())

    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Snupitube", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })

            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Link do vídeo") },
                supportingText = {
                    Text(
                        when {
                            text.isBlank() -> "Cole um link ou use \"Compartilhar\" no app do vídeo"
                            link == null -> "Link não suportado"
                            else -> "${link.platform.displayName} reconhecido"
                        },
                    )
                },
                isError = text.isNotBlank() && link == null,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            FormatPicker("Vídeo", OutputFormat.entries.filterNot { it.isAudio }, format) { format = it }
            FormatPicker("Áudio", OutputFormat.entries.filter { it.isAudio }, format) { format = it }

            request?.warnings()?.forEach {
                Text("⚠ ${it.message}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }

            Button(
                onClick = { request?.let { DownloadWorker.enqueue(context, it); text = "" } },
                enabled = request != null,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Baixar ${format.extension.uppercase()}") }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Downloads", style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f).semantics { heading() })
                if (downloads.any { it.state.isFinished }) {
                    TextButton(onClick = { workManager.pruneWork() }) { Text("Limpar concluídos") }
                }
            }

            // Download novo entra no topo: rola até ele (senão a lista fica presa no item que estava visível).
            val listState = rememberLazyListState()
            LaunchedEffect(downloads.size) { listState.animateScrollToItem(0) }
            LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(downloads.sortedByDescending(DownloadWorker::createdAt), key = { it.id }) { DownloadItem(it, onCancel = { workManager.cancelWorkById(it.id) }) }
            }
        }
    }
}

@Composable
private fun FormatPicker(
    label: String,
    options: List<OutputFormat>,
    selected: OutputFormat,
    onSelect: (OutputFormat) -> Unit,
) {
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { option ->
                FilterChip(
                    selected = option == selected,
                    onClick = { onSelect(option) },
                    label = { Text(option.extension.uppercase()) },
                )
            }
        }
    }
}

@Composable
private fun DownloadItem(info: WorkInfo, onCancel: () -> Unit) {
    val label = info.tags.firstOrNull { it.startsWith("label:") }?.removePrefix("label:") ?: "Download"
    val percent = info.progress.getInt(DownloadWorker.KEY_PROGRESS, -1)

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
            when (info.state) {
                WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> Text("Na fila")
                WorkInfo.State.RUNNING -> {
                    if (percent <= 0) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (percent <= 0) "Preparando…" else "$percent%", modifier = Modifier.weight(1f))
                        TextButton(onClick = onCancel) { Text("Cancelar") }
                    }
                }
                WorkInfo.State.SUCCEEDED -> Text("✓ Salvo em ${info.outputData.getString(DownloadWorker.KEY_SAVED)}")
                WorkInfo.State.FAILED -> Text(
                    "Falhou: ${info.outputData.getString(DownloadWorker.KEY_ERROR)?.lines()?.lastOrNull { it.isNotBlank() }}",
                    color = MaterialTheme.colorScheme.error,
                )
                WorkInfo.State.CANCELLED -> Text("Cancelado")
            }
        }
    }
}
