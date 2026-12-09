# Keep rules for AIRLINK-X release R8 minification & resource shrinking

-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Manifest components & entry points
-keep public class com.example.airlinkx.AirLinkApplication
-keep public class com.example.MainActivity
-keep public class com.example.airlinkx.screen.AirScreenCaptureService
-keep public class com.example.airlinkx.transfer.AirTransferForegroundService
-keep public class com.example.airlinkx.voice.LinoVoiceService
-keep public class com.example.airlinkx.pointer.AirLinkAccessibilityService
-keep public class com.example.airlinkx.voice.LinoBootReceiver

# kotlinx.serialization (NavHost routes, JSON profiles, transfer handshakes, QR payloads)
-keepattributes *Annotation*,InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.example.airlinkx.**$$serializer { *; }
-keepclassmembers class com.example.airlinkx.** {
    *** Companion;
}
-keepclasseswithmembers class com.example.airlinkx.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Room Database
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**
-keepclassmembers class com.example.airlinkx.data.db.** { *; }

# MediaPipe Tasks Vision & JNI
-keep class com.google.mediapipe.** { *; }
-keepclassmembers class com.google.mediapipe.** {
    native <methods>;
    <fields>;
}
-dontwarn com.google.mediapipe.**

# CameraX & Lifecycle
-keep class androidx.camera.** { *; }
-keepclassmembers class * extends androidx.lifecycle.ViewModel {
    <init>(...);
}

# ZXing QR & OkHttp
-keep class com.google.zxing.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# DataStore
-keep class androidx.datastore.** { *; }

# Reflected Huawei/Honor OS inspection helper
-dontwarn android.os.SystemProperties
