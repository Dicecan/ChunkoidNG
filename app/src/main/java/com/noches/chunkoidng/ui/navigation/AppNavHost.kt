package com.noches.chunkoidng.ui.navigation

import com.noches.chunkoidng.R
import com.noches.chunkoidng.core.util.ExternalLinks
import com.noches.chunkoidng.core.world.HandoffOrigin
import com.noches.chunkoidng.core.world.WorldHandoff
import com.noches.chunkoidng.core.world.WorldHandoffTicket
import com.noches.chunkoidng.core.world.WorldSource
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.DataObject
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.noches.chunkoidng.ui.components.ChunkoidNavigationBar
import com.noches.chunkoidng.ui.components.ChunkoidTopAppBar
import com.noches.chunkoidng.ui.screens.about.AboutScreen
import com.noches.chunkoidng.ui.screens.decryptor.NetEaseCryptScreen
import com.noches.chunkoidng.ui.screens.features.FeaturesScreen
import com.noches.chunkoidng.ui.screens.history.ConversionHistorySheet
import com.noches.chunkoidng.ui.screens.pruner.DimensionPrunerScreen
import com.noches.chunkoidng.ui.screens.settings.SettingsScreen
import com.noches.chunkoidng.ui.screens.tutorial.TutorialScreen
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainAppScaffold(
    onLanguageSelected: ((String) -> Unit)? = null
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember(context) { com.noches.chunkoidng.core.settings.AppPreferences(context) }
    val startDestination = remember { if (prefs.isFirstLaunchOrUpdate) "welcome" else Screen.Features.route }

    val navController = rememberNavController()
    var pendingChooserLaunch by remember { mutableStateOf<PendingExternalLaunch?>(null) }
    var showHistorySheet by remember { mutableStateOf(false) }

    fun dispatchExternalRoute(launch: PendingExternalLaunch, targetRoute: String) {
        // 历史记录已改为底部弹层：回到功能首页并弹出
        if (targetRoute == "conversion_history") {
            navController.navigate(Screen.Features.route) {
                popUpTo(Screen.Features.route) { inclusive = true }
                launchSingleTop = true
            }
            showHistorySheet = true
            return
        }
        // 存档类投递（压缩包 / SAF 目录 / 路径）统一走存档票据；其余文件（材质包、NBT、MIDI）仍按文件载荷投递
        val ticket = ExternalIntentRouter.toHandoffTicket(launch, targetRoute)
        if (ticket != null) {
            AppNavigationRequests.deliverHandoff(targetRoute, ticket)
        } else if (launch.fileUri != null) {
            AppNavigationRequests.stageIncomingFile(
                targetRoute,
                IncomingFilePayload(
                    requestId = launch.requestId,
                    uri = launch.fileUri,
                    displayName = launch.fileName ?: "shared_file",
                    sizeBytes = launch.fileSizeBytes
                )
            )
        }
        navController.navigate(targetRoute) {
            launchSingleTop = true
        }
    }

    /** 把缓存存档投递到功能页（历史记录、加解密页跳转等）：先登记票据，再跳转；目标页自行落地。 */
    fun deliverWorldTo(route: String, ticket: WorldHandoffTicket) {
        AppNavigationRequests.deliverHandoff(route, ticket)
        navController.navigate(route) {
            popUpTo(Screen.Features.route) { inclusive = false }
            launchSingleTop = true
        }
    }

    LaunchedEffect(Unit) {
        AppNavigationRequests.openConverter.collect {
            navController.navigate("world_converter") {
                launchSingleTop = true
            }
        }
    }
    LaunchedEffect(Unit) {
        AppNavigationRequests.externalLaunch.collect { launch ->
            if (launch.needsToolChooser && launch.fileUri != null) {
                pendingChooserLaunch = launch
            } else {
                val route = launch.route ?: Screen.Features.route
                dispatchExternalRoute(launch, route)
            }
        }
    }
    LaunchedEffect(Unit) {
        AppNavigationRequests.openHistory.collect { showHistorySheet = true }
    }

    pendingChooserLaunch?.let { chooserLaunch ->
        ExternalFileChooserDialog(
            fileName = chooserLaunch.fileName ?: "file",
            onDismiss = { pendingChooserLaunch = null },
            onSelectRoute = { selectedRoute ->
                pendingChooserLaunch = null
                dispatchExternalRoute(chooserLaunch, selectedRoute)
            }
        )
    }
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: startDestination

    val currentScreen = Screen.topLevelScreens.find { it.route == currentRoute } ?: Screen.Features

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    val isTopLevelScreen = Screen.topLevelScreens.any { it.route == currentRoute }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .then(if (isTopLevelScreen) Modifier.nestedScroll(scrollBehavior.nestedScrollConnection) else Modifier),
            contentWindowInsets = if (isTopLevelScreen) {
                ScaffoldDefaults.contentWindowInsets
            } else {
                WindowInsets(0, 0, 0, 0)
            },
            topBar = {
                if (isTopLevelScreen) {
                    ChunkoidTopAppBar(
                        currentScreen = currentScreen,
                        scrollBehavior = scrollBehavior,
                        onOpenWiki = {
                            ExternalLinks.open(context, "https://chunkoid.top/")
                        },
                        onOpenTerminal = {
                            navController.navigate("console")
                        },
                        onOpenHistory = {
                            showHistorySheet = true
                        }
                    )
                }
            },
            bottomBar = {
                if (isTopLevelScreen) {
                    ChunkoidNavigationBar(
                        currentScreen = currentScreen,
                        onNavigateTo = { screen ->
                            navController.navigate(screen.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    )
                }
            },
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState)
            }
        ) { innerPadding ->
            NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding),
            enterTransition = {
                fadeIn(animationSpec = tween(300, easing = androidx.compose.animation.core.FastOutSlowInEasing)) +
                androidx.compose.animation.scaleIn(
                    initialScale = 0.95f,
                    animationSpec = tween(300, easing = androidx.compose.animation.core.FastOutSlowInEasing)
                )
            },
            exitTransition = {
                fadeOut(animationSpec = tween(200, easing = androidx.compose.animation.core.FastOutLinearInEasing)) +
                androidx.compose.animation.scaleOut(
                    targetScale = 0.95f,
                    animationSpec = tween(200, easing = androidx.compose.animation.core.FastOutLinearInEasing)
                )
            }
        ) {
            composable(Screen.Features.route) {
                FeaturesScreen(
                    onFeatureClick = { feature ->
                        when (feature.id) {
                            "world_converter" -> navController.navigate("world_converter")
                            "netease_decryptor" -> navController.navigate("netease_crypt")
                            "dimension_pruner" -> navController.navigate("dimension_pruner")
                            "nbt_editor" -> navController.navigate("nbt_editor")
                            "pack_converter" -> navController.navigate("pack_converter")
                            "midi_converter" -> navController.navigate("midi_converter")
                            "structure_manager" -> navController.navigate("structure_manager")
                            "sandbox_terminal" -> navController.navigate("console")
                            else -> {
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(
                                        message = context.getString(
                                            R.string.feature_selected_toast,
                                            context.getString(feature.titleRes),
                                            context.getString(feature.badgeRes)
                                        )
                                    )
                                }
                            }
                        }
                    }
                )
            }

            composable("world_converter") {
                com.noches.chunkoidng.ui.screens.converter.WorldConverterScreen(
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            composable("dimension_pruner") {
                DimensionPrunerScreen(
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            composable("netease_crypt") {
                NetEaseCryptScreen(
                    onNavigateBack = { navController.popBackStack() },
                    onNavigateToConverter = { worldDirPath ->
                        deliverWorldTo(
                            "world_converter",
                            WorldHandoffTicket(
                                requestId = WorldHandoff.newRequestId(),
                                source = WorldSource.Directory(java.io.File(worldDirPath)),
                                origin = HandoffOrigin.IN_APP
                            )
                        )
                    }
                )
            }

            composable("nbt_editor") {
                com.noches.chunkoidng.ui.screens.nbt.NbtEditorScreen(
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            composable("pack_converter") {
                com.noches.chunkoidng.ui.screens.pack.PackConverterScreen(
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            composable("midi_converter") {
                com.noches.chunkoidng.ui.screens.midi.MidiConverterScreen(
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            composable("structure_manager") {
                com.noches.chunkoidng.ui.screens.structure.StructureManagerScreen(
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            composable("console") {
                com.noches.chunkoidng.ui.screens.console.ConsoleScreen(
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            composable(Screen.Tutorial.route) {
                TutorialScreen()
            }

            composable(Screen.Settings.route) {
                SettingsScreen(
                    onNavigateToWelcome = { navController.navigate("welcome") },
                    onLanguageSelected = onLanguageSelected
                )
            }

            composable("welcome") {
                com.noches.chunkoidng.ui.screens.welcome.WelcomeScreen(
                    onFinished = {
                        if (navController.previousBackStackEntry != null) {
                            navController.popBackStack()
                        } else {
                            navController.navigate(Screen.Features.route) {
                                popUpTo("welcome") { inclusive = true }
                            }
                        }
                    },
                    onLanguageSelected = onLanguageSelected,
                    isRevisit = navController.previousBackStackEntry != null,
                    isUpdate = prefs.isUpdate
                )
            }

            composable(Screen.About.route) {
                AboutScreen()
            }
        }
        }
        if (showHistorySheet) {
            ConversionHistorySheet(
                onDismiss = { showHistorySheet = false },
                onSendToTool = { route, ticket -> deliverWorldTo(route, ticket) }
            )
        }
    }
}

@Composable
private fun ExternalFileChooserDialog(
    fileName: String,
    onDismiss: () -> Unit,
    onSelectRoute: (String) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.intent_chooser_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.intent_chooser_subtitle, fileName),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(4.dp))
                ChooserToolRow(
                    icon = Icons.Outlined.SwapHoriz,
                    title = stringResource(R.string.feature_conv_title),
                    subtitle = stringResource(R.string.intent_chooser_world_desc),
                    onClick = { onSelectRoute("world_converter") }
                )
                ChooserToolRow(
                    icon = Icons.Outlined.FolderZip,
                    title = stringResource(R.string.feature_res_title),
                    subtitle = stringResource(R.string.intent_chooser_pack_desc),
                    onClick = { onSelectRoute("pack_converter") }
                )
                ChooserToolRow(
                    icon = Icons.Outlined.LockOpen,
                    title = stringResource(R.string.feature_decrypt_title),
                    subtitle = stringResource(R.string.intent_chooser_crypt_desc),
                    onClick = { onSelectRoute("netease_crypt") }
                )
                ChooserToolRow(
                    icon = Icons.Outlined.CleaningServices,
                    title = stringResource(R.string.feature_prune_title),
                    subtitle = stringResource(R.string.intent_chooser_pruner_desc),
                    onClick = { onSelectRoute("dimension_pruner") }
                )
                ChooserToolRow(
                    icon = Icons.Outlined.DataObject,
                    title = stringResource(R.string.feature_nbt_title),
                    subtitle = stringResource(R.string.intent_chooser_nbt_desc),
                    onClick = { onSelectRoute("nbt_editor") }
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        }
    )
}

@Composable
private fun ChooserToolRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
