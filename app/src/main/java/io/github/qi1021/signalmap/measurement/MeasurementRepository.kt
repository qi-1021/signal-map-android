package io.github.qi1021.signalmap.measurement

import android.content.Context
import io.github.qi1021.signalmap.data.ObservationEntity
import io.github.qi1021.signalmap.data.SignalMapDatabase
import io.github.qi1021.signalmap.data.SettingsStore
import io.github.qi1021.signalmap.geo.H3Grid
import io.github.qi1021.signalmap.location.LocationRepository
import io.github.qi1021.signalmap.model.Carrier
import io.github.qi1021.signalmap.model.MeasurementOutcome
import io.github.qi1021.signalmap.model.ProbeSummary
import io.github.qi1021.signalmap.model.ProbeTarget
import io.github.qi1021.signalmap.model.Rat
import io.github.qi1021.signalmap.network.ProbeDto
import io.github.qi1021.signalmap.network.SignalMapApi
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
    private val api: SignalMapApi,
    private val database: SignalMapDatabase,
    private val settings: SettingsStore,
) {
    private val json = Json { explicitNulls = false; encodeDefaults = true }

    suspend fun measureOnce(sessionId: String = UUID.randomUUID().toString()): MeasurementOutcome {
        if (!telephony.hasPhonePermission() || !location.hasPermission()) {
            throw IllegalStateException("需要位置和电话状态权限才能测量")
        }
        val snapshot = telephony.snapshot()
        snapshot.error?.let { throw IllegalStateException(it) }
        val fix = location.currentLocation()
            ?: throw IllegalStateException("没有拿到定位。请到开阔处重试，或检查定位权限")
        val cell = h3.cell9(fix.latitude, fix.longitude)
        val currentSettings = settings.snapshot()
        val target = runCatching { pickProbe(currentSettings.serverUrl, snapshot.carrier) }.getOrNull()
        var summary = ProbeSummary()
        var probeError: String? = null
        if (target != null) {
            runCatching { probe.measure(target) }
                .onSuccess { summary = it }
                .onFailure { probeError = it.message }
        } else {
            probeError = "服务器探针目录不可用"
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
        )
        database.observations().insert(entity)
        var uploaded = false
        var message: String? = probeError
        if (currentSettings.uploadEnabled) {
            uploaded = runCatching {
                api.ensureRegistered(
                    carrierMccMnc = entity.carrierMccMnc,
                    simSlot = snapshot.simSlot,
                )
                api.upload(listOf(ObservationMapper.toDto(entity)))
                database.observations().markUploaded(listOf(entity.id))
            }.isSuccess
            if (!uploaded) {
                UploadScheduler.enqueue(context)
                message = "已保存本地，稍后重试上传"
            } else {
                message = "已上传"
            }
        } else {
            message = "已保存在本地；公共上传未开启"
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

    private fun resolveProbeBase(serverUrl: String, probeUrl: String): String {
        val server = serverUrl.toHttpUrlOrNull() ?: return probeUrl
        val probe = probeUrl.toHttpUrlOrNull() ?: return probeUrl
        if (probe.host == "localhost" || probe.host == "127.0.0.1") {
            return server.newBuilder().addPathSegments("probe").build().toString()
        }
        return probeUrl
    }

    private suspend fun pickProbe(serverUrl: String, carrier: Carrier): ProbeTarget {
        val config = runCatching { api.fetchConfig() }.getOrNull()
        val remote = config?.probes
            ?.firstOrNull { it.enabled && (it.carriers.isEmpty() || it.carriers.contains(carrier.wire)) }
            ?: config?.probes?.firstOrNull { it.enabled }
        if (remote != null) {
            return ProbeTarget(
                id = remote.id,
                name = remote.name,
                region = remote.region,
                baseUrl = resolveProbeBase(serverUrl, remote.baseUrl),
                carriers = remote.carriers,
                maxBytes = remote.maxBytes,
                udpEcho = remote.udpEcho,
            )
        }
        return ProbeTarget(
            id = "server-default",
            name = "服务端探针",
            region = "local",
            baseUrl = serverUrl.trimEnd('/') + "/probe",
            carriers = emptyList(),
            maxBytes = 262_144,
            udpEcho = false,
        )
    }
}
