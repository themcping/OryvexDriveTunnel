package app.oryvexdt.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.Dimension
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.nio.charset.StandardCharsets

private enum class NavTab(val label: String, val shortLabel: String, val icon: ImageVector) {
    Connection("VPN Home", "VPN", Icons.Outlined.Shield),
    Profiles("Profiles", "Profiles", Icons.Outlined.AccountCircle),
    Import("Import", "Import", Icons.Outlined.FileOpen),
    Settings("Settings", "Settings", Icons.Outlined.Settings),
    Updates("Updates", "Updates", Icons.Outlined.SystemUpdate),
    Logs("Live Logs", "Logs", Icons.Outlined.Terminal),
}

private enum class AlertKind { Success, Warning, Error, Info }

private data class ToastState(
    val message: String,
    val kind: AlertKind = AlertKind.Success,
)

private data class SweetAlertState(
    val kind: AlertKind,
    val title: String,
    val message: String,
    val confirmLabel: String = "OK",
    val cancelLabel: String? = null,
    val danger: Boolean = false,
    val onConfirm: () -> Unit = {},
)

private fun formatUptime(seconds: Long): String {
    if (seconds <= 0L) return "00:00:00"
    val h = seconds / 3600L
    val m = (seconds % 3600L) / 60L
    val s = seconds % 60L
    return "%02d:%02d:%02d".format(h, m, s)
}

fun main() = application {
    val store = remember { ProfileStore() }
    var config by remember { mutableStateOf(store.load()) }
    var tick by remember { mutableStateOf(0) }
    val runtime = remember { TunnelRuntime { tick++ } }
    val version = remember { System.getProperty("oryvexdt.version", "1.0.0") }

    val windowState = rememberWindowState(size = DpSize(1080.dp, 720.dp))
    Window(
        onCloseRequest = {
            runtime.disconnect()
            exitApplication()
        },
        state = windowState,
        title = "Oryvex DriveTunnel v$version",
        icon = painterResource("logo.png"),
    ) {
        LaunchedEffect(Unit) {
            window.minimumSize = Dimension(420, 620)
        }
        OryvexDesktopTheme(darkTheme = config.darkTheme) {
            DesktopShell(
                version = version,
                store = store,
                config = config,
                onConfigChange = { next ->
                    config = next
                    store.save(next)
                },
                runtime = runtime,
                runtimeTick = tick,
            )
        }
    }
}

@Composable
private fun DesktopShell(
    version: String,
    store: ProfileStore,
    config: DesktopConfig,
    onConfigChange: (DesktopConfig) -> Unit,
    runtime: TunnelRuntime,
    runtimeTick: Int,
) {
    var activeTab by remember { mutableStateOf(NavTab.Connection) }
    var toastState by remember { mutableStateOf<ToastState?>(null) }
    var lastToast by remember { mutableStateOf(ToastState("")) }
    var sweetAlert by remember { mutableStateOf<SweetAlertState?>(null) }
    var lastSweetAlert by remember { mutableStateOf<SweetAlertState?>(null) }
    var uptimeSec by remember { mutableStateOf(0L) }
    val state = remember(runtimeTick) { runtime.state }
    val activeProfile = config.profiles.firstOrNull { it.id == config.activeProfileId } ?: config.profiles.firstOrNull()

    fun showToast(message: String, kind: AlertKind = AlertKind.Success) {
        val next = ToastState(message, kind)
        lastToast = next
        toastState = next
    }

    fun showAlert(alert: SweetAlertState) {
        lastSweetAlert = alert
        sweetAlert = alert
    }

    LaunchedEffect(state.phase, state.connectedSinceMs) {
        while (state.phase == TunnelPhase.CONNECTED && state.connectedSinceMs > 0L) {
            uptimeSec = (System.currentTimeMillis() - state.connectedSinceMs) / 1000L
            delay(1000L)
        }
        if (state.phase != TunnelPhase.CONNECTED) uptimeSec = 0L
    }

    LaunchedEffect(toastState) {
        if (toastState != null) {
            delay(3200L)
            toastState = null
        }
    }

    val updateScope = rememberCoroutineScope()
    var locationState by remember { mutableStateOf<DesktopLocationState>(DesktopLocationState.Hidden) }
    var locationRefreshNonce by remember { mutableStateOf(0) }

    LaunchedEffect(state.phase, activeProfile?.id, locationRefreshNonce) {
        if (state.phase == TunnelPhase.CONNECTED && activeProfile != null) {
            locationState = DesktopLocationState.Finding
            delay(650L)
            val found = withContext(Dispatchers.IO) {
                runCatching {
                    DesktopLocationResolver.detectLocation(activeProfile.socksPort, activeProfile.httpPort)
                }.getOrNull()
            }
            locationState = if (found != null) DesktopLocationState.Found(found) else DesktopLocationState.Unavailable
        } else {
            locationState = DesktopLocationState.Hidden
        }
    }
    var updateState by remember { mutableStateOf<DesktopUpdateState>(DesktopUpdateState.Idle()) }

    fun checkForDesktopUpdates(manual: Boolean) {
        if (updateState is DesktopUpdateState.Downloading ||
            updateState is DesktopUpdateState.Checking ||
            updateState is DesktopUpdateState.Installing
        ) return
        val prevChecked = updateState.lastCheckedAtMs
        if (manual) updateState = DesktopUpdateState.Checking(prevChecked)
        updateScope.launch {
            val now = System.currentTimeMillis()
            val result = withContext(Dispatchers.IO) {
                runCatching { DesktopUpdater.checkLatestRelease() }
            }
            result.onSuccess { info ->
                if (info != null) {
                    val cached = DesktopUpdater.cachedFileIfComplete(info)
                    updateState = if (cached != null) {
                        DesktopUpdateState.ReadyToInstall(info, cached, now)
                    } else {
                        DesktopUpdateState.Available(info, now)
                    }
                    if (!manual) {
                        showToast("Update v${info.version} is available", AlertKind.Info)
                    }
                } else {
                    updateState = DesktopUpdateState.UpToDate(now)
                    if (manual) showToast("You're on the latest version", AlertKind.Success)
                }
            }.onFailure { err ->
                if (manual || updateState is DesktopUpdateState.Idle) {
                    updateState = DesktopUpdateState.Error(err.message ?: "Could not check for updates.", now)
                }
            }
        }
    }

    fun installDesktopUpdate(info: DesktopUpdateInfo, file: File) {
        val checkedAt = updateState.lastCheckedAtMs.takeIf { it > 0L } ?: System.currentTimeMillis()
        updateState = DesktopUpdateState.Installing(info, checkedAt)
        updateScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    DesktopUpdater.installInPlace(file) {
                        runCatching { runtime.disconnect() }
                    }
                }
            }
            result.onFailure { err ->
                updateState = DesktopUpdateState.Error(err.message ?: "Failed to launch installer.", checkedAt)
            }
        }
    }

    fun downloadAndInstallDesktopUpdate(info: DesktopUpdateInfo) {
        if (updateState is DesktopUpdateState.Downloading || updateState is DesktopUpdateState.Installing) return
        val checkedAt = updateState.lastCheckedAtMs.takeIf { it > 0L } ?: System.currentTimeMillis()
        updateState = DesktopUpdateState.Downloading(info, 0L, info.assetSizeBytes, checkedAt)
        updateScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    DesktopUpdater.downloadUpdate(info) { downloaded, total ->
                        updateState = DesktopUpdateState.Downloading(info, downloaded, total, checkedAt)
                    }
                }
            }
            result.onSuccess { file ->
                updateState = DesktopUpdateState.ReadyToInstall(info, file, checkedAt)
                installDesktopUpdate(info, file)
            }.onFailure { err ->
                updateState = DesktopUpdateState.Error(err.message ?: "Download failed.", checkedAt)
            }
        }
    }

    LaunchedEffect(Unit) {
        delay(3_000L)
        while (true) {
            checkForDesktopUpdates(manual = false)
            delay(DESKTOP_UPDATE_INTERVAL_MS)
        }
    }

    val dotColor by animateColorAsState(
        targetValue = when (state.phase) {
            TunnelPhase.CONNECTED -> MaterialTheme.colorScheme.secondary
            TunnelPhase.CONNECTING -> WarningAmber
            TunnelPhase.ERROR -> MaterialTheme.colorScheme.error
            TunnelPhase.DISCONNECTED -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(200),
    )

    val pageContent: @Composable (Boolean) -> Unit = { isCompact ->
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) {
            AnimatedContent(
                targetState = activeTab,
                transitionSpec = {
                    (fadeIn(tween(180)) + slideInVertically(tween(180, easing = FastOutSlowInEasing)) { it / 20 })
                        .togetherWith(fadeOut(tween(130)) + slideOutVertically(tween(130)) { -it / 24 })
                },
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 980.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = if (isCompact) 16.dp else 28.dp, vertical = if (isCompact) 16.dp else 24.dp),
            ) { tab ->
                Column(modifier = Modifier.fillMaxWidth()) {
                    when (tab) {
                        NavTab.Connection -> ConnectionScreen(
                            version = version,
                            config = config,
                            activeProfile = activeProfile,
                            state = state,
                            uptimeSec = uptimeSec,
                            onConnect = { p ->
                                runtime.connect(config, p)
                                showToast("Connecting tunnel…", AlertKind.Info)
                            },
                            onDisconnect = {
                                runtime.disconnect()
                                showToast("Tunnel disconnected", AlertKind.Warning)
                            },
                            onGoImport = { activeTab = NavTab.Import },
                            onGoProfiles = { activeTab = NavTab.Profiles },
                            onGoLogs = { activeTab = NavTab.Logs },
                            onConfigChange = onConfigChange,
                            onToast = { showToast(it, AlertKind.Success) },
                            locationState = locationState,
                            onRefreshLocation = { locationRefreshNonce++ },
                        )
                        NavTab.Profiles -> ProfilesScreen(
                            config = config,
                            onSelect = { id ->
                                onConfigChange(config.copy(activeProfileId = id))
                                showToast("Active profile switched", AlertKind.Success)
                            },
                            onDelete = { profile ->
                                showAlert(
                                    SweetAlertState(
                                        kind = AlertKind.Warning,
                                        title = "Delete Profile?",
                                        message = "Remove '${profile.name}' permanently from this device? You can re-import client.oryvexdt anytime.",
                                        confirmLabel = "Delete",
                                        cancelLabel = "Cancel",
                                        danger = true,
                                        onConfirm = {
                                            val updated = store.deleteProfile(profile.id)
                                            onConfigChange(updated)
                                            showToast("Profile deleted", AlertKind.Info)
                                        },
                                    )
                                )
                            },
                            onGoImport = { activeTab = NavTab.Import },
                        )
                        NavTab.Import -> ImportScreen(
                            store = store,
                            onImported = { updated ->
                                onConfigChange(updated)
                                activeTab = NavTab.Connection
                                showAlert(
                                    SweetAlertState(
                                        kind = AlertKind.Success,
                                        title = "Profile Imported",
                                        message = "Your Oryvex DriveTunnel profile has been saved and selected. Tap the power button to connect.",
                                        confirmLabel = "Done",
                                    )
                                )
                            },
                            onError = { err ->
                                showAlert(
                                    SweetAlertState(
                                        kind = AlertKind.Error,
                                        title = "Import Failed",
                                        message = err,
                                        confirmLabel = "OK",
                                        danger = true,
                                    )
                                )
                            },
                        )
                        NavTab.Settings -> SettingsScreen(
                            config = config,
                            onConfigChange = {
                                onConfigChange(it)
                                showToast("Settings saved", AlertKind.Success)
                            },
                        )
                        NavTab.Updates -> UpdatesScreen(
                            state = updateState,
                            onCheckNow = { checkForDesktopUpdates(manual = true) },
                            onDownloadAndInstall = ::downloadAndInstallDesktopUpdate,
                            onInstallNow = ::installDesktopUpdate,
                        )
                        NavTab.Logs -> LogsScreen(
                            logsText = remember(runtimeTick) { runtime.logsText() },
                            onClear = {
                                runtime.clearLogs()
                                showToast("Logs cleared", AlertKind.Info)
                            },
                            onToast = { showToast(it, AlertKind.Success) },
                        )
                    }
                }
            }
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isCompact = maxWidth < 800.dp

            if (isCompact) {
                // Compact / Android-like VPN layout (Top Bar + Content + Bottom Nav)
                Column(modifier = Modifier.fillMaxSize()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Image(
                                    painter = painterResource("logo.png"),
                                    contentDescription = "Oryvex DriveTunnel",
                                    modifier = Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)),
                                )
                                Column {
                                    Text(
                                        "Oryvex DriveTunnel",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(dotColor))
                                        Text(
                                            text = when (state.phase) {
                                                TunnelPhase.CONNECTED -> "Protected · ${formatUptime(uptimeSec)}"
                                                TunnelPhase.CONNECTING -> "Connecting…"
                                                TunnelPhase.ERROR -> "Error"
                                                TunnelPhase.DISCONNECTED -> "Disconnected"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                            IconButton(
                                onClick = { onConfigChange(config.copy(darkTheme = !config.darkTheme)) },
                            ) {
                                Icon(
                                    imageVector = if (config.darkTheme) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                                    contentDescription = if (config.darkTheme) "Switch to Light Theme" else "Switch to Dark Theme",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        pageContent(true)
                    }

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            NavTab.entries.forEach { tab ->
                                val selected = tab == activeTab
                                val navBg by animateColorAsState(
                                    targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                                    animationSpec = tween(160),
                                )
                                val navFg by animateColorAsState(
                                    targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    animationSpec = tween(160),
                                )
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { activeTab = tab },
                                    color = navBg,
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        Icon(tab.icon, contentDescription = tab.label, tint = navFg, modifier = Modifier.size(19.dp))
                                        Text(
                                            tab.shortLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = navFg,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // Wide Desktop VPN layout (Sidebar + Main Panel)
                Row(modifier = Modifier.fillMaxSize()) {
                    Surface(
                        modifier = Modifier.width(248.dp).fillMaxHeight(),
                        color = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(bottom = 16.dp),
                            ) {
                                Image(
                                    painter = painterResource("logo.png"),
                                    contentDescription = "Oryvex DriveTunnel",
                                    modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)),
                                )
                                Column {
                                    Text(
                                        "Oryvex DriveTunnel",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        "v$version · VPN Client",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }

                            // Live VPN Status Pill
                            Surface(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(dotColor))
                                        Text(
                                            text = when (state.phase) {
                                                TunnelPhase.CONNECTED -> "Protected"
                                                TunnelPhase.CONNECTING -> "Connecting…"
                                                TunnelPhase.ERROR -> "Error"
                                                TunnelPhase.DISCONNECTED -> "Disconnected"
                                            },
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                    Text(
                                        text = if (state.phase == TunnelPhase.CONNECTED) {
                                            "${activeProfile?.name ?: "Active"} · ${formatUptime(uptimeSec)}"
                                        } else {
                                            activeProfile?.name ?: "No profile selected"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(top = 4.dp),
                                    )
                                }
                            }

                            // Navigation Items
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                                NavTab.entries.forEach { tab ->
                                    val selected = tab == activeTab
                                    val navBg by animateColorAsState(
                                        targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                        animationSpec = tween(160),
                                    )
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { activeTab = tab },
                                        color = navBg,
                                        shape = RoundedCornerShape(10.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        ) {
                                            Icon(
                                                imageVector = tab.icon,
                                                contentDescription = tab.label,
                                                tint = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Text(
                                                text = tab.label,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                                            )
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant,
                                modifier = Modifier.padding(vertical = 12.dp),
                            )
                            OutlinedButton(
                                onClick = { onConfigChange(config.copy(darkTheme = !config.darkTheme)) },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                            ) {
                                Icon(
                                    imageVector = if (config.darkTheme) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(if (config.darkTheme) "Light Theme" else "Dark Theme")
                            }
                            Text(
                                "Created by Muvixo",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 10.dp).align(Alignment.CenterHorizontally),
                            )
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        pageContent(false)
                    }
                }
            }

            // SweetAlert-style Animated Toast (placed in root Box outside RowScope)
            AnimatedVisibility(
                visible = toastState != null,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = if (isCompact) 76.dp else 20.dp),
                enter = fadeIn(tween(200)) +
                    slideInVertically(tween(200, easing = FastOutSlowInEasing)) { it / 2 } +
                    scaleIn(initialScale = 0.94f, animationSpec = tween(200, easing = FastOutSlowInEasing)),
                exit = fadeOut(tween(150)) +
                    slideOutVertically(tween(160)) { it / 2 } +
                    scaleOut(targetScale = 0.94f, animationSpec = tween(160)),
            ) {
                val accent = alertAccentColor(lastToast.kind)
                Surface(
                    modifier = Modifier.clickable { toastState = null },
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, accent),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
                    ) {
                        Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(accent))
                        Text(
                            lastToast.message,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            // SweetAlert-style Animated Modal Overlay (Smooth IN & OUT)
            OryvexSweetAlertOverlay(
                visible = sweetAlert != null,
                alert = lastSweetAlert,
                onDismiss = { sweetAlert = null },
            )
        }
    }
}

@Composable
private fun alertAccentColor(kind: AlertKind): Color = when (kind) {
    AlertKind.Success -> MaterialTheme.colorScheme.secondary
    AlertKind.Warning -> WarningAmber
    AlertKind.Error -> MaterialTheme.colorScheme.error
    AlertKind.Info -> MaterialTheme.colorScheme.primary
}

@Composable
private fun OryvexSweetAlertOverlay(
    visible: Boolean,
    alert: SweetAlertState?,
    onDismiss: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible && alert != null,
        enter = fadeIn(tween(190)),
        exit = fadeOut(tween(150)),
    ) {
        val current = alert ?: return@AnimatedVisibility
        val accent = alertAccentColor(current.kind)
        val icon = when (current.kind) {
            AlertKind.Success -> Icons.Outlined.CheckCircle
            AlertKind.Warning -> Icons.Outlined.WarningAmber
            AlertKind.Error -> Icons.Outlined.ErrorOutline
            AlertKind.Info -> Icons.Outlined.Info
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xB304080F))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier
                    .animateEnterExit(
                        enter = scaleIn(initialScale = 0.88f, animationSpec = tween(220, easing = FastOutSlowInEasing)) +
                            slideInVertically(tween(220, easing = FastOutSlowInEasing)) { 18 },
                        exit = scaleOut(targetScale = 0.90f, animationSpec = tween(150)) +
                            slideOutVertically(tween(150)) { 12 },
                    )
                    .padding(horizontal = 20.dp)
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
                color = MaterialTheme.colorScheme.surfaceContainer,
                contentColor = MaterialTheme.colorScheme.onSurface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(accent.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(30.dp))
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        current.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        current.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(20.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (current.cancelLabel != null) {
                            OutlinedButton(
                                onClick = onDismiss,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                            ) { Text(current.cancelLabel) }
                        }
                        Button(
                            onClick = {
                                onDismiss()
                                current.onConfirm()
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (current.danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                contentColor = Color.White,
                            ),
                            shape = RoundedCornerShape(10.dp),
                        ) { Text(current.confirmLabel) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectionScreen(
    version: String,
    config: DesktopConfig,
    activeProfile: Profile?,
    state: RuntimeState,
    uptimeSec: Long,
    onConnect: (Profile) -> Unit,
    onDisconnect: () -> Unit,
    onGoImport: () -> Unit,
    onGoProfiles: () -> Unit,
    onGoLogs: () -> Unit,
    onConfigChange: (DesktopConfig) -> Unit,
    onToast: (String) -> Unit,
    locationState: DesktopLocationState = DesktopLocationState.Hidden,
    onRefreshLocation: () -> Unit = {},
) {
    val clipboard = LocalClipboardManager.current
    val colors = MaterialTheme.colorScheme
    val isConnected = state.phase == TunnelPhase.CONNECTED
    val isConnecting = state.phase == TunnelPhase.CONNECTING
    val isError = state.phase == TunnelPhase.ERROR
    val isRunning = isConnected || isConnecting

    val powerOuterBg by animateColorAsState(
        targetValue = when (state.phase) {
            TunnelPhase.CONNECTED -> colors.secondaryContainer
            TunnelPhase.CONNECTING -> if (config.darkTheme) WarningAmberContainerDark else WarningAmberContainerLight
            TunnelPhase.ERROR -> colors.errorContainer
            TunnelPhase.DISCONNECTED -> colors.primaryContainer
        },
        animationSpec = tween(240),
    )
    val powerButtonBg by animateColorAsState(
        targetValue = when (state.phase) {
            TunnelPhase.CONNECTED -> colors.secondary
            TunnelPhase.CONNECTING -> WarningAmber
            TunnelPhase.ERROR -> colors.error
            TunnelPhase.DISCONNECTED -> colors.primary
        },
        animationSpec = tween(240),
    )
    val heroBorder by animateColorAsState(
        targetValue = when (state.phase) {
            TunnelPhase.CONNECTED -> colors.secondary
            TunnelPhase.CONNECTING -> WarningAmber
            TunnelPhase.ERROR -> colors.error
            TunnelPhase.DISCONNECTED -> colors.outlineVariant
        },
        animationSpec = tween(240),
    )

    val statusTitle = when (state.phase) {
        TunnelPhase.CONNECTED -> if (config.connectionMode == MODE_SYSTEM_PROXY) "System VPN Active" else "VPN Proxy Running"
        TunnelPhase.CONNECTING -> "Connecting…"
        TunnelPhase.ERROR -> "Couldn't Connect"
        TunnelPhase.DISCONNECTED -> "Disconnected"
    }

    val statusDetail = when {
        isConnected && config.connectionMode == MODE_SYSTEM_PROXY -> "Traffic is routed through the Oryvex DriveTunnel system proxy."
        isConnected -> "Encrypted local SOCKS5 & HTTP tunnel is live over Google Drive."
        isConnecting -> "Establishing encrypted DriveTunnel session…"
        isError -> state.message.ifBlank { "Check your profile and connection logs, then retry." }
        activeProfile == null -> "Import a client.oryvexdt profile to start routing traffic."
        else -> "Oryvex DriveTunnel isn't routing traffic."
    }

    // VPN Power Hero Card (matches Android & iOS VPN centerpiece)
    Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
        color = colors.surfaceContainer,
        contentColor = colors.onSurface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, heroBorder),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top Status Pill
            Surface(
                color = powerOuterBg,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, powerButtonBg.copy(alpha = 0.45f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(powerButtonBg))
                    Text(
                        text = if (isConnected) "PROTECTED · ${formatUptime(uptimeSec)}" else state.phase.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = when (state.phase) {
                            TunnelPhase.CONNECTED -> colors.onSecondaryContainer
                            TunnelPhase.CONNECTING -> if (config.darkTheme) WarningAmberTextDark else WarningAmberTextLight
                            TunnelPhase.ERROR -> colors.onErrorContainer
                            TunnelPhase.DISCONNECTED -> colors.onPrimaryContainer
                        },
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            val pulseTransition = rememberInfiniteTransition()
            val pulseScale = if (isConnected || isConnecting) {
                pulseTransition.animateFloat(
                    initialValue = 1.0f,
                    targetValue = 1.08f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = if (isConnecting) 750 else 1600, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse,
                    ),
                ).value
            } else 1.0f

            val powerClick = {
                when {
                    activeProfile == null -> onGoImport()
                    isRunning -> onDisconnect()
                    else -> onConnect(activeProfile)
                }
            }

            // Tactile Circular VPN Power Button with pulsing halo
            Box(
                modifier = Modifier.size(152.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(144.dp)
                        .graphicsLayer {
                            scaleX = pulseScale
                            scaleY = pulseScale
                        }
                        .clip(CircleShape)
                        .background(powerOuterBg)
                        .clickable { powerClick() },
                )
                Surface(
                    modifier = Modifier
                        .size(112.dp)
                        .clickable { powerClick() },
                    shape = CircleShape,
                    color = powerButtonBg,
                    contentColor = Color.White,
                    border = BorderStroke(2.dp, Color.White.copy(alpha = 0.22f)),
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (isConnecting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(32.dp),
                                strokeWidth = 3.dp,
                                color = Color.White,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.PowerSettingsNew,
                                contentDescription = if (isRunning) "Disconnect" else "Connect",
                                tint = Color.White,
                                modifier = Modifier.size(40.dp),
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = when {
                                activeProfile == null -> "IMPORT"
                                isConnected -> "STOP"
                                isConnecting -> "CANCEL"
                                else -> "CONNECT"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            Text(
                text = statusTitle,
                style = MaterialTheme.typography.headlineMedium,
                color = colors.onSurface,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = statusDetail,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 520.dp),
            )

            DesktopConnectedLocationPill(
                state = locationState,
                onRetry = onRefreshLocation,
                modifier = Modifier.padding(top = 14.dp),
            )

            Spacer(Modifier.height(18.dp))

            // Primary Action Row (Android-style full-width / pill controls)
            BoxWithConstraints(modifier = Modifier.fillMaxWidth().widthIn(max = 460.dp)) {
                val stackButtons = maxWidth < 360.dp
                if (stackButtons) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        ActionButtonsContent(
                            activeProfile = activeProfile,
                            isRunning = isRunning,
                            isConnecting = isConnecting,
                            isError = isError,
                            onConnect = onConnect,
                            onDisconnect = onDisconnect,
                            onGoImport = onGoImport,
                            onGoLogs = onGoLogs,
                            fillWidth = true,
                        )
                    }
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ActionButtonsContent(
                            activeProfile = activeProfile,
                            isRunning = isRunning,
                            isConnecting = isConnecting,
                            isError = isError,
                            onConnect = onConnect,
                            onDisconnect = onDisconnect,
                            onGoImport = onGoImport,
                            onGoLogs = onGoLogs,
                            fillWidth = false,
                        )
                    }
                }
            }

            HorizontalDivider(color = colors.outlineVariant, modifier = Modifier.padding(vertical = 18.dp))

            // Active Profile & Quick Copy Row (responsive)
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val compactRow = maxWidth < 520.dp
                val socksAddr = if (state.socksBind != "-") state.socksBind else "127.0.0.1:${activeProfile?.socksPort ?: 18082}"
                val httpAddr = if (state.httpBind != "-") state.httpBind else "127.0.0.1:${activeProfile?.httpPort ?: 18083}"

                if (compactRow) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        ProfileSummaryRow(activeProfile, onGoProfiles)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(socksAddr))
                                    onToast("Copied SOCKS5: $socksAddr")
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, colors.outlineVariant),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                            ) { Text("Copy SOCKS5", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            OutlinedButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(httpAddr))
                                    onToast("Copied HTTP: $httpAddr")
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, colors.outlineVariant),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                            ) { Text("Copy HTTP", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            ProfileSummaryRow(activeProfile, onGoProfiles)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(socksAddr))
                                    onToast("Copied SOCKS5: $socksAddr")
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, colors.outlineVariant),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                            ) { Text("Copy SOCKS5") }
                            OutlinedButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(httpAddr))
                                    onToast("Copied HTTP: $httpAddr")
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, colors.outlineVariant),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                            ) { Text("Copy HTTP") }
                        }
                    }
                }
            }
        }
    }

    // Responsive Mode & Route Controls
    BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        val stackControls = maxWidth < 620.dp
        val modeCard: @Composable (Modifier) -> Unit = { mod ->
            Surface(
                modifier = mod,
                color = colors.surfaceContainer,
                contentColor = colors.onSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, colors.outlineVariant),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        "Connection Mode",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurface,
                        modifier = Modifier.padding(bottom = 10.dp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SegmentedFlatButton(
                            label = "Local Proxy",
                            selected = config.connectionMode == MODE_PROXY,
                            modifier = Modifier.weight(1f),
                        ) { onConfigChange(config.copy(connectionMode = MODE_PROXY)) }
                        SegmentedFlatButton(
                            label = "System Proxy",
                            selected = config.connectionMode == MODE_SYSTEM_PROXY,
                            modifier = Modifier.weight(1f),
                        ) { onConfigChange(config.copy(connectionMode = MODE_SYSTEM_PROXY)) }
                    }
                }
            }
        }
        val routeCard: @Composable (Modifier) -> Unit = { mod ->
            Surface(
                modifier = mod,
                color = colors.surfaceContainer,
                contentColor = colors.onSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, colors.outlineVariant),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        "Google Access Route",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurface,
                        modifier = Modifier.padding(bottom = 10.dp),
                    )
                    val curRoute = activeProfile?.routeMode ?: ROUTE_GOOGLE_FRONT
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SegmentedFlatButton(
                            label = "Google Front",
                            selected = curRoute == ROUTE_GOOGLE_FRONT,
                            modifier = Modifier.weight(1f),
                        ) {
                            if (activeProfile != null) {
                                val updated = config.profiles.map {
                                    if (it.id == activeProfile.id) it.copy(routeMode = ROUTE_GOOGLE_FRONT) else it
                                }
                                onConfigChange(config.copy(profiles = updated))
                            }
                        }
                        SegmentedFlatButton(
                            label = "Direct Google",
                            selected = curRoute == ROUTE_DIRECT,
                            modifier = Modifier.weight(1f),
                        ) {
                            if (activeProfile != null) {
                                val updated = config.profiles.map {
                                    if (it.id == activeProfile.id) it.copy(routeMode = ROUTE_DIRECT) else it
                                }
                                onConfigChange(config.copy(profiles = updated))
                            }
                        }
                    }
                }
            }
        }

        if (stackControls) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                modeCard(Modifier.fillMaxWidth())
                routeCard(Modifier.fillMaxWidth())
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                modeCard(Modifier.weight(1f))
                routeCard(Modifier.weight(1f))
            }
        }
    }

    // Responsive Metrics Grid (3 cols wide, 2 cols medium, 1 col ultra-narrow)
    val metrics = listOf(
        "SOCKS5 BIND" to (if (state.socksBind != "-") state.socksBind else "127.0.0.1:${activeProfile?.socksPort ?: 18082}"),
        "HTTP BIND" to (if (state.httpBind != "-") state.httpBind else "127.0.0.1:${activeProfile?.httpPort ?: 18083}"),
        "DRIVE RTT" to (state.driveRttMs?.let { "$it ms" } ?: "Not measured"),
        "LAN SOCKS" to state.lanSocks,
        "SESSION UPTIME" to (if (uptimeSec > 0) formatUptime(uptimeSec) else "—"),
        "CORE ENGINE" to (if (state.engineReady) "Ready" else "Missing sidecar"),
    )

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val cols = when {
            maxWidth >= 680.dp -> 3
            maxWidth >= 380.dp -> 2
            else -> 1
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            metrics.chunked(cols).forEach { rowItems ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    rowItems.forEach { (label, value) ->
                        MetricCard(label, value, Modifier.weight(1f))
                    }
                    repeat(cols - rowItems.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }

    Text(
        "Oryvex DriveTunnel v$version · Created by Muvixo",
        style = MaterialTheme.typography.labelMedium,
        color = colors.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
    )
}

@Composable
private fun ActionButtonsContent(
    activeProfile: Profile?,
    isRunning: Boolean,
    isConnecting: Boolean,
    isError: Boolean,
    onConnect: (Profile) -> Unit,
    onDisconnect: () -> Unit,
    onGoImport: () -> Unit,
    onGoLogs: () -> Unit,
    fillWidth: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val btnMod = if (fillWidth) Modifier.fillMaxWidth().height(46.dp) else Modifier.height(46.dp)
    if (activeProfile == null) {
        Button(
            onClick = onGoImport,
            modifier = btnMod,
            colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = Color.White),
            shape = RoundedCornerShape(10.dp),
        ) {
            Icon(Icons.Outlined.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Import First Profile")
        }
    } else if (isRunning) {
        OutlinedButton(
            onClick = onDisconnect,
            modifier = btnMod,
            border = BorderStroke(1.dp, colors.error),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.error),
            shape = RoundedCornerShape(10.dp),
        ) {
            Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (isConnecting) "Cancel Connection" else "Disconnect VPN")
        }
    } else {
        Button(
            onClick = { onConnect(activeProfile) },
            modifier = btnMod,
            colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = Color.White),
            shape = RoundedCornerShape(10.dp),
        ) {
            Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (isError) "Retry Connection" else "Connect VPN")
        }
        if (isError) {
            TextButton(
                onClick = onGoLogs,
                modifier = btnMod,
                colors = ButtonDefaults.textButtonColors(contentColor = colors.primary),
            ) { Text("View Logs") }
        }
    }
}

