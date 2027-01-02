# ClearScan R8 / ProGuard keep rules (Phase 11 release hardening)

# Preserve line numbers for local crash inspection (no cloud crash SDK)
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# OpenCV 4.13.0 Java/JNI bridge
-keep class org.opencv.** { *; }
-dontwarn org.opencv.**

# PdfBox-Android 2.0.27.0 (reflection, font metrics, resource loaders, BouncyCastle)
-keep class com.tom_roush.pdfbox.** { *; }
-keep class com.tom_roush.fontbox.** { *; }
-keep class com.tom_roush.harmony.** { *; }
-dontwarn com.tom_roush.pdfbox.**
-dontwarn com.tom_roush.fontbox.**
-dontwarn org.bouncycastle.**
-dontwarn java.awt.**
-dontwarn javax.imageio.**

# ZXing Core 3.5.4 (QR & barcode decoding)
-keep class com.google.zxing.** { *; }

# Room entities, DAOs, and generated database classes
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-dontwarn androidx.room.paging.**

# ClearScan core models serialized via JSONCodec
-keep class com.example.core.model.** { *; }
