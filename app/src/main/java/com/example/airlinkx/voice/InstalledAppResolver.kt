package com.example.airlinkx.voice

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings

data class InstalledAppEntry(
    val packageName: String,
    val label: String,
    val normalizedLabel: String
)

data class ResolvedAppLaunch(
    val packageName: String?,
    val displayLabel: String,
    val fallbackIntent: Intent? = null,
    val internalRoute: String? = null
)

/**
 * Queries launcher-capable installed apps dynamically using PackageManager
 * (respecting Android 11+ `<queries>` manifest declarations) and resolves
 * English, Modern Standard Arabic, and Egyptian dialect aliases + fuzzy names.
 */
class InstalledAppResolver(private val context: Context) {

    @Volatile
    private var cachedApps: List<InstalledAppEntry>? = null
    private var lastCacheMs: Long = 0L

    private val canonicalAliases: Map<String, Pair<String, List<String>>> = mapOf(
        // key -> (displayLabel, candidate package names)
        "youtube" to ("YouTube" to listOf("com.google.android.youtube", "com.vanced.android.youtube")),
        "whatsapp" to ("WhatsApp" to listOf("com.whatsapp", "com.whatsapp.w4b")),
        "telegram" to ("Telegram" to listOf("org.telegram.messenger", "org.thunderdog.challegram")),
        "instagram" to ("Instagram" to listOf("com.instagram.android")),
        "facebook" to ("Facebook" to listOf("com.facebook.katana", "com.facebook.lite")),
        "tiktok" to ("TikTok" to listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill")),
        "spotify" to ("Spotify" to listOf("com.spotify.music")),
        "maps" to ("Maps" to listOf("com.google.android.apps.maps")),
        "chrome" to ("Chrome" to listOf("com.android.chrome")),
        "browser" to ("Browser" to listOf("com.android.chrome", "com.huawei.browser", "org.mozilla.firefox")),
        "gmail" to ("Gmail" to listOf("com.google.android.gm")),
        "messages" to ("Messages" to listOf("com.google.android.apps.messaging", "com.android.mms")),
        "clock" to ("Clock" to listOf("com.google.android.deskclock", "com.android.deskclock")),
        "calculator" to ("Calculator" to listOf("com.google.android.calculator", "com.android.calculator2"))
    )

    private val phraseToCanonical: Map<String, String> = mapOf(
        "youtube" to "youtube",
        "يوتيوب" to "youtube",
        "اليوتيوب" to "youtube",
        "تيوب" to "youtube",
        "تيوبي" to "youtube",
        "whatsapp" to "whatsapp",
        "whats app" to "whatsapp",
        "واتس" to "whatsapp",
        "الواتس" to "whatsapp",
        "واتساب" to "whatsapp",
        "الواتساب" to "whatsapp",
        "واتس اب" to "whatsapp",
        "telegram" to "telegram",
        "تليجرام" to "telegram",
        "التليجرام" to "telegram",
        "تلجرام" to "telegram",
        "instagram" to "instagram",
        "insta" to "instagram",
        "انستا" to "instagram",
        "انستجرام" to "instagram",
        "الانستجرام" to "instagram",
        "انستقرام" to "instagram",
        "facebook" to "facebook",
        "فيسبوك" to "facebook",
        "الفيسبوك" to "facebook",
        "فيس" to "facebook",
        "الفيس" to "facebook",
        "tiktok" to "tiktok",
        "تيكتوك" to "tiktok",
        "تيك توك" to "tiktok",
        "spotify" to "spotify",
        "سبوتيفاي" to "spotify",
        "maps" to "maps",
        "خرائط" to "maps",
        "مابس" to "maps",
        "chrome" to "chrome",
        "كروم" to "chrome",
        "browser" to "browser",
        "المتصفح" to "browser",
        "متصفح" to "browser",
        "gmail" to "gmail",
        "جيميل" to "gmail",
        "messages" to "messages",
        "الرسايل" to "messages",
        "الرسائل" to "messages",
        "clock" to "clock",
        "الساعه" to "clock",
        "المنبه" to "clock",
        "calculator" to "calculator",
        "الحاسبه" to "calculator",
        "اله حاسبه" to "calculator",
        "settings" to "settings",
        "الاعدادات" to "settings",
        "اعدادات" to "settings",
        "الضبط" to "settings",
        "gallery" to "gallery",
        "photos" to "gallery",
        "المعرض" to "gallery",
        "الصور" to "gallery",
        "جاليري" to "gallery",
        "files" to "files",
        "الملفات" to "files",
        "studio" to "studio",
        "air control" to "air_control"
    )

    fun listLaunchableApps(forceRefresh: Boolean = false): List<InstalledAppEntry> {
        val now = System.currentTimeMillis()
        val existing = cachedApps
        if (!forceRefresh && existing != null && (now - lastCacheMs) < 60_000L) {
            return existing
        }
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
        }.getOrDefault(emptyList())

        val entries = resolved.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            if (pkg == context.packageName) return@mapNotNull null
            val label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(pkg)
            InstalledAppEntry(
                packageName = pkg,
                label = label,
                normalizedLabel = LinoTextNormalizer.normalize(label)
            )
        }.distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }

        cachedApps = entries
        lastCacheMs = now
        return entries
    }

    fun resolveApp(queryRaw: String): ResolvedAppLaunch? {
        val cleaned = sanitizeAppQuery(queryRaw)
        if (cleaned.isBlank()) return null

        val canonical = phraseToCanonical[cleaned]
            ?: phraseToCanonical.entries.firstOrNull { (k, _) ->
                cleaned == k || cleaned.contains(k)
            }?.value

        when (canonical ?: cleaned) {
            "files", "studio", "air_control" -> {
                val route = canonical ?: cleaned
                return ResolvedAppLaunch(packageName = null, displayLabel = route, internalRoute = route)
            }
            "settings" -> {
                return ResolvedAppLaunch(
                    packageName = null,
                    displayLabel = "Settings",
                    fallbackIntent = Intent(Settings.ACTION_SETTINGS)
                )
            }
            "gallery" -> {
                return ResolvedAppLaunch(
                    packageName = null,
                    displayLabel = "Gallery",
                    fallbackIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_GALLERY)
                )
            }
        }

        val installed = listLaunchableApps()

        // 1. If query looks like a package name directly
        if (cleaned.contains('.')) {
            installed.firstOrNull { it.packageName.equals(cleaned, ignoreCase = true) }?.let {
                return ResolvedAppLaunch(it.packageName, it.label)
            }
            if (context.packageManager.getLaunchIntentForPackage(cleaned) != null) {
                return ResolvedAppLaunch(cleaned, cleaned)
            }
        }

        // 2. Canonical package candidates
        val key = canonical ?: cleaned
        canonicalAliases[key]?.let { (label, pkgs) ->
            for (pkg in pkgs) {
                if (installed.any { it.packageName == pkg } || context.packageManager.getLaunchIntentForPackage(pkg) != null) {
                    return ResolvedAppLaunch(pkg, label)
                }
            }
            // Fallback for YouTube / Browser via View Intent if dedicated APK isn't installed
            if (key == "youtube") {
                return ResolvedAppLaunch(
                    packageName = null,
                    displayLabel = "YouTube",
                    fallbackIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://m.youtube.com"))
                )
            }
            if (key == "browser") {
                return ResolvedAppLaunch(
                    packageName = null,
                    displayLabel = "Browser",
                    fallbackIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://"))
                )
            }
        }

        // 3. Exact or substring match against installed app labels
        val searchTerms = listOfNotNull(cleaned, key).distinct()
        for (term in searchTerms) {
            installed.firstOrNull { it.normalizedLabel == term }?.let {
                return ResolvedAppLaunch(it.packageName, it.label)
            }
        }
        for (term in searchTerms) {
            if (term.length >= 3) {
                installed.firstOrNull {
                    it.normalizedLabel.contains(term) || term.contains(it.normalizedLabel)
                }?.let {
                    return ResolvedAppLaunch(it.packageName, it.label)
                }
            }
        }

        // 4. Fuzzy Levenshtein distance match against installed apps (handles speech-to-text typos)
        val fuzzyBest = installed.mapNotNull { entry ->
            if (entry.normalizedLabel.isBlank()) return@mapNotNull null
            val dist = LinoTextNormalizer.levenshteinDistance(cleaned, entry.normalizedLabel)
            val maxAllowed = if (entry.normalizedLabel.length >= 6) 2 else 1
            if (dist <= maxAllowed) entry to dist else null
        }.minByOrNull { it.second }?.first

        if (fuzzyBest != null) {
            return ResolvedAppLaunch(fuzzyBest.packageName, fuzzyBest.label)
        }

        // 5. Phonetic Arabic -> Latin consonant skeleton match against installed app labels
        //    Enables opening arbitrary English-named apps spoken in Arabic (e.g. "ديسكورد" -> Discord, "زوم" -> Zoom)
        val arabicSkeleton = transliterateArabicToLatinSkeleton(cleaned)
        if (arabicSkeleton.length >= 2) {
            val phoneticBest = installed.mapNotNull { entry ->
                val labelSkeleton = extractLatinConsonantSkeleton(entry.normalizedLabel)
                if (labelSkeleton.length < 2) return@mapNotNull null
                if (labelSkeleton == arabicSkeleton || labelSkeleton.contains(arabicSkeleton) || arabicSkeleton.contains(labelSkeleton)) {
                    entry to 0
                } else {
                    val dist = LinoTextNormalizer.levenshteinDistance(arabicSkeleton, labelSkeleton)
                    val maxAllowed = if (labelSkeleton.length >= 5) 2 else 1
                    if (dist <= maxAllowed) entry to dist else null
                }
            }.minByOrNull { it.second }?.first

            if (phoneticBest != null) {
                return ResolvedAppLaunch(phoneticBest.packageName, phoneticBest.label)
            }
        }

        // Fallback if known canonical target wasn't installed locally
        if (canonical != null) {
            return ResolvedAppLaunch(
                packageName = canonicalAliases[canonical]?.second?.firstOrNull(),
                displayLabel = canonicalAliases[canonical]?.first ?: canonical
            )
        }

        return null
    }

    fun transliterateArabicToLatinSkeleton(text: String): String {
        val clean = text.removePrefix("ال")
        val sb = StringBuilder()
        clean.forEachIndexed { idx, ch ->
            val mapped = when (ch) {
                'ب' -> 'b'
                'ت', 'ط', 'ث' -> 't'
                'ج' -> 'g'
                'ح', 'ه' -> 'h'
                'خ', 'ك', 'ق' -> 'k'
                'د', 'ض' -> 'd'
                'ذ', 'ز', 'ظ' -> 'z'
                'ر' -> 'r'
                'س', 'ص' -> 's'
                'ف' -> 'f'
                'ل' -> 'l'
                'م' -> 'm'
                'ن' -> 'n'
                'و' -> if (idx == 0) 'w' else null
                'ي' -> if (idx == 0) 'y' else null
                'ش' -> 's'
                in 'a'..'z' -> ch
                else -> null
            }
            if (mapped != null) {
                val c = mapped
                if (c !in setOf('a', 'e', 'i', 'o', 'u')) {
                    if (sb.isEmpty() || sb.last() != c) sb.append(c)
                }
            }
        }
        return sb.toString()
    }

    private fun extractLatinConsonantSkeleton(normalizedLatin: String): String {
        val sb = StringBuilder()
        for (ch in normalizedLatin.lowercase()) {
            val c = when (ch) {
                'p' -> 'b'
                'v' -> 'f'
                'c', 'q' -> 'k'
                'j' -> 'g'
                in 'a'..'z' -> ch
                else -> continue
            }
            if (c !in setOf('a', 'e', 'i', 'o', 'u')) {
                if (sb.isEmpty() || sb.last() != c) sb.append(c)
            }
        }
        return sb.toString()
    }

    fun sanitizeAppQuery(raw: String): String {
        var normalized = LinoTextNormalizer.normalize(raw)
        if (normalized.isBlank()) return ""
        val stripPrefixes = listOf(
            "open ", "launch ", "start ", "go to ", "switch to ", "take me to ",
            "افتح ", "شغل ", "وديني ل", "وديني على ", "وديني ", "روح ل", "ادخل علي ", "ادخل على ",
            "برنامج ", "تطبيق "
        )
        var changed = true
        while (changed) {
            changed = false
            for (prefix in stripPrefixes) {
                if (normalized.startsWith(prefix)) {
                    normalized = normalized.removePrefix(prefix).trim()
                    changed = true
                }
            }
        }
        // Handle Egyptian/Arabic "لليوتيوب" / "للفيس" -> remove leading "لل" or "ل" when longer than 3 chars
        if (normalized.startsWith("لل") && normalized.length > 4) {
            normalized = "ال" + normalized.removePrefix("لل")
        } else if (normalized.startsWith("ل") && normalized.length > 4 && !phraseToCanonical.containsKey(normalized)) {
            val withoutLam = normalized.removePrefix("ل")
            if (phraseToCanonical.containsKey(withoutLam) || phraseToCanonical.containsKey("ال$withoutLam")) {
                normalized = withoutLam
            }
        }
        return normalized.trim()
    }
}
