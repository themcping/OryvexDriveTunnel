package app.oryvexdt.desktop

import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

enum class TunnelPhase { DISCONNECTED, CONNECTING, CONNECTED, ERROR }

data class RuntimeState(
    val phase: TunnelPhase = TunnelPhase.DISCONNECTED,
    val message: String = "Ready to connect",
    val socksBind: String = "-",
    val httpBind: String = "-",
    val lanSocks: String = "-",
    val driveRttMs: Long? = null,
    val connectedSinceMs: Long = 0L,
    val engineReady: Boolean = false,
)

class TunnelRuntime(
    private val dataDir: File = ProfileStore.defaultDataDir(),
    private val onUpdate: () -> Unit,
) {
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm:ss")
    private val logLines = CopyOnWriteArrayList<String>()
    private val stopping = AtomicBoolean(false)
    @Volatile private var process: Process? = null
    @Volatile var state: RuntimeState = RuntimeState(engineReady = resolveSidecar() != null)
        private set

    private val metricsFile = File(dataDir, "runtime-metrics.json")

    fun logsText(): String = logLines.joinToString("\n").ifBlank { "No logs yet." }

    fun clearLogs() {
        logLines.clear()
        onUpdate()
    }

    private fun appendLog(raw: String) {
        val clean = ProfileCodec.redactSecrets(raw.trim())
        if (clean.isEmpty()) return
        val line = "[${LocalTime.now().format(timeFmt)}] $clean"
        logLines.add(line)
        while (logLines.size > 400) {
            logLines.removeAt(0)
        }
        onUpdate()
    }

    fun resolveSidecar(): File? {
        val isWin = System.getProperty("os.name").lowercase().contains("win")
        val names = if (isWin) listOf("oryvexdt-sidecar.exe", "oryvexdt.exe") else listOf("oryvexdt-sidecar", "oryvexdt")
        val envPath = System.getenv("ORYVEXDT_SIDECAR")?.trim().orEmpty()
        if (envPath.isNotEmpty()) {
            val f = File(envPath)
            if (f.isFile) return f
        }
        val dirs = buildList {
            System.getProperty("compose.application.resources.dir")?.let { add(File(it)) }
            System.getProperty("jpackage.app-path")?.let { File(it).parentFile?.let(::add) }
            add(File(System.getProperty("user.dir")))
            add(File(System.getProperty("user.dir"), "bin"))
            add(File(System.getProperty("user.dir"), "../.."))
        }
        for (d in dirs) {
            for (name in names) {
                val cand = File(d, name)
                if (cand.isFile) return cand
            }
        }
        return null
    }

    fun connect(cfg: DesktopConfig, profile: Profile) {
        disconnect()
        val sidecar = resolveSidecar()
        if (sidecar == null) {
            val msg = "Core binary (oryvexdt-sidecar) not found next to app."
            appendLog("ERROR: $msg")
            state = state.copy(phase = TunnelPhase.ERROR, message = msg, engineReady = false)
            onUpdate()
            return
        }

        if (profile.shareLan && profile.lanPassword.trim().length < 8) {
            val msg = "LAN sharing requires a password of at least 8 characters."
            appendLog("ERROR: $msg")
            state = state.copy(phase = TunnelPhase.ERROR, message = msg)
            onUpdate()
            return
        }

        val bindHost = if (profile.shareLan) "0.0.0.0" else "127.0.0.1"
        val socksAddr = "$bindHost:${profile.socksPort}"
        val httpAddr = "$bindHost:${profile.httpPort}"
        val localSocks = "127.0.0.1:${profile.socksPort}"
        val localHttp = "127.0.0.1:${profile.httpPort}"
        metricsFile.delete()

        val perf = cfg.performance
        val cmd = mutableListOf(
            sidecar.absolutePath,
            "serve-client",
            "--config", profile.configPath,
            "--listen", socksAddr,
            "--http-proxy-listen", httpAddr,
            "--client-id", profile.id,
            "--route-mode", ProfileCodec.normalizeRouteMode(profile.routeMode),
            "--google-ip", profile.googleIp,
            "--front-sni", profile.frontSni.ifBlank { "www.google.com" },
            "--utls-profile", profile.utlsProfile.ifBlank { "chrome" },
            "--timeout-seconds", profile.timeoutSeconds.coerceIn(30, 600).toString(),
            "--poll-ms", perf.pollMs.toString(),
            "--upload-concurrency", perf.uploadConcurrency.toString(),
            "--download-concurrency", perf.downloadConcurrency.toString(),
            "--metrics-path", metricsFile.absolutePath,
            "--watch-parent-pid", ProcessHandle.current().pid().toString(),
        )
        if (profile.sniRotation) {
            cmd += "--sni-rotation"
        }
        if (profile.tlsFragment || profile.routeMode == ROUTE_GOOGLE_STEALTH) {
            cmd += listOf(
                "--tls-fragment",
                "--fragment-bytes", profile.fragmentBytes.coerceIn(8, 512).toString(),
                "--fragment-delay-ms", profile.fragmentDelayMs.coerceIn(0, 200).toString(),
            )
        }
        if (profile.autoScanEdgeIp) {
            cmd += "--auto-scan-edge-ip"
        }
        if (perf.burstPoll) {
            cmd += listOf(
                "--burst-poll",
                "--burst-poll-ms", perf.burstPollMs.toString(),
                "--burst-poll-window-ms", perf.burstPollWindowMs.toString(),
            )
        } else {
            cmd += "--no-burst-poll"
        }

        stopping.set(false)
        state = RuntimeState(
            phase = TunnelPhase.CONNECTING,
            message = "Starting Oryvex DriveTunnel engine...",
            socksBind = localSocks,
            httpBind = localHttp,
            lanSocks = if (profile.shareLan) socksAddr else "-",
            engineReady = true,
        )
        appendLog("Starting oryvexdt serve-client for profile ${profile.name}")
        onUpdate()

        thread(isDaemon = true, name = "oryvexdt-connect") {
            try {
                val pb = ProcessBuilder(cmd).redirectErrorStream(true)
                if (profile.shareLan) {
                    pb.environment()["ORYVEXDT_PROXY_USERNAME"] = "oryvexdt"
                    pb.environment()["ORYVEXDT_PROXY_PASSWORD"] = profile.lanPassword.trim()
                }
                val proc = pb.start()
                process = proc

                thread(isDaemon = true, name = "oryvexdt-logs") {
                    BufferedReader(InputStreamReader(proc.inputStream, StandardCharsets.UTF_8)).use { reader ->
                        while (true) {
                            val line = reader.readLine() ?: break
                            appendLog(line)
                        }
                    }
                }

                val ready = waitForPort("127.0.0.1", profile.socksPort, proc, 8000L)
                if (!ready) {
                    Thread.sleep(80)
                    val detail = lastErrorLine() ?: "Engine exited before opening SOCKS5 port."
                    disconnect(keepError = detail)
                    return@thread
                }

                if (cfg.connectionMode == MODE_SYSTEM_PROXY) {
                    SystemProxy.enable("127.0.0.1", profile.httpPort)
                }

                val now = System.currentTimeMillis()
                state = state.copy(
                    phase = TunnelPhase.CONNECTED,
                    message = if (cfg.connectionMode == MODE_SYSTEM_PROXY) "Connected · System Proxy Active" else "Connected · Local Proxy Ready",
                    connectedSinceMs = now,
                )
                appendLog("Tunnel ready on SOCKS5 $localSocks and HTTP $localHttp")
                onUpdate()

                // Poll metrics while running
                while (proc.isAlive && !stopping.get()) {
                    val rtt = readMetricsRtt()
                    if (rtt != state.driveRttMs) {
                        state = state.copy(driveRttMs = rtt)
                        onUpdate()
                    }
                    Thread.sleep(1500)
                }

                if (!stopping.get()) {
                    val detail = lastErrorLine() ?: "Engine stopped unexpectedly (exit ${proc.exitValue()})."
                    SystemProxy.disable()
                    state = state.copy(phase = TunnelPhase.ERROR, message = detail, connectedSinceMs = 0L)
                    onUpdate()
                }
            } catch (e: Exception) {
                val msg = e.message ?: "Failed to launch engine."
                appendLog("ERROR: $msg")
                disconnect(keepError = msg)
            }
        }
    }

    fun disconnect(keepError: String? = null) {
        stopping.set(true)
        SystemProxy.disable()
        process?.let { p ->
            runCatching { p.destroy() }
            runCatching {
                if (!p.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)) {
                    p.destroyForcibly()
                }
            }
        }
        process = null
        state = RuntimeState(
            phase = if (keepError != null) TunnelPhase.ERROR else TunnelPhase.DISCONNECTED,
            message = keepError ?: "Ready to connect",
            engineReady = resolveSidecar() != null,
        )
        onUpdate()
    }

    private fun waitForPort(host: String, port: Int, proc: Process, timeoutMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (!proc.isAlive) return false
            try {
                Socket().use { s ->
                    s.connect(InetSocketAddress(host, port), 250)
                    return true
                }
            } catch (_: Exception) {
                Thread.sleep(120)
            }
        }
        return false
    }

    private fun readMetricsRtt(): Long? {
        if (!metricsFile.isFile) return null
        return runCatching {
            val obj = JSONObject(metricsFile.readText(StandardCharsets.UTF_8))
            val rtt = obj.optLong("drive_rtt_ms", -1L)
            if (rtt > 0) rtt else null
        }.getOrNull()
    }

    private fun lastErrorLine(): String? {
        for (i in logLines.indices.reversed()) {
            val line = logLines[i]
            val low = line.lowercase()
            if (low.contains("error:") || low.contains("failed") || low.contains("invalid")) {
                return line
            }
        }
        return null
    }
}
