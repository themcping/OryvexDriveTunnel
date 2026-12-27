package app.oryvexdt.client

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WifiTethering
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.BrightnessAuto
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.NumberFormat

// Keep the brand monochrome. Tonal green is reserved for live status and the
// matching dark role remains distinct from the normal foreground.
private val LightColors = lightColorScheme(
    primary = Color(0xFF0284C7),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE0F2FE),
    onPrimaryContainer = Color(0xFF0C4A6E),
    secondary = Color(0xFF059669),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDCFCE7),
    onSecondaryContainer = Color(0xFF065F46),
    tertiary = Color(0xFF334155),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE2E8F0),
    onTertiaryContainer = Color(0xFF0F172A),
    error = Color(0xFFDC2626),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF991B1B),
    background = Color(0xFFF1F5F9),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFF8FAFC),
    onSurfaceVariant = Color(0xFF1E293B),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFEEF2F7),
    surfaceContainerHighest = Color(0xFFE2E8F0),
    outline = Color(0xFF64748B),
    outlineVariant = Color(0xFFCBD5E1),
    inverseSurface = Color(0xFF0F172A),
    inverseOnSurface = Color(0xFFF8FAFC),
    inversePrimary = Color(0xFF38BDF8),
    surfaceTint = Color(0xFF0284C7),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF0EA5E9),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF0C3654),
    onPrimaryContainer = Color(0xFFE0F2FE),
    secondary = Color(0xFF10B981),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFF0F3A2B),
    onSecondaryContainer = Color(0xFFD1FAE5),
    tertiary = Color(0xFFCBD5E1),
    onTertiary = Color(0xFF0F172A),
    tertiaryContainer = Color(0xFF1E293B),
    onTertiaryContainer = Color(0xFFF1F5F9),
    error = Color(0xFFEF4444),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFF2E1218),
    onErrorContainer = Color(0xFFFEE2E2),
    background = Color(0xFF090E16),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF0D1420),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF182334),
    onSurfaceVariant = Color(0xFFCBD5E1),
    surfaceContainerLow = Color(0xFF0D1420),
    surfaceContainer = Color(0xFF121B29),
    surfaceContainerHigh = Color(0xFF182334),
    surfaceContainerHighest = Color(0xFF1E2C41),
    outline = Color(0xFF64748B),
    outlineVariant = Color(0xFF233248),
    inverseSurface = Color(0xFFF1F5F9),
    inverseOnSurface = Color(0xFF0F172A),
    inversePrimary = Color(0xFF0284C7),
    surfaceTint = Color(0xFF38BDF8),
)

internal enum class ThemeMode(val key: String, val label: String) {
    System("system", "Auto"),
    Light("light", "Light"),
    Dark("dark", "Dark");

    fun next(): ThemeMode = when (this) {
        System -> Dark
        Dark -> Light
        Light -> System
    }

    companion object {
        fun fromKey(key: String?): ThemeMode = entries.firstOrNull { it.key == key } ?: System
    }
}

@Composable
internal fun OryvexDTTheme(themeMode: ThemeMode = ThemeMode.System, content: @Composable () -> Unit) {
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val dark = when (themeMode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = oryvexdtTypography(isRtl),
        content = content,
    )
}

