package com.example

import com.example.adhan.data.AdhanTimeParser
import com.example.adhan.data.PrayerEntity
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AdhanTimeParserTest {

  @Test
  fun parseTimeFormatsCorrectly() {
    val fajr = AdhanTimeParser.parse("05:15 AM")
    assertNotNull(fajr)
    assertEquals(5, fajr!!.hour24)
    assertEquals(15, fajr.minute)

    val asr = AdhanTimeParser.parse("04:45 PM")
    assertNotNull(asr)
    assertEquals(16, asr!!.hour24)
    assertEquals(45, asr.minute)

    val isha24 = AdhanTimeParser.parse("20:10")
    assertNotNull(isha24)
    assertEquals(20, isha24!!.hour24)
    assertEquals(10, isha24.minute)

    assertNull(AdhanTimeParser.parse("--:--"))
    assertNull(AdhanTimeParser.parse(""))
  }

  @Test
  fun dailyAndJummahNextTriggerCalculation() {
    val thursdayMorning =
      Calendar.getInstance().apply {
        set(2026, Calendar.DECEMBER, 3, 10, 0, 0)
        set(Calendar.MILLISECOND, 0)
      }

    val dhuhr =
      PrayerEntity(
        id = "dhuhr",
        name = "Dhuhr",
        arabicLabel = "",
        category = "daily",
        adhanTime = "01:15 PM",
        sortOrder = 2,
        updatedAtMillis = 0L,
      )
    val dhuhrTrigger = AdhanTimeParser.nextTriggerMillis(dhuhr, thursdayMorning.timeInMillis)
    assertNotNull(dhuhrTrigger)
    val dhuhrCal = Calendar.getInstance().apply { timeInMillis = dhuhrTrigger!! }
    assertEquals(Calendar.THURSDAY, dhuhrCal.get(Calendar.DAY_OF_WEEK))
    assertEquals(13, dhuhrCal.get(Calendar.HOUR_OF_DAY))
    assertEquals(15, dhuhrCal.get(Calendar.MINUTE))

    val jummah =
      PrayerEntity(
        id = "jummah",
        name = "Jummah",
        arabicLabel = "",
        category = "jummah",
        adhanTime = "01:30 PM",
        sortOrder = 6,
        updatedAtMillis = 0L,
      )
    val jummahTrigger = AdhanTimeParser.nextTriggerMillis(jummah, thursdayMorning.timeInMillis)
    assertNotNull(jummahTrigger)
    val jummahCal = Calendar.getInstance().apply { timeInMillis = jummahTrigger!! }
    assertEquals(Calendar.FRIDAY, jummahCal.get(Calendar.DAY_OF_WEEK))
  }
}
