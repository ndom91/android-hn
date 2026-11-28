package app.hn2.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkInfo
import androidx.work.WorkManager
import app.hn2.data.VoiceEngine
import app.hn2.listen.VoiceDownloadWorker
import app.hn2.listen.VoiceModel
import app.hn2.listen.models
import app.hn2.settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Shown instead of the voice picker when the chosen engine has nothing downloaded yet. */
@Composable
internal fun MissingVoiceCard(engine: VoiceEngine, downloads: Map<VoiceModel, DownloadState>) {
    val context = LocalContext.current
    val first = engine.models.first()
    val downloading = engine.models.any { downloads[it] is DownloadState.Downloading }
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.extraLarge) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                when {
                    downloading -> "${engine.label} is downloading. You can leave this screen; it carries on."
                    engine.models.size > 1 -> "${engine.label} needs a voice. Download one below, or start with ${first.label.substringBefore(" ·")}."
                    else -> "${engine.label} needs a one-time download of ${first.sizeMb} MB."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            if (!downloading) {
                Button(onClick = { VoiceDownloadWorker.start(context, first) }) {
                    Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
                    Text(
                        if (engine.models.size > 1) "Download ${first.label.substringBefore(" ·")} (${first.sizeMb} MB)" else "Download (${first.sizeMb} MB)",
                        Modifier.padding(start = 8.dp),
                    )
                }
            }
        }
    }
}

/** How much space downloaded voices take, measured from the files. */
@Composable
internal fun StorageUsed(installed: Set<VoiceModel>) {
    val context = LocalContext.current
    val bytes by produceState(0L, installed) {
        value = withContext(Dispatchers.IO) {
            installed.sumOf { model -> model.dir(context).walkTopDown().filter { it.isFile }.sumOf { it.length() } }
        }
    }
    if (installed.isNotEmpty() && bytes > 0) {
        Text(
            "Downloaded voices use ${bytes / 1_000_000} MB on this phone.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}

internal sealed interface DownloadState {
    data object NotDownloaded : DownloadState
    data class Downloading(val progress: Float) : DownloadState
    data class Failed(val message: String) : DownloadState
    data object Installed : DownloadState
}

/** Follows [model]'s download in WorkManager. [deletions] changes after a delete, to re-check the files. */
@Composable
internal fun rememberDownloadState(model: VoiceModel, deletions: Int): DownloadState {
    val context = LocalContext.current
    val work = remember(model) {
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(VoiceDownloadWorker.workName(model))
    }
    val infos by work.collectAsStateWithLifecycle(initialValue = emptyList())
    val info = infos.lastOrNull()
    return remember(info, deletions) {
        when {
            info?.state == WorkInfo.State.RUNNING || info?.state == WorkInfo.State.ENQUEUED ->
                DownloadState.Downloading(info.progress.getFloat(VoiceDownloadWorker.KEY_PROGRESS, 0f))
            model.isInstalled(context) -> DownloadState.Installed
            info?.state == WorkInfo.State.FAILED ->
                DownloadState.Failed(info.outputData.getString(VoiceDownloadWorker.KEY_ERROR) ?: "Download failed")
            else -> DownloadState.NotDownloaded
        }
    }
}

@Composable
internal fun DownloadRow(model: VoiceModel, state: DownloadState, inUse: Boolean, onDelete: () -> Unit) {
    val context = LocalContext.current
    ListItem(
        supportingContent = {
            when (state) {
                DownloadState.NotDownloaded -> Text("${model.sizeMb} MB")
                is DownloadState.Downloading -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Downloading… ${(state.progress * 100).toInt()}%")
                    LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
                }
                is DownloadState.Failed -> Text(state.message, color = MaterialTheme.colorScheme.error)
                DownloadState.Installed -> Text(
                    if (inUse) "In use · ${model.sizeMb} MB" else "Downloaded · ${model.sizeMb} MB",
                    color = if (inUse) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        trailingContent = {
            when (state) {
                DownloadState.NotDownloaded ->
                    IconButton(onClick = { VoiceDownloadWorker.start(context, model) }) {
                        Icon(Icons.Rounded.Download, "Download ${model.label}")
                    }
                is DownloadState.Failed ->
                    IconButton(onClick = { VoiceDownloadWorker.start(context, model) }) {
                        Icon(Icons.Rounded.Refresh, "Retry downloading ${model.label}")
                    }
                is DownloadState.Downloading ->
                    IconButton(onClick = { VoiceDownloadWorker.cancel(context, model) }) {
                        Icon(Icons.Rounded.Close, "Cancel download")
                    }
                DownloadState.Installed ->
                    IconButton(onClick = onDelete) { Icon(Icons.Rounded.DeleteOutline, "Delete ${model.label}") }
            }
        },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Text(model.label)
    }
}
