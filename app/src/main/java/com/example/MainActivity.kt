package com.example

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.CoreViewModel
import com.example.ui.UiNotice
import com.example.ui.screens.AppDetailSheet
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.MonitorScreen
import com.example.ui.screens.NewAppLinkDialog
import com.example.ui.screens.StorageSecurityScreen
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CoreDbTheme
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldOnPrimary
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.TextMuted

private enum class CoreRoute(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val showInNav: Boolean = true,
) {
    DASHBOARD("dashboard", R.string.nav_dashboard, Icons.Filled.Link, Icons.Outlined.Link, true),
    MONITOR("monitor", R.string.nav_monitor, Icons.Filled.Insights, Icons.Outlined.Insights, true),
    STORAGE("storage", R.string.nav_storage, Icons.Outlined.Tune, Icons.Outlined.Tune, false),
}

class MainActivity : ComponentActivity() {
    private val viewModel: CoreViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.parseColor("#090C10")),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.parseColor("#11161D")),
        )
        intent?.data?.let { viewModel.handleIncomingConnectUri(it) }

        setContent {
            CoreDbTheme {
                CoreDbApp(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.data?.let { viewModel.handleIncomingConnectUri(it) }
    }
}

@Composable
private fun CoreDbApp(viewModel: CoreViewModel) {
    val context = LocalContext.current
    val activity = context as? Activity
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: CoreRoute.DASHBOARD.route

    val apps by viewModel.apps.collectAsStateWithLifecycle()
    val recentLogs by viewModel.recentLogs.collectAsStateWithLifecycle()
    val totalPendingSync by viewModel.totalPendingSync.collectAsStateWithLifecycle()
    val totalErrors by viewModel.totalErrors.collectAsStateWithLifecycle()
    val totalRecords by viewModel.totalRecords.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val brokerMetrics by viewModel.brokerMetrics.collectAsStateWithLifecycle()
    val storageStats by viewModel.storageStats.collectAsStateWithLifecycle()
    val certInfo by viewModel.certInfo.collectAsStateWithLifecycle()
    val showNewAppDialog by viewModel.showNewAppDialog.collectAsStateWithLifecycle()
    val createdLinkApp by viewModel.createdLinkApp.collectAsStateWithLifecycle()
    val selectedAppId by viewModel.selectedAppId.collectAsStateWithLifecycle()
    val selectedAppLogs by viewModel.selectedAppLogs.collectAsStateWithLifecycle()
    val selectedAppDatos by viewModel.selectedAppDatos.collectAsStateWithLifecycle()
    val selectedAppQueue by viewModel.selectedAppQueue.collectAsStateWithLifecycle()
    val busy by viewModel.busyAction.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    val navigateBack: () -> Unit = {
        when {
            showNewAppDialog -> viewModel.closeNewAppDialog()
            selectedAppId != null -> viewModel.selectAppDetail(null)
            !navController.popBackStack() -> activity?.finish()
        }
    }

    // Control explícito del botón físico "Atrás" del dispositivo
    BackHandler(enabled = true) {
        navigateBack()
    }

    val safFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                viewModel.onSdFolderSelected(uri)
            }
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.notices.collect { notice ->
            when (notice) {
                is UiNotice.Snack -> snackbarHostState.showSnackbar(notice.message)
                is UiNotice.ShareFile -> {
                    val uri = FileProvider.getUriForFile(
                        context,
                        "${BuildConfig.APPLICATION_ID}.fileprovider",
                        notice.file,
                    )
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = notice.mimeType
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(shareIntent, notice.chooserTitle))
                }
            }
        }
    }

    fun copyToClipboard(label: String, value: String) {
        val cb = context.getSystemService(ClipboardManager::class.java)
        cb?.setPrimaryClip(ClipData.newPlainText(label, value))
        viewModel.copyAndNotify(label, value)
    }

    fun shareText(text: String) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Compartir enlace CoreDB"))
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        val navRoutes = remember { CoreRoute.entries.filter { it.showInNav } }
        val showBottomNav = currentRoute != CoreRoute.STORAGE.route
        val openSettings: () -> Unit = {
            navController.navigate(CoreRoute.STORAGE.route) {
                launchSingleTop = true
            }
        }

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = ObsidianBg,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            floatingActionButton = {
                if (currentRoute == CoreRoute.DASHBOARD.route) {
                    FloatingActionButton(
                        onClick = viewModel::openNewAppDialog,
                        containerColor = EmeraldPrimary,
                        contentColor = EmeraldOnPrimary,
                        elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 6.dp),
                        modifier = Modifier
                            .size(58.dp)
                            .testTag("fab_new_app_link"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = stringResource(R.string.action_new_link),
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
            },
            bottomBar = {
                if (!useRail && showBottomNav) {
                    NavigationBar(containerColor = CarbonSurface) {
                        navRoutes.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    if (!selected) {
                                        navController.navigate(dest.route) {
                                            launchSingleTop = true
                                        }
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes),
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = EmeraldPrimary,
                                    selectedTextColor = EmeraldPrimary,
                                    indicatorColor = EmeraldContainer,
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted,
                                ),
                                modifier = Modifier.testTag("nav_${dest.route}"),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useRail && showBottomNav) {
                    NavigationRail(containerColor = CarbonSurface) {
                        Spacer(modifier = Modifier.weight(1f))
                        navRoutes.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    if (!selected) {
                                        navController.navigate(dest.route) {
                                            launchSingleTop = true
                                        }
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes),
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                            )
                        }
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = CoreRoute.DASHBOARD.route,
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 960.dp),
                    ) {
                        composable(CoreRoute.DASHBOARD.route) {
                            DashboardScreen(
                                apps = apps,
                                brokerRunning = brokerMetrics.running,
                                brokerPort = brokerMetrics.port,
                                onOpenSettings = openSettings,
                                onClearAll = viewModel::clearAllApps,
                                onToggleBlock = viewModel::toggleBlockApp,
                                onOpenLogs = { viewModel.selectAppDetail(it.idApp) },
                                onShowQr = viewModel::showQrForExistingApp,
                                onCreateNew = viewModel::openNewAppDialog,
                            )
                        }
                        composable(CoreRoute.MONITOR.route) {
                            MonitorScreen(
                                brokerMetrics = brokerMetrics,
                                storageStats = storageStats,
                                activeAppsCount = apps.count { it.app.estado == com.example.data.local.AppEstado.ACTIVA },
                                totalAppsCount = apps.size,
                                totalPendingSync = totalPendingSync,
                                totalErrors = totalErrors,
                                totalRecords = totalRecords,
                                recentLogs = recentLogs,
                                busy = busy,
                                onBack = navigateBack,
                                onOpenSettings = openSettings,
                                onToggleBroker = viewModel::toggleBroker,
                                onResetMetrics = viewModel::resetBrokerMetrics,
                                onFlushQueue = viewModel::flushSyncQueueNow,
                                onClearQueue = viewModel::clearAllQueue,
                                onClearLogs = viewModel::clearAllLogs,
                                onDeleteLog = viewModel::deleteLogItem,
                                onExportLogs = viewModel::exportLogs,
                            )
                        }
                        composable(CoreRoute.STORAGE.route) {
                            StorageSecurityScreen(
                                settings = settings,
                                storageStats = storageStats,
                                certInfo = certInfo,
                                busy = busy,
                                onBack = navigateBack,
                                onRefreshSd = viewModel::refreshStorageNow,
                                onPickSdFolder = { safFolderLauncher.launch(viewModel.createSdPickerIntent()) },
                                onUnlinkSd = viewModel::unlinkSdFolder,
                                onClearBackupHistory = viewModel::clearBackupHistory,
                                onResetSettings = viewModel::resetStorageSettings,
                                onManualBackup = viewModel::runManualBackup,
                                onToggleAutoBackup = viewModel::setAutoBackup24h,
                                onSavePort = viewModel::updateBrokerPort,
                                onToggleBindLan = viewModel::setBrokerBindLan,
                                onExportCaCert = viewModel::exportCaCertificate,
                                onRotateCert = viewModel::rotateTlsCertificate,
                                onCopy = ::copyToClipboard,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showNewAppDialog) {
        NewAppLinkDialog(
            createdApp = createdLinkApp,
            onCreate = viewModel::createNewApp,
            onCopy = ::copyToClipboard,
            onShare = ::shareText,
            onDismiss = viewModel::closeNewAppDialog,
        )
    }

    val selectedRow = apps.firstOrNull { it.app.idApp == selectedAppId }
    if (selectedRow != null) {
        AppDetailSheet(
            appItem = selectedRow.app,
            logs = selectedAppLogs,
            datos = selectedAppDatos,
            queue = selectedAppQueue,
            onDismiss = { viewModel.selectAppDetail(null) },
            onSetEstado = { viewModel.setAppEstado(selectedRow.app.idApp, it) },
            onShowQr = { viewModel.showQrForExistingApp(selectedRow.app) },
            onVerifyTls = { viewModel.verifyBrokerTls(selectedRow.app) },
            onDeleteDato = viewModel::deleteDato,
            onClearDatos = { viewModel.clearDatosForApp(selectedRow.app.idApp) },
            onDeleteLog = viewModel::deleteLogItem,
            onClearLogs = { viewModel.clearLogsForApp(selectedRow.app.idApp) },
            onDeleteQueueItem = viewModel::deleteQueueItem,
            onClearQueue = { viewModel.clearQueueForApp(selectedRow.app.idApp) },
            onDelete = { viewModel.deleteApp(selectedRow.app) },
        )
    }
}
