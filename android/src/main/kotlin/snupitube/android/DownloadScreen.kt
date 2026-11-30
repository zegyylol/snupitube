package snupitube.android

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.work.WorkInfo
import androidx.work.WorkManager
import snupitube.shared.DownloadRequest
import snupitube.shared.Links
import snupitube.shared.OutputFormat
import snupitube.shared.Quality
import snupitube.shared.TimeRange

@Composable
fun DownloadScreen(sharedText: String?, onSharedTextConsumed: () -> Unit) {
    val context = LocalContext.current
    val workManager = remember { WorkManager.getInstance(context) }
    var text by rememberSaveable { mutableStateOf("") }
    var format by rememberSaveable { mutableStateOf(OutputFormat.MP4) }
    var quality by rememberSaveable { mutableStateOf(Quality.BEST) }
    var useSection by rememberSaveable { mutableStateOf(false) }
    var start by rememberSaveable { mutableStateOf("") }
    var end by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(sharedText) {
        if (sharedText != null) {
            text = sharedText
            onSharedTextConsumed()
        }
    }

    val link = Links.find(text)
    val section = if (useSection) TimeRange.parse("$start-$end") else null
    val sectionInvalid = useSection && section == null
    val request = link?.takeUnless { sectionInvalid }?.let { DownloadRequest(it, format, section, quality) }
    val downloads by workManager.getWorkInfosByTagFlow(DownloadWorker.TAG).collectAsState(emptyList())
    val sorted = downloads.sortedByDescending(DownloadWorker::createdAt)

    // O formulário fica no topo da mesma lista: um download novo aparece logo abaixo de "Downloads".
    Scaffold { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text("Snupitube", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
            }
            item { UpdateBanner() }
            item {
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
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChipPicker("Vídeo", OutputFormat.entries.filterNot { it.isAudio }, format, { it.extension.uppercase() }) { format = it }
                    ChipPicker("Áudio", OutputFormat.entries.filter { it.isAudio }, format, { it.extension.uppercase() }) { format = it }
                    if (!format.isAudio) {
                        ChipPicker("Qualidade máxima", Quality.entries, quality, { it.label }) { quality = it }
                    }
                }
            }
            item {
                SectionPicker(
                    enabled = useSection, onEnabledChange = { useSection = it },
                    start = start, onStartChange = { start = it },
                    end = end, onEndChange = { end = it },
                    invalid = sectionInvalid && (start.isNotBlank() || end.isNotBlank()),
                )
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    request?.warnings()?.forEach {
                        Text("⚠ ${it.message}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    }
                    Button(
                        onClick = { request?.let { DownloadWorker.enqueue(context, it); text = "" } },
                        enabled = request != null,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Baixar ${format.extension.uppercase()}") }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Downloads", style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f).semantics { heading() })
                    if (downloads.any { it.state.isFinished }) {
                        TextButton(onClick = { workManager.pruneWork() }) { Text("Limpar concluídos") }
                    }
                }
            }
            items(sorted, key = { it.id }) { info -> DownloadItem(info, onCancel = { workManager.cancelWorkById(info.id) }) }
        }
    }
}

@Composable
private fun <T> ChipPicker(label: String, options: List<T>, selected: T, text: (T) -> String, onSelect: (T) -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { option ->
                FilterChip(selected = option == selected, onClick = { onSelect(option) }, label = { Text(text(option)) })
            }
        }
    }
}

@Composable
private fun SectionPicker(
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    start: String,
    onStartChange: (String) -> Unit,
    end: String,
    onEndChange: (String) -> Unit,
    invalid: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // A linha inteira liga/desliga (área de toque maior e um só controle para leitores de tela).
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().toggleable(value = enabled, role = Role.Switch, onValueChange = onEnabledChange),
        ) {
            Text("Baixar só um trecho", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Switch(checked = enabled, onCheckedChange = null)
        }
        if (enabled) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Início" to (start to onStartChange), "Fim" to (end to onEndChange)).forEach { (label, field) ->
                    OutlinedTextField(
                        value = field.first,
                        onValueChange = field.second,
                        label = { Text(label) },
                        placeholder = { Text("1:05:30") },
                        singleLine = true,
                        isError = invalid,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Text(
                if (invalid) "Use H:MM:SS ou MM:SS, com o fim depois do início" else "Formato H:MM:SS ou MM:SS",
                style = MaterialTheme.typography.bodySmall,
                color = if (invalid) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DownloadItem(info: WorkInfo, onCancel: () -> Unit) {
    val percent = info.progress.getInt(DownloadWorker.KEY_PROGRESS, -1)
    val stage = info.progress.getString(DownloadWorker.KEY_STAGE)
        ?.let { runCatching { DownloadWorker.Stage.valueOf(it) }.getOrNull() }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(DownloadWorker.labelOf(info), style = MaterialTheme.typography.bodyMedium, maxLines = 2)
            when (info.state) {
                WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> Text(DownloadWorker.Stage.QUEUED.text)
                WorkInfo.State.RUNNING -> {
                    if (percent >= 0) {
                        LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
                    } else if (stage != DownloadWorker.Stage.QUEUED) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val status = if (percent >= 0) "$percent%" else (stage ?: DownloadWorker.Stage.PREPARING).text
                        Text(status, modifier = Modifier.weight(1f))
                        TextButton(onClick = onCancel) { Text("Cancelar") }
                    }
                }
                WorkInfo.State.SUCCEEDED -> {
                    val context = LocalContext.current
                    val uri = info.outputData.getString(DownloadWorker.KEY_URI)
                    val mime = info.outputData.getString(DownloadWorker.KEY_MIME) ?: "*/*"
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("✓ Salvo em ${info.outputData.getString(DownloadWorker.KEY_SAVED)}", modifier = Modifier.weight(1f))
                        if (uri != null) {
                            TextButton(onClick = {
                                context.startActivity(Notifications.openWithChooser(context, Uri.parse(uri), mime))
                            }) { Text("Abrir") }
                        }
                    }
                }
                WorkInfo.State.FAILED -> Text(
                    "Falhou: ${info.outputData.getString(DownloadWorker.KEY_ERROR)?.lines()?.lastOrNull { it.isNotBlank() }}",
                    color = MaterialTheme.colorScheme.error,
                )
                WorkInfo.State.CANCELLED -> Text("Cancelado")
            }
        }
    }
}
