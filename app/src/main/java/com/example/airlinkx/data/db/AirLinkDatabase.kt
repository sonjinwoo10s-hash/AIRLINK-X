package com.example.airlinkx.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.airlinkx.core.domain.AirActionType
import com.example.airlinkx.core.domain.GestureProfileBundle
import com.example.airlinkx.core.domain.GestureRuleConfig
import com.example.airlinkx.core.domain.GestureType
import com.example.airlinkx.core.domain.ProfileType

@Database(
    entities = [
        GestureProfileEntity::class,
        GestureRuleEntity::class,
        TransferRecordEntity::class,
        PairedDeviceEntity::class,
        ActionLogEntity::class,
        ScreenshotRecordEntity::class,
        VoiceCommandEntity::class,
        SmartRoutineEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class AirLinkDatabase : RoomDatabase() {
    abstract fun gestureProfileDao(): GestureProfileDao
    abstract fun transferRecordDao(): TransferRecordDao
    abstract fun pairedDeviceDao(): PairedDeviceDao
    abstract fun actionLogDao(): ActionLogDao
    abstract fun screenshotRecordDao(): ScreenshotRecordDao
    abstract fun voiceCommandDao(): VoiceCommandDao
    abstract fun smartRoutineDao(): SmartRoutineDao

    companion object {
        @Volatile
        private var INSTANCE: AirLinkDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `voice_commands` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `transcript` TEXT NOT NULL,
                        `normalizedCommand` TEXT NOT NULL,
                        `intent` TEXT NOT NULL,
                        `source` TEXT NOT NULL,
                        `languageCode` TEXT NOT NULL,
                        `confidence` REAL NOT NULL,
                        `succeeded` INTEGER NOT NULL,
                        `resultMessage` TEXT NOT NULL,
                        `timestampMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `smart_routines` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `triggerType` TEXT NOT NULL,
                        `triggerValue` TEXT NOT NULL,
                        `conditionType` TEXT NOT NULL,
                        `actionSequenceJson` TEXT NOT NULL,
                        `actionParameter` TEXT NOT NULL,
                        `requiresConfirmation` INTEGER NOT NULL,
                        `enabled` INTEGER NOT NULL,
                        `lastTriggeredMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): AirLinkDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AirLinkDatabase::class.java,
                    "airlinkx.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { INSTANCE = it }
            }
        }
    }
}

