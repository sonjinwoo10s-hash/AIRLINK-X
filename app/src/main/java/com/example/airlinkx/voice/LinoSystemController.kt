package com.example.airlinkx.voice

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import com.example.airlinkx.core.domain.LinoActionOutcome
import com.example.airlinkx.pointer.AirLinkAccessibilityService

/**
 * Executes documented Android system controls honestly without faking success or bypassing OS restrictions.
 */
class LinoSystemController(
    private val context: Context,
    val appResolver: InstalledAppResolver = InstalledAppResolver(context)
) {

    @Suppress("DEPRECATION")
    fun setWifiEnabled(
        enable: Boolean,
        apiLevel: Int = Build.VERSION.SDK_INT
    ): LinoActionOutcome {
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        if (apiLevel >= Build.VERSION_CODES.Q) {
            // Android 10+ (API 29) forbids third-party apps from toggling Wi-Fi directly.
            // Open the official Android Wi-Fi Settings Panel (or Wi-Fi settings fallback).
            val panelOpened = launchIntentSafe(Intent(Settings.Panel.ACTION_WIFI)) ||
                launchIntentSafe(Intent(Settings.ACTION_WIFI_SETTINGS))
            return if (panelOpened) {
                LinoActionOutcome(
                    succeeded = false,
                    osConfirmed = false,
                    requiresSystemSettingsFallback = true,
                    userMessageEn = "Android 10+ restricts apps from toggling Wi-Fi silently. Opened system Wi-Fi panel for your confirmation.",
                    userMessageAr = "يمنع أندرويد ١٠+ التطبيقات من تغيير الواي فاي مباشرة. تم فتح لوحة الواي فاي الرسمية لتأكيدك."
                )
            } else {
                LinoActionOutcome(
                    succeeded = false,
                    osConfirmed = false,
                    userMessageEn = "Android 10+ restricts direct Wi-Fi toggling, and no system Wi-Fi Settings panel handler was found.",
                    userMessageAr = "يمنع أندرويد ١٠+ تعديل الواي فاي مباشرة، ولم يتم العثور على شاشة إعدادات الواي فاي."
                )
            }
        }

        if (wifiManager == null) {
            return LinoActionOutcome(
                succeeded = false,
                osConfirmed = false,
                userMessageEn = "Wi-Fi service is unavailable on this device.",
                userMessageAr = "خدمة الواي فاي غير متوفرة على هذا الجهاز."
            )
        }

        val apiAccepted = runCatching { wifiManager.setWifiEnabled(enable) }.getOrDefault(false)
        val alreadyOrChanged = runCatching { wifiManager.isWifiEnabled == enable }.getOrDefault(false)
        return if (apiAccepted || alreadyOrChanged) {
            LinoActionOutcome(
                succeeded = true,
                osConfirmed = true,
                userMessageEn = if (enable) "Wi-Fi enabled." else "Wi-Fi disabled.",
                userMessageAr = if (enable) "تم تشغيل الواي فاي." else "تم إيقاف الواي فاي."
            )
        } else {
            val panelOpened = launchIntentSafe(Intent(Settings.ACTION_WIFI_SETTINGS))
            LinoActionOutcome(
                succeeded = false,
                osConfirmed = false,
                requiresSystemSettingsFallback = panelOpened,
                userMessageEn = "System denied direct Wi-Fi change; opened Wi-Fi settings.",
                userMessageAr = "رفض النظام التعديل المباشر للواي فاي؛ تم فتح الإعدادات."
            )
        }
    }

    fun adjustVolume(up: Boolean): LinoActionOutcome {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return LinoActionOutcome(
                succeeded = false,
                osConfirmed = false,
                userMessageEn = "AudioManager unavailable.",
                userMessageAr = "خدمة الصوت غير متوفرة."
            )

        val before = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val dir = if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER

        val ok = runCatching {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI)
            true
        }.getOrDefault(false)

        if (!ok) {
            return LinoActionOutcome(
                succeeded = false,
                osConfirmed = false,
                userMessageEn = "OS rejected media volume change.",
                userMessageAr = "رفض النظام تعديل مستوى الصوت."
            )
        }

        val after = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        return when {
            up && before >= max -> LinoActionOutcome(
                succeeded = true,
                osConfirmed = true,
                userMessageEn = "Media volume is already at maximum ($after/$max).",
                userMessageAr = "مستوى الصوت عند الحد الأقصى بالفعل ($after/$max)."
            )
            !up && before <= 0 -> LinoActionOutcome(
                succeeded = true,
                osConfirmed = true,
                userMessageEn = "Media volume is already muted (0/$max).",
                userMessageAr = "مستوى الصوت عند الحد الأدنى بالفعل (0/$max)."
            )
            after != before -> LinoActionOutcome(
                succeeded = true,
                osConfirmed = true,
                userMessageEn = if (up) "Volume increased ($after/$max)." else "Volume decreased ($after/$max).",
                userMessageAr = if (up) "تم رفع الصوت ($after/$max)." else "تم خفض الصوت ($after/$max)."
            )
            else -> LinoActionOutcome(
                succeeded = false,
                osConfirmed = false,
                userMessageEn = "Volume adjustment sent, but OS level stayed at $after/$max.",
                userMessageAr = "تم إرسال طلب الصوت ولكن المستوى ظل عند $after/$max."
            )
        }
    }

    fun dispatchMediaKey(keyCode: Int, labelEn: String, labelAr: String): LinoActionOutcome {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return LinoActionOutcome(false, false, "AudioManager unavailable.", "خدمة الصوت غير متوفرة.")
        val sent = runCatching {
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            true
        }.getOrDefault(false)
        return if (sent) {
            LinoActionOutcome(
                succeeded = true,
                osConfirmed = true,
                userMessageEn = "$labelEn command dispatched to active media session.",
                userMessageAr = "تم إرسال أمر $labelAr لمشغل الوسائط النشط."
            )
        } else {
            LinoActionOutcome(false, false, "Failed to dispatch media command.", "تعذر إرسال أمر الوسائط.")
        }
    }

    fun openCamera(): LinoActionOutcome {
        val opened = launchIntentSafe(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)) ||
            launchIntentSafe(Intent(MediaStore.ACTION_IMAGE_CAPTURE))
        return if (opened) {
            LinoActionOutcome(true, true, "Camera opened.", "تم فتح الكاميرا.")
        } else {
            LinoActionOutcome(false, false, "No camera app available to handle launch intent.", "لا يوجد تطبيق كاميرا متاح لفتحه.")
        }
    }

    fun openAppTarget(target: String): LinoActionOutcome {
        val resolved = appResolver.resolveApp(target)
        val intent: Intent? = when {
            resolved?.packageName != null -> context.packageManager.getLaunchIntentForPackage(resolved.packageName)
                ?: resolved.fallbackIntent
            resolved?.fallbackIntent != null -> resolved.fallbackIntent
            target == "settings" -> Intent(Settings.ACTION_SETTINGS)
            target == "gallery" -> Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_GALLERY)
            target == "browser" -> Intent(Intent.ACTION_VIEW, Uri.parse("https://"))
            target == "youtube" -> context.packageManager.getLaunchIntentForPackage("com.google.android.youtube")
                ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://m.youtube.com"))
            else -> context.packageManager.getLaunchIntentForPackage(target)
        }

        val displayName = resolved?.displayLabel ?: target
        val launched = intent != null && launchIntentSafe(intent)
        return if (launched) {
            LinoActionOutcome(true, true, "Opened $displayName.", "تم فتح $displayName.")
        } else {
            LinoActionOutcome(
                succeeded = false,
                osConfirmed = false,
                userMessageEn = "Unable to find an installed app handler for \"$displayName\".",
                userMessageAr = "تعذر العثور على تطبيق مثبت لـ \"$displayName\"."
            )
        }
    }

    fun lockDevice(): LinoActionOutcome {
        val service = AirLinkAccessibilityService.instance
        if (service == null) {
            val openedSettings = launchIntentSafe(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            return LinoActionOutcome(
                succeeded = false,
                osConfirmed = false,
                requiresSystemSettingsFallback = openedSettings,
                userMessageEn = "Device lock requires enabling AirLink X Accessibility Service. Opened Accessibility settings.",
                userMessageAr = "يتطلب قفل الشاشة تفعيل خدمة إمكانية الوصول لـ AirLink X. تم فتح الإعدادات."
            )
        }
        val locked = service.lockDeviceIfSupported()
        return if (locked) {
            LinoActionOutcome(true, true, "Device screen locked.", "تم قفل الشاشة.")
        } else {
            LinoActionOutcome(
                succeeded = false,
                osConfirmed = false,
                userMessageEn = "Screen lock is only supported on Android 9+ via Accessibility Service.",
                userMessageAr = "قفل الشاشة عبر إمكانية الوصول مدعوم في أندرويد ٩ فأحدث فقط."
            )
        }
    }

    @SuppressLint("BatteryLife")
    fun openBatteryOptimizationSettings(): Boolean {
        val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        return launchIntentSafe(direct) ||
            launchIntentSafe(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }

    private fun launchIntentSafe(intent: Intent): Boolean {
        return runCatching {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent)
                true
            } else {
                false
            }
        }.getOrDefault(false)
    }
}
