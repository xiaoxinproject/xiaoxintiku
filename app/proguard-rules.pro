# ============================================================================
# 小新AI题库 ProGuard / R8 规则
# ----------------------------------------------------------------------------
# 本项目同时在两种模式下使用 Moshi：
#   1) codegen  —— @JsonClass(generateAdapter = true) 生成 XxxJsonAdapter
#   2) reflect  —— KotlinJsonAdapterFactory() 反射读取构造器与属性名
# 第 2 种依赖运行时的构造器签名和属性名，混淆会导致 JSON 解析静默失败
# （字段全部变成 null / 抛出 NoSuchMethodException），因此必须显式保留。
# ============================================================================

# ---- 保留调试所需信息，便于线上崩溃定位（体积影响很小）----
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# ---- 泛型签名：Moshi 的 Types.newParameterizedType / List<QuizQuestion> 依赖它 ----
-keepattributes Signature
-keepattributes InnerClasses,EnclosingMethod
-keepattributes *Annotation*

# ============================================================================
# Moshi
# ============================================================================
# Moshi 自身
-keep class com.squareup.moshi.** { *; }
-dontwarn com.squareup.moshi.**

# KotlinJsonAdapterFactory 反射所需：保留 Kotlin metadata
-keepclassmembers class kotlin.Metadata {
    public <methods>;
}

# 保留所有 Kotlin 数据类的构造器与属性名（KotlinJsonAdapterFactory 靠这个工作）
-keepclasseswithmembers class com.example.** {
    <init>(...);
}
-keepclassmembers class com.example.** {
    *** *;
}

# 保留 codegen 生成的 JsonAdapter（命名约定：<Model>JsonAdapter）
-keep class **JsonAdapter {
    <init>(...);
    <fields>;
}

# 保留 @Json 注解标记的字段名
-keepclassmembers class * {
    @com.squareup.moshi.Json <fields>;
}

# 保留 JsonQualifier 注解
-keep @com.squareup.moshi.JsonQualifier interface *

# ============================================================================
# Room
# ============================================================================
# 实体类与 DAO 由生成的实现类通过反射/字节码访问
-keep class com.example.data.** { *; }
-keepclassmembers class * extends androidx.room.RoomDatabase {
    public static ** INSTANCE;
}
-dontwarn androidx.room.paging.**

# ============================================================================
# OkHttp / Okio
# ============================================================================
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
# OkHttp 平台探测依赖这些可选类
-keepnames class okhttp3.internal.platform.Platform

# ============================================================================
# ZXing（二维码生成/解析）
# ============================================================================
-keep class com.google.zxing.** { *; }
-dontwarn com.google.zxing.**

# ============================================================================
# Kotlin / 协程
# ============================================================================
-dontwarn kotlinx.coroutines.**
-keepclassmembers class **$WhenMappings {
    <fields>;
}
-keepclassmembers class kotlin.Lazy {
    <methods>;
}

# ============================================================================
# Compose（Compose 自带 consumer rules，此处兜底防止反射调用被裁剪）
# ============================================================================
-dontwarn androidx.compose.**

# ============================================================================
# 本应用入口
# ============================================================================
-keep class com.example.MainActivity { *; }