@Composable
internal fun oryvexOutlinedTextFieldColors(): TextFieldColors {
    val c = MaterialTheme.colorScheme
    return OutlinedTextFieldDefaults.colors(
        focusedTextColor = c.onSurface,
        unfocusedTextColor = c.onSurface,
        disabledTextColor = c.onSurfaceVariant,
        cursorColor = c.primary,
        focusedBorderColor = c.primary,
        unfocusedBorderColor = c.outline,
        focusedLabelColor = c.primary,
        unfocusedLabelColor = c.onSurfaceVariant,
        focusedPlaceholderColor = c.onSurfaceVariant,
        unfocusedPlaceholderColor = c.onSurfaceVariant,
        focusedSupportingTextColor = c.onSurfaceVariant,
        unfocusedSupportingTextColor = c.onSurfaceVariant,
        focusedTrailingIconColor = c.onSurfaceVariant,
        unfocusedTrailingIconColor = c.onSurfaceVariant,
        focusedContainerColor = c.surface,
        unfocusedContainerColor = c.surface,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OryvexDTTopBar(
    page: OryvexDTPage,
    onBack: () -> Unit,
    themeMode: ThemeMode = ThemeMode.System,
    onCycleTheme: (() -> Unit)? = null,
    hasUpdate: Boolean = false,
    onOpenUpdates: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    TopAppBar(
        title = {
            if (page == OryvexDTPage.Home) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Image(
                        painterResource(R.drawable.logo_mark),
                        contentDescription = null,
                        modifier = Modifier.size(32.dp),
                    )
                    Text(
                        page.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onBackground,
                    )
                }
            } else {
                Text(
                    page.title,
                    color = colors.onBackground,
                    modifier = Modifier.semantics { heading() },
                )
            }
        },
        navigationIcon = if (page == OryvexDTPage.Home) ({}) else ({
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = colors.onBackground)
            }
        }),
        actions = {
            if (page == OryvexDTPage.Home && onOpenUpdates != null) {
                IconButton(onClick = onOpenUpdates) {
                    Box {
                        Icon(
                            imageVector = Icons.Outlined.SystemUpdate,
                            contentDescription = if (hasUpdate) "Update available" else "App updates",
                            tint = if (hasUpdate) colors.primary else colors.onBackground,
                        )
                        if (hasUpdate) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .align(Alignment.TopEnd)
                                    .clip(CircleShape)
                                    .background(colors.secondary),
                            )
                        }
                    }
                }
            }
            if (page == OryvexDTPage.Home && onCycleTheme != null) {
                IconButton(onClick = onCycleTheme) {
                    Icon(
                        imageVector = when (themeMode) {
                            ThemeMode.Light -> Icons.Outlined.LightMode
                            ThemeMode.Dark -> Icons.Outlined.DarkMode
                            ThemeMode.System -> Icons.Outlined.BrightnessAuto
                        },
                        contentDescription = "Theme: ${themeMode.label}",
                        tint = colors.onBackground,
                    )
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            titleContentColor = MaterialTheme.colorScheme.onBackground,
            navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
            actionIconContentColor = MaterialTheme.colorScheme.onBackground,
        ),
    )
}

internal sealed interface ExitCheck {
    data object Unchecked : ExitCheck
    data object Checking : ExitCheck
    data object NoReply : ExitCheck
    data object CouldNotCheck : ExitCheck
    data class Replied(val roundTripMs: Long) : ExitCheck
}

