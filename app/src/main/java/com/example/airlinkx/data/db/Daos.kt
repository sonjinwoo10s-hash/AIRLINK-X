package com.example.airlinkx.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface GestureProfileDao {
    @Query("SELECT * FROM gesture_profiles ORDER BY id ASC")
    fun observeProfiles(): Flow<List<GestureProfileEntity>>

    @Query("SELECT * FROM gesture_profiles ORDER BY id ASC")
    suspend fun getAllProfiles(): List<GestureProfileEntity>

    @Query("SELECT * FROM gesture_profiles WHERE id = :id LIMIT 1")
    suspend fun getProfileById(id: Long): GestureProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProfile(profile: GestureProfileEntity): Long

    @Update
    suspend fun updateProfile(profile: GestureProfileEntity)

    @Query("DELETE FROM gesture_profiles WHERE id = :id AND isBuiltIn = 0")
    suspend fun deleteCustomProfile(id: Long)

    @Query("SELECT * FROM gesture_rules WHERE profileId = :profileId ORDER BY id ASC")
    fun observeRulesForProfile(profileId: Long): Flow<List<GestureRuleEntity>>

    @Query("SELECT * FROM gesture_rules WHERE profileId = :profileId ORDER BY id ASC")
    suspend fun getRulesForProfile(profileId: Long): List<GestureRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRule(rule: GestureRuleEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRules(rules: List<GestureRuleEntity>)

    @Update
    suspend fun updateRule(rule: GestureRuleEntity)

    @Query("DELETE FROM gesture_rules WHERE profileId = :profileId")
    suspend fun deleteRulesForProfile(profileId: Long)
}

@Dao
interface TransferRecordDao {
    @Query("SELECT * FROM transfer_records ORDER BY timestampMs DESC LIMIT 200")
    fun observeTransfers(): Flow<List<TransferRecordEntity>>

    @Query("SELECT * FROM transfer_records WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): TransferRecordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(record: TransferRecordEntity)

    @Query("DELETE FROM transfer_records WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM transfer_records")
    suspend fun clearAll()
}

@Dao
interface PairedDeviceDao {
    @Query("SELECT * FROM paired_devices ORDER BY lastConnectedMs DESC")
    fun observeDevices(): Flow<List<PairedDeviceEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(device: PairedDeviceEntity)

    @Query("UPDATE paired_devices SET isTrusted = :trusted WHERE id = :id")
    suspend fun setTrusted(id: String, trusted: Boolean)

    @Query("DELETE FROM paired_devices WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM paired_devices")
    suspend fun clearAll()
}

@Dao
interface ActionLogDao {
    @Query("SELECT * FROM action_logs ORDER BY timestampMs DESC LIMIT 200")
    fun observeLogs(): Flow<List<ActionLogEntity>>

    @Insert
    suspend fun insert(log: ActionLogEntity)

    @Query("DELETE FROM action_logs")
    suspend fun clearAll()
}

@Dao
interface ScreenshotRecordDao {
    @Query("SELECT * FROM screenshot_records ORDER BY timestampMs DESC LIMIT 200")
    fun observeScreenshots(): Flow<List<ScreenshotRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(record: ScreenshotRecordEntity): Long

    @Query("DELETE FROM screenshot_records WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM screenshot_records")
    suspend fun clearAll()
}

@Dao
interface VoiceCommandDao {
    @Query("SELECT * FROM voice_commands ORDER BY timestampMs DESC LIMIT 200")
    fun observeVoiceCommands(): Flow<List<VoiceCommandEntity>>

    @Insert
    suspend fun insert(entry: VoiceCommandEntity): Long

    @Query("DELETE FROM voice_commands")
    suspend fun clearAll()
}

@Dao
interface SmartRoutineDao {
    @Query("SELECT * FROM smart_routines ORDER BY id DESC")
    fun observeRoutines(): Flow<List<SmartRoutineEntity>>

    @Query("SELECT * FROM smart_routines ORDER BY id DESC")
    suspend fun getAllRoutines(): List<SmartRoutineEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(routine: SmartRoutineEntity): Long

    @Update
    suspend fun update(routine: SmartRoutineEntity)

    @Query("UPDATE smart_routines SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)

    @Query("UPDATE smart_routines SET lastTriggeredMs = :timestampMs WHERE id = :id")
    suspend fun updateLastTriggered(id: Long, timestampMs: Long)

    @Query("DELETE FROM smart_routines WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM smart_routines")
    suspend fun clearAll()
}
