package app.oryvexdt.client

import android.content.Context
import android.graphics.BitmapFactory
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import java.util.Locale

internal data class VpnLocationInfo(
    val countryCode: String,
    val countryName: String,
    val city: String = "",
    val ip: String = "",
    val provider: String = "",
)

internal sealed interface LocationLookupState {
    data object Hidden : LocationLookupState
    data object Finding : LocationLookupState
    data class Found(val info: VpnLocationInfo) : LocationLookupState
    data object Unavailable : LocationLookupState
}

internal object LocationResolver {
    @Volatile
    private var cachedCountries: Map<String, String>? = null

    private fun countryNames(context: Context): Map<String, String> {
        cachedCountries?.let { return it }
        val loaded = runCatching {
            val raw = context.assets.open("flags/countries.json").bufferedReader().use { it.readText() }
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

    fun resolveCountryName(context: Context, code: String, fallbackName: String): String {
        val cc = code.trim().uppercase(Locale.US)
        if (cc.length == 2) {
            countryNames(context)[cc]?.takeIf { it.isNotBlank() }?.let { return it }
            val localeName = Locale("", cc).getDisplayCountry(Locale.ENGLISH)
            if (localeName.isNotBlank() && !localeName.equals(cc, ignoreCase = true)) {
                return localeName
            }
        }
        return fallbackName.ifBlank { cc.ifBlank { "Unknown" } }
    }

    fun loadFlagBitmap(context: Context, countryCode: String): ImageBitmap? {
        val cc = countryCode.trim().lowercase(Locale.US)
        if (cc.length != 2) return null
        return runCatching {
            context.assets.open("flags/$cc.png").use { stream ->
                BitmapFactory.decodeStream(stream)?.asImageBitmap()
            }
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
        MirrorEndpoint("ipapi.is", "https://api.ipapi.is/"),
        MirrorEndpoint("freeipapi.com", "https://freeipapi.com/api/json"),
        MirrorEndpoint("reallyfreegeoip.org", "https://reallyfreegeoip.org/json/"),
        MirrorEndpoint("cloudflare-1.1.1.1", "https://1.1.1.1/cdn-cgi/trace", isTrace = true),
        MirrorEndpoint("cloudflare-trace", "https://www.cloudflare.com/cdn-cgi/trace", isTrace = true),
    )

    fun detectLocation(
        context: Context,
        socksProxyPort: Int? = null,
    ): VpnLocationInfo? {
        val proxy = if (socksProxyPort != null && socksProxyPort in 1..65535) {
            Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", socksProxyPort))
        } else {
            Proxy.NO_PROXY
        }

        for (mirror in mirrors) {
            val result = runCatching { fetchFromMirror(context, mirror, proxy) }.getOrNull()
            if (result != null) return result
        }
        return null
    }

    private fun fetchFromMirror(
        context: Context,
        mirror: MirrorEndpoint,
        proxy: Proxy,
    ): VpnLocationInfo? {
        val conn = (URL(mirror.url).openConnection(proxy) as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5_500
            readTimeout = 6_500
            instanceFollowRedirects = true
            setRequestProperty("Accept", if (mirror.isTrace) "text/plain" else "application/json")
            setRequestProperty("User-Agent", "OryvexDriveTunnel-Android/${BuildConfig.VERSION_NAME}")
        }
        try {
            if (conn.responseCode !in 200..299) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }.trim()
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
                return VpnLocationInfo(
                    countryCode = loc.uppercase(Locale.US),
                    countryName = resolveCountryName(context, loc, ""),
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

            return VpnLocationInfo(
                countryCode = rawCode,
                countryName = resolveCountryName(context, rawCode, rawName),
                city = city,
                ip = ip,
                provider = mirror.name,
            )
        } finally {
            conn.disconnect()
        }
    }
}

@Composable
internal fun ConnectedLocationPill(
    state: LocationLookupState,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current

    AnimatedVisibility(
        visible = state !is LocationLookupState.Hidden,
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
                color = if (state is LocationLookupState.Found) colors.secondary.copy(alpha = 0.45f) else colors.outlineVariant,
            ),
        ) {
            AnimatedContent(
                targetState = state,
                transitionSpec = {
                    (fadeIn(tween(260, easing = FastOutSlowInEasing)) +
                        scaleIn(initialScale = 0.96f, animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow))) togetherWith
                        fadeOut(tween(160))
                },
                label = "vpn_location_pill",
            ) { current ->
                when (current) {
                    is LocationLookupState.Finding -> {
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

                    is LocationLookupState.Found -> {
                        val flagBitmap = remember(current.info.countryCode) {
                            LocationResolver.loadFlagBitmap(context, current.info.countryCode)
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
                                Box(
                                    modifier = Modifier.size(28.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Outlined.Public,
                                        contentDescription = null,
                                        tint = colors.secondary,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                            Column(
                                modifier = Modifier.weight(1f, fill = false),
                                verticalArrangement = Arrangement.spacedBy(1.dp),
                            ) {
                                Text(
                                    text = current.info.countryName,
                                    style = MaterialTheme.typography.titleSmall,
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

                    is LocationLookupState.Unavailable -> {
                        Row(
                            modifier = Modifier
                                .clickable(onClick = onRetry)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                Icons.Outlined.Public,
                                contentDescription = null,
                                tint = colors.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "Location unavailable · Tap to retry",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }

                    is LocationLookupState.Hidden -> Unit
                }
            }
        }
    }
}
