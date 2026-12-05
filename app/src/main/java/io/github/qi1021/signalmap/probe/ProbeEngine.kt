package io.github.qi1021.signalmap.probe

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.SystemClock
import io.github.qi1021.signalmap.model.ProbeSummary
import io.github.qi1021.signalmap.model.ProbeTarget
import io.github.qi1021.signalmap.network.ProbeDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

class ProbeEngine(private val context: Context) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val json = Json { explicitNulls = false; encodeDefaults = true }

    private data class ReachabilitySite(val id: String, val url: String)

    // These are public internet checks, not throughput nodes. They prove that the
    // serving cell can actually reach the public internet before we count a
    // measurement as "connected".
    private val reachabilitySites = listOf(
        ReachabilitySite("baidu", "https://www.baidu.com/"),
        ReachabilitySite("qq", "https://www.qq.com/"),
        ReachabilitySite("aliyun", "https://www.aliyun.com/"),
    )

    fun isVpnActive(): Boolean {
        val network = connectivity?.activeNetwork ?: return false
        val caps = connectivity.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
    }

    fun activeCellularNetwork(): Network? {
        val network = connectivity?.activeNetwork ?: return null
        val caps = connectivity.getNetworkCapabilities(network) ?: return null
        return network.takeIf { caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) }
    }

    suspend fun measure(target: ProbeTarget, allowThroughput: Boolean): ProbeSummary = withContext(Dispatchers.IO) {
        val network = activeCellularNetwork()
        if (network == null) {
            return@withContext ProbeSummary(
                reachabilityOk = false,
                throughputAttempted = false,
                probesJson = json.encodeToString(
                    listOf(
                        ProbeDto(
                            target = "internet",
                            kind = "http_head",
                            ok = false,
                            error = "no active cellular network (Wi-Fi/VPN may be active)",
                        ),
                    ),
                ),
            )
        }

        val client = OkHttpClient.Builder()
            .socketFactory(network.socketFactory)
            .dns(object : okhttp3.Dns {
                override fun lookup(hostname: String): List<java.net.InetAddress> =
                    network.getAllByName(hostname).toList()
            })
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .writeTimeout(4, TimeUnit.SECONDS)
            .build()

        val probes = mutableListOf<ProbeDto>()
        val reachability = coroutineScope {
            reachabilitySites.map { site -> async { probeReachability(client, site) } }.awaitAll()
        }
        probes += reachability
        val internetOk = reachability.any { it.ok }
        if (!internetOk) {
            return@withContext ProbeSummary(
                httpPingMs = median(reachability.mapNotNull { it.ms }),
                reachabilityOk = false,
                throughputAttempted = false,
                probesJson = json.encodeToString(probes),
            )
        }

        if (!allowThroughput) {
            return@withContext ProbeSummary(
                httpPingMs = median(reachability.mapNotNull { it.ms }),
                reachabilityOk = true,
                throughputAttempted = false,
                probesJson = json.encodeToString(probes),
            )
        }

        var totalBytes = 0L
        val base = target.baseUrl.trimEnd('/')
        val pingTimes = mutableListOf<Double>()
        repeat(2) {
            val nonce = randomHex(12)
            val url = "$base/v1/ping?nonce=$nonce".toHttpUrlOrNull()
            if (url == null) {
                probes += ProbeDto(target = target.id, kind = "ping", ok = false, error = "invalid probe url")
                return@repeat
            }
            val start = SystemClock.elapsedRealtimeNanos()
            runCatching {
                client.newCall(Request.Builder().url(url).get().build()).execute().use { response ->
                    response.body?.bytes()
                    if (!response.isSuccessful) error("HTTP ${response.code}")
                }
            }.onSuccess {
                val ms = (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000.0
                pingTimes += ms
                probes += ProbeDto(target = target.id, kind = "ping", ms = ms, ok = true)
            }.onFailure {
                probes += ProbeDto(
                    target = target.id,
                    kind = "ping",
                    ok = false,
                    error = it.message?.take(160) ?: "ping failed",
                )
            }
        }

        if (pingTimes.isEmpty()) {
            return@withContext ProbeSummary(
                httpPingMs = median(reachability.mapNotNull { it.ms }),
                reachabilityOk = true,
                throughputAttempted = true,
                dataBytes = 0,
                probesJson = json.encodeToString(probes),
            )
        }

        val downBytes = 128L * 1024
        runCatching {
            val url = "$base/v1/down?bytes=$downBytes&nonce=${randomHex(12)}".toHttpUrlOrNull()
                ?: error("invalid download probe url")
            val start = SystemClock.elapsedRealtimeNanos()
            client.newCall(Request.Builder().url(url).get().build()).execute().use { response ->
                if (!response.isSuccessful) error("HTTP ${response.code}")
                val bytes = response.body?.bytes() ?: ByteArray(0)
                val seconds = (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000_000.0
                totalBytes += bytes.size
                val mbps = if (seconds > 0) bytes.size * 8.0 / seconds / 1_000_000.0 else 0.0
                probes += ProbeDto(
                    target = target.id,
                    kind = "down",
                    bytes = bytes.size.toLong(),
                    ms = seconds * 1000,
                    mbps = mbps,
                    ok = true,
                )
            }
        }.onFailure {
            probes += ProbeDto(
                target = target.id,
                kind = "down",
                bytes = downBytes,
                ok = false,
                error = it.message?.take(160) ?: "download failed",
            )
        }

        val upBytes = 32L * 1024
        runCatching {
            val url = "$base/v1/up?nonce=${randomHex(12)}".toHttpUrlOrNull()
                ?: error("invalid upload probe url")
            val payload = ByteArray(upBytes.toInt()).also { SecureRandom().nextBytes(it) }
            val start = SystemClock.elapsedRealtimeNanos()
            client.newCall(
                Request.Builder()
                    .url(url)
                    .post(payload.toRequestBody("application/octet-stream".toMediaType()))
                    .build(),
            ).execute().use { response ->
                if (!response.isSuccessful) error("HTTP ${response.code}")
                response.body?.bytes()
                val seconds = (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000_000.0
                totalBytes += upBytes
                val mbps = if (seconds > 0) upBytes * 8.0 / seconds / 1_000_000.0 else 0.0
                probes += ProbeDto(
                    target = target.id,
                    kind = "up",
                    bytes = upBytes,
                    ms = seconds * 1000,
                    mbps = mbps,
                    ok = true,
                )
            }
        }.onFailure {
            probes += ProbeDto(
                target = target.id,
                kind = "up",
                bytes = upBytes,
                ok = false,
                error = it.message?.take(160) ?: "upload failed",
            )
        }

        ProbeSummary(
            httpPingMs = median(pingTimes) ?: median(reachability.mapNotNull { it.ms }),
            downMbps = probes.firstOrNull { it.kind == "down" && it.ok }?.mbps,
            upMbps = probes.firstOrNull { it.kind == "up" && it.ok }?.mbps,
            dataBytes = totalBytes,
            probesJson = json.encodeToString(probes),
            reachabilityOk = true,
            throughputAttempted = true,
        )
    }

    private fun probeReachability(client: OkHttpClient, site: ReachabilitySite): ProbeDto {
        val url = site.url.toHttpUrlOrNull()
            ?: return ProbeDto(target = site.id, kind = "http_head", ok = false, error = "invalid url")
        val start = SystemClock.elapsedRealtimeNanos()
        return runCatching {
            client.newCall(Request.Builder().url(url).head().build()).execute().use { response ->
                // Any HTTP response below 500 proves the public internet path exists,
                // even if the site rejects HEAD or requires a login.
                if (response.code >= 500) error("HTTP ${response.code}")
                val ms = (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000.0
                ProbeDto(target = site.id, kind = "http_head", ms = ms, ok = true)
            }
        }.getOrElse {
            ProbeDto(
                target = site.id,
                kind = "http_head",
                ok = false,
                error = it.message?.take(160) ?: "unreachable",
            )
        }
    }

    private fun median(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val n = sorted.size
        return if (n % 2 == 1) sorted[n / 2] else (sorted[n / 2 - 1] + sorted[n / 2]) / 2
    }

    private fun randomHex(bytes: Int): String {
        val data = ByteArray(bytes)
        SecureRandom().nextBytes(data)
        return data.joinToString("") { "%02x".format(it) }
    }
}
