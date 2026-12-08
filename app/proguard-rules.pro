# SanFlix-Pro Release ProGuard / R8 Rules

# Keep Firestore data models (required for DocumentSnapshot.toObject & reflection)
-keep class com.example.data.model.** { *; }

# Keep Unity Ads SDK classes and listeners
-keep class com.unity3d.ads.** { *; }
-keep class com.unity3d.services.** { *; }
-dontwarn com.unity3d.**

# Keep Firebase Messaging Service
-keep class com.example.notifications.** { *; }

# Keep Media3 / ExoPlayer classes
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# Keep Google Identity / Credential Manager
-keep class com.google.android.libraries.identity.googleid.** { *; }
-dontwarn com.google.android.libraries.identity.googleid.**

# Preserve source line numbers for readable crash diagnostics
-keepattributes SourceFile,LineNumberTable
-keepattributes *Annotation*
