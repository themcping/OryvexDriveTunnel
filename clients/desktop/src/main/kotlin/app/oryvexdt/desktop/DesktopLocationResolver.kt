package app.oryvexdt.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.skia.Image as SkiaImage
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.URI
import java.net.URL
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import java.util.Locale

data class DesktopLocationInfo(
    val countryCode: String,
    val countryName: String,
    val city: String = "",
    val ip: String = "",
    val provider: String = "",
)

sealed interface DesktopLocationState {
    data object Hidden : DesktopLocationState
    data object Finding : DesktopLocationState
    data class Found(val info: DesktopLocationInfo) : DesktopLocationState
    data object Unavailable : DesktopLocationState
}

object DesktopLocationResolver {
    @Volatile
    private var cachedCountries: Map<String, String>? = null

    private fun countryNames(): Map<String, String> {
        cachedCountries?.let { return it }
        val loaded = runCatching {
            val stream = Thread.currentThread().contextClassLoader.getResourceAsStream("flags/countries.json")
                ?: return@runCatching emptyMap()
            val raw = stream.bufferedReader().use { it.readText() }
            val json = JSONObject(raw)
            buildMap {
                val keys = json.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    put(k.uppercase(Locale.US), json.optString(k, ""))
                }
            }
        }.getOrDefault(emptyMap())
        cachedCountries = loaded
        return loaded
    }

    fun resolveCountryName(code: String, fallbackName: String): String {
        val cc = code.trim().uppercase(Locale.US)
        if (cc.length == 2) {
            countryNames()[cc]?.takeIf { it.isNotBlank() }?.let { return it }
            val localeName = Locale("", cc).getDisplayCountry(Locale.ENGLISH)
            if (localeName.isNotBlank() && !localeName.equals(cc, ignoreCase = true)) {
                return localeName
            }
        }
        return fallbackName.ifBlank { cc.ifBlank { "Unknown" } }
    }

    fun loadFlagBitmap(countryCode: String): ImageBitmap? {
        val cc = countryCode.trim().lowercase(Locale.US)
        if (cc.length != 2) return null
        return runCatching {
            val bytes = Thread.currentThread().contextClassLoader
                .getResourceAsStream("flags/$cc.png")
                ?.use { it.readBytes() }
                ?: return null
            SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap()
        }.getOrNull()
    }

    private data class MirrorEndpoint(
        val name: String,
        val url: String,
        val isTrace: Boolean = false,
    )

    private val mirrors = listOf(
        MirrorEndpoint("ipwho.is", "https://ipwho.is/"),
        MirrorEndpoint("api.country.is", "https://api.country.is/"),
        MirrorEndpoint("geojs.io", "https://get.geojs.io/v1/ip/geo.json"),
        MirrorEndpoint("ipapi.co", "https://ipapi.co/json/"),
        MirrorEndpoint("ipinfo.io", "https://ipinfo.io/json"),
        MirrorEndpoint("ip.sb", "https://api.ip.sb/geoip"),
        MirrorEndpoint("ipapi.is", "https://ipapi.is/"),
        MirrorEndpoint("freeipapi.com", "https://freeipapi.com/api/json"),
        MirrorEndpoint("reallyfreegeoip.org", "https://reallyfreegeoip.org/json/"),
        MirrorEndpoint("cloudflare-1.1.1.1", "https://1.1.1.1/cdn-cgi/trace", isTrace = true),
        MirrorEndpoint("cloudflare-trace", "https://www.cloudflare.com/cdn-cgi/trace", isTrace = true),
    )

    fun detectLocation(socksPort: Int, httpPort: Int): DesktopLocationInfo? {
        // Strictly route through the local tunnel proxy — never fall back to Proxy.NO_PROXY,
        // so we always show the VPN exit server's country and never the user's real ISP location.
        if (socksPort !in 1..65535 && httpPort !in 1..65535) return null

        for (mirror in mirrors) {
            if (socksPort in 1..65535) {
                val viaSocks = runCatching { fetchFromMirrorOverSocks5(mirror, socksPort) }.getOrNull()
                if (viaSocks != null) return viaSocks
            }
            if (httpPort in 1..65535) {
                val viaHttp = runCatching {
                    fetchFromMirrorViaHttpProxy(
                        mirror,
                        Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", httpPort)),
                    )
                }.getOrNull()
                if (viaHttp != null) return viaHttp
            }
        }
        return null
    }

    private fun parseMirrorBody(mirror: MirrorEndpoint, rawBody: String): DesktopLocationInfo? {
        val body = rawBody.trim()
        if (body.isEmpty()) return null

        if (mirror.isTrace) {
            var loc = ""
            var ip = ""
            body.lineSequence().forEach { line ->
                val idx = line.indexOf('=')
                if (idx > 0) {
                    val k = line.substring(0, idx).trim()
                    val v = line.substring(idx + 1).trim()
                    if (k == "loc") loc = v
                    else if (k == "ip") ip = v
                }
            }
            if (loc.length != 2 || loc.equals("XX", ignoreCase = true)) return null
            return DesktopLocationInfo(
                countryCode = loc.uppercase(Locale.US),
                countryName = resolveCountryName(loc, ""),
                ip = ip,
                provider = mirror.name,
            )
        }

        val json = JSONObject(body)
        if (json.has("success") && !json.optBoolean("success", true)) return null
        if (json.optBoolean("error", false)) return null

        val nestedLoc = json.optJSONObject("location")
        val rawCode = listOf(
            json.optString("country_code", ""),
            json.optString("countryCode", ""),
            nestedLoc?.optString("country_code", "").orEmpty(),
            json.optString("country", "").takeIf { it.length == 2 }.orEmpty(),
        ).firstOrNull { it.trim().length == 2 }?.trim()?.uppercase(Locale.US) ?: return null

        if (rawCode == "XX" || rawCode == "T1") return null

        val rawName = listOf(
            json.optString("country_name", ""),
            json.optString("countryName", ""),
            nestedLoc?.optString("country", "").orEmpty(),
            json.optString("country", "").takeIf { it.length > 2 }.orEmpty(),
        ).firstOrNull { it.isNotBlank() }.orEmpty().trim()

        val city = listOf(
            json.optString("city", ""),
            json.optString("cityName", ""),
            nestedLoc?.optString("city", "").orEmpty(),
        ).firstOrNull { it.isNotBlank() }.orEmpty().trim()

        val ip = listOf(
            json.optString("ip", ""),
            json.optString("ipAddress", ""),
            json.optString("query", ""),
        ).firstOrNull { it.isNotBlank() }.orEmpty().trim()

        return DesktopLocationInfo(
            countryCode = rawCode,
            countryName = resolveCountryName(rawCode, rawName),
            city = city,
            ip = ip,
            provider = mirror.name,
        )
    }

    private fun fetchFromMirrorViaHttpProxy(mirror: MirrorEndpoint, proxy: Proxy): DesktopLocationInfo? {
        val conn = (URL(mirror.url).openConnection(proxy) as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5_500
            readTimeout = 6_500
            instanceFollowRedirects = true
            setRequestProperty("Accept", if (mirror.isTrace) "text/plain" else "application/json")
            setRequestProperty("User-Agent", "OryvexDriveTunnel-Desktop/${DesktopUpdater.currentVersion}")
        }
        try {
            if (conn.responseCode !in 200..299) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            return parseMirrorBody(mirror, body)
        } finally {
            conn.disconnect()
        }
    }

    private fun fetchFromMirrorOverSocks5(mirror: MirrorEndpoint, socksPort: Int): DesktopLocationInfo? {
        val body = httpGetOverSocks5(
            urlString = mirror.url,
            socksPort = socksPort,
            accept = if (mirror.isTrace) "text/plain" else "application/json",
            userAgent = "OryvexDriveTunnel-Desktop/${DesktopUpdater.currentVersion}",
            redirectsLeft = 2,
        ) ?: return null
        return parseMirrorBody(mirror, body)
    }

    private fun httpGetOverSocks5(
        urlString: String,
        socksPort: Int,
        accept: String,
        userAgent: String,
        redirectsLeft: Int,
    ): String? {
        val uri = URI(urlString)
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
        val host = uri.host ?: return null
        val port = if (uri.port > 0) uri.port else if (scheme == "https") 443 else 80
        val path = buildString {
            append(uri.rawPath?.takeIf { it.isNotEmpty() } ?: "/")
            uri.rawQuery?.takeIf { it.isNotEmpty() }?.let { append('?').append(it) }
        }

        val rawSocket = Socket()
        var activeSocket: Socket = rawSocket
        try {
            rawSocket.connect(InetSocketAddress("127.0.0.1", socksPort), 6_000)
            rawSocket.soTimeout = 7_500

            val rawOut = rawSocket.getOutputStream()
            val rawIn = DataInputStream(rawSocket.getInputStream())

            rawOut.write(byteArrayOf(0x05, 0x01, 0x00))
            rawOut.flush()
            if (rawIn.readUnsignedByte() != 0x05 || rawIn.readUnsignedByte() != 0x00) return null

            val hostBytes = host.toByteArray(Charsets.US_ASCII)
            if (hostBytes.size > 255) return null
            val req = ByteArray(7 + hostBytes.size)
            req[0] = 0x05
            req[1] = 0x01
            req[2] = 0x00
            req[3] = 0x03
            req[4] = hostBytes.size.toByte()
            System.arraycopy(hostBytes, 0, req, 5, hostBytes.size)
            req[5 + hostBytes.size] = ((port shr 8) and 0xFF).toByte()
            req[6 + hostBytes.size] = (port and 0xFF).toByte()
            rawOut.write(req)
            rawOut.flush()

            if (rawIn.readUnsignedByte() != 0x05 || rawIn.readUnsignedByte() != 0x00) return null
            rawIn.readUnsignedByte()
            when (rawIn.readUnsignedByte()) {
                0x01 -> rawIn.readFully(ByteArray(6))
                0x03 -> rawIn.readFully(ByteArray(rawIn.readUnsignedByte() + 2))
                0x04 -> rawIn.readFully(ByteArray(18))
                else -> return null
            }

            if (scheme == "https") {
                val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
                val ssl = factory.createSocket(rawSocket, host, port, true) as SSLSocket
                ssl.soTimeout = 7_500
                val params = ssl.sslParameters
                params.serverNames = listOf(SNIHostName(host))
                params.endpointIdentificationAlgorithm = "HTTPS"
                ssl.sslParameters = params
                ssl.startHandshake()
                activeSocket = ssl
            }

            val out = activeSocket.getOutputStream()
            val httpReq = buildString {
                append("GET ").append(path).append(" HTTP/1.1\r\n")
                append("Host: ").append(host).append("\r\n")
                append("User-Agent: ").append(userAgent).append("\r\n")
                append("Accept: ").append(accept).append("\r\n")
                append("Accept-Encoding: identity\r\n")
                append("Connection: close\r\n\r\n")
            }
            out.write(httpReq.toByteArray(Charsets.US_ASCII))
            out.flush()

            val input = BufferedInputStream(activeSocket.getInputStream())
            val statusLine = readAsciiLine(input) ?: return null
            val statusCode = statusLine.split(' ').getOrNull(1)?.toIntOrNull() ?: return null

            var locationHeader: String? = null
            var isChunked = false
            while (true) {
                val line = readAsciiLine(input) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    val name = line.substring(0, colon).trim().lowercase(Locale.US)
                    val value = line.substring(colon + 1).trim()
                    if (name == "location") locationHeader = value
                    else if (name == "transfer-encoding" && value.lowercase(Locale.US).contains("chunked")) {
                        isChunked = true
                    }
                }
            }

            if (statusCode in listOf(301, 302, 303, 307, 308) && !locationHeader.isNullOrBlank() && redirectsLeft > 0) {
                val nextUrl = uri.resolve(locationHeader).toString()
                return httpGetOverSocks5(nextUrl, socksPort, accept, userAgent, redirectsLeft - 1)
            }
            if (statusCode !in 200..299) return null

            val bodyBytes = if (isChunked) readChunkedBody(input) else readBoundedBody(input)
            return bodyBytes.toString(Charsets.UTF_8)
        } finally {
            runCatching { activeSocket.close() }
            runCatching { rawSocket.close() }
        }
    }

    private fun readAsciiLine(input: InputStream): String? {
        val buf = ByteArrayOutputStream(128)
        var sawAny = false
        while (true) {
            val b = input.read()
            if (b == -1) return if (sawAny) buf.toString("US-ASCII").trimEnd('\r') else null
            sawAny = true
            if (b == '\n'.code) break
            buf.write(b)
            if (buf.size() > 8192) break
        }
        return buf.toString("US-ASCII").trimEnd('\r')
    }

    private fun readBoundedBody(input: InputStream, maxBytes: Int = 65_536): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        while (out.size() < maxBytes) {
            val n = input.read(buf, 0, minOf(buf.size, maxBytes - out.size()))
            if (n <= 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun readChunkedBody(input: InputStream, maxBytes: Int = 65_536): ByteArray {
        val out = ByteArrayOutputStream()
        while (out.size() < maxBytes) {
            val sizeLine = readAsciiLine(input)?.substringBefore(';')?.trim() ?: break
            val chunkSize = sizeLine.toIntOrNull(16) ?: break
            if (chunkSize <= 0) break
            var remaining = chunkSize
            val buf = ByteArray(4096)
            while (remaining > 0) {
                val n = input.read(buf, 0, minOf(buf.size, remaining))
                if (n <= 0) break
                val canWrite = minOf(n, maxBytes - out.size())
                if (canWrite > 0) out.write(buf, 0, canWrite)
                remaining -= n
            }
            readAsciiLine(input)
        }
        return out.toByteArray()
    }
}

@Composable
internal fun DesktopConnectedLocationPill(
    state: DesktopLocationState,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    AnimatedVisibility(
        visible = state !is DesktopLocationState.Hidden,
        enter = fadeIn(tween(240)) + expandVertically(spring(stiffness = Spring.StiffnessMediumLow)),
        exit = fadeOut(tween(180)) + shrinkVertically(tween(180)),
        modifier = modifier,
    ) {
        Surface(
            color = colors.surfaceContainerHigh,
            contentColor = colors.onSurface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(
                width = 1.dp,
                color = if (state is DesktopLocationState.Found) colors.secondary.copy(alpha = 0.45f) else colors.outlineVariant,
            ),
        ) {
            AnimatedContent(
                targetState = state,
                transitionSpec = {
                    (fadeIn(tween(260, easing = FastOutSlowInEasing)) +
                        scaleIn(initialScale = 0.96f, animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow))) togetherWith
                        fadeOut(tween(160))
                },
                label = "desktop_location_pill",
            ) { current ->
                when (current) {
                    is DesktopLocationState.Finding -> {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = colors.primary,
                            )
                            Text(
                                text = "Finding your location…",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.onSurface,
                            )
                        }
                    }

                    is DesktopLocationState.Found -> {
                        val flagBitmap = remember(current.info.countryCode) {
                            DesktopLocationResolver.loadFlagBitmap(current.info.countryCode)
                        }
                        Row(
                            modifier = Modifier
                                .clickable(onClick = onRetry)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (flagBitmap != null) {
                                Image(
                                    bitmap = flagBitmap,
                                    contentDescription = current.info.countryName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(width = 36.dp, height = 26.dp)
                                        .clip(RoundedCornerShape(5.dp))
                                        .border(1.dp, colors.outlineVariant, RoundedCornerShape(5.dp)),
                                )
                            } else {
                                Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Outlined.Public, contentDescription = null, tint = colors.secondary, modifier = Modifier.size(22.dp))
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(
                                    text = current.info.countryName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val subtitle = buildString {
                                    if (current.info.city.isNotBlank()) append(current.info.city)
                                    if (current.info.ip.isNotBlank()) {
                                        if (isNotEmpty()) append(" · ")
                                        append(current.info.ip)
                                    }
                                    if (isEmpty()) append("Connected (${current.info.countryCode})")
                                }
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = "Refresh location",
                                tint = colors.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }

                    is DesktopLocationState.Unavailable -> {
                        Row(
                            modifier = Modifier
                                .clickable(onClick = onRetry)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Outlined.Public, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Location unavailable · Click to retry",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }

                    is DesktopLocationState.Hidden -> Unit
                }
            }
        }
    }
}
