package io.github.qi1021.signalmap.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.qi1021.signalmap.SignalMapApplication
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class MapUiState(
    val carrier: String = "ALL",
    val rat: String = "ALL",
    val geoJson: String? = null,
    val loading: Boolean = false,
    val error: String? = null,
)

class MapViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as SignalMapApplication).container
    private val _state = MutableStateFlow(MapUiState())
    val state: StateFlow<MapUiState> = _state

    init {
        refresh()
    }

    fun setCarrier(value: String) {
        _state.value = _state.value.copy(carrier = value)
        refresh()
    }

    fun setRat(value: String) {
        _state.value = _state.value.copy(rat = value)
        refresh()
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
                _state.value = _state.value.copy(loading = false, error = it.message)
            }
        }
    }
}
