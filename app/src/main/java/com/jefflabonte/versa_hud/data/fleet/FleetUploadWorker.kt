package com.jefflabonte.versa_hud.data.fleet

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/** Requests a background upload of the telemetry queue. */
fun interface UploadScheduler {
    fun schedule(tripFinished: Boolean)
}

class WorkManagerUploadScheduler @Inject constructor(
    @param:ApplicationContext private val context: Context
) : UploadScheduler {
    override fun schedule(tripFinished: Boolean) {
        val request = OneTimeWorkRequestBuilder<FleetUploadWorker>()
            .setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
            .build()
        // Periodic requests must not pile up while offline. The final one is appended so
        // that the end of the trip is sent even if an upload is already running.
        val policy = if (tripFinished) {
            ExistingWorkPolicy.APPEND_OR_REPLACE
        } else {
            ExistingWorkPolicy.KEEP
        }
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, policy, request)
    }

    private companion object {
        const val WORK_NAME = "fleet_upload"
        const val BACKOFF_SECONDS = 30L
    }
}

class FleetUploadWorker(
    context: Context,
    parameters: WorkerParameters
) : CoroutineWorker(context, parameters) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun fleetUploader(): FleetUploader
    }

    override suspend fun doWork(): Result {
        val uploader = EntryPointAccessors
            .fromApplication(applicationContext, Dependencies::class.java)
            .fleetUploader()
        return if (uploader.upload()) Result.success() else Result.retry()
    }
}
