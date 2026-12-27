package app.oryvexdt.client

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.DateFormat
import java.util.Date

internal const val UPDATE_CHECK_INTERVAL_MS: Long = 2L * 60L * 60L * 1000L

internal data class AppUpdateInfo(
    val version: String,
    val tagName: String,
    val releaseNotes: String,
    val downloadUrl: String,
    val assetName: String,
    val assetSizeBytes: Long,
)

internal sealed interface UpdateUiState {
    data class Idle(val lastCheckedAt: Long = 0L) : UpdateUiState
    data class Checking(val lastCheckedAt: Long = 0L) : UpdateUiState
    data class UpToDate(val lastCheckedAt: Long) : UpdateUiState
    data class Available(val info: AppUpdateInfo, val lastCheckedAt: Long) : UpdateUiState
    data class Downloading(
        val info: AppUpdateInfo,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val lastCheckedAt: Long,
    ) : UpdateUiState
    data class ReadyToInstall(
        val info: AppUpdateInfo,
        val apkFile: File,
        val lastCheckedAt: Long,
        val needsPermissionPrompt: Boolean = false,
    ) : UpdateUiState
    data class Error(val message: String, val lastCheckedAt: Long) : UpdateUiState
}

internal val UpdateUiState.hasUpdateAvailable: Boolean
    get() = this is UpdateUiState.Available ||
        this is UpdateUiState.Downloading ||
        this is UpdateUiState.ReadyToInstall

internal val UpdateUiState.lastCheckedAtMs: Long
    get() = when (this) {
        is UpdateUiState.Idle -> lastCheckedAt
        is UpdateUiState.Checking -> lastCheckedAt
        is UpdateUiState.UpToDate -> lastCheckedAt
        is UpdateUiState.Available -> lastCheckedAt
        is UpdateUiState.Downloading -> lastCheckedAt
        is UpdateUiState.ReadyToInstall -> lastCheckedAt
        is UpdateUiState.Error -> lastCheckedAt
    }

internal enum class ApkInstallLaunchResult {
    LaunchedInstaller,
    NeedsUnknownSourcesPermission,
}

internal object AppUpdater {
    fun normalizeVersion(raw: String): String =
        raw.trim().removePrefix("v").removePrefix("V")

    fun compareVersions(latest: String, current: String): Int {
        val a = parseNumericParts(latest)
        val b = parseNumericParts(current)
        val len = maxOf(a.size, b.size)
        for (i in 0 until len) {
            val av = a.getOrElse(i) { 0 }
            val bv = b.getOrElse(i) { 0 }
            if (av != bv) return av.compareTo(bv)
        }
        return normalizeVersion(latest).compareTo(normalizeVersion(current), ignoreCase = true)
    }

    private fun parseNumericParts(raw: String): List<Int> {
        val core = normalizeVersion(raw).substringBefore("-").substringBefore("+")
        return core.split(".").mapNotNull { it.toIntOrNull() }
    }

    fun checkLatestRelease(
        currentVersion: String = BuildConfig.VERSION_NAME,
        repo: String = BuildConfig.UPDATE_REPO,
    ): AppUpdateInfo? {
        val apiUrl = "https://api.github.com/repos/$repo/releases/latest"
        val conn = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "OryvexDriveTunnel-Android/$currentVersion")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("Update server returned HTTP $code")
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val tagName = json.optString("tag_name", "").trim()
            if (tagName.isEmpty()) return null
            val latestVer = normalizeVersion(tagName)
            if (compareVersions(latestVer, currentVersion) <= 0) return null

