package io.github.qi1021.signalmap.ui

import io.github.qi1021.signalmap.data.ObservationEntity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalObservationFilterTest {
    private val cbnLte = ObservationEntity(
        id = "one",
        capturedAt = 1L,
        h3 = "8928308280fffff",
        latitude = 35.0,
        longitude = 104.0,
        accuracyM = 10f,
        carrierMccMnc = "46015",
        carrier = "CBN",
        simSlot = 0,
        rat = "LTE",
        band = "B3",
        rsrpDbm = -96,
        rsrqDb = -13.0,
        sinrDb = 9.0,
        signalLevel = 4,
        probesJson = "[]",
        dataUsedBytes = 0,
        sessionId = "session",
    )

    @Test
    fun carrierAndRatFiltersApplyToLocalPoints() {
        assertTrue(LocalObservationFilter.matches(cbnLte, "ALL", "ALL"))
        assertTrue(LocalObservationFilter.matches(cbnLte, "CBN", "LTE"))
        assertFalse(LocalObservationFilter.matches(cbnLte, "CMCC", "LTE"))
        assertFalse(LocalObservationFilter.matches(cbnLte, "CBN", "NR_ALL"))
        assertFalse(LocalObservationFilter.matches(cbnLte, "CBN", "NR_NSA"))
    }
}
