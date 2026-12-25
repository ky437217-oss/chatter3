# Chatter Release R8 / ProGuard Hardening Rules

# Keep stack trace line numbers with obfuscated source filename
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Keep Firestore / reflection data models intact
-keep class com.example.data.** { *; }
-keepclassmembers class com.example.data.** {
    <init>(...);
    <fields>;
    <methods>;
}

# Preserve annotations and generic signatures used by Firestore, Moshi, and Kotlin Serialization
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Firebase App Check / Auth / Firestore / AI Logic safety rules
-dontwarn com.google.firebase.**
-dontwarn org.slf4j.**
-dontwarn okio.**

# WebRTC native peer-to-peer media keep rules
-keep class org.webrtc.** { *; }
-dontwarn org.webrtc.**

# Strip verbose and debug logs in release builds
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
