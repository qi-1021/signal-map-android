package io.github.qi1021.signalmap.measurement

import io.github.qi1021.signalmap.model.ProbeSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalQualityTest {
    @Test
    fun noInternetIsZero() {
        val score = LocalQuality.score(
            rsrpDbm = -80,
            rat = "NR_SA",
            summary = ProbeSummary(reachabilityOk = false, throughputAttempted = true),
        )
        assertEquals(0.0, score ?: -1.0, 0.001)
    }

    @Test
    fun reachabilityOnlyHasNoSpeedScore() {
        val score = LocalQuality.score(
            rsrpDbm = -80,
            rat = "NR_SA",
            summary = ProbeSummary(reachabilityOk = true, throughputAttempted = false),
        )
        assertNull(score)
    }

    @Test
    fun throughputProducesScore() {
        val score = LocalQuality.score(
            rsrpDbm = -90,
            rat = "NR_SA",
            summary = ProbeSummary(
                reachabilityOk = true,
                throughputAttempted = true,
                downMbps = 40.0,
                upMbps = 8.0,
                httpPingMs = 35.0,
            ),
        )
        assertTrue((score ?: 0.0) > 0.0)
    }
}
