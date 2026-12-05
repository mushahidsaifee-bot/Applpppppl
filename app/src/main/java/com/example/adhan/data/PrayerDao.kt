package com.example.adhan.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface PrayerDao {
  @Query("SELECT * FROM prayers ORDER BY sortOrder ASC")
  fun getAllPrayersFlow(): Flow<List<PrayerEntity>>

  @Query("SELECT * FROM prayers ORDER BY sortOrder ASC")
  suspend fun getAllPrayers(): List<PrayerEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(prayers: List<PrayerEntity>)

  @Query("DELETE FROM prayers")
  suspend fun clearAll()

  @Transaction
  suspend fun replaceAll(prayers: List<PrayerEntity>) {
    clearAll()
    if (prayers.isNotEmpty()) {
      insertAll(prayers)
    }
  }
}

@Dao
interface LeadershipDao {
  @Query("SELECT * FROM leadership ORDER BY sortOrder ASC")
  suspend fun getAllLeadership(): List<LeadershipEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(members: List<LeadershipEntity>)

  @Query("DELETE FROM leadership")
  suspend fun clearAll()

  @Transaction
  suspend fun replaceAll(members: List<LeadershipEntity>) {
    clearAll()
    if (members.isNotEmpty()) {
      insertAll(members)
    }
  }
}

@Dao
interface SiteSettingsDao {
  @Query("SELECT * FROM site_settings WHERE id = 'main' LIMIT 1")
  suspend fun getSiteSettings(): SiteSettingsEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(settings: SiteSettingsEntity)
}
