package com.example.adhan

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.adhan.data.PrayerScheduleRepository
import java.util.concurrent.TimeUnit

class PrayerSyncWorker(
  appContext: Context,
  workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

  override suspend fun doWork(): Result {
    val repository = PrayerScheduleRepository(applicationContext)
    val synced = repository.syncFromFirestoreAndSchedule()
    return if (synced) Result.success() else Result.retry()
  }

  companion object {
    private const val PERIODIC_WORK_NAME = "adhan_periodic_prayer_sync"
    private const val IMMEDIATE_WORK_NAME = "adhan_immediate_prayer_sync"

    fun enqueuePeriodicSync(context: Context) {
      val constraints =
        Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
      val request =
        PeriodicWorkRequestBuilder<PrayerSyncWorker>(15, TimeUnit.MINUTES)
          .setConstraints(constraints)
          .build()
      WorkManager.getInstance(context)
        .enqueueUniquePeriodicWork(PERIODIC_WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun enqueueImmediateSync(context: Context) {
      val constraints =
        Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
      val request =
        OneTimeWorkRequestBuilder<PrayerSyncWorker>()
          .setConstraints(constraints)
          .build()
      WorkManager.getInstance(context)
        .enqueueUniqueWork(IMMEDIATE_WORK_NAME, ExistingWorkPolicy.REPLACE, request)
    }
  }
}
