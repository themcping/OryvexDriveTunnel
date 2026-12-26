package app.oryvexdt.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.delay
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.nio.charset.StandardCharsets

private enum class NavTab(val label: String, val icon: ImageVector) {
    Connection("Connection", Icons.Outlined.WifiTethering),
    Profiles("Profiles", Icons.Outlined.AccountCircle),
    Import("Import Profile", Icons.Outlined.FileOpen),
    Settings("Runtime & Theme", Icons.Outlined.Settings),
    Logs("Live Logs", Icons.Outlined.Terminal),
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

fun main() = application {
    val store = remember { ProfileStore() }
    var config by remember { mutableStateOf(store.load()) }
    var tick by remember { mutableStateOf(0) }
    val runtime = remember { TunnelRuntime { tick++ } }
    val version = remember { System.getProperty("oryvexdt.version", "1.0.0") }

    val windowState = rememberWindowState(size = DpSize(1120.dp, 720.dp))
    Window(
        onCloseRequest = {
            runtime.disconnect()
            exitApplication()
        },
        state = windowState,
        title = "Oryvex DriveTunnel v$version",
        icon = painterResource("logo.png"),
    ) {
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

    val dotColor by animateColorAsState(
        targetValue = when (state.phase) {
            TunnelPhase.CONNECTED -> MaterialTheme.colorScheme.secondary
            TunnelPhase.CONNECTING -> Color(0xFFF59E0B)
            TunnelPhase.ERROR -> MaterialTheme.colorScheme.error
            TunnelPhase.DISCONNECTED -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(200),
    )

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(modifier = Modifier.fillMaxSize()) {
            Row(modifier = Modifier.fillMaxSize()) {
                // Left Sidebar
                Surface(
                    modifier = Modifier.width(248.dp).fillMaxHeight(),
                    color = MaterialTheme.colorScheme.surface,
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
                                modifier = Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)),
                            )
                            Column {
                                Text("Oryvex DriveTunnel", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("v$version · Kotlin", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }

                        // Live Status Card
                        Surface(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(dotColor))
                                    Text(
                                        text = state.phase.name.lowercase().replaceFirstChar { it.uppercase() },
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                                Text(
                                    text = state.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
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
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { activeTab = tab },
                                    color = navBg,
                                    shape = RoundedCornerShape(8.dp),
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

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 12.dp))
                        OutlinedButton(
                            onClick = { onConfigChange(config.copy(darkTheme = !config.darkTheme)) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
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
                            text = "Created by Muvixo",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp),
                        )
                    }
                }

                // Main Workspace with Smooth IN & OUT Tab Transitions
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    AnimatedContent(
                        targetState = activeTab,
                        transitionSpec = {
                            (fadeIn(tween(190, easing = FastOutSlowInEasing)) +
                                slideInVertically(tween(190, easing = FastOutSlowInEasing)) { 14 }) togetherWith
                                (fadeOut(tween(140)) + slideOutVertically(tween(140)) { -10 })
                        },
                    ) { tab ->
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(28.dp),
                        ) {
                            when (tab) {
                                NavTab.Connection -> ConnectionScreen(
                                    config = config,
                                    activeProfile = activeProfile,
                                    state = state,
                                    uptimeSec = uptimeSec,
                                    onConnect = { p -> runtime.connect(config, p) },
                                    onDisconnect = { runtime.disconnect() },
                                    onGoImport = { activeTab = NavTab.Import },
                                    onConfigChange = onConfigChange,
                                    onToast = { showToast(it, AlertKind.Success) },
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
                                                message = "Remove '${profile.name}' from this device? You will need the original client.oryvexdt file to import it again.",
                                                confirmLabel = "Delete",
                                                cancelLabel = "Cancel",
                                                danger = true,
                                                onConfirm = {
                                                    if (state.phase == TunnelPhase.CONNECTED && config.activeProfileId == profile.id) {
                                                        runtime.disconnect()
                                                    }
                                                    onConfigChange(store.deleteProfile(profile.id))
                                                    showToast("Profile deleted", AlertKind.Warning)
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
                                                message = "Your Oryvex DriveTunnel profile has been saved and selected. Click Connect Tunnel to start.",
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
                                        showToast("Performance settings saved", AlertKind.Success)
                                    },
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

            // SweetAlert-style Animated Toast (Smooth IN & OUT, placed in root Box outside RowScope)
            AnimatedVisibility(
                visible = toastState != null,
                modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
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
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, accent),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
                    ) {
                        Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(accent))
                        Text(lastToast.message, style = MaterialTheme.typography.labelLarge)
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
    AlertKind.Warning -> Color(0xFFF59E0B)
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
                        enter = scaleIn(initialScale = 0.92f, animationSpec = tween(210, easing = FastOutSlowInEasing)) +
                            slideInVertically(tween(210, easing = FastOutSlowInEasing)) { 18 },
                        exit = scaleOut(targetScale = 0.94f, animationSpec = tween(150)) +
                            slideOutVertically(tween(150)) { 10 },
                    )
                    .widthIn(min = 340.dp, max = 420.dp)
                    .padding(16.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier.size(48.dp).clip(CircleShape).background(accent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(current.title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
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
                                shape = RoundedCornerShape(8.dp),
                            ) { Text(current.cancelLabel) }
                        }
                        Button(
                            onClick = {
                                onDismiss()
                                current.onConfirm()
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (current.danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            ),
                            shape = RoundedCornerShape(8.dp),
                        ) { Text(current.confirmLabel) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectionScreen(
    config: DesktopConfig,
    activeProfile: Profile?,
    state: RuntimeState,
    uptimeSec: Long,
    onConnect: (Profile) -> Unit,
    onDisconnect: () -> Unit,
    onGoImport: () -> Unit,
    onConfigChange: (DesktopConfig) -> Unit,
    onToast: (String) -> Unit,
) {
    val clipboard = LocalClipboardManager.current

    Text("ORYVEX DRIVETUNNEL · GOOGLE DRIVE TUNNEL", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
    Text("Connection Console", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 4.dp))
    Text(
        "Encrypted local SOCKS5/HTTP tunnel or one-click system proxy routed over Google Drive.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp, bottom = 20.dp),
    )

    // Hero Status Card
    val heroBg by animateColorAsState(
        targetValue = if (state.phase == TunnelPhase.ERROR) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainer,
        animationSpec = tween(200),
    )
    val heroBorder by animateColorAsState(
        targetValue = if (state.phase == TunnelPhase.ERROR) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant,
        animationSpec = tween(200),
    )
    Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
        color = heroBg,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, heroBorder),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.phase.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = when (state.phase) {
                            TunnelPhase.CONNECTED -> MaterialTheme.colorScheme.secondary
                            TunnelPhase.ERROR -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.primary
                        },
                    )
                    Text(
                        text = activeProfile?.name ?: "Import a Profile to Begin",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }

                if (activeProfile == null) {
                    Button(onClick = onGoImport, shape = RoundedCornerShape(8.dp)) {
                        Text("Import First Profile")
                    }
                } else if (state.phase == TunnelPhase.CONNECTED || state.phase == TunnelPhase.CONNECTING) {
                    Button(
                        onClick = onDisconnect,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Disconnect")
                    }
                } else {
                    Button(onClick = { onConnect(activeProfile) }, shape = RoundedCornerShape(8.dp)) {
                        Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Connect Tunnel")
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 14.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = {
                        val addr = if (state.socksBind != "-") state.socksBind else "127.0.0.1:${activeProfile?.socksPort ?: 18082}"
                        clipboard.setText(AnnotatedString(addr))
                        onToast("Copied SOCKS5: $addr")
                    },
                    shape = RoundedCornerShape(8.dp),
                ) { Text("Copy SOCKS5") }

                OutlinedButton(
                    onClick = {
                        val addr = if (state.httpBind != "-") state.httpBind else "127.0.0.1:${activeProfile?.httpPort ?: 18083}"
                        clipboard.setText(AnnotatedString(addr))
                        onToast("Copied HTTP Proxy: $addr")
                    },
                    shape = RoundedCornerShape(8.dp),
                ) { Text("Copy HTTP Proxy") }
            }
        }
    }

    // Mode & Route Controls
    Row(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Connection Mode", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(bottom = 10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SegmentedFlatButton(
                        label = "Proxy (SOCKS5 & HTTP)",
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

        Surface(
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Google Access Route", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(bottom = 10.dp))
                val curRoute = activeProfile?.routeMode ?: ROUTE_GOOGLE_FRONT
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SegmentedFlatButton(
                        label = "Google Front (Pinned)",
                        selected = curRoute == ROUTE_GOOGLE_FRONT,
                        modifier = Modifier.weight(1f),
                    ) {
                        if (activeProfile != null) {
                            val updated = config.profiles.map { if (it.id == activeProfile.id) it.copy(routeMode = ROUTE_GOOGLE_FRONT) else it }
                            onConfigChange(config.copy(profiles = updated))
                        }
                    }
                    SegmentedFlatButton(
                        label = "Direct Google",
                        selected = curRoute == ROUTE_DIRECT,
                        modifier = Modifier.weight(1f),
                    ) {
                        if (activeProfile != null) {
                            val updated = config.profiles.map { if (it.id == activeProfile.id) it.copy(routeMode = ROUTE_DIRECT) else it }
                            onConfigChange(config.copy(profiles = updated))
                        }
                    }
                }
            }
        }
    }

    // 6 Metrics Cards
    Row(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        MetricCard("SOCKS5 BIND", if (state.socksBind != "-") state.socksBind else "127.0.0.1:${activeProfile?.socksPort ?: 18082}", Modifier.weight(1f))
        MetricCard("HTTP BIND", if (state.httpBind != "-") state.httpBind else "127.0.0.1:${activeProfile?.httpPort ?: 18083}", Modifier.weight(1f))
        MetricCard("DRIVE RTT", state.driveRttMs?.let { "${it} ms" } ?: "Not measured", Modifier.weight(1f))
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        MetricCard("LAN SOCKS", state.lanSocks, Modifier.weight(1f))
        MetricCard("SESSION UPTIME", if (uptimeSec > 0) "${uptimeSec / 60}m ${uptimeSec % 60}s" else "-", Modifier.weight(1f))
        MetricCard("CORE ENGINE", if (state.engineReady) "Ready" else "Missing sidecar", Modifier.weight(1f))
    }
}

@Composable
private fun SegmentedFlatButton(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val bg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
        animationSpec = tween(160),
    )
    val border by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        animationSpec = tween(160),
    )
    Surface(
        modifier = modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick),
        color = bg,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, border),
    ) {
        Box(modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun MetricCard(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, fontFamily = MonoFontFamily, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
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
    Row(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column {
            Text("PROFILES", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            Text("Saved Tunnel Profiles", style = MaterialTheme.typography.headlineMedium)
        }
        Button(onClick = onGoImport, shape = RoundedCornerShape(8.dp)) { Text("+ Import Profile") }
    }

    if (config.profiles.isEmpty()) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Text("No profiles imported yet. Click '+ Import Profile' to add client.oryvexdt.", modifier = Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            config.profiles.forEach { p ->
                val active = p.id == config.activeProfileId
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium)
                            Text("Route: ${p.routeMode} · SOCKS :${p.socksPort} · HTTP :${p.httpPort}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!active) {
                                OutlinedButton(onClick = { onSelect(p.id) }, shape = RoundedCornerShape(8.dp)) { Text("Select") }
                            } else {
                                Text("Active", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary, modifier = Modifier.align(Alignment.CenterVertically).padding(end = 8.dp))
                            }
                            OutlinedButton(
                                onClick = { onDelete(p) },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                shape = RoundedCornerShape(8.dp),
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
    var name by remember { mutableStateOf("Oryvex Tunnel") }
    var rawText by remember { mutableStateOf("") }
    var route by remember { mutableStateOf(ROUTE_GOOGLE_FRONT) }

    Text("IMPORT PROFILE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
    Text("Import client.oryvexdt or JSON", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(bottom = 16.dp))

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Profile Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = rawText,
                onValueChange = { rawText = it },
                label = { Text("Paste client.oryvexdt (oryvexdt:H4sI...) or client.json") },
                modifier = Modifier.fillMaxWidth().height(160.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SegmentedFlatButton("Google Front (Pinned)", route == ROUTE_GOOGLE_FRONT, Modifier.weight(1f)) { route = ROUTE_GOOGLE_FRONT }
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
                    shape = RoundedCornerShape(8.dp),
                ) { Text("Load From File...") }

                Button(
                    onClick = {
                        runCatching { store.importProfile(name, rawText, route) }
                            .onSuccess(onImported)
                            .onFailure { onError(it.message ?: "Invalid profile") }
                    },
                    shape = RoundedCornerShape(8.dp),
                ) { Text("Save & Select Profile") }
            }
        }
    }
}

@Composable
private fun SettingsScreen(config: DesktopConfig, onConfigChange: (DesktopConfig) -> Unit) {
    var pollMs by remember(config) { mutableStateOf(config.performance.pollMs.toString()) }
    var upConc by remember(config) { mutableStateOf(config.performance.uploadConcurrency.toString()) }
    var downConc by remember(config) { mutableStateOf(config.performance.downloadConcurrency.toString()) }

    Text("RUNTIME & THEME", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
    Text("Engine Performance Settings", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(bottom = 16.dp))

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(value = pollMs, onValueChange = { pollMs = it }, label = { Text("Poll Interval (ms)") }, modifier = Modifier.weight(1f))
                OutlinedTextField(value = upConc, onValueChange = { upConc = it }, label = { Text("Upload Concurrency") }, modifier = Modifier.weight(1f))
                OutlinedTextField(value = downConc, onValueChange = { downConc = it }, label = { Text("Download Concurrency") }, modifier = Modifier.weight(1f))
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
                shape = RoundedCornerShape(8.dp),
            ) { Text("Save Performance Settings") }
        }
    }
}

@Composable
private fun LogsScreen(logsText: String, onClear: () -> Unit, onToast: (String) -> Unit) {
    val clipboard = LocalClipboardManager.current
    Row(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column {
            Text("LIVE DIAGNOSTICS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            Text("Live Engine Logs", style = MaterialTheme.typography.headlineMedium)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                clipboard.setText(AnnotatedString(logsText))
                onToast("Logs copied to clipboard")
            }, shape = RoundedCornerShape(8.dp)) { Text("Copy Logs") }
            OutlinedButton(onClick = onClear, shape = RoundedCornerShape(8.dp)) { Text("Clear") }
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth().height(460.dp),
        color = Color(0xFF060A10),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Box(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Text(logsText, fontFamily = MonoFontFamily, fontSize = 12.sp, color = Color(0xFFD6E2F0), lineHeight = 18.sp)
        }
    }
}
