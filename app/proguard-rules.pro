# Keep kotlinx.serialization generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class cn.nfctoolbox.**$$serializer { *; }
-keepclassmembers class cn.nfctoolbox.** { *** Companion; }
-keepclasseswithmembers class cn.nfctoolbox.** { kotlinx.serialization.KSerializer serializer(...); }

# BouncyCastle
-dontwarn org.bouncycastle.**
