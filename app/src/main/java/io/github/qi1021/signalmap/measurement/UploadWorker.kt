package io.github.qi1021.signalmap.measurement

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import io.github.qi1021.signalmap.SignalMapApplication

class UploadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? SignalMapApplication ?: return Result.failure()
        val container = app.container
        if (!container.settings.snapshot().uploadEnabled) return Result.success()
        val pending = container.database.observations().pending(200)
        if (pending.isEmpty()) return Result.success()
        return runCatching {
            val first = pending.first()
            container.api.ensureRegistered(first.carrierMccMnc, first.simSlot)
            container.api.upload(pending.map(ObservationMapper::toDto))
            container.database.observations().markUploaded(pending.map { it.id })
            Result.success()
        }.getOrElse {
            Result.retry()
        }
    }
}
