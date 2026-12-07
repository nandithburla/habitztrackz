# Keep Kotlin Serialization models
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.habitztrackz.app.data.remote.dto.**$$serializer { *; }
-keepclassmembers class com.habitztrackz.app.data.remote.dto.** {
    *** Companion;
}
-keep,includedescriptorclasses class com.habitztrackz.app.data.repository.**$$serializer { *; }

# Keep Room entities & backup DTOs
-keep class com.habitztrackz.app.data.local.entity.** { *; }
