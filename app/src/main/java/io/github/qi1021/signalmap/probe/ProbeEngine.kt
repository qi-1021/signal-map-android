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

    suspend fun measure(target: ProbeTarget): ProbeSummary = withContext(Dispatchers.IO) {
        val network = activeCellularNetwork()
            ?: throw IllegalStateException("当前没有激活的蜂窝数据链路，请关闭 Wi-Fi 或打开移动数据后重试")
        val client = OkHttpClient.Builder()
            .socketFactory(network.socketFactory)
            .dns(object : okhttp3.Dns {
                override fun lookup(hostname: String): List<java.net.InetAddress> =
                    network.getAllByName(hostname).toList()
            })
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .writeTimeout(5, TimeUnit.SECONDS)
            .build()
        val probes = mutableListOf<ProbeDto>()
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
            httpPingMs = pingTimes.sorted().takeIf { it.isNotEmpty() }?.let {
                if (it.size % 2 == 1) it[it.size / 2] else (it[it.size / 2 - 1] + it[it.size / 2]) / 2
            },
            downMbps = probes.firstOrNull { it.kind == "down" && it.ok }?.mbps,
            upMbps = probes.firstOrNull { it.kind == "up" && it.ok }?.mbps,
            dataBytes = totalBytes,
            probesJson = json.encodeToString(probes),
        )
    }

    private fun randomHex(bytes: Int): String {
        val data = ByteArray(bytes)
        SecureRandom().nextBytes(data)
        return data.joinToString("") { "%02x".format(it) }
    }
}
