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
    private val container = (application as SignalMapApplication).container
    private val store = container.settings
    private val _deleteStatus = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    val deleteStatus: StateFlow<String?> = _deleteStatus
    val settings: StateFlow<AppSettings> = store.settings.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        AppSettings(
            serverUrl = io.github.qi1021.signalmap.data.SettingsStore.defaultServerUrl(),
            uploadEnabled = false,
            sessionCapMb = 100,
            continuousIntervalSec = 30,
            mapStyleUrl = "builtin://amap",
            contributorId = null,
        ),
    )

    fun setServerUrl(value: String) = viewModelScope.launch { store.setServerUrl(value) }
    fun setUploadEnabled(value: Boolean) = viewModelScope.launch { store.setUploadEnabled(value) }
    fun setSessionCap(value: Int) = viewModelScope.launch { store.setSessionCapMb(value) }
    fun setContinuousInterval(value: Int) = viewModelScope.launch { store.setContinuousIntervalSec(value) }
    fun setMapStyle(value: String) = viewModelScope.launch { store.setMapStyleUrl(value) }

    fun deleteContributor() {
        viewModelScope.launch {
            _deleteStatus.value = "正在删除…"
            runCatching { container.api.deleteContributor() }
                .onSuccess { _deleteStatus.value = "服务端贡献已删除" }
                .onFailure { _deleteStatus.value = it.message ?: "删除失败" }
        }
    }
}
