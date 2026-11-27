# NewPipeExtractor & Rhino JS engine
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.**
-dontwarn org.schabi.newpipe.**
-keep class org.schabi.newpipe.extractor.** { *; }
-keep class com.grack.nanojson.** { *; }
-dontwarn org.jsoup.**

# Kotlinx Serialization models
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class io.github.rajnish.sur.model.** {
    *** Companion;
}
-keepclasseswithmembers class io.github.rajnish.sur.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers class io.github.rajnish.sur.data.LyricsRepository$** {
    *** Companion;
}
-keepclasseswithmembers class io.github.rajnish.sur.data.LyricsRepository$** {
    kotlinx.serialization.KSerializer serializer(...);
}

# AndroidX Media3 + Widget Receiver
-keep class io.github.rajnish.sur.playback.SurPlaybackService { *; }
-keep class io.github.rajnish.sur.widget.SurWidgetProvider { *; }
-dontwarn okio.**
-dontwarn okhttp3.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
