package com.noches.chunkoidng.ui.screens.midi

import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.noches.chunkoidng.R
import com.noches.chunkoidng.ui.components.ChunkoidResponsiveContainer
import com.noches.chunkoidng.ui.components.ChunkoidSubPageTopBar
import com.noches.chunkoidng.ui.components.Md3eCardHeader
import com.noches.chunkoidng.ui.components.Md3eSectionCard
import com.noches.chunkoidng.ui.components.Md3eStatusBadge
import com.noches.chunkoidng.ui.theme.PillShape
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MidiConverterScreen(
    onNavigateBack: () -> Unit,
    viewModel: MidiConverterViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val scrollState = rememberScrollState()

    val stagedFiles by com.noches.chunkoidng.ui.navigation.AppNavigationRequests.stagedFilesByRoute.collectAsState()
    LaunchedEffect(stagedFiles["midi_converter"]?.requestId) {
        com.noches.chunkoidng.ui.navigation.AppNavigationRequests.consumeIncomingFile("midi_converter")?.let { payload ->
            viewModel.onMidiSelected(payload.uri, payload.displayName)
        }
    }

    val midiPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            var fileName = "music.mid"
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && nameIndex != -1) {
                    fileName = cursor.getString(nameIndex) ?: fileName
                }
            }
            viewModel.onMidiSelected(uri, fileName)
        }
    }

    val worldFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.onTargetWorldTreeSelected(uri)
        }
    }

    val worldArchiveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.onTargetWorldArchiveSelected(uri)
        }
    }

    val saveFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.saveOutputFile(uri) { success ->
                if (success) {
                    Toast.makeText(context, R.string.midi_conv_success, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    Scaffold(
        topBar = {
            ChunkoidSubPageTopBar(
                title = stringResource(R.string.midi_conv_title),
                onNavigateBack = onNavigateBack
            )
        }
    ) { innerPadding ->
        ChunkoidResponsiveContainer(modifier = Modifier.padding(innerPadding)) { hPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = hPadding, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Md3eSectionCard(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Md3eCardHeader(
                        title = if (uiState.selectedMidiName.isNotBlank()) uiState.selectedMidiName else stringResource(R.string.midi_conv_select_file),
                        subtitle = stringResource(R.string.midi_conv_select_file_desc),
                        icon = Icons.Outlined.MusicNote,
                        trailing = {
                            FilledTonalButton(
                                onClick = { midiPickerLauncher.launch(arrayOf("audio/midi", "audio/mid", "*/*")) },
                                shape = PillShape
                            ) {
                                Text(stringResource(R.string.common_select), maxLines = 1)
                            }
                        }
                    )

                    if (uiState.parsedSong != null) {
                        val parsed = uiState.parsedSong!!
                        val durationSec = parsed.durationMs / 1000
                        val min = durationSec / 60
                        val sec = durationSec % 60
                        val timeStr = "%02d:%02d".format(min, sec)

                        Md3eStatusBadge(
                            text = stringResource(
                                R.string.midi_conv_song_info,
                                parsed.title,
                                parsed.tracks.size,
                                parsed.notes.size,
                                timeStr
                            )
                        )
                    }
                }

                Md3eSectionCard {
                    Md3eCardHeader(
                        title = stringResource(R.string.midi_conv_tuning_options),
                        icon = Icons.Outlined.Tune
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(R.string.midi_conv_speed, uiState.ticksPerSecond),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Slider(
                            value = uiState.ticksPerSecond.toFloat(),
                            onValueChange = { viewModel.setTicksPerSecond(it.toDouble()) },
                            valueRange = 5f..20f,
                            steps = 14
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.midi_conv_auto_transpose),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Switch(
                            checked = uiState.autoTranspose,
                            onCheckedChange = { viewModel.setAutoTranspose(it) }
                        )
                    }
                }

                Md3eSectionCard {
                    Md3eCardHeader(
                        title = stringResource(R.string.midi_conv_export_mode),
                        icon = Icons.Outlined.Output
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        FilterChip(
                            selected = uiState.selectedExportMode == MidiExportMode.FLAT_WORLD,
                            onClick = { viewModel.setExportMode(MidiExportMode.FLAT_WORLD) },
                            label = { Text(stringResource(R.string.midi_mode_flat_world)) },
                            shape = PillShape
                        )
                        FilterChip(
                            selected = uiState.selectedExportMode == MidiExportMode.INJECT_WORLD,
                            onClick = { viewModel.setExportMode(MidiExportMode.INJECT_WORLD) },
                            label = { Text(stringResource(R.string.midi_mode_inject)) },
                            shape = PillShape
                        )
                        FilterChip(
                            selected = uiState.selectedExportMode == MidiExportMode.STRUCTURE,
                            onClick = { viewModel.setExportMode(MidiExportMode.STRUCTURE) },
                            label = { Text(stringResource(R.string.midi_mode_structure)) },
                            shape = PillShape
                        )
                        FilterChip(
                            selected = uiState.selectedExportMode == MidiExportMode.FUNCTION,
                            onClick = { viewModel.setExportMode(MidiExportMode.FUNCTION) },
                            label = { Text(stringResource(R.string.midi_mode_function)) },
                            shape = PillShape
                        )
                        FilterChip(
                            selected = uiState.selectedExportMode == MidiExportMode.NBS,
                            onClick = { viewModel.setExportMode(MidiExportMode.NBS) },
                            label = { Text(stringResource(R.string.midi_mode_nbs)) },
                            shape = PillShape
                        )
                    }

                    if (uiState.selectedExportMode == MidiExportMode.INJECT_WORLD) {
                        HorizontalDivider()
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (uiState.targetWorldName.isNotBlank()) uiState.targetWorldName else stringResource(R.string.midi_conv_select_world),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = stringResource(R.string.midi_conv_world_target_coord, uiState.coordX, uiState.coordY, uiState.coordZ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { worldFolderLauncher.launch(null) },
                                    modifier = Modifier.weight(1f),
                                    enabled = !uiState.isStagingWorld
                                ) {
                                    Text(stringResource(R.string.source_picker_folder_title), maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { worldArchiveLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                                    modifier = Modifier.weight(1f),
                                    enabled = !uiState.isStagingWorld
                                ) {
                                    Text(stringResource(R.string.source_picker_zip_title), maxLines = 1)
                                }
                            }

                            if (uiState.isStagingWorld) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Text(
                                        text = if (uiState.statusMessage.isNotBlank()) uiState.statusMessage else stringResource(R.string.midi_staging_world),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.midi_conv_auto_backup),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Switch(
                                checked = uiState.autoBackup,
                                onCheckedChange = { viewModel.setAutoBackup(it) }
                            )
                        }
                    }
                }

            if (uiState.isParsing) {
                Md3eSectionCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp
                        )
                        Text(
                            text = stringResource(R.string.midi_conv_parsing),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }

            if (uiState.isGenerating) {
                Md3eSectionCard {
                    Text(
                        text = if (uiState.statusMessage.isNotBlank()) uiState.statusMessage else stringResource(R.string.midi_conv_generating),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }

            if (uiState.errorMessage != null) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Error, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Text(
                            text = uiState.errorMessage ?: "",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            if (uiState.generatedFile != null) {
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.elevatedCardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column {
                                Text(
                                    text = stringResource(R.string.midi_conv_success),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = uiState.generatedFile?.name ?: "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }

                        Button(
                            onClick = {
                                val fileName = uiState.generatedFile?.name ?: "music_export"
                                saveFileLauncher.launch(fileName)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.Save, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.midi_conv_save_file))
                        }
                    }
                }
            }

            if (uiState.injectionResult != null) {
                val res = uiState.injectionResult!!
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.elevatedCardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                text = res.message,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        if (res.inGameCommand.isNotBlank()) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.surface
                            ) {
                                Text(
                                    text = res.inGameCommand,
                                    modifier = Modifier.padding(8.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Terminal,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = stringResource(R.string.midi_conv_logs_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (uiState.logs.isNotEmpty()) {
                            TextButton(onClick = { viewModel.clearLogs() }) {
                                Text(
                                    text = stringResource(R.string.midi_conv_clear_logs),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 96.dp, max = 220.dp),
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        val logScrollState = rememberScrollState()
                        LaunchedEffect(uiState.logs.size) {
                            if (uiState.logs.isNotEmpty()) {
                                logScrollState.animateScrollTo(logScrollState.maxValue)
                            }
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(logScrollState)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (uiState.logs.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.midi_conv_logs_empty),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                uiState.logs.forEach { logLine ->
                                    Text(
                                        text = logLine,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    if (uiState.selectedMidiUri == null) {
                        Toast.makeText(context, R.string.midi_conv_no_file, Toast.LENGTH_SHORT).show()
                    } else {
                        viewModel.generateAndExport()
                    }
                },
                enabled = !uiState.isGenerating && !uiState.isParsing && uiState.selectedMidiUri != null,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = PillShape
            ) {
                Icon(Icons.Outlined.Build, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.midi_conv_btn_generate),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
        }
    }
}
