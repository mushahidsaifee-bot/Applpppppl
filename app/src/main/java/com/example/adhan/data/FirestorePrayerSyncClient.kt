package com.example.adhan.data

import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

object FirestorePrayerSyncClient {
  private const val PROJECT_ID = "gen-lang-client-0181456359"
  private const val DATABASE_ID = "ai-studio-masjideahlebait-99a00e77-1620-4546-881f-688f1db9a2f8"
  private const val ENDPOINT =
    "https://firestore.googleapis.com/v1/projects/$PROJECT_ID/databases/$DATABASE_ID/documents/prayers?pageSize=50"

  suspend fun fetchPrayers(): List<PrayerEntity>? =
    withContext(Dispatchers.IO) {
      var connection: HttpURLConnection? = null
      try {
        connection =
          (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("Accept", "application/json")
          }
        if (connection.responseCode !in 200..299) {
          return@withContext null
        }
        val body = connection.inputStream.bufferedReader().use { it.readText() }
        parseDocuments(body)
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
      val sortOrder = readInt(fields, "sortOrder", defaultValue = i + 1)

      result.add(
        PrayerEntity(
          id = id,
          name = name,
          arabicLabel = arabicLabel,
          category = category,
          adhanTime = adhan,
          sortOrder = sortOrder,
          updatedAtMillis = now,
        )
      )
    }
    return result.sortedBy { it.sortOrder }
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
