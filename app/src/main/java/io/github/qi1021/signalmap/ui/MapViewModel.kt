package io.github.qi1021.signalmap.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.qi1021.signalmap.SignalMapApplication
import io.github.qi1021.signalmap.data.ObservationEntity
import io.github.qi1021.signalmap.model.LocationFix
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject

data class MapUiState(
    val carrier: String = "ALL",
    val rat: String = "ALL",
    val geoJson: String? = null,
    val localGeoJson: String? = null,
    val localCount: Int = 0,
    val localTotal: Int = 0,
    val loading: Boolean = false,
    val error: String? = null,
)

class MapViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as SignalMapApplication).container
    private val _state = MutableStateFlow(MapUiState())
    val state: StateFlow<MapUiState> = _state
    private var allLocal: List<ObservationEntity> = emptyList()
    private val _location = MutableStateFlow<LocationFix?>(null)
    val location: StateFlow<LocationFix?> = _location
    private val _locating = MutableStateFlow(false)
    val locating: StateFlow<Boolean> = _locating
    private val _locationError = MutableStateFlow<String?>(null)
    val locationError: StateFlow<String?> = _locationError

    init {
        refresh()
        viewModelScope.launch {
            container.database.observations().recent(500).collect { items ->
                allLocal = items
                rebuildLocal()
            }
        }
        if (container.location.hasPermission()) locate()
    }

    fun locate() {
        if (_locating.value) return
        viewModelScope.launch {
            _locationError.value = null
            val last = container.location.lastKnown()
            if (last != null) {
                _location.value = last
                _locating.value = false
            } else {
                _locating.value = true
            }
            val better = runCatching { container.location.highAccuracyLocation(8_000) }.getOrNull()
            if (better != null) _location.value = better
            if (_location.value == null) {
                _locationError.value = "没有拿到定位。请检查精确位置权限，并到开阔处重试"
            }
            _locating.value = false
        }
    }

    fun setCarrier(value: String) {
        _state.value = _state.value.copy(carrier = value)
        rebuildLocal()
        refresh()
    }

    fun setRat(value: String) {
        _state.value = _state.value.copy(rat = value)
        rebuildLocal()
        refresh()
    }

    private suspend fun friendlyError(t: Throwable): String {
        val message = t.message.orEmpty()
        val server = container.settings.snapshot().serverUrl
        return if (
            message.contains("failed to connect", ignoreCase = true) ||
            message.contains("timeout", ignoreCase = true) ||
            message.contains("Failed to connect", ignoreCase = true)
        ) {
            "无法连接服务端（$server）。请到设置里填写可访问的服务端地址。"
        } else {
            message.ifBlank { "地图加载失败" }
        }
    }

    fun refresh() {
        val current = _state.value
        viewModelScope.launch {
            _state.value = current.copy(loading = true, error = null)
            runCatching {
                container.api.fetchCells(current.carrier, current.rat, 90)
            }.onSuccess {
                _state.value = _state.value.copy(geoJson = it, loading = false)
            }.onFailure {
                _state.value = _state.value.copy(loading = false, error = friendlyError(it))
            }
        }
    }
    private fun rebuildLocal() {
        val filtered = allLocal.filter {
            LocalObservationFilter.matches(it, _state.value.carrier, _state.value.rat)
        }
        _state.value = _state.value.copy(
            localGeoJson = observationsToGeoJson(filtered),
            localCount = filtered.size,
            localTotal = allLocal.size,
        )
    }

    private fun observationsToGeoJson(items: List<ObservationEntity>): String {
        val features = items.map { item ->
            buildJsonObject {
                put("type", JsonPrimitive("Feature"))
                put("geometry", buildJsonObject {
                    put("type", JsonPrimitive("Point"))
                    put("coordinates", buildJsonArray {
                        add(JsonPrimitive(item.longitude))
                        add(JsonPrimitive(item.latitude))
                    })
                })
                put("properties", buildJsonObject {
                    put("id", JsonPrimitive(item.id))
                    put("h3", JsonPrimitive(item.h3))
                    put("carrier", JsonPrimitive(item.carrier))
                    put("rat", JsonPrimitive(item.rat))
                    put("rsrp_dbm", JsonPrimitive(item.rsrpDbm ?: -120))
                    put("internet_ok", JsonPrimitive(item.internetOk))
                    put("local_score", JsonPrimitive(item.localScore))
                    put("color", JsonPrimitive(localColor(item)))
                    put("captured_at", JsonPrimitive(item.capturedAt))
                })
            }
        }
        return buildJsonObject {
            put("type", JsonPrimitive("FeatureCollection"))
            put("features", JsonArray(features))
        }.toString()
    }
    private fun localColor(item: ObservationEntity): String {
        if (item.internetOk == false) return "#b71c1c"
        val score = item.localScore ?: return "#9e9e9e"
        return when {
            score < 30 -> "#b71c1c"
            score < 50 -> "#ef6c00"
            score < 70 -> "#fbc02d"
            score < 85 -> "#7cb342"
            else -> "#2e7d32"
        }
    }
}
