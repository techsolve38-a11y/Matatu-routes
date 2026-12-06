package com.destinationalert.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.destinationalert.domain.engine.JourneyStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface DestinationDao {
    @Query("SELECT * FROM destinations WHERE is_saved = 1 ORDER BY name COLLATE NOCASE")
    fun observeSaved(): Flow<List<DestinationEntity>>

    @Query("SELECT * FROM destinations WHERE last_used_at IS NOT NULL ORDER BY last_used_at DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<DestinationEntity>>

    @Query("SELECT * FROM destinations WHERE id = :id")
    suspend fun get(id: Long): DestinationEntity?

    @Query("SELECT * FROM destinations WHERE place_id = :placeId LIMIT 1")
    suspend fun findByPlaceId(placeId: String): DestinationEntity?

    /** Matches coordinates to ~1 m (5 decimal places). */
    @Query(
        "SELECT * FROM destinations WHERE ROUND(latitude, 5) = ROUND(:lat, 5) AND ROUND(longitude, 5) = ROUND(:lon, 5) LIMIT 1",
    )
    suspend fun findByCoordinates(lat: Double, lon: Double): DestinationEntity?

    @Insert
    suspend fun insert(entity: DestinationEntity): Long

    @androidx.room.Update
    suspend fun update(entity: DestinationEntity)

    @Query("UPDATE destinations SET is_saved = :saved WHERE id = :id")
    suspend fun setSaved(id: Long, saved: Boolean)

    @Query("UPDATE destinations SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Query("DELETE FROM destinations WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM destinations")
    suspend fun deleteAll()
}

@Dao
interface JourneyDao {
    @Transaction
    @Query("SELECT * FROM journeys WHERE status IN ('PLANNED','ACTIVE','PAUSED','ARRIVED') ORDER BY created_at DESC LIMIT 1")
    fun observeActive(): Flow<JourneyWithDetails?>

    @Transaction
    @Query("SELECT * FROM journeys WHERE status IN ('PLANNED','ACTIVE','PAUSED','ARRIVED') ORDER BY created_at DESC LIMIT 1")
    suspend fun getActive(): JourneyWithDetails?

    @Transaction
    @Query("SELECT * FROM journeys WHERE id = :id")
    suspend fun get(id: Long): JourneyWithDetails?

    @Transaction
    @Query("SELECT * FROM journeys WHERE status IN ('COMPLETED','CANCELLED') ORDER BY created_at DESC")
    fun observeHistory(): Flow<List<JourneyWithDetails>>

    @Insert
    suspend fun insert(journey: JourneyEntity): Long

    @Insert
    suspend fun insertRules(rules: List<AlertRuleEntity>)

    @Transaction
    suspend fun insertWithRules(journey: JourneyEntity, rules: (Long) -> List<AlertRuleEntity>): Long {
        val id = insert(journey)
        insertRules(rules(id))
        return id
    }

    @Query("UPDATE journeys SET status = :status, started_at = COALESCE(started_at, :startedAt), ended_at = :endedAt WHERE id = :id")
    suspend fun updateStatus(id: Long, status: JourneyStatus, startedAt: Long?, endedAt: Long?)

    @Query("UPDATE journeys SET last_remaining_m = :remaining, last_fix_at = :lastFixAt, handled_levels = :handled WHERE id = :id")
    suspend fun updateProgress(id: Long, remaining: Double?, lastFixAt: Long?, handled: String)

    @Query("DELETE FROM journeys WHERE status IN ('COMPLETED','CANCELLED')")
    suspend fun deleteFinished()
}

@Dao
interface AlertEventDao {
    @Insert
    suspend fun insert(event: AlertEventEntity): Long

    @Query("UPDATE alert_events SET acknowledged_at = :at WHERE journey_id = :journeyId AND acknowledged_at IS NULL")
    suspend fun acknowledgeAll(journeyId: Long, at: Long)
}

@Dao
interface JourneyLocationDao {
    @Insert
    suspend fun insert(location: JourneyLocationEntity)

    @Query("SELECT MAX(recorded_at) FROM journey_locations WHERE journey_id = :journeyId")
    suspend fun lastRecordedAt(journeyId: Long): Long?

    @Query("SELECT * FROM journey_locations WHERE journey_id = :journeyId ORDER BY recorded_at")
    suspend fun forJourney(journeyId: Long): List<JourneyLocationEntity>

    @Query("DELETE FROM journey_locations WHERE recorded_at < :cutoff")
    suspend fun deleteOlderThan(cutoff: Long)

    @Query("DELETE FROM journey_locations WHERE journey_id IN (SELECT id FROM journeys WHERE status IN ('COMPLETED','CANCELLED'))")
    suspend fun deleteForFinishedJourneys()

    @Query("DELETE FROM journey_locations")
    suspend fun deleteAll()
}

@Dao
interface AudioProfileDao {
    @Query("SELECT * FROM audio_profiles")
    fun observeAll(): Flow<List<AudioProfileEntity>>

    @Upsert
    suspend fun upsert(profile: AudioProfileEntity)

    @Query("DELETE FROM audio_profiles")
    suspend fun deleteAll()
}

@Dao
interface AudioAssetDao {
    @Query("SELECT * FROM audio_assets ORDER BY added_at DESC")
    fun observeAll(): Flow<List<AudioAssetEntity>>

    @Query("SELECT * FROM audio_assets WHERE id = :id")
    suspend fun get(id: Long): AudioAssetEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(asset: AudioAssetEntity): Long

    @Query("DELETE FROM audio_assets WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM audio_assets")
    suspend fun deleteAll()
}
