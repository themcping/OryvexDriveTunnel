package app.oryvexdt.client

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.PersistableBundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.decorView.isForceDarkAllowed = false
        }
        val ui = ViewModelProvider(this)[OryvexDTScreenState::class.java]
        val uiPrefs = getSharedPreferences("oryvex_ui_prefs", MODE_PRIVATE)
        if (!ui.themeLoaded) {
            ui.themeMode = ThemeMode.fromKey(uiPrefs.getString("theme_mode", ThemeMode.System.key))
            ui.themeLoaded = true
        }
        setContent {
            val isDarkTheme = when (ui.themeMode) {
                ThemeMode.System -> isSystemInDarkTheme()
                ThemeMode.Light -> false
                ThemeMode.Dark -> true
            }
            val view = LocalView.current
            SideEffect {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !isDarkTheme
                controller.isAppearanceLightNavigationBars = !isDarkTheme
            }
            OryvexDTTheme(themeMode = ui.themeMode) {
                ConfigScreen(
                    ui = ui,
                    lifecycle = lifecycle,
                    onCycleTheme = {
                        val next = ui.themeMode.next()
                        ui.themeMode = next
                        uiPrefs.edit().putString("theme_mode", next.key).apply()
                    },
                )
            }
        }
    }
}

internal enum class OryvexDTPage(val title: String) {
    Home("Oryvex DriveTunnel"),
    Profiles("Profiles"),
    AddProfile("Add profile"),
    ReplaceProfile("Replace profile"),
    Settings("Connection settings"),
    VpnApps("VPN apps"),
    Performance("Performance"),
    Scanner("Edge IP Scanner"),
    Logs("Connection logs"),
    Updates("App updates"),
}

// Keep profile drafts and permission continuations in memory across rotation.
// Profile text must never be placed in the activity's saved-state Bundle.
internal class OryvexDTScreenState : ViewModel() {
    var page by mutableStateOf(OryvexDTPage.Home)
    var themeMode by mutableStateOf(ThemeMode.System)
    var themeLoaded = false
    var updateState by mutableStateOf<UpdateUiState>(UpdateUiState.Idle())
    var updateCheckJob: Job? = null
    var updateDownloadJob: Job? = null
    var pendingDeleteProfileId by mutableStateOf<String?>(null)
    var pendingRenameProfileId by mutableStateOf<String?>(null)
    var pendingShareProfileId by mutableStateOf<String?>(null)
    var replacingProfileId by mutableStateOf<String?>(null)
    var replacementParent = OryvexDTPage.Home
    var logsParent = OryvexDTPage.Settings
    var vpnAppsParent = OryvexDTPage.Settings
    var profileName by mutableStateOf("")
    var rawConfig by mutableStateOf("")
    var importError by mutableStateOf("")
    var isReadingProfile by mutableStateOf(false)
    private var profileReadJob: Job? = null
    val imports = ProfileImportGeneration()
    var pendingCameraPermission: ProfileImportGeneration.Request? = null
    var scanningProfile by mutableStateOf<ProfileImportGeneration.Request?>(null)
    var pendingVpnPermission: Pair<ClientProfile, ConnectionState>? = null
    var pendingNotificationProfile: ClientProfile? = null
    var notificationPermissionResolved by mutableStateOf(false)

    fun cancelProfileRead() {
        imports.cancel()
        profileReadJob?.cancel()
        profileReadJob = null
        isReadingProfile = false
    }

    fun clearDraft() {
        cancelProfileRead()
        scanningProfile = null
        replacingProfileId = null
        profileName = ""
        rawConfig = ""
        importError = ""
    }

