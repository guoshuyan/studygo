# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class ai.shuyan.studygo.** {
    *** companion;
}
-keepclasseswithmembers class ai.shuyan.studygo.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class ai.shuyan.studygo.**$$serializer { *; }

# mXparser：运行时按字符串查表，整体保留
-keep class org.mariuszgromada.math.mxparser.** { *; }
-dontwarn org.mariuszgromada.math.mxparser.**

# OkHttp / Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
