# Keep kotlinx.serialization generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keep,includedescriptorclasses class com.groundedwiki.app.**$$serializer { *; }
-keepclassmembers class com.groundedwiki.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.groundedwiki.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}
