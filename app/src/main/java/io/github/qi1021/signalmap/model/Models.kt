package io.github.qi1021.signalmap.model

enum class Rat(val wire: String, val label: String) {
    LTE("LTE", "4G"),
    NR_NSA("NR_NSA", "5G NSA"),
    NR_SA("NR_SA", "5G SA"),
    UNKNOWN("UNKNOWN", "未知"),
}

enum class Carrier(val wire: String, val label: String) {
    CMCC("CMCC", "中国移动"),
    CU("CU", "中国联通"),
    CT("CT", "中国电信"),
    CBN("CBN", "中国广电"),
    UNKNOWN("UNKNOWN", "未知运营商"),
}

data class TelephonySnapshot(
    val carrier: Carrier = Carrier.UNKNOWN,
    val carrierMccMnc: String = "",
    val carrierName: String = "",
    val simSlot: Int = 0,
    val rat: Rat = Rat.UNKNOWN,
    val band: String? = null,
    val rsrpDbm: Int? = null,
    val rsrqDb: Double? = null,
    val sinrDb: Double? = null,
    val signalLevel: Int? = null,
    val networkOperator: String = "",
    val dataEnabled: Boolean = false,
    val error: String? = null,
)

data class LocationFix(
    val latitude: Double,
    val longitude: Double,
    val accuracyM: Float?,
    val speedMps: Float?,
    val capturedAtMs: Long,
)

data class ProbeTarget(
    val id: String,
    val name: String,
    val region: String,
    val baseUrl: String,
    val carriers: List<String>,
    val maxBytes: Long,
    val udpEcho: Boolean,
)

data class AppSettings(
    val serverUrl: String,
    val uploadEnabled: Boolean,
    val sessionCapMb: Int,
    val continuousIntervalSec: Int,
    val mapStyleUrl: String,
    val contributorId: String?,
)

data class ProbeSummary(
    val httpPingMs: Double? = null,
    val downMbps: Double? = null,
    val upMbps: Double? = null,
    val dataBytes: Long = 0,
    val probesJson: String = "[]",
    val reachabilityOk: Boolean? = null,
    val throughputAttempted: Boolean = false,
)

data class MeasurementOutcome(
    val observationId: String,
    val carrier: Carrier,
    val rat: Rat,
    val rsrpDbm: Int?,
    val dataBytes: Long,
    val uploaded: Boolean,
    val message: String? = null,
)
