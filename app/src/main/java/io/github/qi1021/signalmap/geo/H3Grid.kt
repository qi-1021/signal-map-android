package io.github.qi1021.signalmap.geo

import com.uber.h3core.H3Core

class H3Grid {
    private val h3 = H3Core.newSystemInstance()

    fun cell9(latitude: Double, longitude: Double): String =
        h3.latLngToCellAddress(latitude, longitude, 9)
}
