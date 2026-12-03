# Keep ONNX Runtime JNI classes
-keep class ai.onnxruntime.** { *; }

# Keep Kotlinx Serialization models
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.tilawa.android.data.**$$serializer { *; }
-keepclassmembers class com.tilawa.android.data.** {
    *** Companion;
}
-keep,includedescriptorclasses class com.tilawa.android.engine.**$$serializer { *; }
-keepclassmembers class com.tilawa.android.engine.** {
    *** Companion;
}
