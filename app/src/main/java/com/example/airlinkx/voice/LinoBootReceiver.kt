package com.example.airlinkx.voice

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.airlinkx.core.settings.PreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Handles opt-in LINO boot/package-replace recovery honestly:
 * Android 15+ (API 35+) prohibits starting foregroundServiceType="microphone" directly from BOOT_COMPLETED.
 * When resume-on-boot is opted-in and direct start is disallowed, posts an actionable notification
 * so one tap reactivates LINO safely.
 */
class LinoBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return

        val pendingResult = goAsync()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope.launch {
            try {
                val prefs = PreferencesRepository(context).preferencesFlow.first()
                if (!prefs.linoBackgroundEnabled || !prefs.linoResumeOnBoot || prefs.linoPaused) {
                    return@launch
                }
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    return@launch
                }

                // Android 15 (API 35+) restricts starting microphone FGS from BOOT_COMPLETED
                if (Build.VERSION.SDK_INT >= 35) {
                    postTapToResumeNotification(context)
                } else {
                    val startIntent = Intent(context, LinoVoiceService::class.java).apply {
                        this.action = LinoVoiceService.ACTION_START_LISTENING
                        putExtra(LinoVoiceService.EXTRA_WAKE_WORD, prefs.linoWakeWord)
                    }
                    runCatching {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            context.startForegroundService(startIntent)
                        } else {
                            context.startService(startIntent)
                        }
                    }.onFailure {
                        postTapToResumeNotification(context)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val EXTRA_RESUME_LINO = "com.example.airlinkx.EXTRA_RESUME_LINO"
    }

    private fun postTapToResumeNotification(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                LinoVoiceService.CHANNEL_ID,
                context.getString(R.string.channel_lino_voice),
                NotificationManager.IMPORTANCE_DEFAULT
            )
            nm.createNotificationChannel(ch)
        }
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            putExtra(EXTRA_RESUME_LINO, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val tapIntent = PendingIntent.getActivity(
            context, 91,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, LinoVoiceService.CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(context.getString(R.string.notification_lino_boot_title))
            .setContentText(context.getString(R.string.notification_lino_boot_body))
            .setContentIntent(tapIntent)
            .setAutoCancel(true)
            .build()
        nm.notify(LinoVoiceService.NOTIFICATION_ID + 1, notification)
    }
}
