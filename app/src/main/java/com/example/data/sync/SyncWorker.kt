package com.example.data.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.core.SyncBatchOutcome
import com.example.core.SyncManager
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/**
 * Worker persistente gestionado por Hilt + WorkManager para sincronizar la cola Outbox
 * en segundo plano cuando el dispositivo recupera conectividad o tras reiniciar el teléfono.
 */
@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val syncManager: SyncManager
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return when (syncManager.procesarCola()) {
            SyncBatchOutcome.SUCCESS -> Result.success()
            SyncBatchOutcome.RETRY -> Result.retry()
        }
    }
}
