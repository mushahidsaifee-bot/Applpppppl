package com.example.adhan

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.MainActivity
import com.example.adhan.data.AdhanTimeParser
import com.example.adhan.data.PrayerEntity
import java.util.Date

object AdhanAlarmScheduler {
  private const val TAG = "AdhanAlarmScheduler"
  private const val PREFS_NAME = "adhan_alarm_prefs"
  private const val KEY_SCHEDULED_IDS = "scheduled_prayer_ids"
  private val lock = Any()

  fun canScheduleExactAlarms(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
    val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    return alarmManager.canScheduleExactAlarms()
  }

  fun scheduleAllUpcoming(
    context: Context,
    prayers: List<PrayerEntity>,
    nowMillis: Long = System.currentTimeMillis(),
  ) {
    synchronized(lock) {
      val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
      val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      val previousIds = prefs.getStringSet(KEY_SCHEDULED_IDS, emptySet()).orEmpty()

      val newIds = HashSet<String>()
      val useExactAlarmClock = canScheduleExactAlarms(context)

      val showIntent =
        PendingIntent.getActivity(
          context,
          0,
          Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
          },
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

      for (prayer in prayers) {
        val triggerAtMillis = AdhanTimeParser.nextTriggerMillis(prayer, nowMillis) ?: continue
        val alarmIntent =
          buildAlarmPendingIntent(
            context = context,
            prayerId = prayer.id,
            prayerName = prayer.name,
            category = prayer.category,
            adhanTime = prayer.adhanTime,
            triggerMillis = triggerAtMillis,
            create = true,
          ) ?: continue

        if (useExactAlarmClock) {
          val clockInfo = AlarmManager.AlarmClockInfo(triggerAtMillis, showIntent)
          alarmManager.setAlarmClock(clockInfo, alarmIntent)
        } else {
          alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, alarmIntent)
        }
        newIds.add(prayer.id)
        Log.d(
          TAG,
          "Scheduled ${prayer.name} (${prayer.adhanTime}) exact=$useExactAlarmClock at ${Date(triggerAtMillis)}",
        )
      }

      // Cancel only stale IDs that are no longer in the active schedule
      previousIds
        .filter { it !in newIds }
        .forEach { staleId ->
          buildAlarmPendingIntent(context, staleId, "", "", "", 0L, create = false)?.let { pending ->
            alarmManager.cancel(pending)
            pending.cancel()
          }
        }

      prefs.edit().putStringSet(KEY_SCHEDULED_IDS, newIds).apply()
    }
  }

  private fun buildAlarmPendingIntent(
    context: Context,
    prayerId: String,
    prayerName: String,
    category: String,
    adhanTime: String,
    triggerMillis: Long,
    create: Boolean,
  ): PendingIntent? {
    val intent =
      Intent(context, AdhanAlarmReceiver::class.java).apply {
        action = AdhanAlarmReceiver.ACTION_PLAY_ADHAN
        putExtra(AdhanAlarmReceiver.EXTRA_PRAYER_ID, prayerId)
        putExtra(AdhanAlarmReceiver.EXTRA_PRAYER_NAME, prayerName)
        putExtra(AdhanAlarmReceiver.EXTRA_PRAYER_CATEGORY, category)
        putExtra(AdhanAlarmReceiver.EXTRA_ADHAN_TIME, adhanTime)
        putExtra(AdhanAlarmReceiver.EXTRA_TRIGGER_MILLIS, triggerMillis)
      }
    val flags =
      if (create) {
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
      } else {
        PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
      }
    return PendingIntent.getBroadcast(context, prayerId.hashCode(), intent, flags)
  }
}
