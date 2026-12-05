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

    private data class PublicSite(val id: String, val url: String)

    private val reachabilitySites = listOf(
        PublicSite("bilibili", "https://www.bilibili.com/"),
        PublicSite("taobao", "https://www.taobao.com/"),
        PublicSite("douyin", "https://www.douyin.com/"),
        PublicSite("zhihu", "https://www.zhihu.com/"),
        PublicSite("baidu", "https://www.baidu.com/"),
        PublicSite("qq", "https://www.qq.com/"),
    )

    // Public read-only throughput targets. They are independent of the map
    // server, so a user with only a local server still gets real internet
    // throughput numbers.
    private val downloadSites = listOf(
        PublicSite("taobao-page", "https://www.taobao.com/"),
        PublicSite("douyin-page", "https://www.douyin.com/"),
        PublicSite("zhihu-page", "https://www.zhihu.com/"),
        PublicSite("aliyun-mirror", "https://mirrors.aliyun.com/ubuntu/ls-lR.gz"),
        PublicSite("tencent-mirror", "https://mirrors.cloud.tencent.com/ubuntu/ls-lR.gz"),
        PublicSite("huawei-mirror", "https://mirrors.huaweicloud.com/ubuntu/ls-lR.gz"),
    )

    private val publicUploadUrl = "https://speed.cloudflare.com/__up"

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

    suspend fun measure(
        target: ProbeTarget,
        useServerForUpload: Boolean,
        continuous: Boolean = false,
        sampleIndex: Int = 0,
    ): ProbeSummary = withContext(Dispatchers.IO) {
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
        if (reachability.none { it.ok }) {
            return@withContext ProbeSummary(
                httpPingMs = median(reachability.mapNotNull { it.ms }),
                reachabilityOk = false,
                throughputAttempted = false,
                probesJson = json.encodeToString(probes),
            )
        }

        val selectedSites = if (continuous) {
            val index = ((sampleIndex % downloadSites.size) + downloadSites.size) % downloadSites.size
            listOf(downloadSites[index])
        } else {
            downloadSites
        }
        val payloadBytes = if (continuous) 64 * 1024 else 128 * 1024
        val downloads = coroutineScope {
            selectedSites.map { site -> async { probeDownload(client, site, payloadBytes) } }.awaitAll()
        }
        probes += downloads
        val totalBytes = downloads.sumOf { it.bytes ?: 0L }
        val downValues = downloads.filter { it.ok }.mapNotNull { it.mbps }
        val downMbps = median(downValues)
        var upMbps: Double? = null

        val uploadUrl = if (useServerForUpload) {
            target.baseUrl.trimEnd('/') + "/v1/up?nonce=${randomHex(12)}"
        } else {
            "$publicUploadUrl?nonce=${randomHex(12)}"
        }
        runCatching {
            val url = uploadUrl.toHttpUrlOrNull() ?: error("invalid upload probe url")
            val upBytes = if (continuous) 16 * 1024 else 32 * 1024
            val payload = ByteArray(upBytes).also { SecureRandom().nextBytes(it) }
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
                val mbps = if (seconds > 0) upBytes * 8.0 / seconds / 1_000_000.0 else 0.0
                upMbps = mbps
                probes += ProbeDto(
                    target = if (useServerForUpload) target.id else "cloudflare-up",
                    kind = "up",
                    bytes = upBytes.toLong(),
                    ms = seconds * 1000,
                    mbps = mbps,
                    ok = true,
                )
            }
        }.onFailure {
            probes += ProbeDto(
                target = if (useServerForUpload) target.id else "cloudflare-up",
                kind = "up",
                bytes = (if (continuous) 16L else 32L) * 1024,
                ok = false,
                error = it.message?.take(160) ?: "upload failed",
            )
        }

        ProbeSummary(
            httpPingMs = median(reachability.mapNotNull { it.ms }),
            downMbps = downMbps,
            upMbps = upMbps,
            dataBytes = totalBytes + (probes.firstOrNull { it.kind == "up" && it.ok }?.bytes ?: 0L),
            probesJson = json.encodeToString(probes),
            reachabilityOk = true,
            throughputAttempted = true,
        )
    }

    private fun probeReachability(client: OkHttpClient, site: PublicSite): ProbeDto {
        val url = site.url.toHttpUrlOrNull()
            ?: return ProbeDto(target = site.id, kind = "http_head", ok = false, error = "invalid url")
        val start = SystemClock.elapsedRealtimeNanos()
        return runCatching {
            client.newCall(Request.Builder().url(url).head().build()).execute().use { response ->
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

    private fun probeDownload(client: OkHttpClient, site: PublicSite, bytes: Int): ProbeDto {
        val url = site.url.toHttpUrlOrNull()
            ?: return ProbeDto(target = site.id, kind = "down", ok = false, error = "invalid url")
        val start = SystemClock.elapsedRealtimeNanos()
        return runCatching {
            val request = Request.Builder()
                .url(url)
                .header("Range", "bytes=0-${bytes - 1}")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("HTTP ${response.code}")
                val body = response.body ?: error("empty body")
                val input = body.byteStream()
                val buffer = ByteArray(16 * 1024)
                var read = 0
                while (read < bytes) {
                    val n = input.read(buffer, 0, minOf(buffer.size, bytes - read))
                    if (n <= 0) break
                    read += n
                }
                if (read == 0) error("no bytes")
                val seconds = (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000_000.0
                val mbps = if (seconds > 0) read * 8.0 / seconds / 1_000_000.0 else 0.0
                ProbeDto(
                    target = site.id,
                    kind = "down",
                    bytes = read.toLong(),
                    ms = seconds * 1000,
                    mbps = mbps,
                    ok = true,
                )
            }
        }.getOrElse {
            ProbeDto(
                target = site.id,
                kind = "down",
                bytes = 0,
                ok = false,
                error = it.message?.take(160) ?: "download failed",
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
