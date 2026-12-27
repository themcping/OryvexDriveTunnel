package app.oryvexdt.desktop

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.*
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
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipInputStream

const val DESKTOP_UPDATE_INTERVAL_MS: Long = 2L * 60L * 60L * 1000L

data class DesktopUpdateInfo(
    val version: String,
    val tagName: String,
    val releaseNotes: String,
    val downloadUrl: String,
    val assetName: String,
    val assetSizeBytes: Long,
)

sealed interface DesktopUpdateState {
    data class Idle(val lastCheckedAt: Long = 0L) : DesktopUpdateState
    data class Checking(val lastCheckedAt: Long = 0L) : DesktopUpdateState
    data class UpToDate(val lastCheckedAt: Long) : DesktopUpdateState
    data class Available(val info: DesktopUpdateInfo, val lastCheckedAt: Long) : DesktopUpdateState
    data class Downloading(
        val info: DesktopUpdateInfo,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val lastCheckedAt: Long,
    ) : DesktopUpdateState
    data class ReadyToInstall(
        val info: DesktopUpdateInfo,
        val file: File,
        val lastCheckedAt: Long,
    ) : DesktopUpdateState
    data class Installing(val info: DesktopUpdateInfo, val lastCheckedAt: Long) : DesktopUpdateState
    data class Error(val message: String, val lastCheckedAt: Long) : DesktopUpdateState
}

val DesktopUpdateState.hasUpdateAvailable: Boolean
    get() = this is DesktopUpdateState.Available ||
        this is DesktopUpdateState.Downloading ||
        this is DesktopUpdateState.ReadyToInstall

val DesktopUpdateState.lastCheckedAtMs: Long
    get() = when (this) {
        is DesktopUpdateState.Idle -> lastCheckedAt
        is DesktopUpdateState.Checking -> lastCheckedAt
        is DesktopUpdateState.UpToDate -> lastCheckedAt
        is DesktopUpdateState.Available -> lastCheckedAt
        is DesktopUpdateState.Downloading -> lastCheckedAt
        is DesktopUpdateState.ReadyToInstall -> lastCheckedAt
        is DesktopUpdateState.Installing -> lastCheckedAt
        is DesktopUpdateState.Error -> lastCheckedAt
    }

object DesktopUpdater {
    val currentVersion: String
        get() = (System.getProperty("oryvexdt.version") ?: "1.0.0").trim().removePrefix("v").removePrefix("V")

    val updateRepo: String
        get() = (System.getProperty("oryvexdt.updateRepo") ?: "").trim().ifEmpty { "TheMcping/OryvexDriveTunnel" }

