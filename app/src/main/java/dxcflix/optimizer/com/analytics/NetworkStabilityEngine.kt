package dxcflix.optimizer.com.analytics

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import dxcflix.optimizer.com.core.Logger
import dxcflix.optimizer.com.core.Status
import dxcflix.optimizer.com.core.Tag
import dxcflix.optimizer.com.core.measureTcpLatencyMs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/**
 * Network Stability Lab Engine & Floating Network Monitor Configuration Manager.
 * - Reads real Android ConnectivityManager / WifiInfo details where Android permits.
 * - Measures real TCP handshake latency, jitter (mean consecutive delta), and packet loss % against a selectable test endpoint.
 * - Explicitly distinguishes test-endpoint latency from game-server ping; never claims to lower carrier ping.
 */
class NetworkStabilityEngine(
    private val context: Context,
    private val log: Logger
) {
    private val prefs = context.getSharedPreferences("dxc_network_lab_v1", Context.MODE_PRIVATE)

    val endpoints: List<NetworkEndpoint> = listOf(
        NetworkEndpoint("cloudflare", "Cloudflare (1.1.1.1)", "1.1.1.1", 443),
        NetworkEndpoint("google", "Google DNS (8.8.8.8)", "8.8.8.8", 443),
        NetworkEndpoint("quad9", "Quad9 (9.9.9.9)", "9.9.9.9", 443)
    )

    private val _snapshot = MutableStateFlow(readNetworkSnapshot())
    val snapshot: StateFlow<NetworkSnapshot> = _snapshot

    private val _history = MutableStateFlow(loadHistory())
    val history: StateFlow<List<NetworkTestResult>> = _history

    private val _overlayConfig = MutableStateFlow(loadOverlayConfig())
    val overlayConfig: StateFlow<NetworkOverlayConfig> = _overlayConfig

    private val _testing = MutableStateFlow(false)
    val testing: StateFlow<Boolean> = _testing

    fun selectedEndpoint(): NetworkEndpoint {
        val id = _overlayConfig.value.endpointId
        return endpoints.find { it.id == id } ?: endpoints.first()
    }

    fun selectEndpoint(id: String) {
        if (endpoints.none { it.id == id }) return
        updateOverlayConfig { it.copy(endpointId = id) }
    }

    fun refreshSnapshot(): NetworkSnapshot {
        val snap = readNetworkSnapshot()
        _snapshot.value = snap
        return snap
    }

    /** Runs a real multi-probe TCP handshake stability test to the chosen endpoint. */
    suspend fun runStabilityTest(
        endpoint: NetworkEndpoint = selectedEndpoint(),
        probes: Int = 8,
        timeoutMs: Int = 1200
    ): NetworkTestResult = withContext(Dispatchers.IO) {
        _testing.value = true
        try {
            val snap = refreshSnapshot()
            val samples = mutableListOf<Int?>()
            if (snap.connected) {
                repeat(probes) { idx ->
                    samples += measureTcpLatencyMs(timeoutMs = timeoutMs, host = endpoint.host, port = endpoint.port)
                    if (idx < probes - 1) delay(160L)
                }
            } else {
                repeat(probes) { samples += null }
            }
            val stats = computeJitterAndLoss(samples)
            val result = NetworkTestResult(
                id = System.currentTimeMillis(),
                timestampMs = System.currentTimeMillis(),
                endpointLabel = endpoint.label,
                endpointHost = endpoint.host,
                transportType = snap.transportType,
                probesSent = probes,
                probesSucceeded = stats.succeeded,
                minLatencyMs = stats.minMs,
                avgLatencyMs = stats.avgMs,
                maxLatencyMs = stats.maxMs,
                jitterMs = stats.jitterMs,
                packetLossPercent = stats.lossPercent,
                stabilityLabel = stats.stabilityLabel
            )
            val updated = (listOf(result) + _history.value).take(MAX_HISTORY)
            _history.value = updated
            persistHistory(updated)
            log.log(
                Tag.NETLAB,
                if (stats.succeeded > 0) Status.OK else Status.WARN,
                "Probe ${endpoint.host}: avg=${stats.avgMs ?: -1}ms jitter=${stats.jitterMs?.let { "%.1f".format(it) } ?: "N/A"}ms loss=${"%.0f".format(stats.lossPercent)}% (${stats.stabilityLabel})"
            )
            result
        } finally {
            _testing.value = false
        }
    }

    /** Lightweight 3-probe sample for the floating Network Monitor overlay. */
    suspend fun runQuickOverlayProbe(endpoint: NetworkEndpoint = selectedEndpoint()): ProbeStats = withContext(Dispatchers.IO) {
        val snap = refreshSnapshot()
        if (!snap.connected) return@withContext computeJitterAndLoss(listOf(null, null, null))
        val samples = buildList {
            repeat(3) { idx ->
                add(measureTcpLatencyMs(timeoutMs = 950, host = endpoint.host, port = endpoint.port))
                if (idx < 2) delay(110L)
            }
        }
        computeJitterAndLoss(samples)
    }

    fun updateOverlayConfig(transform: (NetworkOverlayConfig) -> NetworkOverlayConfig) {
        val next = transform(_overlayConfig.value).let {
            it.copy(
                scale = it.scale.coerceIn(0.75f, 1.35f),
                alpha = it.alpha.coerceIn(0.40f, 1.0f)
            )
        }
        _overlayConfig.value = next
        prefs.edit()
            .putBoolean("net_ov_enabled", next.enabled)
            .putFloat("net_ov_scale", next.scale)
            .putFloat("net_ov_alpha", next.alpha)
            .putInt("net_ov_x", next.lastX)
            .putInt("net_ov_y", next.lastY)
            .putString("net_ov_ep", next.endpointId)
            .apply()
    }

    fun clearHistory() {
        _history.value = emptyList()
        prefs.edit().remove("net_history_json").apply()
        log.log(Tag.NETLAB, Status.OK, "Cleared network stability test history")
    }

    fun readNetworkSnapshot(): NetworkSnapshot = runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java)
            ?: return NetworkSnapshot(false, "Unavailable", false, null, null, null, null, null, "ConnectivityManager unavailable.")
        val active = cm.activeNetwork
            ?: return NetworkSnapshot(false, "Offline", false, null, null, null, null, null, "No active network connection.")
        val caps = cm.getNetworkCapabilities(active)
            ?: return NetworkSnapshot(false, "Offline", false, null, null, null, null, null, "Network capabilities unavailable.")

        val transport = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            else -> "Connected"
        }
        val metered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        val downKbps = caps.linkDownstreamBandwidthKbps.takeIf { it > 0 }
        val upKbps = caps.linkUpstreamBandwidthKbps.takeIf { it > 0 }

        var linkSpeed: Int? = null
        var freqMhz: Int? = null
        var rssiDbm: Int? = null

        if (transport == "Wi-Fi") {
            val wifiInfo: WifiInfo? = if (Build.VERSION.SDK_INT >= 29) {
                caps.transportInfo as? WifiInfo
            } else {
                @Suppress("DEPRECATION")
                runCatching { context.applicationContext.getSystemService(WifiManager::class.java)?.connectionInfo }.getOrNull()
            } ?: runCatching {
                @Suppress("DEPRECATION")
                context.applicationContext.getSystemService(WifiManager::class.java)?.connectionInfo
            }.getOrNull()

            if (wifiInfo != null) {
                linkSpeed = wifiInfo.linkSpeed.takeIf { it > 0 }
                freqMhz = wifiInfo.frequency.takeIf { it > 0 }
                rssiDbm = wifiInfo.rssi.takeIf { it in -120..-1 }
            }
        }
        if (rssiDbm == null && Build.VERSION.SDK_INT >= 29) {
            val sig = caps.signalStrength
            if (sig != NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED && sig in -140..-1) {
                rssiDbm = sig
            }
        }

        val note = when {
            transport == "Wi-Fi" && rssiDbm == null -> "Connected via Wi-Fi. Detailed RSSI/SSID is restricted by Android privacy without location permission."
            transport == "Mobile Data" && rssiDbm == null -> "Connected via Mobile Data. Exact cellular dBm requires Phone State permission and is omitted to stay privacy-safe."
            else -> "Live Android ConnectivityManager readings active."
        }
        NetworkSnapshot(
            connected = true,
            transportType = transport,
            metered = metered,
            wifiLinkSpeedMbps = linkSpeed,
            wifiFrequencyMhz = freqMhz,
            signalRssiDbm = rssiDbm,
            downstreamKbps = downKbps,
            upstreamKbps = upKbps,
            detailNote = note
        )
    }.getOrElse {
        NetworkSnapshot(false, "Unavailable", false, null, null, null, null, null, "Unable to query network state.")
    }

    private fun loadOverlayConfig(): NetworkOverlayConfig = NetworkOverlayConfig(
        enabled = prefs.getBoolean("net_ov_enabled", false),
        scale = prefs.getFloat("net_ov_scale", 1.0f).coerceIn(0.75f, 1.35f),
        alpha = prefs.getFloat("net_ov_alpha", 0.88f).coerceIn(0.40f, 1.0f),
        lastX = prefs.getInt("net_ov_x", 24),
        lastY = prefs.getInt("net_ov_y", 140),
        endpointId = prefs.getString("net_ov_ep", "cloudflare") ?: "cloudflare"
    )

    private fun loadHistory(): List<NetworkTestResult> = runCatching {
        val arr = JSONArray(prefs.getString("net_history_json", "[]").orEmpty())
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    NetworkTestResult(
                        id = o.optLong("id", i.toLong()),
                        timestampMs = o.optLong("ts", 0L),
                        endpointLabel = o.optString("epLabel", "Endpoint"),
                        endpointHost = o.optString("epHost", ""),
                        transportType = o.optString("transport", "Unknown"),
                        probesSent = o.optInt("sent", 0),
                        probesSucceeded = o.optInt("ok", 0),
                        minLatencyMs = if (o.has("min")) o.optInt("min") else null,
                        avgLatencyMs = if (o.has("avg")) o.optInt("avg") else null,
                        maxLatencyMs = if (o.has("max")) o.optInt("max") else null,
                        jitterMs = if (o.has("jitter")) o.optDouble("jitter").toFloat() else null,
                        packetLossPercent = o.optDouble("loss", 0.0).toFloat(),
                        stabilityLabel = o.optString("label", "Unknown")
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun persistHistory(list: List<NetworkTestResult>) {
        val arr = JSONArray()
        list.forEach { r ->
            val o = JSONObject()
                .put("id", r.id)
                .put("ts", r.timestampMs)
                .put("epLabel", r.endpointLabel)
                .put("epHost", r.endpointHost)
                .put("transport", r.transportType)
                .put("sent", r.probesSent)
                .put("ok", r.probesSucceeded)
                .put("loss", r.packetLossPercent.toDouble())
                .put("label", r.stabilityLabel)
            if (r.minLatencyMs != null) o.put("min", r.minLatencyMs)
            if (r.avgLatencyMs != null) o.put("avg", r.avgLatencyMs)
            if (r.maxLatencyMs != null) o.put("max", r.maxLatencyMs)
            if (r.jitterMs != null) o.put("jitter", r.jitterMs.toDouble())
            arr.put(o)
        }
        prefs.edit().putString("net_history_json", arr.toString()).apply()
    }

    data class ProbeStats(
        val sent: Int,
        val succeeded: Int,
        val minMs: Int?,
        val avgMs: Int?,
        val maxMs: Int?,
        val jitterMs: Float?,
        val lossPercent: Float,
        val stabilityLabel: String
    )

    companion object {
        private const val MAX_HISTORY = 30

        /** Pure deterministic computation of latency, jitter (mean consecutive difference), and packet loss %. */
        fun computeJitterAndLoss(samples: List<Int?>): ProbeStats {
            val sent = samples.size
            if (sent == 0) return ProbeStats(0, 0, null, null, null, null, 100f, "No Samples")
            val valid = samples.filterNotNull()
            val ok = valid.size
            val lossPct = ((sent - ok).toFloat() / sent.toFloat()) * 100f
            if (ok == 0) return ProbeStats(sent, 0, null, null, null, null, 100f, "Unreachable")

            val minMs = valid.min()
            val maxMs = valid.max()
            val avgMs = valid.average().toInt()
            val jitter: Float? = if (valid.size >= 2) {
                var diffSum = 0
                for (i in 1 until valid.size) {
                    diffSum += abs(valid[i] - valid[i - 1])
                }
                diffSum.toFloat() / (valid.size - 1).toFloat()
            } else 0f

            val label = when {
                lossPct >= 25f -> "Unstable (Packet Loss)"
                lossPct > 0f || (jitter ?: 0f) >= 25f || avgMs >= 160 -> "Moderate Fluctuation"
                (jitter ?: 0f) <= 10f && avgMs <= 65 -> "Very Stable"
                else -> "Stable"
            }
            return ProbeStats(sent, ok, minMs, avgMs, maxMs, jitter, lossPct, label)
        }
    }
}