            val assets = json.optJSONArray("assets") ?: return null
            val abi = preferredAbi()
            var universalUrl = ""
            var universalName = ""
            var universalSize = 0L
            var abiUrl = ""
            var abiName = ""
            var abiSize = 0L
            var fallbackUrl = ""
            var fallbackName = ""
            var fallbackSize = 0L

            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "")
                val url = asset.optString("browser_download_url", "")
                val size = asset.optLong("size", 0L)
                if (!name.endsWith(".apk", ignoreCase = true) || url.isBlank()) continue
                if (abi.isNotEmpty() && name.contains(abi, ignoreCase = true)) {
                    abiUrl = url; abiName = name; abiSize = size
                } else if (name.contains("universal", ignoreCase = true)) {
                    universalUrl = url; universalName = name; universalSize = size
                } else if (fallbackUrl.isEmpty()) {
                    fallbackUrl = url; fallbackName = name; fallbackSize = size
                }
            }

            val chosenUrl = abiUrl.ifEmpty { universalUrl.ifEmpty { fallbackUrl } }
            val chosenName = abiName.ifEmpty { universalName.ifEmpty { fallbackName } }
            val chosenSize = if (abiUrl.isNotEmpty()) abiSize else if (universalUrl.isNotEmpty()) universalSize else fallbackSize
            if (chosenUrl.isEmpty()) {
                throw IllegalStateException("Release $tagName has no Android APK asset yet.")
            }

            val notes = json.optString("body", "").trim()
            return AppUpdateInfo(
                version = latestVer,
                tagName = tagName,
                releaseNotes = notes,
                downloadUrl = chosenUrl,
                assetName = chosenName,
                assetSizeBytes = chosenSize,
            )
        } finally {
            conn.disconnect()
        }
    }

    private fun preferredAbi(): String {
        val abis = Build.SUPPORTED_ABIS ?: return ""
        return when {
            abis.any { it.equals("arm64-v8a", ignoreCase = true) } -> "arm64-v8a"
            abis.any { it.equals("armeabi-v7a", ignoreCase = true) } -> "armeabi-v7a"
            else -> ""
        }
    }

    fun downloadApk(
        context: Context,
        info: AppUpdateInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): File {
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        // Clean stale APKs before downloading
        updatesDir.listFiles()?.forEach { old ->
            if (old.isFile && old.name != info.assetName) old.delete()
        }
        val partFile = File(updatesDir, "${info.assetName}.part")
        val targetFile = File(updatesDir, info.assetName)
        if (targetFile.exists()) targetFile.delete()
        if (partFile.exists()) partFile.delete()

        var currentUrl = info.downloadUrl
        var redirects = 0
        while (redirects < 6) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 20_000
                readTimeout = 60_000
                setRequestProperty("User-Agent", "OryvexDriveTunnel-Android/${BuildConfig.VERSION_NAME}")
            }
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    val location = conn.getHeaderField("Location")
                        ?: throw IllegalStateException("Redirect missing Location header")
                    currentUrl = URL(URL(currentUrl), location).toString()
                    redirects++
                    continue
                }
                if (code !in 200..299) {
                    throw IllegalStateException("Download failed with HTTP $code")
                }
                val total = conn.contentLengthLong.takeIf { it > 0L } ?: info.assetSizeBytes
                var downloaded = 0L
                onProgress(0L, total)
                conn.inputStream.use { input ->
                    FileOutputStream(partFile).use { output ->
                        val buffer = ByteArray(32 * 1024)
                        var lastReport = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastReport >= 120L || (total > 0L && downloaded >= total)) {
                                lastReport = now
                                onProgress(downloaded, total)
                            }
                        }
                        output.flush()
                    }
                }
                if (!partFile.renameTo(targetFile)) {
                    partFile.copyTo(targetFile, overwrite = true)
                    partFile.delete()
                }
                onProgress(downloaded, if (total > 0L) total else downloaded)
                return targetFile
            } finally {
                conn.disconnect()
            }
        }
        throw IllegalStateException("Too many redirects while downloading update.")
    }

    fun launchInPlaceInstall(context: Context, apkFile: File): ApkInstallLaunchResult {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(permIntent)
            return ApkInstallLaunchResult.NeedsUnknownSourcesPermission
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${BuildConfig.APPLICATION_ID}.updateprovider",
            apkFile,
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
        return ApkInstallLaunchResult.LaunchedInstaller
    }
}

private fun formatMegabytes(bytes: Long): String {
    if (bytes <= 0L) return "0.0 MB"
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    return String.format(java.util.Locale.US, "%.1f MB", mb)
}

private fun formatCheckTime(timestampMs: Long): String {
    if (timestampMs <= 0L) return "Not checked yet"
    return DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(timestampMs))
}

