package com.example.adhan

import android.content.Context
import com.example.R
import java.util.Locale

object AdhanAudioResolver {
  fun resolveRawResId(context: Context, prayerId: String, prayerName: String): Int {
    val candidates =
      listOf(prayerId, prayerName)
        .map { it.trim().lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_") }
        .filter { it.isNotBlank() }
        .map { "adhan_$it" }
        .distinct()

    for (resName in candidates) {
      val id = context.resources.getIdentifier(resName, "raw", context.packageName)
      if (id != 0) return id
    }
    return R.raw.adhan_demo
  }
}
