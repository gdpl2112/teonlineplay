# 天鹅放映室 Android TV 单机版 ProGuard / R8 规则（T5-05）
# 保留堆栈行号，便于根据 mapping.txt 定位线上崩溃
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,Exceptions

# OkHttp 3.12.13（API 9+ 分支）
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# ExoPlayer 2.18.7（保守保留，避免老设备上反射/回调被裁剪）
-keep class com.google.android.exoplayer2.** { *; }
-dontwarn com.google.android.exoplayer2.**

# ExoPlayer 传递依赖 Guava 的注解/可选平台类
-dontwarn com.google.common.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn com.google.j2objc.annotations.**
-dontwarn org.checkerframework.**
-dontwarn javax.lang.model.**
-dontwarn java.lang.management.**

# org.json / android.* 为平台类，无需保留规则

# 正式包去除调试/详细日志（仅保留 warn/error 用于线上排障）
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
