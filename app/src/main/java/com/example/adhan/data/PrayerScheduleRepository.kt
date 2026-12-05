package com.example.adhan.data

import android.content.Context
import com.example.adhan.AdhanAlarmScheduler
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

class PrayerScheduleRepository(context: Context) {
  private val appContext = context.applicationContext
  private val db = MasjidLocalDatabase.getInstance(appContext)
  private val prayerDao = db.prayerDao()
  private val leadershipDao = db.leadershipDao()
  private val siteSettingsDao = db.siteSettingsDao()

  suspend fun syncFromFirestoreAndSchedule(nowMillis: Long = System.currentTimeMillis()): Boolean =
    syncMutex.withLock {
      val snapshot = FirestorePrayerSyncClient.fetchAll()

      val prayers = snapshot.prayers
      val syncedAny = !prayers.isNullOrEmpty()
      if (!prayers.isNullOrEmpty()) {
        prayerDao.replaceAll(prayers)
        AdhanAlarmScheduler.scheduleAllUpcoming(appContext, prayers, nowMillis)
      } else {
        val cached = prayerDao.getAllPrayers()
        if (cached.isNotEmpty()) {
          AdhanAlarmScheduler.scheduleAllUpcoming(appContext, cached, nowMillis)
        }
      }

      val leadership = snapshot.leadership
      if (!leadership.isNullOrEmpty()) {
        leadershipDao.replaceAll(leadership)
      }

      val siteSettings = snapshot.siteSettings
      if (siteSettings != null) {
        siteSettingsDao.upsert(siteSettings)
      }

      syncedAny || !leadership.isNullOrEmpty() || siteSettings != null
    }

  suspend fun saveFromWebViewJsonAndSchedule(
    jsonArrayString: String,
    nowMillis: Long = System.currentTimeMillis(),
  ) =
    syncMutex.withLock {
      val parsed = parseWebViewPrayersJson(jsonArrayString)
      if (parsed.isEmpty()) return@withLock
      // Do not overwrite cached timings with initial "--:--" default placeholders
      val hasRealTiming =
        parsed.any {
          val t = it.adhanTime.trim()
          t.isNotEmpty() && !t.contains("--")
        }
      if (!hasRealTiming && prayerDao.getAllPrayers().isNotEmpty()) {
        return@withLock
      }
      prayerDao.replaceAll(parsed)
      AdhanAlarmScheduler.scheduleAllUpcoming(appContext, parsed, nowMillis)
    }

  suspend fun saveLeadershipFromWebViewJson(jsonArrayString: String) =
    syncMutex.withLock {
      val parsed = parseWebViewLeadershipJson(jsonArrayString)
      if (parsed.isEmpty()) return@withLock
      leadershipDao.replaceAll(parsed)
    }

  suspend fun saveSiteSettingsFromWebViewJson(jsonString: String) =
    syncMutex.withLock {
      val obj = runCatching { JSONObject(jsonString) }.getOrNull() ?: return@withLock
      val address = obj.optString("address", "").trim()
      val email = obj.optString("email", "").trim()
      val whatsapp = obj.optString("whatsappNumber", "").trim()
      // Avoid overwriting real saved settings with empty defaults if offline error occurred
      val existing = siteSettingsDao.getSiteSettings()
      if (existing != null && address.startsWith("[") && email.startsWith("[")) {
        return@withLock
      }
      siteSettingsDao.upsert(
        SiteSettingsEntity(
          id = "main",
          address = address,
          whatsappNumber = whatsapp,
          email = email,
          googleMapsUrl = obj.optString("googleMapsUrl", "").trim(),
          facebookUrl = obj.optString("facebookUrl", "").trim(),
          instagramUrl = obj.optString("instagramUrl", "").trim(),
          youtubeUrl = obj.optString("youtubeUrl", "").trim(),
          updatedAtMillis = System.currentTimeMillis(),
        )
      )
    }

  suspend fun rescheduleFromOfflineCache(nowMillis: Long = System.currentTimeMillis()) =
    syncMutex.withLock {
      val cached = prayerDao.getAllPrayers()
      if (cached.isNotEmpty()) {
        AdhanAlarmScheduler.scheduleAllUpcoming(appContext, cached, nowMillis)
      }
    }

