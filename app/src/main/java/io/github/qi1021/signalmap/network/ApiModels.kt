package io.github.qi1021.signalmap.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class DeviceDto(
    val manufacturer: String,
    val model: String,
    val api: Int,
)

@Serializable
data class RegisterRequest(
    @SerialName("public_key") val publicKey: String,
    @SerialName("key_algo") val keyAlgo: String = "ES256",
    @SerialName("carrier_mccmnc") val carrierMccMnc: String,
    @SerialName("sim_slot") val simSlot: Int,
    val device: DeviceDto,
    @SerialName("app_version") val appVersion: String,
)

@Serializable
data class RegisterResponse(
    @SerialName("contributor_id") val contributorId: String,
    @SerialName("key_algo") val keyAlgo: String = "ES256",
)

@Serializable
data class SignalDto(
    @SerialName("rsrp_dbm") val rsrpDbm: Int? = null,
    @SerialName("rsrq_db") val rsrqDb: Double? = null,
    @SerialName("sinr_db") val sinrDb: Double? = null,
    val level: Int? = null,
)

@Serializable
data class FlagsDto(
    val vpn: Boolean = false,
    val moving: Boolean = false,
    val transition: Boolean = false,
    @SerialName("low_accuracy") val lowAccuracy: Boolean = false,
    @SerialName("internet_ok") val internetOk: Boolean? = null,
)

@Serializable
data class ProbeDto(
    val target: String,
    val kind: String,
    val bytes: Long? = null,
    val ms: Double? = null,
    val mbps: Double? = null,
    @SerialName("loss_pct") val lossPct: Double? = null,
    val ok: Boolean,
    val error: String? = null,
)

@Serializable
data class ObservationDto(
    @SerialName("obs_id") val obsId: String,
    @SerialName("captured_at") val capturedAt: String,
    @SerialName("h3_r9") val h3R9: String,
    @SerialName("accuracy_m") val accuracyM: Float? = null,
    @SerialName("home_mccmnc") val homeMccMnc: String,
    @SerialName("serving_plmn") val servingPlmn: String? = null,
    val carrier: String,
    val rat: String,
    val band: String? = null,
    val signal: SignalDto,
    val probes: List<ProbeDto>,
    @SerialName("data_used_bytes") val dataUsedBytes: Long,
    val flags: FlagsDto = FlagsDto(),
    @SerialName("score_version") val scoreVersion: String = "score-v1",
)

@Serializable
data class UploadRequest(
    @SerialName("schema_version") val schemaVersion: Int = 1,
    val observations: List<ObservationDto>,
)

@Serializable
data class UploadResponse(
    val accepted: Int = 0,
    val superseded: Int = 0,
    val rejected: Int = 0,
    @SerialName("map_version") val mapVersion: String? = null,
)

@Serializable
data class ProbeConfig(
    val id: String,
    val name: String = id,
    val region: String = "",
    @SerialName("base_url") val baseUrl: String,
    val carriers: List<String> = emptyList(),
    @SerialName("max_bytes") val maxBytes: Long = 1_048_576,
    @SerialName("udp_echo") val udpEcho: Boolean = false,
    val enabled: Boolean = true,
)

@Serializable
data class ModeConfig(
    val id: String,
    val name: String = id,
    @SerialName("estimated_mb") val estimatedMb: Double? = null,
    @SerialName("estimated_mb_per_hour") val estimatedMbPerHour: Double? = null,
    @SerialName("cap_mb") val capMb: Double? = null,
    val targets: Int? = null,
)

@Serializable
data class ServerConfig(
    @SerialName("score_version") val scoreVersion: String = "score-v1",
    val probes: List<ProbeConfig> = emptyList(),
    val modes: List<ModeConfig> = emptyList(),
)

@Serializable
data class ApiErrorEnvelope(
    val error: ApiError? = null,
)

@Serializable
data class ApiError(
    val code: String? = null,
    val message: String? = null,
)
