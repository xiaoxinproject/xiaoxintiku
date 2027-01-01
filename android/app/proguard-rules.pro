# Flutter & Dart reflection keeps
-keep class io.flutter.app.** { *; }
-keep class io.flutter.plugin.** { *; }
-keep class io.flutter.util.** { *; }
-keep class io.flutter.view.** { *; }
-keep class io.flutter.** { *; }
-keep class io.flutter.plugins.** { *; }

# ONNX Runtime native bindings (PP-OCRv6)
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**

# Google ML Kit Chinese Text Recognition
-keep class com.google.mlkit.** { *; }
# 交由各 AAR 自带的 consumer-rules 精确保留，避免整包保留 Play Services
-dontwarn com.google.android.gms.**
-dontwarn com.google.mlkit.**

# App native platform channels & OCR engine
-keep class com.xiaoxintiku.flutter.** { *; }

# Flutter deferred components reference Play Core classes that are not bundled
-dontwarn com.google.android.play.core.**
