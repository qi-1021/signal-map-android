package io.github.qi1021.signalmap

import android.app.Application
import androidx.room.Room
import io.github.qi1021.signalmap.data.IdentityManager
import io.github.qi1021.signalmap.data.SettingsStore
import io.github.qi1021.signalmap.data.SignalMapDatabase
import io.github.qi1021.signalmap.geo.H3Grid
import io.github.qi1021.signalmap.location.LocationRepository
import io.github.qi1021.signalmap.measurement.MeasurementRepository
import io.github.qi1021.signalmap.network.SignalMapApi
import io.github.qi1021.signalmap.probe.ProbeEngine
import io.github.qi1021.signalmap.telephony.TelephonyRepository
import kotlinx.coroutines.flow.MutableStateFlow

class AppContainer(application: Application) {
    val settings = SettingsStore(application)
    val identity = IdentityManager()
    val api = SignalMapApi(settings, identity, SignalMapApi.defaultClient())
    val database: SignalMapDatabase = Room.databaseBuilder(
        application,
        SignalMapDatabase::class.java,
        "signal-map.db",
    ).fallbackToDestructiveMigration().build()
    val telephony = TelephonyRepository(application)
    val location = LocationRepository(application)
    val probe = ProbeEngine(application)
    val h3 = H3Grid()
    val measurement = MeasurementRepository(
        application,
        telephony,
        location,
        probe,
        h3,
        api,
        database,
        settings,
    )
    val measurementRunning = MutableStateFlow(false)
}

class SignalMapApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
