package io.github.qi1021.signalmap.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.qi1021.signalmap.SignalMapApplication
import io.github.qi1021.signalmap.measurement.MeasurementService
import io.github.qi1021.signalmap.model.MeasurementOutcome
import io.github.qi1021.signalmap.model.TelephonySnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MeasureViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as SignalMapApplication).container
    private val telemetryState = MutableStateFlow(TelephonySnapshot())
    val telemetry: StateFlow<TelephonySnapshot> = telemetryState
    val running: StateFlow<Boolean> = container.measurementRunning
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy
    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status
    private val _last = MutableStateFlow<MeasurementOutcome?>(null)
    val last: StateFlow<MeasurementOutcome?> = _last

    init {
        viewModelScope.launch {
            while (isActive) {
                telemetryState.value = withContext(Dispatchers.IO) { container.telephony.snapshot() }
                delay(2_000)
            }
        }
    }

    fun quickMeasure() {
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            _status.value = "正在定位与测速…"
            runCatching { container.measurement.measureOnce() }
                .onSuccess {
                    _last.value = it
                    _status.value = it.message
                }
                .onFailure {
                    _status.value = it.message ?: "测量失败"
                }
            _busy.value = false
        }
    }

    fun startContinuous() {
        MeasurementService.start(getApplication())
        _status.value = "持续测量已启动"
    }

    fun stopContinuous() {
        MeasurementService.stop(getApplication())
        _status.value = "正在停止持续测量"
    }
}
