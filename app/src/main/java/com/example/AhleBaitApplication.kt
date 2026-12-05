package com.example

import android.app.Application
import com.example.adhan.AdhanPlaybackService
import com.example.adhan.PrayerSyncWorker
import com.example.adhan.data.PrayerScheduleRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AhleBaitApplication : Application() {
  private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  override fun onCreate() {
    super.onCreate()
    AdhanPlaybackService.ensureNotificationChannel(this)
    PrayerSyncWorker.enqueuePeriodicSync(this)
    PrayerSyncWorker.enqueueImmediateSync(this)
    appScope.launch {
      PrayerScheduleRepository(this@AhleBaitApplication).syncFromFirestoreAndSchedule()
    }
  }
}
