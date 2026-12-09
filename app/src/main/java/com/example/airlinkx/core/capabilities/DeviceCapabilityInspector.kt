package com.example.airlinkx.core.capabilities

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.MediaCodecList
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.content.ContextCompat
import com.example.airlinkx.core.domain.CapabilityItem
import com.example.airlinkx.core.domain.CapabilityLevel
import com.example.airlinkx.core.domain.DeviceCapabilitiesReport
import com.example.airlinkx.core.domain.FeatureHonestyStatus
import com.example.airlinkx.core.domain.FeatureStatusEntry
import java.net.NetworkInterface

class DeviceCapabilityInspector(private val context: Context) {

    fun inspect(): DeviceCapabilitiesReport {
        val pm = context.packageManager
        val harmonyInfo = readSystemProperty("ro.build.version.magic")
            ?: readSystemProperty("hw_sc.build.platform.version")
            ?: readSystemProperty("ro.huawei.build.display.id")

        var frontCamAvailable = false
        val resolutions = mutableListOf<String>()
        val fpsRanges = mutableListOf<String>()

        runCatching {
            val camManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            camManager?.cameraIdList?.forEach { id ->
                val chars = camManager.getCameraCharacteristics(id)
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                if (facing == CameraCharacteristics.LENS_FACING_FRONT) {
                    frontCamAvailable = true
                    val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                    map?.getOutputSizes(android.graphics.ImageFormat.YUV_420_888)
                        ?.take(4)
                        ?.forEach { size -> resolutions.add("${size.width}x${size.height}") }
                    chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
                        ?.forEach { range -> fpsRanges.add("${range.lower}-${range.upper}fps") }
                }
            }
        }

        val netInterfaces = runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList()?.mapNotNull { iface ->
                val addrs = iface.inetAddresses.toList().filter { !it.isLoopbackAddress }
                if (addrs.isNotEmpty()) "${iface.name}: ${addrs.first().hostAddress}" else null
            } ?: emptyList()
        }.getOrDefault(emptyList())

