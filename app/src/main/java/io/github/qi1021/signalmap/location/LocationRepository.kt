package io.github.qi1021.signalmap.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import io.github.qi1021.signalmap.model.LocationFix
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import java.util.concurrent.atomic.AtomicReference

class LocationRepository(private val context: Context) {
    private val manager = context.getSystemService(LocationManager::class.java)

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun lastKnown(): LocationFix? {
        if (!hasPermission() || manager == null) return null
        return listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { provider -> runCatching { manager.getLastKnownLocation(provider) }.getOrNull() }
            .minByOrNull { if (it.hasAccuracy()) it.accuracy else Float.MAX_VALUE }
            ?.toFix()
    }

    @SuppressLint("MissingPermission")
    fun locationUpdates(intervalMs: Long = 1_000): Flow<LocationFix> = callbackFlow {
        if (!hasPermission() || manager == null) {
            close(IllegalStateException("缺少精确位置权限"))
            return@callbackFlow
        }
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) }
        if (providers.isEmpty()) {
            close(IllegalStateException("系统定位服务未开启"))
            return@callbackFlow
        }
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                trySend(location.toFix())
            }

            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
        }
        providers.forEach { provider ->
            manager.requestLocationUpdates(
                provider,
                intervalMs.coerceAtLeast(1_000L),
                0f,
                listener,
                Looper.getMainLooper(),
            )
        }
        awaitClose { manager.removeUpdates(listener) }
    }.flowOn(Dispatchers.Main.immediate)

    @SuppressLint("MissingPermission")
    suspend fun fastLocation(timeoutMs: Long = 6_000): LocationFix? {
        if (!hasPermission() || manager == null) return null
        val now = System.currentTimeMillis()
        val recent = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) }
            .mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }
            .filter { now - it.time < 120_000L && (!it.hasAccuracy() || it.accuracy <= 80f) }
            .minByOrNull { if (it.hasAccuracy()) it.accuracy else Float.MAX_VALUE }
        recent?.let { return it.toFix() }
        return currentLocation(timeoutMs)
    }

    @SuppressLint("MissingPermission")
    suspend fun currentLocation(timeoutMs: Long = 15_000): LocationFix? {
        if (!hasPermission() || manager == null) return null
        val provider = when {
            manager.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            else -> return null
        }
        val location = withTimeoutOrNull(timeoutMs) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                suspendCancellableCoroutine { cont ->
                    manager.getCurrentLocation(
                        provider,
                        null,
                        ContextCompat.getMainExecutor(context),
                    ) { loc -> if (cont.isActive) cont.resume(loc) }
                }
            } else {
                suspendCancellableCoroutine { cont ->
                    val listener = object : LocationListener {
                        override fun onLocationChanged(location: Location) {
                            if (cont.isActive) cont.resume(location)
                        }

                        override fun onProviderEnabled(provider: String) {}
                        override fun onProviderDisabled(provider: String) {}
                        @Deprecated("Deprecated in Java")
                        override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
                    }
                    manager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
                    cont.invokeOnCancellation {
                        manager.removeUpdates(listener)
                    }
                }
            }
        } ?: manager.getLastKnownLocation(provider)

        return location?.let {
            LocationFix(
                latitude = it.latitude,
                longitude = it.longitude,
                accuracyM = if (it.hasAccuracy()) it.accuracy else null,
                speedMps = if (it.hasSpeed()) it.speed else null,
                capturedAtMs = it.time,
            )
        }
    }
    @SuppressLint("MissingPermission")
    suspend fun highAccuracyLocation(timeoutMs: Long = 20_000): LocationFix? {
        if (!hasPermission() || manager == null) return null
        val provider = when {
            manager.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            else -> return null
        }
        val best = AtomicReference<Location?>(null)
        val result = withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                var done = false
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        if (done) return
                        val previous = best.get()
                        if (location.hasAccuracy() && (previous == null || location.accuracy < previous.accuracy)) {
                            best.set(location)
                        }
                        if (location.hasAccuracy() && location.accuracy <= 15f) {
                            done = true
                            manager.removeUpdates(this)
                            if (cont.isActive) cont.resume(location)
                        }
                    }

                    override fun onProviderEnabled(provider: String) {}
                    override fun onProviderDisabled(provider: String) {}
                    @Deprecated("Deprecated in Java")
                    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
                }
                manager.requestLocationUpdates(provider, 1_000L, 0f, listener, Looper.getMainLooper())
                cont.invokeOnCancellation {
                    done = true
                    manager.removeUpdates(listener)
                }
            }
        }
        val resolved = result ?: best.get() ?: manager.getLastKnownLocation(provider)
        return resolved?.let {
            LocationFix(
                latitude = it.latitude,
                longitude = it.longitude,
                accuracyM = if (it.hasAccuracy()) it.accuracy else null,
                speedMps = if (it.hasSpeed()) it.speed else null,
                capturedAtMs = it.time,
            )
        }
    }

    private fun Location.toFix(): LocationFix = LocationFix(
        latitude = latitude,
        longitude = longitude,
        accuracyM = if (hasAccuracy()) accuracy else null,
        speedMps = if (hasSpeed()) speed else null,
        capturedAtMs = time,
    )
}