@Composable
internal fun ConnectionHome(
    profile: ClientProfile?,
    profileName: String?,
    connection: ConnectionState,
    backgroundFailureName: String?,
    metrics: DriveMetrics?,
    exitCheck: ExitCheck,
    onCheckExit: () -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onReplace: () -> Unit,
    onOpenProfiles: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenVpnApps: () -> Unit,
    onOpenLogs: () -> Unit,
    updateSummary: String = "v${BuildConfig.VERSION_NAME} · Auto-checks every 2h",
    onOpenUpdates: () -> Unit = {},
    locationState: LocationLookupState = LocationLookupState.Hidden,
    onRefreshLocation: () -> Unit = {},
) {
    val mode = if (connection.running) connection.mode.ifBlank {
        profile?.connectionMode ?: ClientProfile.CONNECTION_MODE_VPN
    } else profile?.connectionMode ?: ClientProfile.CONNECTION_MODE_VPN
    val proxy = mode == ClientProfile.CONNECTION_MODE_PROXY
    val failed = connection.phase == ConnectionPhase.FAILED
    val disconnecting = connection.phase == ConnectionPhase.DISCONNECTING
    val googleRecovery = if (failed) googleAccessRecovery(connection.message) else null
    val accessExpired = googleRecovery == GoogleAccessRecovery.RenewGrant
    val missingApps = !proxy && !connection.running && profile?.vpnAppMode == ClientProfile.VPN_APPS_SELECTED &&
        (profile.vpnAllowedApps.isEmpty() || (failed && isVpnAppSelectionFailure(connection.message)))
    val title = when (connection.phase) {
        ConnectionPhase.CONNECTED -> if (proxy) "Proxy running" else "VPN running"
        ConnectionPhase.CONNECTING -> "Connecting…"
        ConnectionPhase.DISCONNECTING -> "Disconnecting…"
        ConnectionPhase.FAILED -> when {
            accessExpired -> "Profile needs renewal"
            googleRecovery != null -> GOOGLE_ACCESS_NEEDS_ATTENTION
            missingApps -> "No VPN apps available"
            else -> "Couldn’t connect"
        }
        ConnectionPhase.IDLE -> "Disconnected"
    }
    val detail = when {
        disconnecting -> if (proxy) "Stopping the local proxy." else "Stopping the Android VPN."
        connection.running && profile == null -> "The active profile is missing. Disconnect and add it again."
        connection.phase == ConnectionPhase.CONNECTING -> if (proxy) "Starting the local proxy." else "Starting the Android VPN."
        connection.phase == ConnectionPhase.CONNECTED -> when {
            proxy && profile?.shareLan == true -> "The proxy is listening on your local network."
            proxy -> "The proxy is listening on this device."
            else -> "Android has started the VPN."
        }
        accessExpired -> "Ask the person running the exit for a renewed profile, then paste it here."
        googleRecovery != null -> "Ask the exit operator to check Google access. If they send a profile for a new Google setup, add it in Profiles."
        missingApps -> "Choose at least one installed app to use this VPN."
        failed -> connectionFailureHint(connection.message, proxy)
        connection.message == "VPN permission was not granted" -> "Allow Android’s VPN request when you connect."
        else -> "OryvexDriveTunnel isn’t routing traffic."
    }

    val status: @Composable () -> Unit = {
        val live = connection.phase == ConnectionPhase.CONNECTED
        val colors = MaterialTheme.colorScheme
        val connectingNow = connection.phase == ConnectionPhase.CONNECTING || disconnecting
        val powerRingBg = animateColorAsState(
            targetValue = when {
                failed -> colors.errorContainer
                live -> colors.secondaryContainer
                connectingNow -> Color(0x33F59E0B)
                else -> colors.primaryContainer
            },
            animationSpec = tween(durationMillis = 240),
            label = "powerRingBg",
        ).value
        val powerCoreBg = animateColorAsState(
            targetValue = when {
                failed -> colors.error
                live -> colors.secondary
                connectingNow -> Color(0xFFF59E0B)
                else -> colors.primary
            },
            animationSpec = tween(durationMillis = 240),
            label = "powerCoreBg",
        ).value
        val primaryAction: () -> Unit = {
            if (connection.running) {
                if (!disconnecting) onDisconnect()
            } else if (profile != null) {
                when {
                    accessExpired -> onReplace()
                    googleRecovery != null -> onOpenProfiles()
                    missingApps -> onOpenVpnApps()
                    else -> onConnect()
                }
            } else {
                onOpenProfiles()
            }
        }
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colors.surfaceContainer,
            contentColor = colors.onSurface,
            border = BorderStroke(1.dp, if (live) colors.secondary else if (failed) colors.error else colors.outlineVariant),
            modifier = Modifier.fillMaxWidth().animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
        ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val pulseTransition = rememberInfiniteTransition(label = "powerPulse")
            val pulseScale = if (live || connectingNow) {
                pulseTransition.animateFloat(
                    initialValue = 1.0f,
                    targetValue = 1.08f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = if (connectingNow) 750 else 1600, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "pulseScale",
                ).value
            } else 1.0f

            Box(
                modifier = Modifier.size(144.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(138.dp)
                        .graphicsLayer {
                            scaleX = pulseScale
                            scaleY = pulseScale
                        }
                        .clip(CircleShape)
                        .background(powerRingBg)
                        .clickable(enabled = !disconnecting, onClick = primaryAction),
                )
                Surface(
                    modifier = Modifier
                        .size(106.dp)
                        .clickable(enabled = !disconnecting, onClick = primaryAction),
                    shape = CircleShape,
                    color = powerCoreBg,
                    contentColor = Color.White,
                    border = BorderStroke(2.dp, Color.White.copy(alpha = 0.22f)),
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (connectingNow) {
                            CircularProgressIndicator(Modifier.size(30.dp), strokeWidth = 3.dp, color = Color.White)
                        } else {
                            Icon(
                                imageVector = when {
                                    failed -> Icons.Outlined.ErrorOutline
                                    proxy && live -> Icons.Outlined.WifiTethering
                                    else -> Icons.Rounded.PowerSettingsNew
                                },
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(36.dp),
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = when {
                                live -> "STOP"
                                connectingNow -> "WAIT"
                                failed -> "RETRY"
                                else -> "CONNECT"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Column(
                modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineLarge,
                    color = colors.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    detail,
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                )
            }
            ConnectedLocationPill(
                state = locationState,
                onRetry = onRefreshLocation,
                modifier = Modifier.padding(top = 14.dp),
            )
            Spacer(Modifier.height(18.dp))
            if (connection.running) {
                OutlinedButton(
                    onClick = onDisconnect,
                    enabled = !disconnecting,
                    border = BorderStroke(1.dp, colors.error),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.error),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                ) {
                    Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(when {
                        disconnecting -> "Disconnecting…"
                        connection.phase == ConnectionPhase.CONNECTING -> "Cancel connection"
                        else -> "Disconnect"
                    })
                }
            } else {
                val action = when {
                    accessExpired -> onReplace
                    googleRecovery != null -> onOpenProfiles
                    missingApps -> onOpenVpnApps
                    else -> onConnect
                }
                Button(
                    onClick = action,
                    enabled = profile != null,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                ) {
                    if (googleRecovery == null && !missingApps) {
                        Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(when {
                        accessExpired -> "Replace profile"
                        googleRecovery != null -> "Manage profiles"
                        missingApps -> "Choose VPN apps"
                        failed -> "Retry connection"
                        else -> "Connect"
                    })
                }
            }
            if (googleRecovery == GoogleAccessRecovery.ContactExitOperator && profile != null) {
                TextButton(onClick = onConnect) { Text("Retry connection") }
            }
            if (failed && !accessExpired) TextButton(onClick = onOpenLogs) { Text("View connection logs") }
            if (metrics?.backoffActive == true) {
                StatusNotice("Google Drive is limiting requests. Traffic may pause.")
            }
            if ((metrics?.recentUdpRemoteExitLimitHits ?: 0L) > 0L) {
                StatusNotice("The exit is full for new UDP traffic. Retry the call when another device disconnects.")
            } else if ((metrics?.recentUdpAdmissionLimitHits ?: 0L) > 0L) {
                StatusNotice("OryvexDriveTunnel reached this phone’s UDP connection limit. Close an unused call or app and try again.")
            }
        }
        }
    }
    val details: @Composable () -> Unit = {
        Column(modifier = Modifier.animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))) {
            HorizontalDivider()
            if (connection.phase == ConnectionPhase.CONNECTED) {
                ExitStatus(exitCheck, metrics?.udpEvidence ?: UdpEvidence.Unknown, profile != null, onCheckExit)
                HorizontalDivider()
            }
            SettingsRow(
                title = "Profile",
                detail = profileName ?: "Active profile unavailable",
                icon = Icons.Outlined.AccountCircle,
                onClick = onOpenProfiles,
                maxDetailLines = 2,
            )
            HorizontalDivider()
            if (profile != null) {
                SettingsRow(
                    title = "Connection settings",
                    detail = "${routingSummary(profile, proxy)} · ${googleRouteLabel(profile.routeMode)}",
                    icon = Icons.Outlined.Settings,
                    onClick = onOpenSettings,
                )
                HorizontalDivider()
            }
            SettingsRow(
                title = "App updates",
                detail = updateSummary,
                icon = Icons.Outlined.SystemUpdate,
                onClick = onOpenUpdates,
            )
            HorizontalDivider()
            if (backgroundFailureName != null) {
                Text(
                    "Last attempt with $backgroundFailureName failed. Select it in Profiles to see how to recover.",
                    modifier = Modifier.padding(top = 12.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Text(
                "Oryvex DriveTunnel v${BuildConfig.VERSION_NAME} · Created by Muvixo",
                modifier = Modifier.padding(top = 18.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val twoColumns = maxWidth >= 700.dp && LocalDensity.current.fontScale <= 1.3f
        if (twoColumns) {
            Row(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 22.dp),
                horizontalArrangement = Arrangement.spacedBy(44.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) { status() }
                Box(Modifier.weight(1f)) { details() }
            }
        } else {
            val compact = maxWidth < 380.dp
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = if (compact) 16.dp else 24.dp, vertical = if (compact) 14.dp else 20.dp),
                verticalArrangement = Arrangement.spacedBy(if (compact) 18.dp else 24.dp),
            ) {
                status()
                details()
            }
        }
    }
}

internal fun vpnAppsSummary(profile: ClientProfile): String {
    val excluded = profile.vpnAppMode == ClientProfile.VPN_APPS_EXCLUDED
    if (profile.vpnAppMode == ClientProfile.VPN_APPS_ALL || (excluded && profile.vpnExcludedApps.isEmpty())) return "All apps"
    val count = if (excluded) profile.vpnExcludedApps.size else profile.vpnAllowedApps.size
    val apps = if (count == 1) "1 app" else "$count apps"
    return if (excluded) "All except $apps" else apps
}

private fun routingSummary(profile: ClientProfile, proxy: Boolean): String = when {
    !proxy -> "VPN · ${vpnAppsSummary(profile)}"
    profile.shareLan -> "LAN proxy"
    else -> "Local proxy"
}

private fun connectionFailureHint(message: String, proxy: Boolean): String {
    val text = message.lowercase()
    return when {
        message == DRIVE_CLOCK_SKEW_HINT || message == DRIVE_CLOCK_UNVERIFIED_HINT -> message
        "permission was revoked" in text -> "Android revoked the VPN permission. Try connecting again to allow it."
        "foreground service timeout" in text ->
            "Android stopped the proxy at its background time limit. Reconnect or try VPN mode."
        "address already in use" in text || "is still in use on" in text ->
            "A local port is in use. Close the other app or open ${if (proxy) "Proxy ports" else "Local ports"} in Connection settings."
        "timeout" in text || "deadline exceeded" in text ->
            "OryvexDriveTunnel timed out. Check your network and the selected Google route, then retry."
        "not found" in text || "mailbox missing" in text ->
            "OryvexDriveTunnel couldn’t find a required resource. Check the logs or ask the exit operator to check the Drive mailbox."
        else -> "Try again. If the problem repeats, open the connection logs."
    }
}

@Composable
private fun StatusNotice(text: String) {
    Text(text, modifier = Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun ExitStatus(check: ExitCheck, udpEvidence: UdpEvidence, enabled: Boolean, onCheck: () -> Unit) {
    val palette = MaterialTheme.colorScheme
    val title = when (check) {
        ExitCheck.Unchecked -> "Exit TCP not checked"
        ExitCheck.Checking -> "Checking exit TCP…"
        ExitCheck.NoReply -> "No verified TCP reply"
        ExitCheck.CouldNotCheck -> "Exit TCP check unavailable"
        is ExitCheck.Replied -> "Exit TCP verified"
    }
    val detail = when (check) {
        ExitCheck.Unchecked -> if (enabled) "Check for a TCP reply from the exit through Google Drive." else "Reconnect with a saved profile to check the exit."
        ExitCheck.Checking -> "Waiting for an authenticated TCP reply."
        ExitCheck.NoReply -> "Check that the exit is running, then try again."
        ExitCheck.CouldNotCheck -> "Reconnect and try again."
        is ExitCheck.Replied -> {
            val seconds = NumberFormat.getNumberInstance().apply { maximumFractionDigits = 2 }
                .format(check.roundTripMs.toDouble() / 1000)
            "Authenticated reply in $seconds s."
        }
    }
    Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp)) {
        Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (check is ExitCheck.Replied) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null,
                        tint = palette.secondary, modifier = Modifier.size(18.dp))
                }
                Text(title, style = MaterialTheme.typography.titleMedium, color = palette.onSurface)
            }
            Spacer(Modifier.height(2.dp))
            Text(
                detail,
                color = palette.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
            )
        }
        if (enabled && check != ExitCheck.Checking) {
            TextButton(onClick = onCheck, modifier = Modifier.align(Alignment.Start).heightIn(min = 48.dp)) {
                Text(if (check == ExitCheck.Unchecked) "Check exit" else "Check again")
            }
        } else {
            Spacer(Modifier.height(8.dp))
        }
        val udpStatus = when (udpEvidence) {
            UdpEvidence.Unknown -> "UDP status unavailable."
            UdpEvidence.NotEnabled -> "UDP preview is off for this connection."
            UdpEvidence.NoReturnObserved -> "UDP preview is configured. OryvexDriveTunnel hasn’t received UDP from the exit yet."
            UdpEvidence.ReturnObserved -> "OryvexDriveTunnel received UDP from the exit on this connection."
        }
        Text(udpStatus, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = palette.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}
