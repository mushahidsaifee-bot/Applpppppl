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
  val jamaatsJson: String = "[]",
  val sortOrder: Int,
  val updatedAtMillis: Long,
)

@Entity(tableName = "leadership")
data class LeadershipEntity(
  @PrimaryKey val id: String,
  val roleTitle: String,
  val name: String,
  val age: String,
  val duty: String,
  val service: String,
  val bio: String,
  val photoUrl: String,
  val sortOrder: Int,
  val updatedAtMillis: Long,
)

@Entity(tableName = "site_settings")
data class SiteSettingsEntity(
  @PrimaryKey val id: String = "main",
  val address: String,
  val whatsappNumber: String,
  val email: String,
  val googleMapsUrl: String,
  val facebookUrl: String,
  val instagramUrl: String,
  val youtubeUrl: String,
  val updatedAtMillis: Long,
)
