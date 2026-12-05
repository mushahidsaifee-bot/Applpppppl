package com.example.adhan

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.example.adhan.data.PrayerScheduleRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AdhanAlarmReceiver : BroadcastReceiver() {

  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != ACTION_PLAY_ADHAN) return

    val prayerId = intent.getStringExtra(EXTRA_PRAYER_ID).orEmpty()
    val prayerName = intent.getStringExtra(EXTRA_PRAYER_NAME).orEmpty().ifBlank { "Prayer" }
    val adhanTime = intent.getStringExtra(EXTRA_ADHAN_TIME).orEmpty()
    val triggerMillis = intent.getLongExtra(EXTRA_TRIGGER_MILLIS, System.currentTimeMillis())

    val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    val wakeLock =
      pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AhleBait:AdhanAlarmReceiverLock").apply {
        setReferenceCounted(false)
        acquire(30_000L)
      }

    val serviceIntent =
      Intent(context, AdhanPlaybackService::class.java).apply {
        action = AdhanPlaybackService.ACTION_PLAY
        putExtra(AdhanPlaybackService.EXTRA_PRAYER_ID, prayerId)
        putExtra(AdhanPlaybackService.EXTRA_PRAYER_NAME, prayerName)
        putExtra(AdhanPlaybackService.EXTRA_ADHAN_TIME, adhanTime)
      }

    runCatching { ContextCompat.startForegroundService(context, serviceIntent) }

    // Arm the next day/Friday Adhan from offline Room persistence immediately
    val pendingResult = goAsync()
    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
      try {
        val nextReferenceMillis = maxOf(System.currentTimeMillis(), triggerMillis) + 61_000L
        PrayerScheduleRepository(context.applicationContext)
          .rescheduleFromOfflineCache(nowMillis = nextReferenceMillis)
      } finally {
        if (wakeLock.isHeld) {
          runCatching { wakeLock.release() }
        }
        pendingResult.finish()
      }
    }
  }

  companion object {
    const val ACTION_PLAY_ADHAN = "com.example.adhan.ACTION_PLAY_ADHAN"
    const val EXTRA_PRAYER_ID = "extra_prayer_id"
    const val EXTRA_PRAYER_NAME = "extra_prayer_name"
    const val EXTRA_PRAYER_CATEGORY = "extra_prayer_category"
    const val EXTRA_ADHAN_TIME = "extra_adhan_time"
    const val EXTRA_TRIGGER_MILLIS = "extra_trigger_millis"
  }
}
