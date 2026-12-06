# R8 keep rules for the release build.
# The app was never run on a physical device, so these are deliberately conservative:
# anything the SDKs reach by reflection or JNI is kept whole rather than trimmed.

# Google ML Kit face detection (loaded reflectively by the SDK)
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_face.** { *; }

# ONNX Runtime: JNI entry points and the Java API it binds to
-keep class ai.onnxruntime.** { *; }
-keepclasseswithmembernames class * { native <methods>; }

# Kotlin metadata and annotations read at runtime
-keep class kotlin.Metadata { *; }
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod

# Optional logging backend referenced by ONNX Runtime
-dontwarn org.slf4j.**
