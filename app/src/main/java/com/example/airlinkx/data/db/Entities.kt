package com.example.airlinkx.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "gesture_profiles")
data class GestureProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: String,
    val description: String,
    val isBuiltIn: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "gesture_rules",
    foreignKeys = [
        ForeignKey(
            entity = GestureProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profileId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("profileId")]
)
data class GestureRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    val gesture: String,
    val primaryAction: String,
    val secondaryAction: String,
    val holdAction: String,
    val releaseAction: String,
    val doubleTriggerEnabled: Boolean,
    val cooldownMs: Long,
    val sensitivity: Float,
    val requiresConfirmation: Boolean,
    val enabled: Boolean,
    val customPackageName: String,
    val customCommand: String
)

@Entity(tableName = "transfer_records")
data class TransferRecordEntity(
    @PrimaryKey val id: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val bytesTransferred: Long,
    val sha256Expected: String,
    val sha256Verified: String,
    val status: String,
    val direction: String,
    val channel: String,
    val peerName: String,
    val peerAddress: String,
    val localUriOrPath: String,
    val errorMessage: String?,
    val timestampMs: Long
)

@Entity(tableName = "paired_devices")
data class PairedDeviceEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val hostAddress: String,
    val port: Int,
    val channel: String,
    val isTrusted: Boolean,
    val devicePlatform: String,
    val lastConnectedMs: Long
)

@Entity(tableName = "action_logs")
data class ActionLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val gesture: String,
    val action: String,
    val profileName: String,
    val detail: String,
    val succeeded: Boolean,
    val timestampMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "screenshot_records")
data class ScreenshotRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fileName: String,
    val filePath: String,
    val widthPx: Int,
    val heightPx: Int,
    val isVideoRecording: Boolean = false,
    val source: String = "MediaProjection",
    val timestampMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "voice_commands")
data class VoiceCommandEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val transcript: String,
    val normalizedCommand: String,
    val intent: String,
    val source: String = "VOICE",
    val languageCode: String = "en",
    val confidence: Float = 1.0f,
    val succeeded: Boolean = true,
    val resultMessage: String = "",
    val timestampMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "smart_routines")
data class SmartRoutineEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val triggerType: String,
    val triggerValue: String,
    val conditionType: String,
    val actionSequenceJson: String,
    val actionParameter: String,
    val requiresConfirmation: Boolean,
    val enabled: Boolean,
    val lastTriggeredMs: Long = 0L
)
