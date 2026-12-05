package io.github.qi1021.signalmap.measurement

import io.github.qi1021.signalmap.model.ProbeSummary
import kotlin.math.log10
import kotlin.math.round

object LocalQuality {
    fun score(rsrpDbm: Int?, rat: String, summary: ProbeSummary): Double? {
        if (summary.reachabilityOk == false) return 0.0
        if (!summary.throughputAttempted) return null
        if (summary.downMbps == null) return null

        var weighted = 0.0
        var weights = 0.0
        summary.downMbps?.let {
            weighted += clamp(log10(1 + it) / log10(101.0)) * 0.30
            weights += 0.30
        }
        summary.upMbps?.let {
            weighted += clamp(log10(1 + it) / log10(31.0)) * 0.15
            weights += 0.15
        }
        summary.httpPingMs?.let {
            weighted += clamp((250 - it) / 220) * 0.20
            weights += 0.20
        }
        rsrpDbm?.let { rsrp ->
            val span = if (rat.startsWith("NR")) 60.0 else 50.0
            weighted += clamp((rsrp + 140) / span) * 0.10
            weights += 0.10
        }
        if (weights == 0.0) return null
        return round(weighted / weights * 1000) / 10
    }

    private fun clamp(v: Double): Double = v.coerceIn(0.0, 1.0)
}
