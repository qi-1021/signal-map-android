package io.github.qi1021.signalmap.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.qi1021.signalmap.SignalMapApplication
import io.github.qi1021.signalmap.data.ObservationEntity
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

class HistoryViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as SignalMapApplication).container
    val observations: StateFlow<List<ObservationEntity>> =
        container.database.observations().recent().stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            emptyList(),
        )
}