    fun readProfile(uri: Uri, target: String, canUpdate: () -> Boolean, read: suspend (Uri) -> String) {
        cancelProfileRead()
        val request = imports.begin(target)
        isReadingProfile = true
        profileReadJob = viewModelScope.launch {
            try {
                val text = read(uri)
                if (imports.owns(request, target) && canUpdate()) {
                    rawConfig = text
                    importError = ""
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (imports.owns(request, target) && canUpdate()) {
                    importError = (error as? IllegalArgumentException)?.message
                        ?: "Could not read the selected file. Choose it again."
                }
            } finally {
                if (imports.owns(request, target)) isReadingProfile = false
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConfigScreen(ui: OryvexDTScreenState, lifecycle: Lifecycle, onCycleTheme: () -> Unit) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val clipboard = LocalClipboardManager.current
    val store = remember(appContext) { ProfileStore(appContext) }
    val connectionStore = remember(appContext) { ConnectionStateStore(appContext) }
    var profiles by remember { mutableStateOf(store.listProfiles()) }
    var selectedId by remember { mutableStateOf(store.selectedProfileId()) }
    var connection by remember { mutableStateOf(connectionStore.read()) }
    var metrics by remember { mutableStateOf<DriveMetrics?>(null) }
    var logs by remember { mutableStateOf("") }
    var exitCheck by remember(connection) { mutableStateOf<ExitCheck>(ExitCheck.Unchecked) }
    var locationState by remember { mutableStateOf<LocationLookupState>(LocationLookupState.Hidden) }
    var locationRefreshNonce by remember { mutableStateOf(0) }
    var exitCheckJob by remember(connection) { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val selected = profiles.firstOrNull { it.id == selectedId } ?: profiles.firstOrNull()
    // The service owns the active connection, even if the saved selection differs.
    val active = profiles.firstOrNull { it.id == connection.profileId }
    val panelProfile = if (connection.running) active else selected
    val panelConnection = connection.forProfile(panelProfile?.id)
    val names = remember(profiles) { displayProfileNames(profiles) }
    DisposableEffect(connection) {
        onDispose { exitCheckJob?.cancel() }
    }

    fun refreshProfiles() {
        profiles = store.listProfiles()
        selectedId = store.selectedProfileId()
    }

    fun acceptConnection(next: ConnectionState) {
        if (next != connection) {
            if (next.invalidatesDriveMetrics(connection)) metrics = null
            connection = next
        }
    }

    DisposableEffect(connectionStore) {
        val unsubscribe = connectionStore.observeChanges { acceptConnection(connectionStore.read()) }
        acceptConnection(connectionStore.read())
        onDispose { unsubscribe() }
    }

    fun refreshConnection() {
        val previous = connectionStore.read()
        if (previous.running && System.currentTimeMillis() - previous.updatedAtMillis > SERVICE_STATE_GRACE_MS &&
            !isOryvexDTServiceRunning(appContext, previous.mode)
        ) {
            connectionStore.finish(previous, "Disconnected")
        }
        acceptConnection(connectionStore.read())
    }

    fun refreshLogs() {
        val mode = connectionStore.read().mode
        scope.launch {
            val text = withContext(Dispatchers.IO) { runCatching { readOryvexDTLogs(appContext, mode) }.getOrDefault("") }
            if (mode == connectionStore.read().mode) logs = text
        }
    }

    fun updateSettings(change: (ClientProfile) -> ClientProfile) {
        if (!connectionStore.read().running) {
            store.selectedProfile()?.let { store.saveProfile(change(it)) }
            refreshProfiles()
        }
    }

    fun disconnect() {
        val sent = connectionStore.requestDisconnect { pending ->
            when (pending.mode) {
                ClientProfile.CONNECTION_MODE_VPN -> OryvexDTVpnService.stop(context, pending)
                ClientProfile.CONNECTION_MODE_PROXY -> OryvexDTProxyService.stop(context, pending)
                else -> false
            }
        }
        refreshConnection()
        if (!sent) scope.launch { snackbar.showSnackbar("Couldn’t request disconnect. Try again.") }
    }

    fun startVpn(profile: ClientProfile) {
        OryvexDTVpnService.start(context, profile)
        refreshConnection()
    }

    val vpnPermission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val pending = ui.pendingVpnPermission
        ui.pendingVpnPermission = null
        if (pending != null) {
            val (profile, previous) = pending
            if (result.resultCode == Activity.RESULT_OK) {
                if (connectionStore.read() == previous) startVpn(profile)
            } else if (connectionStore.finish(previous, "VPN permission was not granted")) {
                refreshConnection()
                scope.launch { snackbar.showSnackbar("Allow the Android VPN request to connect.") }
            }
        }
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        ui.notificationPermissionResolved = true
    }

    fun connect(profile: ClientProfile) {
        if (connectionStore.read().running || ui.pendingVpnPermission != null || ui.pendingNotificationProfile != null) return
        ui.cancelProfileRead()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !ui.notificationPermissionResolved &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            ui.pendingNotificationProfile = profile
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        if (profile.connectionMode == ClientProfile.CONNECTION_MODE_VPN) {
            val runtimeProfile = profile.copy(shareLan = false)
            if (runtimeProfile != profile) {
                store.saveProfile(runtimeProfile)
                refreshProfiles()
            }
            val consent = VpnService.prepare(context)
            if (consent == null) startVpn(runtimeProfile)
            else {
                val previous = connectionStore.read()
                if (previous.running) return
                ui.pendingVpnPermission = runtimeProfile to previous
                vpnPermission.launch(consent)
            }
        } else {
            OryvexDTProxyService.start(context, profile)
            refreshConnection()
        }
    }

    LaunchedEffect(ui.notificationPermissionResolved) {
        if (ui.notificationPermissionResolved) {
            val profile = ui.pendingNotificationProfile
            ui.pendingNotificationProfile = null
            profile?.let(::connect)
        }
    }
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                refreshConnection()
                val current = connection
                if (current.canShowDriveMetrics) {
                    val measurement = withContext(Dispatchers.IO) { readDriveMetrics(appContext, current) }
                    val actual = connectionStore.read()
                    if (actual.sharesLiveDiagnostics(current)) {
                        metrics = measurement
                    } else {
                        refreshConnection()
                    }
                }
                delay(2_000L)
            }
        }
    }
    LaunchedEffect(ui.page, connection.mode) {
        if (ui.page == OryvexDTPage.Logs) refreshLogs()
    }

    fun profileImportTarget(): String? = when (ui.page) {
        OryvexDTPage.Home -> "new".takeIf { store.listProfiles().isEmpty() }
        OryvexDTPage.AddProfile -> "new"
        OryvexDTPage.ReplaceProfile -> ui.replacingProfileId?.let { "replace:$it" }
        else -> null
    }
    fun ownsProfileImport(request: ProfileImportGeneration.Request): Boolean =
        request.target == profileImportTarget() && ui.imports.owns(request, request.target) &&
            !connectionStore.read().running

    fun pickedFile(uri: Uri?, replacement: Boolean) {
        val request = ui.imports.finishPicker(replacement) ?: return
        if (uri == null || !ownsProfileImport(request)) return
        ui.readProfile(uri, request.target, {
            profileImportTarget() == request.target && !connectionStore.read().running
        }) { readProfileDocument(appContext, it) }
    }
    val profilePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) {
        pickedFile(it, replacement = false)
    }
    val replacementPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) {
        pickedFile(it, replacement = true)
    }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val request = ui.pendingCameraPermission
        ui.pendingCameraPermission = null
        if (request != null && ownsProfileImport(request)) {
            if (granted) ui.scanningProfile = request
            else ui.importError = "Allow camera access in Android Settings to scan a QR code, or paste the profile."
        }
    }
    val cameraAvailable = remember(context) {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
    }
    fun scanProfile() {
        val target = profileImportTarget() ?: return
        if (ui.pendingCameraPermission != null || connectionStore.read().running) return
        ui.cancelProfileRead()
        ui.importError = ""
        val request = ui.imports.begin(target)
        if (context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            ui.scanningProfile = request
        } else {
            ui.pendingCameraPermission = request
            cameraPermission.launch(Manifest.permission.CAMERA)
        }
    }
    fun finishProfileScan(request: ProfileImportGeneration.Request): Boolean {
        if (ui.scanningProfile !== request) return false
        ui.scanningProfile = null
        return ownsProfileImport(request)
    }

    fun pasteProfile() {
        ui.cancelProfileRead()
        val manager = context.getSystemService(ClipboardManager::class.java)
        val text = manager?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text
        ui.importError = when {
            text != null && OryvexDTConfig.isOversizedDraft(text.length) -> PROFILE_TEXT_TOO_LARGE
            text.isNullOrBlank() -> "Copy the profile text and try again, or choose a profile file."
            else -> {
                ui.rawConfig = text.toString()
                ""
            }
        }
    }
    fun saveProfile() {
        ui.cancelProfileRead()
        val previous = connectionStore.read()
        if (previous.running) {
            ui.importError = "Disconnect before changing profiles."
            return
        }
        try {
            val replacing = ui.replacingProfileId
            if (replacing != null) {
                val original = profiles.firstOrNull { it.id == replacing }
                    ?: error("This profile was removed. Try adding a new profile.")
                store.saveProfile(original.withRenewedConfig(ui.rawConfig))
                if (previous.profileId == replacing) connectionStore.finish(previous, "Ready to connect")
                ui.page = ui.replacementParent
            } else {
                val name = ui.profileName.trim().ifBlank { nextProfileName(profiles) }
                val profile = ClientProfile.fromRawConfig(
                    name = name,
                    rawConfig = ui.rawConfig,
                    socksPort = ClientProfile.DEFAULT_SOCKS_PORT,
                    httpPort = ClientProfile.DEFAULT_HTTP_PORT,
                    shareLan = false,
                    connectionMode = ClientProfile.CONNECTION_MODE_VPN,
                ).copy(routeMode = ClientProfile.ROUTE_GOOGLE_FRONT)
                store.saveProfile(profile, makeSelected = true)
                ui.page = OryvexDTPage.Home
            }
            ui.clearDraft()
            refreshProfiles()
            refreshConnection()
            scope.launch { snackbar.showSnackbar(if (replacing == null) "Profile saved" else "Profile updated") }
        } catch (error: Exception) {
            ui.importError = error.message ?: "Could not save the profile. Check the profile text."
        }
    }
    fun openReplacement(profile: ClientProfile) {
        ui.clearDraft()
        ui.replacementParent = ui.page
        ui.replacingProfileId = profile.id
        ui.page = OryvexDTPage.ReplaceProfile
    }
    val updatePrefs = remember(appContext) {
        appContext.getSharedPreferences("oryvex_update_prefs", Context.MODE_PRIVATE)
    }

    fun checkForUpdates(manual: Boolean) {
        if (ui.updateState is UpdateUiState.Downloading || ui.updateState is UpdateUiState.Checking) return
        val prevChecked = ui.updateState.lastCheckedAtMs.takeIf { it > 0L }
            ?: updatePrefs.getLong("last_checked_at", 0L)
        if (manual) {
            ui.updateState = UpdateUiState.Checking(prevChecked)
        }
        ui.updateCheckJob?.cancel()
        ui.updateCheckJob = ui.viewModelScope.launch {
            val now = System.currentTimeMillis()
            val result = withContext(Dispatchers.IO) {
                runCatching { AppUpdater.checkLatestRelease() }
            }
            updatePrefs.edit().putLong("last_checked_at", now).apply()
            result.onSuccess { info ->
                if (info != null) {
                    val alreadyDownloaded = java.io.File(java.io.File(appContext.cacheDir, "updates"), info.assetName)
                    ui.updateState = if (alreadyDownloaded.isFile && (info.assetSizeBytes <= 0L || alreadyDownloaded.length() == info.assetSizeBytes)) {
                        UpdateUiState.ReadyToInstall(info, alreadyDownloaded, now)
                    } else {
                        UpdateUiState.Available(info, now)
                    }
                    if (!manual) {
                        scope.launch { snackbar.showSnackbar("Update v${info.version} is available") }
                    }
                } else {
                    ui.updateState = UpdateUiState.UpToDate(now)
                    if (manual) {
                        scope.launch { snackbar.showSnackbar("You're on the latest version") }
                    }
                }
            }.onFailure { err ->
                if (manual || ui.updateState is UpdateUiState.Idle) {
                    ui.updateState = UpdateUiState.Error(err.message ?: "Could not check for updates.", now)
                }
            }
        }
    }

    fun installDownloadedApk(apkFile: java.io.File) {
        val current = ui.updateState
        val result = runCatching { AppUpdater.launchInPlaceInstall(context, apkFile) }
        result.onSuccess { launchResult ->
            if (launchResult == ApkInstallLaunchResult.NeedsUnknownSourcesPermission) {
                if (current is UpdateUiState.ReadyToInstall) {
                    ui.updateState = current.copy(needsPermissionPrompt = true)
                }
                scope.launch { snackbar.showSnackbar("Enable Install unknown apps, then tap Install") }
            }
        }.onFailure { err ->
            scope.launch { snackbar.showSnackbar(err.message ?: "Could not launch installer") }
        }
    }

    fun downloadAndInstallUpdate(info: AppUpdateInfo) {
        if (ui.updateState is UpdateUiState.Downloading) return
        val checkedAt = ui.updateState.lastCheckedAtMs.takeIf { it > 0L } ?: System.currentTimeMillis()
        ui.updateState = UpdateUiState.Downloading(info, 0L, info.assetSizeBytes, checkedAt)
        ui.updateDownloadJob?.cancel()
        ui.updateDownloadJob = ui.viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    AppUpdater.downloadApk(appContext, info) { downloaded, total ->
                        ui.updateState = UpdateUiState.Downloading(info, downloaded, total, checkedAt)
                    }
                }
            }
            result.onSuccess { apkFile ->
                ui.updateState = UpdateUiState.ReadyToInstall(info, apkFile, checkedAt)
                installDownloadedApk(apkFile)
            }.onFailure { err ->
                ui.updateState = UpdateUiState.Error(err.message ?: "Download failed. Try again.", checkedAt)
            }
        }
    }

    LaunchedEffect(panelConnection.phase, panelProfile?.id, locationRefreshNonce) {
        if (panelConnection.phase == ConnectionPhase.CONNECTED && panelProfile != null) {
            locationState = LocationLookupState.Finding
            delay(900L)
            // Always probe exit location through the local tunnel SOCKS5 proxy.
            // In Android VPN mode the app itself is excluded from the TUN to avoid Drive API loops,
            // so a direct connection would report the user's ISP instead of the VPN exit server.
            val socksPort = panelProfile.socksPort
            val found = withContext(Dispatchers.IO) {
                runCatching { LocationResolver.detectLocation(appContext, socksProxyPort = socksPort) }.getOrNull()
            }
            locationState = if (found != null) LocationLookupState.Found(found) else LocationLookupState.Unavailable
        } else {
            locationState = LocationLookupState.Hidden
        }
    }

    LaunchedEffect(Unit) {
        val savedChecked = updatePrefs.getLong("last_checked_at", 0L)
        if (ui.updateState is UpdateUiState.Idle && savedChecked > 0L) {
            ui.updateState = UpdateUiState.Idle(savedChecked)
        }
        val elapsed = System.currentTimeMillis() - savedChecked
        if (elapsed < UPDATE_CHECK_INTERVAL_MS && savedChecked > 0L) {
            delay(UPDATE_CHECK_INTERVAL_MS - elapsed)
        } else {
            delay(3_000L)
        }
        while (true) {
            checkForUpdates(manual = false)
            delay(UPDATE_CHECK_INTERVAL_MS)
        }
    }

    fun up() {
        val parent = when (ui.page) {
            OryvexDTPage.Profiles, OryvexDTPage.Settings, OryvexDTPage.Updates -> OryvexDTPage.Home
            OryvexDTPage.AddProfile -> OryvexDTPage.Profiles
            OryvexDTPage.ReplaceProfile -> ui.replacementParent
            OryvexDTPage.VpnApps -> ui.vpnAppsParent
            OryvexDTPage.Performance, OryvexDTPage.Scanner -> OryvexDTPage.Settings
            OryvexDTPage.Logs -> ui.logsParent
            OryvexDTPage.Home -> OryvexDTPage.Home
        }
        if (ui.page == OryvexDTPage.AddProfile || ui.page == OryvexDTPage.ReplaceProfile) ui.clearDraft()
        ui.page = parent
    }
    BackHandler(enabled = ui.page != OryvexDTPage.Home, onBack = ::up)

    val profileForm: @Composable () -> Unit = {
        ProfileForm(
            replacingName = ui.replacingProfileId?.let(names::get),
            profileName = ui.profileName,
            rawConfig = ui.rawConfig,
            error = ui.importError,
            reading = ui.isReadingProfile,
            enabled = !connection.running,
            showHeading = ui.page == OryvexDTPage.Home,
            onNameChange = { ui.profileName = it },
            onTextChange = {
                ui.cancelProfileRead()
                if (OryvexDTConfig.isOversizedDraft(it.length)) {
                    ui.importError = PROFILE_TEXT_TOO_LARGE
                } else {
                    ui.rawConfig = it
                    ui.importError = ""
                }
            },
            onPaste = ::pasteProfile,
            onScanQr = if (cameraAvailable) ::scanProfile else null,
            onChooseFile = {
                ui.cancelProfileRead()
                profileImportTarget()?.let { target ->
                    ui.imports.beginPicker(target)?.let {
                        if (ui.replacingProfileId == null) profilePicker.launch("*/*")
                        else replacementPicker.launch("*/*")
                    }
                }
            },
            onCancelRead = ui::cancelProfileRead,
            onSave = ::saveProfile,
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = {
            SnackbarHost(snackbar) { data ->
                Surface(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                        Text(
                            text = data.visuals.message,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        },
        topBar = {
            OryvexDTTopBar(
                page = ui.page,
                onBack = ::up,
                themeMode = ui.themeMode,
                onCycleTheme = onCycleTheme,
                hasUpdate = ui.updateState.hasUpdateAvailable,
                onOpenUpdates = { ui.page = OryvexDTPage.Updates },
            )
        },
    ) { insets ->
        Box(
            modifier = Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets).imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Box(Modifier.widthIn(max = if (ui.page == OryvexDTPage.Home && panelProfile != null) 860.dp else 640.dp)
                .fillMaxWidth().fillMaxSize()) {
                AnimatedContent(
                    targetState = ui.page,
                    transitionSpec = {
                        (fadeIn(tween(190, easing = FastOutSlowInEasing)) +
                            slideInVertically(tween(190, easing = FastOutSlowInEasing)) { it / 18 }) togetherWith
                            (fadeOut(tween(140)) + slideOutVertically(tween(140)) { -it / 22 })
                    },
                    label = "oryvex_page_transition",
                ) { currentPage ->
                when (currentPage) {
                    OryvexDTPage.Home -> if (profiles.isEmpty() && !connection.running) profileForm() else {
                        ConnectionHome(
                            profile = panelProfile,
                            profileName = panelProfile?.id?.let(names::get),
                            connection = panelConnection,
                            backgroundFailureName = active?.id?.takeIf {
                                connection.phase == ConnectionPhase.FAILED && it != panelProfile?.id
                            }?.let(names::get),
                            metrics = metrics,
                            exitCheck = exitCheck,
                            onCheckExit = {
                                val profile = active
                                if (profile != null && exitCheck != ExitCheck.Checking && connection.canShowDriveMetrics) {
                                    val attempt = connection
                                    if (!connectionStore.read().sharesLiveDiagnostics(attempt)) {
                                        refreshConnection()
                                        return@ConnectionHome
                                    }
                                    exitCheck = ExitCheck.Checking
                                    exitCheckJob = scope.launch {
                                        val result = try {
                                            val result = runInterruptible(Dispatchers.IO) { probeExit(appContext, profile) }
                                            if (result.verified) ExitCheck.Replied(result.roundTripMs) else ExitCheck.NoReply
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (_: Exception) {
                                            ExitCheck.CouldNotCheck
                                        }
                                        if (connectionStore.read().sharesLiveDiagnostics(attempt)) exitCheck = result
                                        else refreshConnection()
                                    }
                                }
                            },
                            onConnect = { selected?.let(::connect) },
                            onDisconnect = ::disconnect,
                            onReplace = { selected?.let(::openReplacement) },
                            onOpenProfiles = { ui.page = OryvexDTPage.Profiles },
                            onOpenSettings = { ui.page = OryvexDTPage.Settings },
                            onOpenVpnApps = { ui.vpnAppsParent = OryvexDTPage.Home; ui.page = OryvexDTPage.VpnApps },
                            onOpenLogs = { ui.logsParent = OryvexDTPage.Home; ui.page = OryvexDTPage.Logs },
                            updateSummary = when (val u = ui.updateState) {
                                is UpdateUiState.Available -> "Update v${u.info.version} available"
                                is UpdateUiState.Downloading -> "Downloading v${u.info.version}…"
                                is UpdateUiState.ReadyToInstall -> "Ready to install v${u.info.version}"
                                is UpdateUiState.Checking -> "Checking for updates…"
                                is UpdateUiState.UpToDate -> "v${BuildConfig.VERSION_NAME} · Up to date"
                                else -> "v${BuildConfig.VERSION_NAME} · Auto-checks every 2h"
                            },
                            onOpenUpdates = { ui.page = OryvexDTPage.Updates },
                            locationState = locationState,
                            onRefreshLocation = { locationRefreshNonce++ },
                        )
                    }
                    OryvexDTPage.Profiles -> ProfilesPage(
                        profiles = profiles,
                        names = names,
                        currentId = panelProfile?.id,
                        running = connection.running,
                        onSelect = { profile ->
                            if (!connectionStore.read().running) {
                                store.selectProfile(profile.id)
                                refreshProfiles()
                                ui.page = OryvexDTPage.Home
                            }
                        },
                        onAdd = { ui.clearDraft(); ui.page = OryvexDTPage.AddProfile },
                        onReplace = ::openReplacement,
                        onRename = { ui.pendingRenameProfileId = it.id },
                        onRemove = { ui.pendingDeleteProfileId = it.id },
                        onShare = { ui.pendingShareProfileId = it.id },
                    )
                    OryvexDTPage.AddProfile, OryvexDTPage.ReplaceProfile -> profileForm()
                    OryvexDTPage.Settings -> panelProfile?.let { profile ->
                        SettingsPage(
                            profile = profile,
                            running = connection.running,
                            onModeChange = { mode -> updateSettings { it.copy(connectionMode = mode) } },
                            onRouteModeChange = { route -> updateSettings { it.copy(routeMode = route) } },
                            onProxyShareLanChange = { share, password -> updateSettings { it.withLanSharing(share, password) } },
                            onProxyPortsChange = { socks, http -> updateSettings { it.copy(socksPort = socks, httpPort = http) } },
                            onOpenVpnApps = { ui.vpnAppsParent = OryvexDTPage.Settings; ui.page = OryvexDTPage.VpnApps },
                            onOpenPerformance = { ui.page = OryvexDTPage.Performance },
                            onOpenScanner = { ui.page = OryvexDTPage.Scanner },
                            onUpdateAdvanced = { transform -> updateSettings(transform) },
                            onOpenLogs = { ui.logsParent = OryvexDTPage.Settings; ui.page = OryvexDTPage.Logs },
                        )
                    }
                    OryvexDTPage.VpnApps -> selected?.let { profile ->
                        VpnAppsPage(profile, enabled = !connection.running, onSave = { mode, allowed, excluded ->
                            val attempt = connectionStore.read()
                            updateSettings { it.copy(vpnAppMode = mode, vpnAllowedApps = allowed, vpnExcludedApps = excluded) }
                            if (attempt.phase == ConnectionPhase.FAILED && attempt.profileId == profile.id &&
                                isVpnAppSelectionFailure(attempt.message)
                            ) {
                                connectionStore.finish(attempt, "Ready to connect")
                                refreshConnection()
                            }
                            ui.page = ui.vpnAppsParent
                        })
                    }
                    OryvexDTPage.Performance -> panelProfile?.let { profile ->
                        PerformancePage(profile.performance, metrics, enabled = !connection.running, onPerformanceChange = {
                            updateSettings { current -> current.copy(performance = it) }
                        })
                    }
                    OryvexDTPage.Scanner -> panelProfile?.let { profile ->
                        EdgeScannerPage(
                            profile = profile,
                            running = connection.running,
                            onApplyIp = { ip, sni, switchEdge ->
                                updateSettings { current ->
                                    current.copy(
                                        googleIp = ip,
                                        frontSni = sni,
                                        routeMode = if (switchEdge && current.routeMode != ClientProfile.ROUTE_GOOGLE_STEALTH) {
                                            ClientProfile.ROUTE_GOOGLE_EDGE
                                        } else current.routeMode,
                                    )
                                }
                                scope.launch { snackbar.showSnackbar("Pinned Google Edge IP $ip") }
                            },
                        )
                    }
                    OryvexDTPage.Logs -> LogsPage(logs, onRefresh = ::refreshLogs, onCopy = {
                        clipboard.setText(AnnotatedString(logs))
                        scope.launch { snackbar.showSnackbar("Logs copied") }
                    })
                    OryvexDTPage.Updates -> UpdatesPage(
                        state = ui.updateState,
                        onCheckNow = { checkForUpdates(manual = true) },
                        onDownloadAndInstall = ::downloadAndInstallUpdate,
                        onInstallDownloaded = ::installDownloadedApk,
                    )
                }
                }
            }
        }
    }

    ui.scanningProfile?.let { request ->
        ProfileQrScanner(
            onDismiss = { finishProfileScan(request) },
            onCameraError = {
                if (finishProfileScan(request)) {
                    ui.importError = "Could not open the camera. Try again or paste the profile."
                }
            },
            onCode = { text ->
                if (finishProfileScan(request)) {
                    val scanned = OryvexDTConfig.scannedProfile(text)
                    if (scanned == null) {
                        ui.importError = "Scan a OryvexDriveTunnel profile QR code or paste the profile."
                    } else {
                        ui.rawConfig = scanned
                        ui.importError = ""
                    }
                }
            },
        )
    }
    profiles.firstOrNull { it.id == ui.pendingShareProfileId }?.let { profile ->
        ProfileShareDialog(
            rawConfig = profile.rawConfig,
            onDismiss = { ui.pendingShareProfileId = null },
            onCopy = {
                val clip = ClipData.newPlainText("OryvexDriveTunnel profile", it)
                clip.description.extras = PersistableBundle().apply {
                    // ClipDescription.EXTRA_IS_SENSITIVE on API 33 and later.
                    putBoolean("android.content.extra.IS_SENSITIVE", true)
                }
                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
            },
            onShare = {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, it)
                }
                ui.pendingShareProfileId = null
                context.startActivity(Intent.createChooser(send, "Share OryvexDriveTunnel profile"))
            },
        )
    }
    profiles.firstOrNull { it.id == ui.pendingRenameProfileId }?.let { profile ->
        RenameProfileDialog(
            name = profile.name,
            onDismiss = { ui.pendingRenameProfileId = null },
            onSave = { name ->
                if (!connectionStore.read().running) {
                    store.saveProfile(profile.copy(name = name))
                    refreshProfiles()
                }
                ui.pendingRenameProfileId = null
            },
        )
    }
    val deleteTarget = profiles.firstOrNull { it.id == ui.pendingDeleteProfileId }
    var lastDeleteTarget by remember { mutableStateOf<ClientProfile?>(null) }
    var lastDeleteName by remember { mutableStateOf("") }
    if (deleteTarget != null) {
        lastDeleteTarget = deleteTarget
        lastDeleteName = names[deleteTarget.id] ?: deleteTarget.name
    }
    AnimatedVisibility(
        visible = deleteTarget != null,
        enter = fadeIn(tween(190)),
        exit = fadeOut(tween(150)),
    ) {
        val target = lastDeleteTarget ?: return@AnimatedVisibility
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xB304080F))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { ui.pendingDeleteProfileId = null },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier
                    .animateEnterExit(
                        enter = scaleIn(initialScale = 0.92f, animationSpec = tween(210, easing = FastOutSlowInEasing)) +
                            slideInVertically(tween(210, easing = FastOutSlowInEasing)) { 24 },
                        exit = scaleOut(targetScale = 0.94f, animationSpec = tween(150)) +
                            slideOutVertically(tween(150)) { 14 },
                    )
                    .padding(24.dp)
                    .widthIn(max = 380.dp)
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.error),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("!", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(14.dp))
                    Text("Remove profile?", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Remove $lastDeleteName from this device. You will need the original profile to add it again.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(20.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = { ui.pendingDeleteProfileId = null },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                        ) { Text("Cancel") }
                        Button(
                            onClick = {
                                if (!connectionStore.read().running) {
                                    store.deleteProfile(target.id)
                                    refreshProfiles()
                                    if (profiles.isEmpty()) ui.page = OryvexDTPage.Home
                                }
                                ui.pendingDeleteProfileId = null
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            shape = RoundedCornerShape(10.dp),
                        ) { Text("Remove", color = Color.White) }
                    }
                }
            }
        }
    }
}
