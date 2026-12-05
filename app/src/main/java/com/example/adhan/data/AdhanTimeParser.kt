package com.example.adhan.data

import java.util.Calendar
import java.util.Locale

data class AdhanClockTime(val hour24: Int, val minute: Int)

object AdhanTimeParser {
  private val TIME_REGEX =
    Regex("^(\\d{1,2})\\s*:\\s*(\\d{2})(?:\\s*:\\s*\\d{2})?(?:\\s*(AM|PM))?$", RegexOption.IGNORE_CASE)

  fun parse(rawTime: String?): AdhanClockTime? {
    val normalized =
      rawTime
        ?.trim()
        ?.replace(".", "")
        ?.replace(Regex("\\s+"), " ")
        .orEmpty()
    if (normalized.isEmpty() || normalized.contains("--")) return null
    val match = TIME_REGEX.matchEntire(normalized) ?: return null

    var hours = match.groupValues[1].toIntOrNull() ?: return null
    val minutes = match.groupValues[2].toIntOrNull() ?: return null
    val meridiem = match.groupValues[3].uppercase(Locale.ROOT)

    if (meridiem == "PM" && hours < 12) hours += 12
    if (meridiem == "AM" && hours == 12) hours = 0

    if (hours !in 0..23 || minutes !in 0..59) return null
    return AdhanClockTime(hour24 = hours, minute = minutes)
  }

  fun nextTriggerMillis(
    prayer: PrayerEntity,
    nowMillis: Long = System.currentTimeMillis(),
  ): Long? {
    val category = prayer.category.trim().lowercase(Locale.ROOT)
    val isDaily = category.isEmpty() || category == "daily"
    val isJummah = category == "jummah" || category == "jumma"
    if (!isDaily && !isJummah) return null

    val clock = parse(prayer.adhanTime) ?: return null
    val cal = Calendar.getInstance().apply {
      timeInMillis = nowMillis
      set(Calendar.HOUR_OF_DAY, clock.hour24)
      set(Calendar.MINUTE, clock.minute)
      set(Calendar.SECOND, 0)
      set(Calendar.MILLISECOND, 0)
    }

    if (isJummah) {
      while (cal.get(Calendar.DAY_OF_WEEK) != Calendar.FRIDAY || cal.timeInMillis <= nowMillis) {
        cal.add(Calendar.DAY_OF_YEAR, 1)
      }
      return cal.timeInMillis
    }

    if (cal.timeInMillis <= nowMillis) {
      cal.add(Calendar.DAY_OF_YEAR, 1)
    }
    return cal.timeInMillis
  }
}
