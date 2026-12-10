package com.noches.chunkoidng

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.viewmodel.compose.viewModel
import com.noches.chunkoidng.core.permission.PermissionHelper
import com.noches.chunkoidng.core.settings.AppPreferences
import com.noches.chunkoidng.core.settings.LocaleHelper
import com.noches.chunkoidng.service.ConversionForegroundService
import com.noches.chunkoidng.ui.navigation.AppNavigationRequests
import com.noches.chunkoidng.ui.navigation.ExternalIntentRouter
import com.noches.chunkoidng.ui.navigation.MainAppScaffold
import com.noches.chunkoidng.ui.screens.settings.SettingsViewModel
import com.noches.chunkoidng.ui.theme.ChunkoidNGTheme

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.localizedContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 旋转重建时不要重复投递同一个 Intent，否则会重复路由/重复暂存文件。
        if (savedInstanceState == null) {
            handleIntent(intent)
        }
        enableEdgeToEdge()
        setContent {
            val settingsViewModel: SettingsViewModel = viewModel()
            val uiState by settingsViewModel.uiState.collectAsState()
            val activeLanguage by LocaleHelper.observeLanguage(this).collectAsState()
            val currentConfiguration = LocalConfiguration.current
            val baseContext = LocalContext.current
            val activity = this@MainActivity

            LocaleHelper.applyLocaleInPlace(activity, activeLanguage)
            val localizedContext = LocaleHelper.applyLocale(baseContext, activeLanguage, currentConfiguration)

            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { _ -> }

            LaunchedEffect(Unit) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val preferences = AppPreferences(baseContext)
                    if (!preferences.notificationPermissionRequested &&
                        !PermissionHelper.hasNotificationRuntimePermission(baseContext)
                    ) {
                        preferences.notificationPermissionRequested = true
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }

            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalActivityResultRegistryOwner provides activity,
                LocalConfiguration provides localizedContext.resources.configuration
            ) {
                val isDarkTheme = if (uiState.followSystemDarkMode) {
                    androidx.compose.foundation.isSystemInDarkTheme()
                } else {
                    uiState.manualDarkMode
                }
                ChunkoidNGTheme(
                    darkTheme = isDarkTheme,
                    dynamicColor = uiState.dynamicColorEnabled
                ) {
                    MainAppScaffold(
                        onLanguageSelected = { lang ->
                            settingsViewModel.updateAppLanguage(lang)
                        }
                    )
                }
            }
        }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(ConversionForegroundService.EXTRA_OPEN_CONVERTER, false)) {
            intent.removeExtra(ConversionForegroundService.EXTRA_OPEN_CONVERTER)
            AppNavigationRequests.requestOpenConverter()
        }
        // 分享 / “用其他应用打开” / chunkoidng:// 等外部入口，解析后交给导航层路由。
        ExternalIntentRouter.parseIntent(this, intent)?.let {
            AppNavigationRequests.publishExternalLaunch(it)
        }
    }
}

@Preview(showBackground = true)
@Composable
fun AppPreview() {
    ChunkoidNGTheme {
        MainAppScaffold()
    }
}
