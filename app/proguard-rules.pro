# PocketForge ProGuard rules
-dontobfuscate

# Kotlinx serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.pocketforge.app.**$$serializer { *; }
-keepclassmembers class com.pocketforge.app.** { *** Companion; }
-keepclasseswithmembers class com.pocketforge.app.** { kotlinx.serialization.KSerializer serializer(...); }

# JGit
-keep class org.eclipse.jgit.** { *; }
-dontwarn org.eclipse.jgit.**
-dontwarn org.slf4j.**
-dontwarn javax.security.**
-dontwarn org.ietf.jgss.**

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
