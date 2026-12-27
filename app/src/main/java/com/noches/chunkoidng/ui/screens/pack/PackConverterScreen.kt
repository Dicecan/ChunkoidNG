package com.noches.chunkoidng.ui.screens.pack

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
import com.noches.chunkoidng.ui.components.Md3eSegmentOption
import com.noches.chunkoidng.ui.components.Md3eSegmentedSwitch
import com.noches.chunkoidng.ui.components.Md3eStatusBadge
import com.noches.chunkoidng.ui.theme.PillShape
import com.noches.chunkoidng.core.pack.BedrockEngineVersion
import com.noches.chunkoidng.core.pack.PackPlatform

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PackConverterScreen(
    onNavigateBack: () -> Unit,
    viewModel: PackConverterViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val scrollState = rememberScrollState()

    val stagedFiles by com.noches.chunkoidng.ui.navigation.AppNavigationRequests.stagedFilesByRoute.collectAsState()
    LaunchedEffect(stagedFiles["pack_converter"]?.requestId) {
        com.noches.chunkoidng.ui.navigation.AppNavigationRequests.consumeIncomingFile("pack_converter")?.let { payload ->
            viewModel.onPackSelected(payload.uri, payload.displayName, payload.sizeBytes)
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            var fileName = "pack.zip"
            var fileSize = 0L
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (cursor.moveToFirst()) {
                    if (nameIndex != -1) fileName = cursor.getString(nameIndex) ?: fileName
                    if (sizeIndex != -1) fileSize = cursor.getLong(sizeIndex)
                }
            }
            viewModel.onPackSelected(uri, fileName, fileSize)
        }
    }

    val saveFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.saveConvertedPack(uri) { success ->
                if (success) {
                    Toast.makeText(context, R.string.pack_conv_success, Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, R.string.pack_conv_save_failed, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    Scaffold(
        topBar = {
            ChunkoidSubPageTopBar(
                title = stringResource(R.string.pack_conv_title),
                onNavigateBack = onNavigateBack,
                showHistoryAction = false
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
                        title = if (uiState.selectedPackName.isNotBlank()) uiState.selectedPackName else stringResource(R.string.pack_conv_select_file),
                        subtitle = if (uiState.selectedPackSizeBytes > 0) {
                            val sizeMb = uiState.selectedPackSizeBytes.toDouble() / (1024.0 * 1024.0)
                            "%.2f MB".format(sizeMb)
                        } else {
                            stringResource(R.string.pack_conv_select_file_desc)
                        },
                        icon = Icons.Outlined.FolderZip,
                        trailing = {
                            FilledTonalButton(
                                onClick = { filePickerLauncher.launch(arrayOf("*/*")) },
                                shape = PillShape
                            ) {
                                Text(stringResource(R.string.common_select), maxLines = 1)
                            }
                        }
                    )

                    if (uiState.detectedPlatform != null) {
                        Md3eStatusBadge(
                            text = stringResource(
                                R.string.pack_conv_detected_platform,
                                uiState.detectedPlatform?.name ?: "Unknown"
                            )
                        )
                    }
                }

                Md3eSectionCard {
                    Md3eCardHeader(
                        title = stringResource(R.string.version_picker_title),
                        icon = Icons.Outlined.SwapHoriz
                    )

                    Md3eSegmentedSwitch(
                        options = listOf(
                            Md3eSegmentOption(PackPlatform.BEDROCK, stringResource(R.string.pack_conv_direction_java_to_bedrock)),
                            Md3eSegmentOption(PackPlatform.JAVA, stringResource(R.string.pack_conv_direction_bedrock_to_java))
                        ),
                        selectedValue = uiState.targetPlatform,
                        onSelect = { target ->
                            if (target == PackPlatform.BEDROCK) {
                                viewModel.setDirection(PackPlatform.JAVA, PackPlatform.BEDROCK)
                            } else {
                                viewModel.setDirection(PackPlatform.BEDROCK, PackPlatform.JAVA)
                            }
                        }
                    )

                    if (uiState.targetPlatform == PackPlatform.BEDROCK) {
                        Text(
                            text = stringResource(R.string.pack_conv_target_version),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            for (ver in BedrockEngineVersion.ALL.take(3)) {
                                FilterChip(
                                    selected = uiState.targetBedrockVersion == ver,
                                    onClick = { viewModel.setTargetBedrockVersion(ver) },
                                    label = { Text("v${ver.toVersionString()}") },
                                    shape = PillShape
                                )
                            }
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.pack_conv_target_java_format),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            for (fmt in listOf(34, 15, 12)) {
                                FilterChip(
                                    selected = uiState.targetJavaFormat == fmt,
                                    onClick = { viewModel.setTargetJavaFormat(fmt) },
                                    label = { Text("Format $fmt") },
                                    shape = PillShape
                                )
                            }
                        }
                    }
                }

                Md3eSectionCard {
                    Md3eCardHeader(
                        title = stringResource(R.string.feature_res_badge),
                        icon = Icons.Outlined.Tune
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.pack_conv_opt_atlases), style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = uiState.generateAtlases,
                            onCheckedChange = { viewModel.toggleGenerateAtlases(it) }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.pack_conv_opt_flipbook), style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = uiState.convertAnimations,
                            onCheckedChange = { viewModel.toggleConvertAnimations(it) }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.pack_conv_opt_lang), style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = uiState.convertLang,
                            onCheckedChange = { viewModel.toggleConvertLang(it) }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.pack_conv_opt_sounds), style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = uiState.convertSounds,
                            onCheckedChange = { viewModel.toggleConvertSounds(it) }
                        )
                    }
                }

                if (uiState.isConverting) {
                    Md3eSectionCard {
                        Text(
                            text = uiState.currentStepText.ifBlank { stringResource(R.string.pack_conv_converting) },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        if (uiState.progressTotal > 0) {
                            LinearProgressIndicator(
                                progress = { (uiState.progressCurrent.toFloat() / uiState.progressTotal.toFloat()).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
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

            if (uiState.convertedFile != null) {
                Md3eSectionCard(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text(
                                text = stringResource(R.string.pack_conv_success),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = stringResource(R.string.pack_conv_success_desc, uiState.filesConvertedCount),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }

                    Button(
                        onClick = {
                            val ext = if (uiState.targetPlatform == PackPlatform.BEDROCK) "mcpack" else "zip"
                            val safeName = uiState.selectedPackName
                                .substringBeforeLast('.', uiState.selectedPackName)
                                .replace(Regex("[^A-Za-z0-9._ -]"), "_")
                                .trim()
                                .trim('.')
                                .take(80)
                                .ifBlank { "pack" }
                            val defaultName = "${safeName}_converted.$ext"
                            saveFileLauncher.launch(defaultName)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = PillShape
                    ) {
                        Icon(Icons.Outlined.Save, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.pack_conv_save_pack))
                    }
                }
            }

            Button(
                onClick = {
                    if (uiState.selectedPackUri == null) {
                        Toast.makeText(context, R.string.pack_conv_no_file, Toast.LENGTH_SHORT).show()
                    } else {
                        viewModel.startConversion()
                    }
                },
                enabled = !uiState.isConverting && uiState.selectedPackUri != null,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = PillShape
            ) {
                Icon(Icons.Outlined.Transform, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.pack_conv_btn_start),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
        }
    }
}