object DefaultProfileSeeds {
    fun allBuiltInProfiles(): List<GestureProfileBundle> = listOf(
        GestureProfileBundle(
            name = "HUAWEI GESTURE EXPERIENCE",
            type = ProfileType.HUAWEI_COMPATIBILITY,
            description = "Reproduces Grabshot (Palm→Fist), Air Scroll (Swipe Up/Down), Air Press (Push toward camera), and Air Transfer sequence using AirLink X protocols.",
            isBuiltIn = true,
            rules = listOf(
                GestureRuleConfig(gesture = GestureType.GRABSHOT_SEQUENCE, primaryAction = AirActionType.SCREEN_START_CAPTURE, cooldownMs = 1800L, sensitivity = 0.72f),
                GestureRuleConfig(gesture = GestureType.AIR_TRANSFER_SEQUENCE, primaryAction = AirActionType.TRANSFER_START, cooldownMs = 2200L, sensitivity = 0.75f, requiresConfirmation = true),
                GestureRuleConfig(gesture = GestureType.SWIPE_UP, primaryAction = AirActionType.NAV_SCROLL_DOWN, cooldownMs = 350L, sensitivity = 0.68f),
                GestureRuleConfig(gesture = GestureType.SWIPE_DOWN, primaryAction = AirActionType.NAV_SCROLL_UP, cooldownMs = 350L, sensitivity = 0.68f),
                GestureRuleConfig(gesture = GestureType.SWIPE_LEFT, primaryAction = AirActionType.NAV_NEXT_PAGE, cooldownMs = 700L, sensitivity = 0.70f),
                GestureRuleConfig(gesture = GestureType.SWIPE_RIGHT, primaryAction = AirActionType.NAV_PREVIOUS_PAGE, cooldownMs = 700L, sensitivity = 0.70f),
                GestureRuleConfig(gesture = GestureType.AIR_PRESS, primaryAction = AirActionType.MEDIA_TOGGLE_PLAY_PAUSE, cooldownMs = 1100L, sensitivity = 0.74f),
                GestureRuleConfig(gesture = GestureType.PINCH, primaryAction = AirActionType.POINTER_CLICK, holdAction = AirActionType.POINTER_DRAG_DROP, cooldownMs = 450L, sensitivity = 0.75f)
            )
        ),
        GestureProfileBundle(
            name = "Screenshot Control",
            type = ProfileType.SCREENSHOT_CONTROL,
            description = "Dedicated capture workflow: Grabshot capture, preview, save, share, and cancel.",
            isBuiltIn = true,
            rules = listOf(
                GestureRuleConfig(gesture = GestureType.GRABSHOT_SEQUENCE, primaryAction = AirActionType.SCREEN_START_CAPTURE, cooldownMs = 1500L),
                GestureRuleConfig(gesture = GestureType.TWO_FINGER, primaryAction = AirActionType.SCREEN_SAVE_LATEST, cooldownMs = 1200L),
                GestureRuleConfig(gesture = GestureType.THREE_FINGER, primaryAction = AirActionType.SCREEN_SHARE_LATEST, cooldownMs = 1400L),
                GestureRuleConfig(gesture = GestureType.SWIPE_LEFT, primaryAction = AirActionType.SCREEN_CANCEL_CAPTURE, cooldownMs = 900L),
                GestureRuleConfig(gesture = GestureType.AIR_PRESS, primaryAction = AirActionType.SCREEN_PREVIEW, cooldownMs = 1000L)
            )
        ),
        GestureProfileBundle(
            name = "File Transfer",
            type = ProfileType.FILE_TRANSFER,
            description = "Grab selected files, pick target device, start/pause/resume/cancel transfers.",
            isBuiltIn = true,
            rules = listOf(
                GestureRuleConfig(gesture = GestureType.GRAB, primaryAction = AirActionType.TRANSFER_GRAB_CONTENT, cooldownMs = 1000L),
                GestureRuleConfig(gesture = GestureType.AIR_TRANSFER_SEQUENCE, primaryAction = AirActionType.TRANSFER_START, cooldownMs = 2000L, requiresConfirmation = true),
                GestureRuleConfig(gesture = GestureType.CLOSED_FIST, primaryAction = AirActionType.TRANSFER_PAUSE, cooldownMs = 1000L),
                GestureRuleConfig(gesture = GestureType.OPEN_PALM, primaryAction = AirActionType.TRANSFER_RESUME, cooldownMs = 1000L),
                GestureRuleConfig(gesture = GestureType.SWIPE_LEFT, primaryAction = AirActionType.TRANSFER_CANCEL, cooldownMs = 1200L),
                GestureRuleConfig(gesture = GestureType.TWO_FINGER, primaryAction = AirActionType.TRANSFER_SELECT_RECEIVER, cooldownMs = 1000L)
            )
        ),
        GestureProfileBundle(
            name = "Media Control",
            type = ProfileType.MEDIA_CONTROL,
            description = "Hands-free tablet media deck: Play/Pause, Next/Previous track, and Volume.",
            isBuiltIn = true,
            rules = listOf(
                GestureRuleConfig(gesture = GestureType.AIR_PRESS, primaryAction = AirActionType.MEDIA_TOGGLE_PLAY_PAUSE, cooldownMs = 900L),
                GestureRuleConfig(gesture = GestureType.SWIPE_RIGHT, primaryAction = AirActionType.MEDIA_NEXT_TRACK, cooldownMs = 800L),
                GestureRuleConfig(gesture = GestureType.SWIPE_LEFT, primaryAction = AirActionType.MEDIA_PREVIOUS_TRACK, cooldownMs = 800L),
                GestureRuleConfig(gesture = GestureType.SWIPE_UP, primaryAction = AirActionType.MEDIA_VOLUME_UP, cooldownMs = 450L),
                GestureRuleConfig(gesture = GestureType.SWIPE_DOWN, primaryAction = AirActionType.MEDIA_VOLUME_DOWN, cooldownMs = 450L),
                GestureRuleConfig(gesture = GestureType.CLOSED_FIST, primaryAction = AirActionType.MEDIA_PAUSE, cooldownMs = 1000L)
            )
        ),
        GestureProfileBundle(
            name = "Presentation Control",
            type = ProfileType.PRESENTATION_CONTROL,
            description = "Slide deck navigation, pointer cursor, and quick highlight.",
            isBuiltIn = true,
            rules = listOf(
                GestureRuleConfig(gesture = GestureType.SWIPE_LEFT, primaryAction = AirActionType.NAV_NEXT_PAGE, cooldownMs = 700L),
                GestureRuleConfig(gesture = GestureType.SWIPE_RIGHT, primaryAction = AirActionType.NAV_PREVIOUS_PAGE, cooldownMs = 700L),
                GestureRuleConfig(gesture = GestureType.PINCH, primaryAction = AirActionType.POINTER_CLICK, cooldownMs = 500L),
                GestureRuleConfig(gesture = GestureType.THREE_FINGER, primaryAction = AirActionType.SCREEN_START_CAPTURE, cooldownMs = 1600L)
            )
        ),
        GestureProfileBundle(
            name = "Accessibility Control",
            type = ProfileType.ACCESSIBILITY_CONTROL,
            description = "High-tolerance dwell & scroll mappings with relaxed thresholds.",
            isBuiltIn = true,
            rules = listOf(
                GestureRuleConfig(gesture = GestureType.SWIPE_UP, primaryAction = AirActionType.NAV_SCROLL_DOWN, cooldownMs = 450L, sensitivity = 0.62f),
                GestureRuleConfig(gesture = GestureType.SWIPE_DOWN, primaryAction = AirActionType.NAV_SCROLL_UP, cooldownMs = 450L, sensitivity = 0.62f),
                GestureRuleConfig(gesture = GestureType.PINCH, primaryAction = AirActionType.POINTER_CLICK, holdAction = AirActionType.POINTER_LONG_PRESS, cooldownMs = 600L, sensitivity = 0.64f),
                GestureRuleConfig(gesture = GestureType.TWO_FINGER, primaryAction = AirActionType.NAV_BACK, cooldownMs = 1100L, sensitivity = 0.65f)
            )
        ),
        GestureProfileBundle(
            name = "Custom Profile",
            type = ProfileType.CUSTOM,
            description = "Blank customizable workspace profile for user-defined actions.",
            isBuiltIn = true,
            rules = listOf(
                GestureRuleConfig(gesture = GestureType.OPEN_PALM, primaryAction = AirActionType.NONE),
                GestureRuleConfig(gesture = GestureType.CLOSED_FIST, primaryAction = AirActionType.NONE),
                GestureRuleConfig(gesture = GestureType.PINCH, primaryAction = AirActionType.POINTER_CLICK),
                GestureRuleConfig(gesture = GestureType.GRABSHOT_SEQUENCE, primaryAction = AirActionType.SCREEN_START_CAPTURE)
            )
        )
    )
}
