package com.example.adhan.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "prayers")
data class PrayerEntity(
  @PrimaryKey val id: String,
  val name: String,
  val arabicLabel: String,
  val category: String,
  val adhanTime: String,
  val sortOrder: Int,
  val updatedAtMillis: Long,
)
