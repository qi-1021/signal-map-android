package io.github.qi1021.signalmap.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "observations")
data class ObservationEntity(
    @PrimaryKey val id: String,
    val capturedAt: Long,
    val h3: String,
    val latitude: Double,
    val longitude: Double,
    val accuracyM: Float?,
    val carrierMccMnc: String,
    val carrier: String,
    val simSlot: Int = 0,
    val rat: String,
    val band: String?,
    val rsrpDbm: Int?,
    val rsrqDb: Double?,
    val sinrDb: Double?,
    val signalLevel: Int?,
    val probesJson: String,
    val dataUsedBytes: Long,
    val sessionId: String,
    val vpn: Boolean = false,
    val moving: Boolean = false,
    val transition: Boolean = false,
    val internetOk: Boolean? = null,
    val throughputAttempted: Boolean? = null,
    val localScore: Double? = null,
    @ColumnInfo(defaultValue = "0") val uploaded: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
)

@Dao
interface ObservationDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(observation: ObservationEntity)

    @Query("select * from observations order by capturedAt desc limit :limit")
    fun recent(limit: Int = 200): Flow<List<ObservationEntity>>

    @Query("select * from observations where uploaded = 0 order by capturedAt asc limit :limit")
    suspend fun pending(limit: Int = 200): List<ObservationEntity>

    @Query("update observations set uploaded = 1 where id in (:ids)")
    suspend fun markUploaded(ids: List<String>)

    @Query("select count(*) from observations")
    fun count(): Flow<Int>
}

@Database(entities = [ObservationEntity::class], version = 2, exportSchema = true)
abstract class SignalMapDatabase : RoomDatabase() {
    abstract fun observations(): ObservationDao
}
