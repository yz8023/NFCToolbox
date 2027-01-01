# ===== kotlinx.serialization =====
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class cn.nfctoolbox.**$$serializer { *; }
-keepclassmembers class cn.nfctoolbox.** { *** Companion; }
-keepclasseswithmembers class cn.nfctoolbox.** { kotlinx.serialization.KSerializer serializer(...); }

# ===== BouncyCastle =====
-dontwarn org.bouncycastle.**

# ===== Room =====
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class *

# ===== ZXing =====
-keep class com.google.zxing.** { *; }
-dontwarn com.google.zxing.**

# ===== Compose (minimal keep for runtime reflection) =====
-dontwarn androidx.compose.**
-keep,allowobfuscation,allowshrinking class androidx.compose.ui.** { *; }

# ===== Miuix / Backdrop / Shapes / MaterialKolor =====
-dontwarn com.miuix.**
-dontwarn com.kyant.**
-dontwarn com.materialkolor.**

# ===== Coroutines =====
-keepclassmembernames class kotlinx.coroutines.** { volatile <fields>; }
-dontwarn kotlinx.coroutines.**

# ===== NFC =====
-keepclassmembers class * extends android.nfc.** { *; }

# ===== App entry points =====
-keep class cn.nfctoolbox.NfcToolboxApp { *; }
-keep class cn.nfctoolbox.presentation.MainActivity { *; }
-keep class cn.nfctoolbox.presentation.PortraitToggleCaptureActivity { *; }