    private val updatesDir: File
        get() = File(System.getProperty("user.home"), ".oryvexdt/updates").apply { mkdirs() }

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
        installedVersion: String = currentVersion,
        repo: String = updateRepo,
    ): DesktopUpdateInfo? {
        val apiUrl = "https://api.github.com/repos/$repo/releases/latest"
        val conn = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "OryvexDriveTunnel-Desktop/$installedVersion")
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
            if (compareVersions(latestVer, installedVersion) <= 0) return null

            val assets = json.optJSONArray("assets") ?: return null
            val os = System.getProperty("os.name").lowercase(Locale.US)
            val isWin = os.contains("win")
            val isMac = os.contains("mac")

            var bestName = ""
            var bestUrl = ""
            var bestSize = 0L
            var fallbackName = ""
            var fallbackUrl = ""
            var fallbackSize = 0L

            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "")
                val url = asset.optString("browser_download_url", "")
                val size = asset.optLong("size", 0L)
                if (name.isBlank() || url.isBlank()) continue
                val lower = name.lowercase(Locale.US)

                when {
                    isWin -> {
                        if (lower.contains("windows") && lower.endsWith("-setup.exe")) {
                            bestName = name; bestUrl = url; bestSize = size
                        } else if (fallbackUrl.isEmpty() && lower.endsWith(".exe")) {
                            fallbackName = name; fallbackUrl = url; fallbackSize = size
                        }
                    }
                    isMac -> {
                        if (lower.endsWith(".dmg")) {
                            bestName = name; bestUrl = url; bestSize = size
                        } else if (fallbackUrl.isEmpty() && lower.contains("mac") && lower.endsWith(".zip")) {
                            fallbackName = name; fallbackUrl = url; fallbackSize = size
                        }
                    }
                    else -> {
                        if (lower.contains("linux") && lower.contains("portable") && lower.endsWith(".zip")) {
                            bestName = name; bestUrl = url; bestSize = size
                        } else if (fallbackUrl.isEmpty() && lower.contains("linux") && (lower.endsWith(".zip") || lower.endsWith(".appimage"))) {
                            fallbackName = name; fallbackUrl = url; fallbackSize = size
                        }
                    }
                }
            }

            val chosenUrl = bestUrl.ifEmpty { fallbackUrl }
            val chosenName = bestName.ifEmpty { fallbackName }
            val chosenSize = if (bestUrl.isNotEmpty()) bestSize else fallbackSize
            if (chosenUrl.isEmpty()) {
                throw IllegalStateException("Release $tagName has no installer asset for this OS yet.")
            }

            return DesktopUpdateInfo(
                version = latestVer,
                tagName = tagName,
                releaseNotes = json.optString("body", "").trim(),
                downloadUrl = chosenUrl,
                assetName = chosenName,
                assetSizeBytes = chosenSize,
            )
        } finally {
            conn.disconnect()
        }
    }

    fun cachedFileIfComplete(info: DesktopUpdateInfo): File? {
        val f = File(updatesDir, info.assetName)
        return if (f.isFile && (info.assetSizeBytes <= 0L || f.length() == info.assetSizeBytes)) f else null
    }

    fun downloadUpdate(
        info: DesktopUpdateInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): File {
        val dir = updatesDir
        dir.listFiles()?.forEach { old ->
            if (old.isFile && old.name != info.assetName) old.delete()
        }
        val partFile = File(dir, "${info.assetName}.part")
        val targetFile = File(dir, info.assetName)
        if (targetFile.exists()) targetFile.delete()
        if (partFile.exists()) partFile.delete()

        var currentUrl = info.downloadUrl
        var redirects = 0
        while (redirects < 6) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 20_000
                readTimeout = 60_000
                setRequestProperty("User-Agent", "OryvexDriveTunnel-Desktop/$currentVersion")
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

    fun installInPlace(downloadedFile: File, onBeforeExit: () -> Unit) {
        val os = System.getProperty("os.name").lowercase(Locale.US)
        when {
            os.contains("win") -> {
                onBeforeExit()
                ProcessBuilder(
                    downloadedFile.absolutePath,
                    "/SILENT",
                    "/CLOSEAPPLICATIONS",
                    "/RESTARTAPPLICATIONS",
                ).start()
                Runtime.getRuntime().exit(0)
            }
            os.contains("mac") -> {
                onBeforeExit()
                ProcessBuilder("open", downloadedFile.absolutePath).start()
            }
            else -> {
                installLinuxInPlace(downloadedFile, onBeforeExit)
            }
        }
    }

    private fun installLinuxInPlace(zipFile: File, onBeforeExit: () -> Unit) {
        val stageDir = File(updatesDir, "stage-linux").apply {
            deleteRecursively()
            mkdirs()
        }
        ZipInputStream(zipFile.inputStream().buffered()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val out = File(stageDir, entry.name).canonicalFile
                if (!out.path.startsWith(stageDir.canonicalPath)) {
                    throw SecurityException("Blocked unsafe zip entry: ${entry.name}")
                }
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    FileOutputStream(out).use { zis.copyTo(it) }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        val payloadRoot = File(stageDir, "OryvexDriveTunnel").takeIf { it.isDirectory } ?: stageDir
        val appPath = System.getProperty("jpackage.app-path")
        val targetDir = if (!appPath.isNullOrBlank()) {
            val binDir = File(appPath).parentFile
            if (binDir != null && binDir.name == "bin" && binDir.parentFile != null) binDir.parentFile else binDir
        } else {
            File(System.getProperty("user.home"), ".local/share/OryvexDriveTunnel")
        } ?: File(System.getProperty("user.home"), ".local/share/OryvexDriveTunnel")

        val writableTarget = if (targetDir.exists() && !targetDir.canWrite()) {
            File(System.getProperty("user.home"), ".local/share/OryvexDriveTunnel").apply { mkdirs() }
        } else {
            targetDir.apply { mkdirs() }
        }

        val pid = ProcessHandle.current().pid()
        val script = File(updatesDir, "apply-update.sh")
        script.writeText(
            """
            #!/usr/bin/env sh
            set -eu
            while kill -0 $pid 2>/dev/null; do sleep 0.3; done
            cp -a "${payloadRoot.absolutePath}/." "${writableTarget.absolutePath}/"
            chmod +x "${writableTarget.absolutePath}/bin/OryvexDriveTunnel" 2>/dev/null || true
            chmod +x "${writableTarget.absolutePath}/oryvexdt" 2>/dev/null || true
            if [ -x "${writableTarget.absolutePath}/bin/OryvexDriveTunnel" ]; then
              nohup "${writableTarget.absolutePath}/bin/OryvexDriveTunnel" >/dev/null 2>&1 &
            fi
            """.trimIndent() + "\n",
        )
        script.setExecutable(true)
        onBeforeExit()
        ProcessBuilder("/bin/sh", script.absolutePath).start()
        Runtime.getRuntime().exit(0)
    }
}

private fun formatDesktopMb(bytes: Long): String {
    if (bytes <= 0L) return "0.0 MB"
    return String.format(Locale.US, "%.1f MB", bytes.toDouble() / (1024.0 * 1024.0))
}

private fun formatDesktopCheckTime(ms: Long): String {
    if (ms <= 0L) return "Not checked yet"
    return DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(ms))
}