  fun getCachedPrayersJsonBlocking(): String = runBlocking {
    val list = prayerDao.getAllPrayers()
    val arr = JSONArray()
    list.forEach { p ->
      val jamaatsArr = runCatching { JSONArray(p.jamaatsJson) }.getOrElse { JSONArray() }
      arr.put(
        JSONObject().apply {
          put("id", p.id)
          put("name", p.name)
          put("arabicLabel", p.arabicLabel)
          put("category", p.category)
          put("adhan", p.adhanTime)
          put("jamaats", jamaatsArr)
          put("sortOrder", p.sortOrder)
        }
      )
    }
    arr.toString()
  }

  fun getCachedLeadershipJsonBlocking(): String = runBlocking {
    val list = leadershipDao.getAllLeadership()
    val arr = JSONArray()
    list.forEach { m ->
      arr.put(
        JSONObject().apply {
          put("id", m.id)
          put("roleTitle", m.roleTitle)
          put("name", m.name)
          put("age", m.age)
          put("duty", m.duty)
          put("service", m.service)
          put("bio", m.bio)
          put("photoUrl", m.photoUrl)
          put("sortOrder", m.sortOrder)
        }
      )
    }
    arr.toString()
  }

  fun getCachedSiteSettingsJsonBlocking(): String = runBlocking {
    val s = siteSettingsDao.getSiteSettings() ?: return@runBlocking ""
    JSONObject()
      .apply {
        put("address", s.address)
        put("whatsappNumber", s.whatsappNumber)
        put("email", s.email)
        put("googleMapsUrl", s.googleMapsUrl)
        put("facebookUrl", s.facebookUrl)
        put("instagramUrl", s.instagramUrl)
        put("youtubeUrl", s.youtubeUrl)
      }
      .toString()
  }

  private fun parseWebViewPrayersJson(jsonArrayString: String): List<PrayerEntity> {
    val arr = runCatching { JSONArray(jsonArrayString) }.getOrNull() ?: return emptyList()
    val now = System.currentTimeMillis()
    val result = ArrayList<PrayerEntity>(arr.length())
    for (i in 0 until arr.length()) {
      val obj = arr.optJSONObject(i) ?: continue
      val id = obj.optString("id", "").ifBlank { "prayer_$i" }
      val name = obj.optString("name", "").ifBlank { id }
      val category = obj.optString("category", "daily").ifBlank { "daily" }
      val adhan = obj.optString("adhan", "")
      val jamaatsArr = obj.optJSONArray("jamaats") ?: JSONArray()
      val sortOrder = obj.optInt("sortOrder", i + 1)
      result.add(
        PrayerEntity(
          id = id,
          name = name,
          arabicLabel = obj.optString("arabicLabel", ""),
          category = category,
          adhanTime = adhan,
          jamaatsJson = jamaatsArr.toString(),
          sortOrder = sortOrder,
          updatedAtMillis = now,
        )
      )
    }
    return result.sortedBy { it.sortOrder }
  }

  private fun parseWebViewLeadershipJson(jsonArrayString: String): List<LeadershipEntity> {
    val arr = runCatching { JSONArray(jsonArrayString) }.getOrNull() ?: return emptyList()
    val now = System.currentTimeMillis()
    val result = ArrayList<LeadershipEntity>(arr.length())
    for (i in 0 until arr.length()) {
      val obj = arr.optJSONObject(i) ?: continue
      val id = obj.optString("id", "").ifBlank { "leader_$i" }
      result.add(
        LeadershipEntity(
          id = id,
          roleTitle = obj.optString("roleTitle", ""),
          name = obj.optString("name", ""),
          age = obj.optString("age", ""),
          duty = obj.optString("duty", ""),
          service = obj.optString("service", ""),
          bio = obj.optString("bio", ""),
          photoUrl = obj.optString("photoUrl", ""),
          sortOrder = obj.optInt("sortOrder", i + 1),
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
