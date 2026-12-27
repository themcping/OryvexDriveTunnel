package app.oryvexdt.desktop

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

data class EdgeScanResult(
    val ip: String,
    val sni: String,
    val latencyMs: Long?,
    val reachable: Boolean,
    val error: String = "",
)

object DesktopEdgeScanner {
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
        concurrency: Int = 8,
        onProgress: (completed: Int, total: Int, result: EdgeScanResult) -> Unit,
    ): List<EdgeScanResult> = withContext(Dispatchers.IO) {
        val uniqueIps = ips.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val semaphore = Semaphore(concurrency.coerceIn(1, 16))
        var done = 0
        val lock = Any()
        coroutineScope {
            uniqueIps.map { ip ->
                async {
                    semaphore.withPermit {
                        val res = probeSingle(ip, sni, timeoutMs)
                        val count = synchronized(lock) { ++done }
                        javax.swing.SwingUtilities.invokeLater {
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
