package io.github.qi1021.signalmap.ui

import io.github.qi1021.signalmap.data.ObservationEntity

object LocalObservationFilter {
    fun matches(item: ObservationEntity, carrier: String, rat: String): Boolean {
        val carrierOk = carrier == "ALL" || item.carrier == carrier
        val ratOk = when (rat) {
            "ALL", "" -> true
            "NR_ALL", "5G" -> item.rat == "NR_NSA" || item.rat == "NR_SA"
            else -> item.rat == rat
        }
        return carrierOk && ratOk
    }
}