@Composable
internal fun UpdatesPage(
    state: UpdateUiState,
    onCheckNow: () -> Unit,
    onDownloadAndInstall: (AppUpdateInfo) -> Unit,
    onInstallDownloaded: (File) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = colors.surfaceContainer,
            contentColor = colors.onSurface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, colors.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = when (state) {
                            is UpdateUiState.Available,
                            is UpdateUiState.Downloading,
                            is UpdateUiState.ReadyToInstall,
                            -> Icons.Outlined.SystemUpdate
                            is UpdateUiState.UpToDate -> Icons.Outlined.CheckCircle
                            is UpdateUiState.Error -> Icons.Outlined.ErrorOutline
                            else -> Icons.Outlined.CloudDownload
                        },
                        contentDescription = null,
                        tint = when (state) {
                            is UpdateUiState.Available,
                            is UpdateUiState.Downloading,
                            is UpdateUiState.ReadyToInstall,
                            -> colors.primary
                            is UpdateUiState.UpToDate -> colors.secondary
                            is UpdateUiState.Error -> colors.error
                            else -> colors.primary
                        },
                        modifier = Modifier.size(28.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = when (state) {
                                is UpdateUiState.Checking -> "Checking for updates…"
                                is UpdateUiState.UpToDate -> "You're up to date"
                                is UpdateUiState.Available -> "Update available: v${state.info.version}"
                                is UpdateUiState.Downloading -> "Downloading v${state.info.version}…"
                                is UpdateUiState.ReadyToInstall -> "Ready to install v${state.info.version}"
                                is UpdateUiState.Error -> "Update check failed"
                                is UpdateUiState.Idle -> "App updates"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                        )
                        Text(
                            text = "Installed: v${BuildConfig.VERSION_NAME} · Auto-checks every 2 hours",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }

                HorizontalDivider(color = colors.outlineVariant)

                Text(
                    text = "Last checked: ${formatCheckTime(state.lastCheckedAtMs)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )

                when (state) {
                    is UpdateUiState.Checking -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.5.dp,
                                color = colors.primary,
                            )
                            Text(
                                text = "Contacting GitHub Releases…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }

                    is UpdateUiState.Available -> {
                        Text(
                            text = "Installs directly inside the app over your current version without uninstalling or losing your profiles.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                        if (state.info.releaseNotes.isNotBlank()) {
                            val formattedNotes = formatReleaseNotesMarkdown(
                                raw = state.info.releaseNotes,
                                headingColor = colors.onSurface,
                                accentColor = colors.primary,
                                codeBackground = colors.surfaceContainerHighest,
                            )
                            Surface(
                                color = colors.surfaceContainerHigh,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, colors.outlineVariant),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "WHAT'S NEW",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.primary,
                                    )
                                    Text(
                                        text = formattedNotes,
                                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                                        color = colors.onSurface,
                                    )
                                }
                            }
                        }
                        Button(
                            onClick = { onDownloadAndInstall(state.info) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primary,
                                contentColor = Color.White,
                            ),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                        ) {
                            Icon(Icons.Outlined.CloudDownload, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            val sizeLabel = if (state.info.assetSizeBytes > 0L) " (${formatMegabytes(state.info.assetSizeBytes)})" else ""
                            Text("Download & Install v${state.info.version}$sizeLabel", color = Color.White)
                        }
                    }

                    is UpdateUiState.Downloading -> {
                        val progress = if (state.totalBytes > 0L) {
                            (state.downloadedBytes.toFloat() / state.totalBytes.toFloat()).coerceIn(0f, 1f)
                        } else null
                        if (progress != null) {
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth().height(8.dp),
                                color = colors.primary,
                                trackColor = colors.surfaceContainerHighest,
                            )
                            Text(
                                text = "${(progress * 100).toInt()}% · ${formatMegabytes(state.downloadedBytes)} / ${formatMegabytes(state.totalBytes)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurface,
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth().height(8.dp),
                                color = colors.primary,
                                trackColor = colors.surfaceContainerHighest,
                            )
                            Text(
                                text = "Downloaded ${formatMegabytes(state.downloadedBytes)}…",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurface,
                            )
                        }
                    }

                    is UpdateUiState.ReadyToInstall -> {
                        Text(
                            text = if (state.needsPermissionPrompt) {
                                "Allow \"Install unknown apps\" for Oryvex DriveTunnel in Android settings, then tap Install update below."
                            } else {
                                "Download complete. Tap Install update to upgrade in place without removing your existing app or profiles."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurface,
                        )
                        Button(
                            onClick = { onInstallDownloaded(state.apkFile) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.secondary,
                                contentColor = Color.White,
                            ),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                        ) {
                            Icon(Icons.Outlined.SystemUpdate, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Install update v${state.info.version}", color = Color.White)
                        }
                    }

                    is UpdateUiState.Error -> {
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.error,
                        )
                    }

                    is UpdateUiState.UpToDate -> {
                        Text(
                            text = "Oryvex DriveTunnel v${BuildConfig.VERSION_NAME} is the latest release.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }

                    is UpdateUiState.Idle -> {
                        Text(
                            text = "Tap Check for updates to see if a newer release is available.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }

                if (state !is UpdateUiState.Downloading && state !is UpdateUiState.Checking) {
                    OutlinedButton(
                        onClick = onCheckNow,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
                        border = BorderStroke(1.dp, colors.outlineVariant),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Check for updates", color = colors.onSurface)
                    }
                }
            }
        }
    }
}

internal fun formatReleaseNotesMarkdown(
    raw: String,
    headingColor: Color,
    accentColor: Color,
    codeBackground: Color,
    maxChars: Int = 1400,
): AnnotatedString {
    val cleaned = raw
        .replace(Regex("<!--.*?-->", setOf(RegexOption.DOT_MATCHES_ALL)), "")
        .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
        .replace("\r\n", "\n")
        .replace('\r', '\n')
        .trim()

    val lines = cleaned.lines()
    val tokenRegex = Regex("""(\*\*[^*\n]+\*\*|__[^_\n]+__|`[^`\n]+`|\[[^\]\n]+\]\([^)\n]+\))""")

    return buildAnnotatedString {
        var emittedChars = 0
        var lastWasBlank = true
        var needsNewline = false
        var truncated = false

        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) {
                if (!lastWasBlank && emittedChars > 0) {
                    append("\n")
                    lastWasBlank = true
                    needsNewline = false
                }
                continue
            }
            if (Regex("^[-*_]{3,}$").matches(trimmed)) {
                continue
            }
            if (emittedChars > maxChars) {
                truncated = true
                break
            }

            if (needsNewline) {
                append("\n")
            }

            val headingMatch = Regex("^(#{1,6})\\s+(.+)$").matchEntire(trimmed)
            val isIndentedBullet = Regex("^\\s{2,}[-*+]\\s+(.+)$").matchEntire(rawLine)
            val bulletMatch = Regex("^[-*+]\\s+(.+)$").matchEntire(trimmed)
            val numberedMatch = Regex("^(\\d+)\\.\\s+(.+)$").matchEntire(trimmed)

            val content: String
            var isHeading = false
            when {
                headingMatch != null -> {
                    isHeading = true
                    if (length > 0 && !lastWasBlank) append("\n")
                    content = headingMatch.groupValues[2].trim()
                }
                isIndentedBullet != null -> {
                    append("   ◦ ")
                    content = isIndentedBullet.groupValues[1].trim()
                }
                bulletMatch != null -> {
                    append("• ")
                    content = bulletMatch.groupValues[1].trim()
                }
                numberedMatch != null -> {
                    append("${numberedMatch.groupValues[1]}. ")
                    content = numberedMatch.groupValues[2].trim()
                }
                else -> {
                    content = trimmed
                }
            }

            fun appendInline(text: String, baseWeight: FontWeight?, baseColor: Color?) {
                var cursor = 0
                for (m in tokenRegex.findAll(text)) {
                    if (m.range.first > cursor) {
                        val plain = text.substring(cursor, m.range.first)
                        if (baseWeight != null || baseColor != null) {
                            withStyle(SpanStyle(fontWeight = baseWeight, color = baseColor ?: Color.Unspecified)) {
                                append(plain)
                            }
                        } else {
                            append(plain)
                        }
                    }
                    val tok = m.value
                    when {
                        (tok.startsWith("**") && tok.endsWith("**")) || (tok.startsWith("__") && tok.endsWith("__")) -> {
                            val inner = tok.substring(2, tok.length - 2)
                            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = baseColor ?: Color.Unspecified)) {
                                append(inner)
                            }
                        }
                        tok.startsWith("`") && tok.endsWith("`") -> {
                            val inner = tok.substring(1, tok.length - 1)
                            withStyle(
                                SpanStyle(
                                    fontFamily = FontFamily.Monospace,
                                    background = codeBackground,
                                    fontWeight = baseWeight,
                                ),
                            ) {
                                append(" $inner ")
                            }
                        }
                        tok.startsWith("[") && tok.contains("](") && tok.endsWith(")") -> {
                            val label = tok.substring(1, tok.indexOf("]("))
                            withStyle(SpanStyle(color = accentColor, fontWeight = FontWeight.Medium)) {
                                append(label)
                            }
                        }
                        else -> append(tok)
                    }
                    cursor = m.range.last + 1
                }
                if (cursor < text.length) {
                    val tail = text.substring(cursor)
                    if (baseWeight != null || baseColor != null) {
                        withStyle(SpanStyle(fontWeight = baseWeight, color = baseColor ?: Color.Unspecified)) {
                            append(tail)
                        }
                    } else {
                        append(tail)
                    }
                }
            }

            if (isHeading) {
                appendInline(content, FontWeight.Bold, headingColor)
            } else {
                appendInline(content, null, null)
            }
            emittedChars += content.length
            lastWasBlank = false
            needsNewline = true
        }
        if (truncated) {
            append("\n…")
        }
    }
}
