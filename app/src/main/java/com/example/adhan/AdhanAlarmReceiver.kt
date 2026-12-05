package com.example.adhan

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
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

    Log.d(TAG, "Alarm received for $prayerName ($adhanTime)")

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

    val started =
      runCatching { ContextCompat.startForegroundService(context, serviceIntent) }
        .onFailure { err ->
          Log.e(TAG, "Failed to start AdhanPlaybackService from background", err)
          postFallbackAdhanNotification(context, prayerId, prayerName, adhanTime)
        }
        .isSuccess

    if (!started) {
      Log.w(TAG, "Used fallback notification for $prayerName")
    }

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

  private fun postFallbackAdhanNotification(
    context: Context,
    prayerId: String,
    prayerName: String,
    adhanTime: String,
  ) {
    AdhanPlaybackService.ensureNotificationChannel(context)
    val rawResId = AdhanAudioResolver.resolveRawResId(context, prayerId, prayerName)
    val soundUri = Uri.parse("android.resource://${context.packageName}/$rawResId")
    val contentIntent =
      PendingIntent.getActivity(
        context,
        103,
        Intent(context, MainActivity::class.java).apply {
          flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
    val notification =
      NotificationCompat.Builder(context, AdhanPlaybackService.CHANNEL_ID)
        .setSmallIcon(R.mipmap.ic_launcher)
        .setContentTitle(context.getString(R.string.adhan_notification_title, prayerName))
        .setContentText(
          if (adhanTime.isNotBlank()) context.getString(R.string.adhan_notification_body, adhanTime)
          else context.getString(R.string.app_name)
        )
        .setCategory(NotificationCompat.CATEGORY_ALARM)
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setSound(soundUri)
        .setAutoCancel(true)
        .setContentIntent(contentIntent)
        .build()

    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    manager.notify(AdhanPlaybackService.NOTIFICATION_ID + 1, notification)
  }

  companion object {
    private const val TAG = "AdhanAlarmReceiver"
    const val ACTION_PLAY_ADHAN = "com.example.adhan.ACTION_PLAY_ADHAN"
    const val EXTRA_PRAYER_ID = "extra_prayer_id"
    const val EXTRA_PRAYER_NAME = "extra_prayer_name"
    const val EXTRA_PRAYER_CATEGORY = "extra_prayer_category"
    const val EXTRA_ADHAN_TIME = "extra_adhan_time"
    const val EXTRA_TRIGGER_MILLIS = "extra_trigger_millis"
  }
}