@Composable
internal fun UpdatesScreen(
    state: DesktopUpdateState,
    onCheckNow: () -> Unit,
    onDownloadAndInstall: (DesktopUpdateInfo) -> Unit,
    onInstallNow: (DesktopUpdateInfo, File) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            "App Updates",
            style = MaterialTheme.typography.headlineMedium,
            color = colors.onBackground,
        )

        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = colors.surfaceContainer,
            contentColor = colors.onSurface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, colors.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Icon(
                        imageVector = when (state) {
                            is DesktopUpdateState.Available,
                            is DesktopUpdateState.Downloading,
                            is DesktopUpdateState.ReadyToInstall,
                            is DesktopUpdateState.Installing,
                            -> Icons.Outlined.SystemUpdate
                            is DesktopUpdateState.UpToDate -> Icons.Outlined.CheckCircle
                            is DesktopUpdateState.Error -> Icons.Outlined.ErrorOutline
                            else -> Icons.Outlined.CloudDownload
                        },
                        contentDescription = null,
                        tint = when (state) {
                            is DesktopUpdateState.UpToDate -> colors.secondary
                            is DesktopUpdateState.Error -> colors.error
                            else -> colors.primary
                        },
                        modifier = Modifier.size(30.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = when (state) {
                                is DesktopUpdateState.Checking -> "Checking for updates…"
                                is DesktopUpdateState.UpToDate -> "You're up to date"
                                is DesktopUpdateState.Available -> "Update available: v${state.info.version}"
                                is DesktopUpdateState.Downloading -> "Downloading v${state.info.version}…"
                                is DesktopUpdateState.ReadyToInstall -> "Ready to install v${state.info.version}"
                                is DesktopUpdateState.Installing -> "Installing v${state.info.version}…"
                                is DesktopUpdateState.Error -> "Update check failed"
                                is DesktopUpdateState.Idle -> "Automatic updates active"
                            },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                        )
                        Text(
                            text = "Installed: v${DesktopUpdater.currentVersion} · Auto-checks every 2 hours · Last checked: ${formatDesktopCheckTime(state.lastCheckedAtMs)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }

                HorizontalDivider(color = colors.outlineVariant)

                when (state) {
                    is DesktopUpdateState.Checking -> {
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
                                "Contacting GitHub Releases (${DesktopUpdater.updateRepo})…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }

                    is DesktopUpdateState.Available -> {
                        Text(
                            "Downloads and installs directly inside the app over your existing installation without uninstalling or losing your profiles.",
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
                                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
                                        color = colors.onSurface,
                                    )
                                }
                            }
                        }
                        val sizeLabel = if (state.info.assetSizeBytes > 0L) " (${formatDesktopMb(state.info.assetSizeBytes)})" else ""
                        Button(
                            onClick = { onDownloadAndInstall(state.info) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primary,
                                contentColor = Color.White,
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.heightIn(min = 46.dp),
                        ) {
                            Icon(Icons.Outlined.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Download & Install v${state.info.version}$sizeLabel", color = Color.White)
                        }
                    }

                    is DesktopUpdateState.Downloading -> {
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
                                "${(progress * 100).toInt()}% · ${formatDesktopMb(state.downloadedBytes)} / ${formatDesktopMb(state.totalBytes)}",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.onSurface,
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth().height(8.dp),
                                color = colors.primary,
                                trackColor = colors.surfaceContainerHighest,
                            )
                            Text(
                                "Downloaded ${formatDesktopMb(state.downloadedBytes)}…",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.onSurface,
                            )
                        }
                    }

                    is DesktopUpdateState.ReadyToInstall -> {
                        Text(
                            "Download complete (${state.file.name}). Click Install Now to upgrade in place and restart automatically.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurface,
                        )
                        Button(
                            onClick = { onInstallNow(state.info, state.file) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.secondary,
                                contentColor = Color.White,
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.heightIn(min = 46.dp),
                        ) {
                            Icon(Icons.Outlined.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Install Now v${state.info.version}", color = Color.White)
                        }
                    }

                    is DesktopUpdateState.Installing -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.5.dp,
                                color = colors.secondary,
                            )
                            Text(
                                "Applying update in place and restarting Oryvex DriveTunnel…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurface,
                            )
                        }
                    }

                    is DesktopUpdateState.Error -> {
                        Text(
                            state.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.error,
                        )
                    }

                    is DesktopUpdateState.UpToDate -> {
                        Text(
                            "Oryvex DriveTunnel v${DesktopUpdater.currentVersion} is the latest release.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }

                    is DesktopUpdateState.Idle -> {
                        Text(
                            "Oryvex DriveTunnel checks GitHub Releases every 2 hours automatically. You can also check manually anytime.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }

                if (state !is DesktopUpdateState.Downloading &&
                    state !is DesktopUpdateState.Checking &&
                    state !is DesktopUpdateState.Installing
                ) {
                    OutlinedButton(
                        onClick = onCheckNow,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, colors.outlineVariant),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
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
