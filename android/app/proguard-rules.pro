# --- Kotlin Serialization: keep generated serializers for all @Serializable app classes ---
-keepattributes *Annotation*, InnerClasses, Signature, Exceptions
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers @kotlinx.serialization.Serializable class com.habitztrackz.app.** {
    *** Companion;
    *** INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.habitztrackz.app.**$$serializer { *; }
-keepclassmembers class com.habitztrackz.app.** {
    *** Companion;
}

# --- Room entities & backup DTOs (backup JSON field names must stay stable across releases) ---
-keep class com.habitztrackz.app.data.local.entity.** { *; }
-keep class com.habitztrackz.app.data.repository.BackupPayload { *; }

# --- Retrofit service interfaces (R8 full mode) ---
-keep,allowobfuscation interface com.habitztrackz.app.data.remote.SocialChallengeApi
-keep class com.habitztrackz.app.data.remote.** { *; }

# --- Update manifest models ---
-keep class com.habitztrackz.app.core.update.UpdateManifest { *; }
-keep class com.habitztrackz.app.core.update.ReleaseInfo { *; }
-keep class com.habitztrackz.app.core.update.ReleaseNotes { *; }

# --- Strip verbose logging from release builds (defence in depth: no private data in logs) ---
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
