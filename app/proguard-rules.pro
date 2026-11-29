# Preserve Android components, Intents, Activities, and ViewBinding
-keep public class * extends android.app.Activity
-keep public class * extends androidx.appcompat.app.AppCompatActivity
-keep public class * extends android.view.View {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}
-keep class com.duyzz.manager.databinding.** { *; }
-keep class com.duyzz.manager.BuildConfig { *; }
-keep class com.duyzz.manager.model.** { *; }

# Preserve Android JSON & Intent interop
-keep class org.json.** { *; }
-keep class android.content.Intent { *; }

# Preserve Kotlin Coroutines & Metadata
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}

# Preserve EncryptedSharedPreferences / Tink
-keep class androidx.security.crypto.** { *; }
-keep class com.google.crypto.tink.** { *; }
-dontwarn com.google.crypto.tink.**

# Preserve Sora Editor, Archive Engines, ZXing & Biometric
-keep class io.github.rosemoe.sora.** { *; }
-dontwarn io.github.rosemoe.sora.**
-keep class net.lingala.zip4j.** { *; }
-dontwarn net.lingala.zip4j.**
-keep class com.github.junrar.** { *; }
-dontwarn com.github.junrar.**
-keep class org.apache.commons.compress.** { *; }
-dontwarn org.apache.commons.compress.**
-keep class org.tukaani.xz.** { *; }
-dontwarn org.tukaani.xz.**
-keep class com.google.zxing.** { *; }
-dontwarn com.google.zxing.**
-keep class androidx.biometric.** { *; }
