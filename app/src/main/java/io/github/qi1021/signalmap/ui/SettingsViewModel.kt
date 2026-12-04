package io.github.qi1021.signalmap.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.qi1021.signalmap.SignalMapApplication
import io.github.qi1021.signalmap.model.AppSettings
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val store = (application as SignalMapApplication).container.settings
    val settings: StateFlow<AppSettings> = store.settings.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        AppSettings(
            serverUrl = "http://10.0.2.2:8080",
            uploadEnabled = false,
            sessionCapMb = 100,
            mapStyleUrl = "https://demotiles.maplibre.org/style.json",
            contributorId = null,
        ),
    )

    fun setServerUrl(value: String) = viewModelScope.launch { store.setServerUrl(value) }
    fun setUploadEnabled(value: Boolean) = viewModelScope.launch { store.setUploadEnabled(value) }
    fun setSessionCap(value: Int) = viewModelScope.launch { store.setSessionCapMb(value) }
    fun setMapStyle(value: String) = viewModelScope.launch { store.setMapStyleUrl(value) }
}
