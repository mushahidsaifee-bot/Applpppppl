package com.example.adhan.data

import android.content.Context
import com.example.adhan.AdhanAlarmScheduler
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray

class PrayerScheduleRepository(context: Context) {
  private val appContext = context.applicationContext
  private val prayerDao = MasjidLocalDatabase.getInstance(appContext).prayerDao()

  suspend fun syncFromFirestoreAndSchedule(nowMillis: Long = System.currentTimeMillis()): Boolean =
    syncMutex.withLock {
      val remotePrayers = FirestorePrayerSyncClient.fetchPrayers()
      if (!remotePrayers.isNullOrEmpty()) {
        prayerDao.replaceAll(remotePrayers)
        AdhanAlarmScheduler.scheduleAllUpcoming(appContext, remotePrayers, nowMillis)
        return@withLock true
      }

      val cached = prayerDao.getAllPrayers()
      if (cached.isNotEmpty()) {
        AdhanAlarmScheduler.scheduleAllUpcoming(appContext, cached, nowMillis)
      }
      false
    }

  suspend fun saveFromWebViewJsonAndSchedule(
    jsonArrayString: String,
    nowMillis: Long = System.currentTimeMillis(),
  ) =
    syncMutex.withLock {
      val parsed = parseWebViewJson(jsonArrayString)
      if (parsed.isEmpty()) return@withLock
      prayerDao.replaceAll(parsed)
      AdhanAlarmScheduler.scheduleAllUpcoming(appContext, parsed, nowMillis)
    }

  suspend fun rescheduleFromOfflineCache(nowMillis: Long = System.currentTimeMillis()) =
    syncMutex.withLock {
      val cached = prayerDao.getAllPrayers()
      if (cached.isNotEmpty()) {
        AdhanAlarmScheduler.scheduleAllUpcoming(appContext, cached, nowMillis)
      }
    }

  private fun parseWebViewJson(jsonArrayString: String): List<PrayerEntity> {
    val arr = runCatching { JSONArray(jsonArrayString) }.getOrNull() ?: return emptyList()
    val now = System.currentTimeMillis()
    val result = ArrayList<PrayerEntity>(arr.length())
    for (i in 0 until arr.length()) {
      val obj = arr.optJSONObject(i) ?: continue
      val id = obj.optString("id", "").ifBlank { "prayer_$i" }
      val name = obj.optString("name", "").ifBlank { id }
      val category = obj.optString("category", "daily").ifBlank { "daily" }
      val adhan = obj.optString("adhan", "")
      val sortOrder = obj.optInt("sortOrder", i + 1)
      result.add(
        PrayerEntity(
          id = id,
          name = name,
          arabicLabel = obj.optString("arabicLabel", ""),
          category = category,
          adhanTime = adhan,
          sortOrder = sortOrder,
          updatedAtMillis = now,
        )
      )
    }
    return result.sortedBy { it.sortOrder }
  }

  companion object {
    private val syncMutex = Mutex()
  }
}
