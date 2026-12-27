package app.oryvexdt.client

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

internal data class EdgeScanResult(
    val ip: String,
    val sni: String,
    val latencyMs: Long?,
    val reachable: Boolean,
    val error: String = "",
)

internal object GoogleEdgeScanner {
    val defaultSnis = listOf(
        "www.google.com",
        "google.com",
        "dl.google.com",
        "update.googleapis.com",
        "fonts.googleapis.com",
        "accounts.google.com",
    )

    val defaultEdgeIps = listOf(
        "216.239.38.120",
        "216.239.36.120",
        "216.239.34.120",
        "216.239.32.120",
        "142.250.185.100",
        "142.250.184.206",
        "142.250.186.110",
        "142.250.179.174",
        "142.250.74.110",
        "142.250.190.46",
        "142.251.36.142",
        "142.251.39.110",
        "142.251.32.46",
        "172.217.16.174",
        "172.217.18.110",
        "172.217.22.142",
        "172.217.168.206",
        "216.58.206.78",
        "216.58.212.142",
        "74.125.206.100",
    )

    fun probeSingle(ip: String, sni: String, timeoutMs: Int = 2500): EdgeScanResult {
        val cleanSni = sni.trim().ifEmpty { "www.google.com" }
        val started = System.nanoTime()
        return try {
            Socket().use { raw ->
                raw.connect(InetSocketAddress(ip, 443), timeoutMs)
                raw.soTimeout = timeoutMs
                val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
                (factory.createSocket(raw, cleanSni, 443, true) as SSLSocket).use { ssl ->
                    ssl.soTimeout = timeoutMs
                    val params = ssl.sslParameters
                    params.serverNames = listOf(SNIHostName(cleanSni))
                    params.endpointIdentificationAlgorithm = "HTTPS"
                    ssl.sslParameters = params
                    ssl.startHandshake()
                }
            }
            val elapsedMs = ((System.nanoTime() - started) / 1_000_000L).coerceAtLeast(1L)
            EdgeScanResult(ip = ip, sni = cleanSni, latencyMs = elapsedMs, reachable = true)
        } catch (err: Exception) {
            EdgeScanResult(
                ip = ip,
                sni = cleanSni,
                latencyMs = null,
                reachable = false,
                error = err.javaClass.simpleName,
            )
        }
    }

