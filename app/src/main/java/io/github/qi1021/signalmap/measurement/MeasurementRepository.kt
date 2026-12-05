package io.github.qi1021.signalmap.measurement

import android.content.Context
import io.github.qi1021.signalmap.data.ObservationEntity
import io.github.qi1021.signalmap.data.SignalMapDatabase
import io.github.qi1021.signalmap.data.SettingsStore
import io.github.qi1021.signalmap.geo.H3Grid
import io.github.qi1021.signalmap.location.LocationRepository
import io.github.qi1021.signalmap.model.MeasurementOutcome
import io.github.qi1021.signalmap.model.ProbeSummary
import io.github.qi1021.signalmap.model.ProbeTarget
import io.github.qi1021.signalmap.network.ProbeDto
import io.github.qi1021.signalmap.probe.ProbeEngine
import io.github.qi1021.signalmap.telephony.TelephonyRepository
import kotlinx.serialization.encodeToString
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlinx.serialization.json.Json
import java.util.UUID

class MeasurementRepository(
    private val context: Context,
    private val telephony: TelephonyRepository,
    private val location: LocationRepository,
    private val probe: ProbeEngine,
    private val h3: H3Grid,
    private val database: SignalMapDatabase,
    private val settings: SettingsStore,
) {
    private val json = Json { explicitNulls = false; encodeDefaults = true }

    suspend fun measureOnce(
        sessionId: String = UUID.randomUUID().toString(),
        continuous: Boolean = false,
        sampleIndex: Int = 0,
    ): MeasurementOutcome {
        if (!telephony.hasPhonePermission() || !location.hasPermission()) {
            throw IllegalStateException("需要位置和电话状态权限才能测量")
        }
        val snapshot = telephony.snapshot()
        snapshot.error?.let { throw IllegalStateException(it) }
        val fix = if (continuous) {
            location.currentLocation(6_000)
        } else {
            location.fastLocation(6_000)
        } ?: throw IllegalStateException("没有拿到定位。请到开阔处重试，或检查定位权限")
        val cell = h3.cell9(fix.latitude, fix.longitude)
        val currentSettings = settings.snapshot()
        val target = pickProbe(currentSettings.serverUrl)
        val useServerForUpload = !isPrivateEndpoint(currentSettings.serverUrl)
        var summary = ProbeSummary()
        var probeError: String? = null
        runCatching {
            probe.measure(
                target = target,
                useServerForUpload = useServerForUpload,
                continuous = continuous,
                sampleIndex = sampleIndex,
            )
        }
            .onSuccess {
                summary = it
                probeError = when {
                    it.reachabilityOk == false -> "无法访问互联网，已保存信号与定位样本"
                    it.downMbps == null -> "公网可达，但下载测速未完成，已保存信号与可达性结果"
                    else -> null
                }
            }
            .onFailure {
                val raw = it.message.orEmpty()
                probeError = if (raw.contains("connect", ignoreCase = true) || raw.contains("timeout", ignoreCase = true)) {
                    "公网测速不可达，已保存信号与定位样本"
                } else {
                    raw.ifBlank { "测速失败，已保存信号与定位样本" }
                }
            }
        val probesJson = if (probeError != null && summary.probesJson == "[]") {
            json.encodeToString(listOf(ProbeDto(target = "none", kind = "ping", ok = false, error = probeError)))
        } else {
            summary.probesJson
        }
        val now = System.currentTimeMillis()
        val entity = ObservationEntity(
            id = UUID.randomUUID().toString(),
            capturedAt = now,
            h3 = cell,
            latitude = fix.latitude,
            longitude = fix.longitude,
            accuracyM = fix.accuracyM,
            carrierMccMnc = snapshot.carrierMccMnc.ifBlank { "00000" },
            carrier = snapshot.carrier.wire,
            simSlot = snapshot.simSlot,
            rat = snapshot.rat.wire,
            band = snapshot.band,
            rsrpDbm = snapshot.rsrpDbm,
            rsrqDb = snapshot.rsrqDb,
            sinrDb = snapshot.sinrDb,
            signalLevel = snapshot.signalLevel,
            probesJson = probesJson,
            dataUsedBytes = summary.dataBytes,
            sessionId = sessionId,
            vpn = probe.isVpnActive(),
            moving = (fix.speedMps ?: 0f) > 1.5f,
            transition = false,
            internetOk = summary.reachabilityOk,
            throughputAttempted = summary.throughputAttempted,
            localScore = LocalQuality.score(snapshot.rsrpDbm, snapshot.rat.wire, summary),
        )
        database.observations().insert(entity)
        val uploaded = false
        if (currentSettings.uploadEnabled) {
            UploadScheduler.enqueue(context)
        }
        val message = buildString {
            append(if (currentSettings.uploadEnabled) "已保存本地，已加入上传队列" else "已保存在本地；公共上传未开启")
            probeError?.let { append("；").append(it) }
        }
        return MeasurementOutcome(
            observationId = entity.id,
            carrier = snapshot.carrier,
            rat = snapshot.rat,
            rsrpDbm = snapshot.rsrpDbm,
            dataBytes = summary.dataBytes,
            uploaded = uploaded,
            message = message,
        )
    }

    private fun isPrivateEndpoint(serverUrl: String): Boolean {
        val host = serverUrl.toHttpUrlOrNull()?.host ?: return true
        if (host == "localhost" || host == "127.0.0.1" || host == "::1" || host == "10.0.2.2" ||
            host.endsWith(".local")
        ) return true
        val octets = host.split('.').mapNotNull { it.toIntOrNull() }
        if (octets.size == 4) {
            if (octets[0] == 10) return true
            if (octets[0] == 192 && octets[1] == 168) return true
            if (octets[0] == 172 && octets[1] in 16..31) return true
        }
        return false
    }

    private fun pickProbe(serverUrl: String): ProbeTarget = ProbeTarget(
        id = "server-default",
        name = "服务端探针",
        region = "local",
        baseUrl = serverUrl.trimEnd('/') + "/probe",
        carriers = emptyList(),
        maxBytes = 262_144,
        udpEcho = false,
    )
}