@Composable
private fun ProfileSummaryRow(activeProfile: Profile?, onGoProfiles: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onGoProfiles)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.AccountCircle, contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
        }
        Column {
            Text(
                "Active Profile",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
            Text(
                activeProfile?.name ?: "No profile selected",
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SegmentedFlatButton(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val bg by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.surfaceContainerHigh,
        animationSpec = tween(160),
    )
    val border by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.outlineVariant,
        animationSpec = tween(160),
    )
    Surface(
        modifier = modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick),
        color = bg,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, border),
    ) {
        Box(modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) Color.White else colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MetricCard(label: String, value: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        color = colors.surfaceContainer,
        contentColor = colors.onSurface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            Text(
                value,
                fontFamily = MonoFontFamily,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun ProfilesScreen(
    config: DesktopConfig,
    onSelect: (String) -> Unit,
    onDelete: (Profile) -> Unit,
    onGoImport: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("PROFILES", style = MaterialTheme.typography.labelSmall, color = colors.primary)
            Text("Saved Tunnel Profiles", style = MaterialTheme.typography.headlineMedium, color = colors.onSurface)
        }
        Button(
            onClick = onGoImport,
            colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = Color.White),
            shape = RoundedCornerShape(10.dp),
        ) { Text("+ Import") }
    }

    if (config.profiles.isEmpty()) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = colors.surfaceContainer,
            contentColor = colors.onSurface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, colors.outlineVariant),
        ) {
            Text(
                "No profiles imported yet. Click '+ Import' to add client.oryvexdt.",
                modifier = Modifier.padding(24.dp),
                color = colors.onSurfaceVariant,
            )
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            config.profiles.forEach { p ->
                val active = p.id == config.activeProfileId
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.surfaceContainer,
                    contentColor = colors.onSurface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, if (active) colors.primary else colors.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                p.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "Route: ${p.routeMode} · SOCKS :${p.socksPort} · HTTP :${p.httpPort}",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (!active) {
                                OutlinedButton(
                                    onClick = { onSelect(p.id) },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, colors.outlineVariant),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                                ) { Text("Select") }
                            } else {
                                Surface(
                                    color = colors.secondaryContainer,
                                    shape = RoundedCornerShape(50),
                                ) {
                                    Text(
                                        "Active",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = { onDelete(p) },
                                border = BorderStroke(1.dp, colors.error.copy(alpha = 0.6f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.error),
                                shape = RoundedCornerShape(10.dp),
                            ) { Text("Delete") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ImportScreen(
    store: ProfileStore,
    onImported: (DesktopConfig) -> Unit,
    onError: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var name by remember { mutableStateOf("Oryvex Tunnel") }
    var rawText by remember { mutableStateOf("") }
    var route by remember { mutableStateOf(ROUTE_GOOGLE_FRONT) }

    Text("IMPORT PROFILE", style = MaterialTheme.typography.labelSmall, color = colors.primary)
    Text(
        "Import client.oryvexdt or JSON",
        style = MaterialTheme.typography.headlineMedium,
        color = colors.onSurface,
        modifier = Modifier.padding(bottom = 16.dp),
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.surfaceContainer,
        contentColor = colors.onSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Profile Name") },
                singleLine = true,
                colors = oryvexTextFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = rawText,
                onValueChange = { rawText = it },
                label = { Text("Paste client.oryvexdt (oryvexdt:H4sI...) or client.json") },
                colors = oryvexTextFieldColors(),
                modifier = Modifier.fillMaxWidth().height(160.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SegmentedFlatButton("Google Front", route == ROUTE_GOOGLE_FRONT, Modifier.weight(1f)) { route = ROUTE_GOOGLE_FRONT }
                SegmentedFlatButton("Direct Google", route == ROUTE_DIRECT, Modifier.weight(1f)) { route = ROUTE_DIRECT }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = {
                        val fd = FileDialog(null as Frame?, "Choose client.oryvexdt or client.json", FileDialog.LOAD)
                        fd.isVisible = true
                        if (fd.directory != null && fd.file != null) {
                            runCatching {
                                rawText = File(fd.directory, fd.file).readText(StandardCharsets.UTF_8)
                            }.onFailure { onError(it.message ?: "Failed to read file") }
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, colors.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                ) { Text("Load File…") }

                Button(
                    onClick = {
                        runCatching { store.importProfile(name, rawText, route) }
                            .onSuccess(onImported)
                            .onFailure { onError(it.message ?: "Invalid profile") }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = Color.White),
                    shape = RoundedCornerShape(10.dp),
                ) { Text("Save & Select Profile") }
            }
        }
    }
}

@Composable
private fun SettingsScreen(config: DesktopConfig, onConfigChange: (DesktopConfig) -> Unit) {
    val colors = MaterialTheme.colorScheme
    var pollMs by remember(config) { mutableStateOf(config.performance.pollMs.toString()) }
    var upConc by remember(config) { mutableStateOf(config.performance.uploadConcurrency.toString()) }
    var downConc by remember(config) { mutableStateOf(config.performance.downloadConcurrency.toString()) }

    Text("SETTINGS & THEME", style = MaterialTheme.typography.labelSmall, color = colors.primary)
    Text(
        "Appearance & Engine Performance",
        style = MaterialTheme.typography.headlineMedium,
        color = colors.onSurface,
        modifier = Modifier.padding(bottom = 16.dp),
    )

    // Appearance Card
    Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
        color = colors.surfaceContainer,
        contentColor = colors.onSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Theme", style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SegmentedFlatButton("Dark Theme", config.darkTheme, Modifier.weight(1f)) {
                    onConfigChange(config.copy(darkTheme = true))
                }
                SegmentedFlatButton("Light Theme", !config.darkTheme, Modifier.weight(1f)) {
                    onConfigChange(config.copy(darkTheme = false))
                }
            }
        }
    }

    // Performance Card (responsive fields)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.surfaceContainer,
        contentColor = colors.onSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Engine Performance", style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                if (maxWidth < 540.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(value = pollMs, onValueChange = { pollMs = it }, label = { Text("Poll Interval (ms)") }, singleLine = true, colors = oryvexTextFieldColors(), modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = upConc, onValueChange = { upConc = it }, label = { Text("Upload Concurrency") }, singleLine = true, colors = oryvexTextFieldColors(), modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = downConc, onValueChange = { downConc = it }, label = { Text("Download Concurrency") }, singleLine = true, colors = oryvexTextFieldColors(), modifier = Modifier.fillMaxWidth())
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(value = pollMs, onValueChange = { pollMs = it }, label = { Text("Poll Interval (ms)") }, singleLine = true, colors = oryvexTextFieldColors(), modifier = Modifier.weight(1f))
                        OutlinedTextField(value = upConc, onValueChange = { upConc = it }, label = { Text("Upload Concurrency") }, singleLine = true, colors = oryvexTextFieldColors(), modifier = Modifier.weight(1f))
                        OutlinedTextField(value = downConc, onValueChange = { downConc = it }, label = { Text("Download Concurrency") }, singleLine = true, colors = oryvexTextFieldColors(), modifier = Modifier.weight(1f))
                    }
                }
            }
            Button(
                onClick = {
                    val nextPerf = config.performance.copy(
                        pollMs = pollMs.toIntOrNull()?.coerceIn(100, 5000) ?: 450,
                        uploadConcurrency = upConc.toIntOrNull()?.coerceIn(1, 32) ?: 4,
                        downloadConcurrency = downConc.toIntOrNull()?.coerceIn(1, 32) ?: 4,
                    )
                    onConfigChange(config.copy(performance = nextPerf))
                },
                colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = Color.White),
                shape = RoundedCornerShape(10.dp),
            ) { Text("Save Performance Settings") }
        }
    }
}

@Composable
private fun LogsScreen(logsText: String, onClear: () -> Unit, onToast: (String) -> Unit) {
    val clipboard = LocalClipboardManager.current
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("LIVE DIAGNOSTICS", style = MaterialTheme.typography.labelSmall, color = colors.primary)
            Text("Live Engine Logs", style = MaterialTheme.typography.headlineMedium, color = colors.onSurface)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    clipboard.setText(AnnotatedString(logsText))
                    onToast("Logs copied to clipboard")
                },
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, colors.outlineVariant),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
            ) { Text("Copy") }
            OutlinedButton(
                onClick = onClear,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, colors.outlineVariant),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
            ) { Text("Clear") }
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth().heightIn(min = 340.dp, max = 520.dp),
        color = Color(0xFF060A10),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Box(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Text(logsText, fontFamily = MonoFontFamily, fontSize = 12.sp, color = Color(0xFFD6E2F0), lineHeight = 18.sp)
        }
    }
}
