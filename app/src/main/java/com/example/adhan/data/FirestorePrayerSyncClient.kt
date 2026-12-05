package com.example.adhan.data

import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class MasjidRemoteSnapshot(
  val prayers: List<PrayerEntity>?,
  val leadership: List<LeadershipEntity>?,
  val siteSettings: SiteSettingsEntity?,
)

object FirestorePrayerSyncClient {
  private const val PROJECT_ID = "gen-lang-client-0181456359"
  private const val DATABASE_ID = "ai-studio-masjideahlebait-99a00e77-1620-4546-881f-688f1db9a2f8"
  private const val BASE_URL =
    "https://firestore.googleapis.com/v1/projects/$PROJECT_ID/databases/$DATABASE_ID/documents"

  suspend fun fetchAll(): MasjidRemoteSnapshot =
    withContext(Dispatchers.IO) {
      val prayers = fetchPrayers()
      val leadership = fetchLeadership()
      val settings = fetchSiteSettings()
      MasjidRemoteSnapshot(prayers = prayers, leadership = leadership, siteSettings = settings)
    }

  suspend fun fetchPrayers(): List<PrayerEntity>? =
    withContext(Dispatchers.IO) {
      val body = httpGet("$BASE_URL/prayers?pageSize=50") ?: return@withContext null
      runCatching { parseDocuments(body) }.getOrNull()
    }

  suspend fun fetchLeadership(): List<LeadershipEntity>? =
    withContext(Dispatchers.IO) {
      val body = httpGet("$BASE_URL/leadership?pageSize=20") ?: return@withContext null
      runCatching { parseLeadershipDocuments(body) }.getOrNull()
    }

  suspend fun fetchSiteSettings(): SiteSettingsEntity? =
    withContext(Dispatchers.IO) {
      val body = httpGet("$BASE_URL/siteSettings/main") ?: return@withContext null
      runCatching { parseSiteSettingsDocument(body) }.getOrNull()
    }

  private fun httpGet(endpoint: String): String? {
    var connection: HttpURLConnection? = null
    return try {
      connection =
        (URL(endpoint).openConnection() as HttpURLConnection).apply {
          requestMethod = "GET"
          connectTimeout = 8_000
          readTimeout = 8_000
          setRequestProperty("Accept", "application/json")
        }
      if (connection.responseCode !in 200..299) {
        null
      } else {
        connection.inputStream.bufferedReader().use { it.readText() }
      }
    } catch (_: Exception) {
      null
    } finally {
      connection?.disconnect()
    }
  }

  internal fun parseDocuments(jsonBody: String): List<PrayerEntity> {
    val root = JSONObject(jsonBody)
    val docs = root.optJSONArray("documents") ?: return emptyList()
    val now = System.currentTimeMillis()
    val result = ArrayList<PrayerEntity>(docs.length())

    for (i in 0 until docs.length()) {
      val doc = docs.optJSONObject(i) ?: continue
      val docName = doc.optString("name", "")
      val id = docName.substringAfterLast("/").ifBlank { "prayer_$i" }
      val fields = doc.optJSONObject("fields") ?: continue

      val name = readString(fields, "name").ifBlank { id.replaceFirstChar { it.uppercase() } }
      val arabicLabel = readString(fields, "arabicLabel")
      val category = readString(fields, "category").ifBlank { "daily" }
      val adhan = readString(fields, "adhan")
      val jamaatsJson = parseJamaatsArray(fields.optJSONObject("jamaats"))
      val sortOrder = readInt(fields, "sortOrder", defaultValue = i + 1)

      result.add(
        PrayerEntity(
          id = id,
          name = name,
          arabicLabel = arabicLabel,
          category = category,
          adhanTime = adhan,
          jamaatsJson = jamaatsJson,
          sortOrder = sortOrder,
          updatedAtMillis = now,
        )
      )
    }
    return result.sortedBy { it.sortOrder }
  }

  internal fun parseLeadershipDocuments(jsonBody: String): List<LeadershipEntity> {
    val root = JSONObject(jsonBody)
    val docs = root.optJSONArray("documents") ?: return emptyList()
    val now = System.currentTimeMillis()
    val result = ArrayList<LeadershipEntity>(docs.length())

    for (i in 0 until docs.length()) {
      val doc = docs.optJSONObject(i) ?: continue
      val docName = doc.optString("name", "")
      val id = docName.substringAfterLast("/").ifBlank { "leader_$i" }
      val fields = doc.optJSONObject("fields") ?: continue

      result.add(
        LeadershipEntity(
          id = id,
          roleTitle = readString(fields, "roleTitle"),
          name = readString(fields, "name"),
          age = readString(fields, "age"),
          duty = readString(fields, "duty"),
          service = readString(fields, "service"),
          bio = readString(fields, "bio"),
          photoUrl = readString(fields, "photoUrl"),
          sortOrder = readInt(fields, "sortOrder", defaultValue = i + 1),
          updatedAtMillis = now,
        )
      )
    }
    return result.sortedBy { it.sortOrder }
  }

  internal fun parseSiteSettingsDocument(jsonBody: String): SiteSettingsEntity? {
    val doc = JSONObject(jsonBody)
    val fields = doc.optJSONObject("fields") ?: return null
    return SiteSettingsEntity(
      id = "main",
      address = readString(fields, "address"),
      whatsappNumber = readString(fields, "whatsappNumber"),
      email = readString(fields, "email"),
      googleMapsUrl = readString(fields, "googleMapsUrl"),
      facebookUrl = readString(fields, "facebookUrl"),
      instagramUrl = readString(fields, "instagramUrl"),
      youtubeUrl = readString(fields, "youtubeUrl"),
      updatedAtMillis = System.currentTimeMillis(),
    )
  }

  private fun parseJamaatsArray(jamaatsField: JSONObject?): String {
    val values =
      jamaatsField?.optJSONObject("arrayValue")?.optJSONArray("values") ?: return "[]"
    val arr = JSONArray()
    for (i in 0 until values.length()) {
      val entryFields = values.optJSONObject(i)?.optJSONObject("mapValue")?.optJSONObject("fields")
        ?: continue
      arr.put(
        JSONObject().apply {
          put("label", readString(entryFields, "label").ifBlank { "Jamaat" })
          put("time", readString(entryFields, "time").ifBlank { "--:--" })
        }
      )
    }
    return arr.toString()
  }

  private fun readString(fields: JSONObject, key: String): String {
    val obj = fields.optJSONObject(key) ?: return ""
    return obj.optString("stringValue", "")
  }

  private fun readInt(fields: JSONObject, key: String, defaultValue: Int): Int {
    val obj = fields.optJSONObject(key) ?: return defaultValue
    if (obj.has("integerValue")) {
      return obj.optString("integerValue").toIntOrNull() ?: defaultValue
    }
    if (obj.has("doubleValue")) {
      return obj.optDouble("doubleValue", defaultValue.toDouble()).toInt()
    }
    return defaultValue
  }
}