    suspend fun scanPool(
        ips: List<String>,
        sni: String,
        timeoutMs: Int = 2500,
        concurrency: Int = 6,
        onProgress: (completed: Int, total: Int, result: EdgeScanResult) -> Unit,
    ): List<EdgeScanResult> = withContext(Dispatchers.IO) {
        val uniqueIps = ips.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val semaphore = Semaphore(concurrency.coerceIn(1, 12))
        var done = 0
        val lock = Any()
        coroutineScope {
            uniqueIps.map { ip ->
                async {
                    semaphore.withPermit {
                        val res = probeSingle(ip, sni, timeoutMs)
                        val count = synchronized(lock) { ++done }
                        withContext(Dispatchers.Main) {
                            onProgress(count, uniqueIps.size, res)
                        }
                        res
                    }
                }
            }.awaitAll()
        }.sortedWith(
            compareByDescending<EdgeScanResult> { it.reachable }
                .thenBy { it.latencyMs ?: Long.MAX_VALUE }
                .thenBy { it.ip },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EdgeScannerPage(
    profile: ClientProfile,
    running: Boolean,
    onApplyIp: (ip: String, sni: String, switchToEdgeMode: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var selectedSni by remember(profile.id) { mutableStateOf(profile.frontSni.ifBlank { "www.google.com" }) }
    var customIpsText by remember { mutableStateOf("") }
    var scanning by remember { mutableStateOf(false) }
    var completed by remember { mutableStateOf(0) }
    var total by remember { mutableStateOf(GoogleEdgeScanner.defaultEdgeIps.size) }
    var activeJob by remember { mutableStateOf<Job?>(null) }
    val results = remember { mutableStateListOf<EdgeScanResult>() }

    fun startScan() {
        activeJob?.cancel()
        results.clear()
        val customList = customIpsText.split(',', '\n', ' ').map { it.trim() }.filter { it.isNotEmpty() }
        val pool = (customList + GoogleEdgeScanner.defaultEdgeIps).distinct()
        completed = 0
        total = pool.size
        scanning = true
        activeJob = scope.launch {
            try {
                val sorted = GoogleEdgeScanner.scanPool(pool, selectedSni) { done, all, item ->
                    completed = done
                    total = all
                    results.add(item)
                    results.sortWith(
                        compareByDescending<EdgeScanResult> { it.reachable }
                            .thenBy { it.latencyMs ?: Long.MAX_VALUE },
                    )
                }
                results.clear()
                results.addAll(sorted)
            } finally {
                scanning = false
            }
        }
    }

    val bestResult = results.firstOrNull { it.reachable }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            color = colors.surfaceVariant,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, colors.outlineVariant),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Rounded.Radar, contentDescription = null, tint = colors.primary)
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Google Edge IP Scanner",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            if (profile.googleIp.isNotBlank()) "Pinned IP: ${profile.googleIp}" else "No pinned Edge IP yet",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }

                Text(
                    "Probe SNI",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    GoogleEdgeScanner.defaultSnis.forEach { sni ->
                        FilterChip(
                            selected = selectedSni == sni,
                            onClick = { if (!scanning) selectedSni = sni },
                            label = { Text(sni, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }

                OutlinedTextField(
                    value = customIpsText,
                    onValueChange = { customIpsText = it },
                    enabled = !scanning,
                    singleLine = true,
                    label = { Text("Custom IPs (optional, comma-separated)") },
                    placeholder = { Text("142.250.185.100, 216.239.38.120") },
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            if (scanning) {
                                activeJob?.cancel()
                                scanning = false
                            } else {
                                startScan()
                            }
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (scanning) colors.error else colors.primary,
                        ),
                    ) {
                        Icon(
                            if (scanning) Icons.Rounded.Close else Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(if (scanning) "Stop ($completed/$total)" else "Scan Clean IPs")
                    }

                    if (bestResult != null && !running) {
                        OutlinedButton(
                            onClick = { onApplyIp(bestResult.ip, selectedSni, true) },
                        ) {
                            Text("Use Fastest (${bestResult.latencyMs}ms)")
                        }
                    }
                }

                if (scanning && total > 0) {
                    LinearProgressIndicator(
                        progress = { completed.toFloat() / total.toFloat() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (running) {
                    Text(
                        "Disconnect the active tunnel before applying a new pinned Edge IP.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }

        if (results.isEmpty() && !scanning) {
            Box(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Tap 'Scan Clean IPs' to measure real TLS handshake latency against Google Edge nodes.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(results, key = { it.ip }) { item ->
                    val isPinned = profile.googleIp == item.ip
                    val latencyColor = when {
                        !item.reachable -> colors.error
                        (item.latencyMs ?: 9999L) < 180L -> Color(0xFF10B981)
                        (item.latencyMs ?: 9999L) < 350L -> colors.primary
                        else -> Color(0xFFF59E0B)
                    }
                    Surface(
                        color = if (isPinned) colors.primaryContainer else colors.surface,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (isPinned) colors.primary else colors.outlineVariant),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    item.ip,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    if (item.reachable) "TLS OK · ${item.sni}" else "Unreachable (${item.error})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .background(latencyColor.copy(alpha = 0.16f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                            ) {
                                Text(
                                    if (item.reachable) "${item.latencyMs} ms" else "FAIL",
                                    color = latencyColor,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                            if (item.reachable && !running) {
                                OutlinedButton(
                                    onClick = { onApplyIp(item.ip, selectedSni, true) },
                                ) {
                                    if (isPinned) {
                                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                    } else {
                                        Text("Use")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
