package io.github.qi1021.signalmap.measurement

import io.github.qi1021.signalmap.data.ObservationEntity
import io.github.qi1021.signalmap.network.FlagsDto
import io.github.qi1021.signalmap.network.ObservationDto
import io.github.qi1021.signalmap.network.ProbeDto
import io.github.qi1021.signalmap.network.SignalDto
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import java.time.Instant

object ObservationMapper {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    fun toDto(entity: ObservationEntity): ObservationDto {
        val probes = runCatching {
            json.decodeFromString<List<ProbeDto>>(entity.probesJson)
        }.getOrDefault(emptyList())
        return ObservationDto(
            obsId = entity.id,
            capturedAt = Instant.ofEpochMilli(entity.capturedAt).toString(),
            h3R9 = entity.h3,
            accuracyM = entity.accuracyM,
            homeMccMnc = entity.carrierMccMnc.ifBlank { "00000" },
            carrier = entity.carrier,
            rat = entity.rat,
            band = entity.band,
            signal = SignalDto(
                rsrpDbm = entity.rsrpDbm,
                rsrqDb = entity.rsrqDb,
                sinrDb = entity.sinrDb,
                level = entity.signalLevel,
            ),
            probes = probes,
            dataUsedBytes = entity.dataUsedBytes,
            flags = FlagsDto(
                vpn = entity.vpn,
                moving = entity.moving,
                transition = entity.transition,
                lowAccuracy = (entity.accuracyM ?: 0f) > 50f,
                internetOk = entity.internetOk,
            ),
        )
    }
}