        val wifiDirect = pm.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)
        val wifiAware = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            pm.hasSystemFeature(PackageManager.FEATURE_WIFI_AWARE)
        val bluetooth = pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH)
        val ble = pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)

        val codecs = runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                .filter { it.isEncoder }
                .flatMap { it.supportedTypes.toList() }
                .filter { it.startsWith("video/") }
                .distinct()
                .take(8)
        }.getOrDefault(emptyList())

        val statFs = StatFs(context.filesDir.absolutePath)
        val availBytes = statFs.availableBytes
        val totalBytes = statFs.totalBytes

        val dm = DisplayMetrics()
        runCatching {
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bounds = wm.currentWindowMetrics.bounds
                dm.widthPixels = bounds.width()
                dm.heightPixels = bounds.height()
                dm.densityDpi = context.resources.configuration.densityDpi
            } else {
                @Suppress("DEPRECATION")
                wm.defaultDisplay.getMetrics(dm)
            }
        }

        val items = buildCapabilityItems(
            frontCamAvailable = frontCamAvailable,
            wifiDirect = wifiDirect,
            wifiAware = wifiAware,
            bluetooth = bluetooth,
            ble = ble,
            netInterfaces = netInterfaces
        )

        return DeviceCapabilitiesReport(
            deviceManufacturer = Build.MANUFACTURER,
            deviceModel = Build.MODEL,
            androidVersion = Build.VERSION.RELEASE ?: "Unknown",
            apiLevel = Build.VERSION.SDK_INT,
            harmonyOsInfo = harmonyInfo,
            frontCameraAvailable = frontCamAvailable,
            cameraResolutions = resolutions.distinct(),
            cameraFpsRanges = fpsRanges.distinct(),
            networkInterfaces = netInterfaces,
            wifiDirectSupported = wifiDirect,
            wifiAwareSupported = wifiAware,
            bluetoothSupported = bluetooth,
            bleSupported = ble,
            videoCodecs = codecs,
            availableStorageBytes = availBytes,
            totalStorageBytes = totalBytes,
            screenWidthPx = dm.widthPixels,
            screenHeightPx = dm.heightPixels,
            densityDpi = dm.densityDpi,
            items = items
        )
    }

    private fun buildCapabilityItems(
        frontCamAvailable: Boolean,
        wifiDirect: Boolean,
        wifiAware: Boolean,
        bluetooth: Boolean,
        ble: Boolean,
        netInterfaces: List<String>
    ): List<CapabilityItem> {
        val camGranted = hasPermission(Manifest.permission.CAMERA)
        val wifiPermGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            hasPermission(Manifest.permission.NEARBY_WIFI_DEVICES)
        } else {
            hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        val btGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            hasPermission(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            hasPermission(Manifest.permission.BLUETOOTH)
        }
        val accessEnabled = isAccessibilityServiceEnabled()

        return listOf(
            CapabilityItem(
                key = "front_camera",
                titleEn = "Front Camera (Air Vision)",
                titleAr = "الكاميرا الأمامية (الرؤية الهوائية)",
                level = when {
                    !frontCamAvailable -> CapabilityLevel.UNAVAILABLE
                    camGranted -> CapabilityLevel.SUPPORTED
                    else -> CapabilityLevel.PARTIALLY_SUPPORTED
                },
                detailEn = when {
                    !frontCamAvailable -> "No front-facing camera reported by CameraManager."
                    camGranted -> "Front camera hardware available and CAMERA permission granted."
                    else -> "Front camera detected; awaiting CAMERA runtime permission."
                },
                detailAr = when {
                    !frontCamAvailable -> "لا توجد كاميرا أمامية متاحة في النظام."
                    camGranted -> "الكاميرا الأمامية جاهزة وإذن الكاميرا ممنوح."
                    else -> "الكاميرا متوفرة؛ بانتظار منح إذن الكاميرا."
                }
            ),
            CapabilityItem(
                key = "lan_http",
                titleEn = "Local Wi-Fi / LAN & Browser Receiver",
                titleAr = "الشبكة المحلية ومستقبل المتصفح",
                level = if (netInterfaces.isNotEmpty()) CapabilityLevel.SUPPORTED else CapabilityLevel.PARTIALLY_SUPPORTED,
                detailEn = if (netInterfaces.isNotEmpty()) {
                    "Active network interface(s): ${netInterfaces.joinToString(", ")}"
                } else {
                    "No non-loopback LAN IP active right now. Connect to Wi-Fi or Hotspot."
                },
                detailAr = if (netInterfaces.isNotEmpty()) {
                    "واجهات الشبكة النشطة: ${netInterfaces.joinToString(", ")}"
                } else {
                    "لا يوجد اتصال Wi-Fi نشط حالياً. اتصل بشبكة أو نقطة اتصال."
                }
            ),
            CapabilityItem(
                key = "wifi_direct",
                titleEn = "Wi-Fi Direct (P2P)",
                titleAr = "Wi-Fi Direct المباشر",
                level = when {
                    !wifiDirect -> CapabilityLevel.UNAVAILABLE
                    wifiPermGranted -> CapabilityLevel.SUPPORTED
                    else -> CapabilityLevel.PARTIALLY_SUPPORTED
                },
                detailEn = when {
                    !wifiDirect -> "Hardware lacks android.hardware.wifi.direct; LAN/Browser Receiver fallback active."
                    wifiPermGranted -> "Wi-Fi Direct hardware & nearby Wi-Fi permission ready."
                    else -> "Hardware supported; grant Nearby Wi-Fi Devices permission to scan peers."
                },
                detailAr = when {
                    !wifiDirect -> "العتاد لا يدعم Wi-Fi Direct؛ يتوفر النقل عبر الشبكة المحلية والمتصفح."
                    wifiPermGranted -> "العتاد وإذن الأجهزة القريبة جاهزان."
                    else -> "العتاد مدعوم؛ امنح إذن أجهزة Wi-Fi القريبة للبحث."
                }
            ),
            CapabilityItem(
                key = "bluetooth",
                titleEn = "Bluetooth Discovery & Small Transfer",
                titleAr = "البلوتوث (الاكتشاف والنقل المحدود)",
                level = when {
                    !bluetooth -> CapabilityLevel.UNAVAILABLE
                    btGranted -> CapabilityLevel.PARTIALLY_SUPPORTED
                    else -> CapabilityLevel.PARTIALLY_SUPPORTED
                },
                detailEn = if (bluetooth) {
                    "Bluetooth ${if (ble) "+ BLE " else ""}present. Suitable for pairing metadata & small files (much slower than Wi-Fi)."
                } else {
                    "Bluetooth hardware unavailable."
                },
                detailAr = if (bluetooth) {
                    "البلوتوث متاح لنقل البيانات الوصفية والملفات الصغيرة فقط (أبطأ بكثير من Wi-Fi)."
                } else {
                    "عتاد البلوتوث غير متاح."
                }
            ),
            CapabilityItem(
                key = "media_projection",
                titleEn = "Air Screen (MediaProjection)",
                titleAr = "التقاط الشاشة (MediaProjection)",
                level = CapabilityLevel.PARTIALLY_SUPPORTED,
                detailEn = "Supported via Android system consent dialog per session; silent background screen capture is prohibited by Android.",
                detailAr = "مدعوم عبر موافقة النظام الصريحة لكل جلسة؛ يمنع أندرويد الالتقاط الصامت بالخلفية."
            ),
            CapabilityItem(
                key = "accessibility_external",
                titleEn = "System-Wide Air Scroll / Pointer",
                titleAr = "التمرير والمؤشر خارج التطبيق",
                level = if (accessEnabled) CapabilityLevel.PARTIALLY_SUPPORTED else CapabilityLevel.PARTIALLY_SUPPORTED,
                detailEn = if (accessEnabled) {
                    "Accessibility gesture service active for supported external apps. Protected windows (lockscreen/DRM) still block injection."
                } else {
                    "Works natively inside AirLink X. Optional Accessibility Service can be enabled in Settings for external gesture dispatch."
                },
                detailAr = if (accessEnabled) {
                    "خدمة إمكانية الوصول مفعّلة للتطبيقات المدعومة (تبقى الشاشات المحمية مقيدة من النظام)."
                } else {
                    "يعمل أصلياً داخل التطبيق. يمكنك تفعيل خدمة إمكانية الوصول اختيارياً للتمرير الخارجي."
                }
            ),
            CapabilityItem(
                key = "huawei_native",
                titleEn = "Huawei Proprietary Air Transfer Protocol",
                titleAr = "بروتوكول النقل الهوائي الاحتكاري لهواوي",
                level = CapabilityLevel.UNAVAILABLE,
                detailEn = "Huawei OS proprietary near-field air protocol is not exposed to third-party apps. AirLink X implements its own independent encrypted workflow.",
                detailAr = "بروتوكول هواوي الاحتكاري مغلق على نظام التشغيل؛ يقدّم AirLink X تجربة مشابهة عبر بروتوكوله المشفر المستقل."
            )
        )
    }

    fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun isAccessibilityServiceEnabled(): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabled.contains(context.packageName, ignoreCase = true)
    }

    private fun readSystemProperty(key: String): String? {
        return runCatching {
            val spClass = Class.forName("android.os.SystemProperties")
            val getMethod = spClass.getMethod("get", String::class.java)
            val value = getMethod.invoke(null, key) as? String
            value?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    fun buildHonestyMatrix(): List<FeatureStatusEntry> = listOf(
        FeatureStatusEntry(
            featureNameEn = "Gesture Classifier, Sequences, Cooldowns & Conflict Resolver",
            featureNameAr = "مصنف الإيماءات والتسلسلات والتهدئة وحل التعارضات",
            status = FeatureHonestyStatus.IMPLEMENTED_AND_TESTED,
            summaryEn = "Verified with unit tests covering 18 gesture types, Grabshot, Air Transfer sequence, EMA smoothing, and conflict suppression.",
            summaryAr = "مُختبر عبر اختبارات الوحدة لـ 18 إيماءة وتسلسل اللقطة والنقل ومنع التعارض."
        ),
        FeatureStatusEntry(
            featureNameEn = "CameraX + MediaPipe 21-Landmark Live Front Camera Tracking",
            featureNameAr = "تتبع نقاط اليد الحية بالكاميرا الأمامية (CameraX + MediaPipe)",
            status = FeatureHonestyStatus.IMPLEMENTED_PHYSICAL_DEVICE_TEST_REQUIRED,
            summaryEn = "Real CameraX ImageAnalysis + MediaPipe HandLandmarker pipeline implemented. Requires physical tablet/phone camera + hand_landmarker.task model.",
            summaryAr = "تم تنفيذ مسار CameraX و MediaPipe الحقيقي؛ يتطلب جهازاً فعلياً بكاميرا أمامية ونموذج التتبع."
        ),
        FeatureStatusEntry(
            featureNameEn = "Air Screen Capture & Foreground Screen Recording",
            featureNameAr = "التقاط الشاشة وتسجيلها عبر الخدمة الأمامية",
            status = FeatureHonestyStatus.IMPLEMENTED_WITH_PLATFORM_LIMITATIONS,
            summaryEn = "Uses Android MediaProjection with explicit user consent & foreground service notification. Silent capture is impossible on Android.",
            summaryAr = "يستخدم MediaProjection بموافقة المستخدم الصريحة وإشعار دائم؛ يمنع أندرويد الالتقاط الصامت."
        ),
        FeatureStatusEntry(
            featureNameEn = "Air Pointer & Air Scroll (In-App + Optional Accessibility)",
            featureNameAr = "المؤشر والتمرير الهوائي (داخلي + إمكانية الوصول)",
            status = FeatureHonestyStatus.IMPLEMENTED_WITH_PLATFORM_LIMITATIONS,
            summaryEn = "Full cursor, pinch-click, drag-drop, and scroll work natively inside AirLink X; external dispatch requires explicit AccessibilityService opt-in.",
            summaryAr = "يعمل بالكامل داخل التطبيق، ويتطلب تفعيل خدمة إمكانية الوصول اختيارياً للتطبيقات الخارجية."
        ),
        FeatureStatusEntry(
            featureNameEn = "Encrypted Chunked LAN Transfer, SHA-256 & Resume",
            featureNameAr = "النقل الشبكي المشفر المجزأ والتحقق بـ SHA-256 والاستئناف",
            status = FeatureHonestyStatus.IMPLEMENTED_AND_TESTED,
            summaryEn = "AES-256-GCM frames, 256 KB streaming chunks, SHA-256 verification, and offset recovery tested locally; two-device Wi-Fi test requires physical hardware.",
            summaryAr = "التشفير والتجزئة والتحقق والاستئناف مُختبرة؛ اختبار جهازين يتطلب اتصالاً فعلياً على الشبكة."
        ),
        FeatureStatusEntry(
            featureNameEn = "Universal Browser Receiver (Embedded HTTP Server)",
            featureNameAr = "مستقبل المتصفح الشامل (خادم HTTP مدمج)",
            status = FeatureHonestyStatus.IMPLEMENTED_PHYSICAL_DEVICE_TEST_REQUIRED,
            summaryEn = "Serves a live HTML5/JS receiver UI on LAN with token auth, approval, progress, and download; plus documented Node.js companion relay.",
            summaryAr = "يوفر واجهة استقبال ويب مباشرة على الشبكة المحلية مع مصادقة وموافقة وتنزيل، مع خادم Node.js مرافق."
        ),
        FeatureStatusEntry(
            featureNameEn = "Huawei Proprietary OS Air Transfer Interop",
            featureNameAr = "التوافق المباشر مع بروتوكول هواوي الاحتكاري",
            status = FeatureHonestyStatus.NOT_SUPPORTED_BY_AVAILABLE_PLATFORM,
            summaryEn = "Huawei's closed OS protocol is unavailable to third-party apps; AirLink X uses its own open encrypted protocol between AirLink X or browsers.",
            summaryAr = "بروتوكول هواوي المغلق غير متاح للتطبيقات؛ يستخدم AirLink X بروتوكوله المستقل المشفر."
        )
    )
}
