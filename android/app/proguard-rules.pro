# Release shrinking (R8). Libraries bring their own rules (Media3, OkHttp, kotlinx.serialization, ML Kit, Compose);
# here only what R8 cannot see.

# Xray core (AndroidLibXrayLite, gomobile): Go code calls these Java classes through JNI by name.
-keep class go.** { *; }
-keep class libv2ray.** { *; }
-dontwarn go.**
-dontwarn libv2ray.**

# Our @Serializable classes are written to files (proxy.json, ai.json, recordings.json, ...): keep their names and
# generated serializers so older files still read after an update.
-keepattributes *Annotation*, InnerClasses
-keep,includedescriptorclasses class app.smradio.**$$serializer { *; }
-keepclassmembers class app.smradio.** {
    *** Companion;
}
-keepclasseswithmembers class app.smradio.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Crash reports and the log show readable stack traces with line numbers.
-keepattributes SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile
