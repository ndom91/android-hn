package app.hn2.ui.settings

import android.content.Context
import android.media.MediaPlayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.hn2.BuildConfig
import app.hn2.data.VoiceEngine
import app.hn2.data.VoiceSettings
import app.hn2.listen.VoiceModel
import app.hn2.listen.VoiceOption
import app.hn2.listen.createSpeechEngine
import app.hn2.listen.fallbackAfterDeleting
import app.hn2.listen.isUsing
import app.hn2.listen.models
import app.hn2.listen.voiceOptions
import app.hn2.settings
import app.hn2.util.runSuspendCatching
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val settings = context.settings
    val scope = rememberCoroutineScope()
    val voice by settings.voice.collectAsStateWithLifecycle()
    var deletions by remember { mutableIntStateOf(0) }
    val downloads = VoiceModel.entries.associateWith { rememberDownloadState(it, deletions) }
    // Reload the voice list whenever a download finishes or is deleted.
    val installed = downloads.filterValues { it == DownloadState.Installed }.keys
    val options = rememberVoiceOptions(voice.engine, installed)
    var confirmDelete by remember { mutableStateOf<VoiceModel?>(null) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text("Voice") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // The fdroid build has only the system engine, so there's nothing to choose or download.
            if (BuildConfig.NEURAL_VOICES) {
                SectionLabel("Engine")
                SettingsCard {
                    VoiceEngine.entries.forEach { engine ->
                        val ready = engine.models.isEmpty() || engine.models.any { it in installed }
                        ListItem(
                            supportingContent = { Text(engine.description) },
                            leadingContent = { RadioButton(selected = engine == voice.engine, onClick = null) },
                            trailingContent = if (ready) null else {
                                { Text("Not downloaded", style = MaterialTheme.typography.labelMedium) }
                            },
                            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            modifier = Modifier.selectable(
                                selected = engine == voice.engine,
                                role = Role.RadioButton,
                                onClick = { settings.setVoiceEngine(engine) },
                            ),
                        ) {
                            Text(engine.label)
                        }
                    }
                }
            } else {
                Text(
                    "For natural voices that run on your phone, install a text-to-speech app such as " +
                        "SherpaTTS and choose it in Android's text-to-speech settings.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                )
            }

            SectionLabel("Voice")
            val missing = voice.engine.models.isNotEmpty() && voice.engine.models.none { it in installed }
            if (missing) {
                MissingVoiceCard(voice.engine, downloads)
            } else {
                VoicePicker(
                    options = options,
                    selected = voice.voice,
                    onSelect = { settings.setVoice(voice.engine, it) },
                )
                PreviewButton(voice)
            }

            if (BuildConfig.NEURAL_VOICES) {
                SectionLabel("Downloads")
                SettingsCard {
                    listOf(VoiceEngine.PIPER, VoiceEngine.KOKORO).forEach { engine ->
                        Text(
                            engine.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp, top = 12.dp),
                        )
                        engine.models.forEach { model ->
                            DownloadRow(
                                model = model,
                                state = downloads.getValue(model),
                                inUse = voice.isUsing(model, installed),
                                onDelete = { confirmDelete = model },
                            )
                        }
                    }
                }
                StorageUsed(installed)
            }
        }
    }

    confirmDelete?.let { model ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete ${model.label.substringBefore(" ·")}?") },
            text = {
                Text(
                    if (voice.isUsing(model, installed)) {
                        "Articles are read with this voice now. Without it, hn2 switches to " +
                            "${fallbackAfterDeleting(model, installed).label}. You can download it again later (${model.sizeMb} MB)."
                    } else {
                        "This frees ${model.sizeMb} MB. You can download it again later."
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = null
                    if (voice.voices[model.engine] == model.name) settings.setVoice(model.engine, null)
                    if (voice.engine == model.engine) settings.setVoiceEngine(fallbackAfterDeleting(model, installed))
                    scope.launch {
                        withContext(Dispatchers.IO) { model.delete(context) }
                        deletions++
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
        )
    }
}

private val VoiceEngine.description: String
    get() = when (this) {
        VoiceEngine.SYSTEM -> "Your phone's built-in voices. Nothing to download."
        VoiceEngine.PIPER -> "Natural voices that run on your phone, about 21 MB each. Quick on any phone."
        VoiceEngine.KOKORO -> "The most natural voices. One 333 MB download, best on recent phones."
    }

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.extraLarge) {
        Column(Modifier.padding(vertical = 4.dp)) { content() }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
    )
}

/** The engine's voices, or null while they load. They're reloaded when [key] changes. */
@Composable
fun rememberVoiceOptions(engine: VoiceEngine, key: Any? = null): List<VoiceOption>? {
    val context = LocalContext.current
    val options by produceState<List<VoiceOption>?>(null, engine, key) {
        value = runSuspendCatching { voiceOptions(context, engine) }.getOrDefault(emptyList())
    }
    return options
}

/** The label for the chosen voice, as the Settings screen's Voice row shows it. */
fun voiceSummary(voice: VoiceSettings, options: List<VoiceOption>?): String {
    val name = voice.voice?.let { id -> options?.firstOrNull { it.id == id }?.label } ?: "Default voice"
    return "${voice.engine.label} · $name"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VoicePicker(options: List<VoiceOption>?, selected: String?, onSelect: (String?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val label = selected?.let { id -> options?.firstOrNull { it.id == id }?.label } ?: "Default"
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it && options != null }) {
        OutlinedTextField(
            value = if (options == null) "Loading voices…" else label,
            onValueChange = {},
            readOnly = true,
            label = { Text("Voice") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, modifier = Modifier.exposedDropdownSize()) {
            DropdownMenuItem(text = { Text("Default") }, onClick = { onSelect(null); expanded = false })
            options.orEmpty().forEach { option ->
                DropdownMenuItem(text = { Text(option.label) }, onClick = { onSelect(option.id); expanded = false })
            }
        }
    }
}

/** Speaks a sample sentence with the chosen engine and voice, the same way articles are read. */
@Composable
private fun PreviewButton(voice: VoiceSettings) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val player = remember { mutableStateOf<MediaPlayer?>(null) }
    DisposableEffect(Unit) { onDispose { player.value?.release() } }

    FilledTonalButton(
        enabled = !busy,
        onClick = {
            busy = true
            error = null
            scope.launch {
                runSuspendCatching { play(context, voice, player) }.onFailure { error = it.message ?: "Couldn't play a preview" }
                busy = false
            }
        },
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Icon(Icons.Rounded.PlayArrow, null)
        Text("Preview", Modifier.padding(start = 8.dp))
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
}

private suspend fun play(context: Context, voice: VoiceSettings, player: androidx.compose.runtime.MutableState<MediaPlayer?>) {
    val file = File(context.cacheDir, "voice-preview.wav")
    createSpeechEngine(context, voice).use { engine ->
        file.delete()
        engine.synthesize("This is how stories from Hacker News will sound.", file)
    }
    player.value?.release()
    player.value = MediaPlayer().apply {
        setDataSource(file.path)
        prepare()
        start()
    }
}
