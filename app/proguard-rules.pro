# Proguard rules for Shizuku and AIDL
-keep class dev.rikka.shizuku.** { *; }
-keep interface rikka.shizuku.** { *; }
-keep class android.hardware.input.IInputManager** { *; }
-keep class com.opendriftcorrect.app.injector.IInputManagerHelper** { *; }

# Data Models & Serialization (Kotlinx Serialization)
-keep class com.opendriftcorrect.app.data.model.** { *; }
-keepclassmembers class * {
    @kotlinx.serialization.SerialName <fields>;
}

# Coroutines
-keepclassmembers class * extends kotlinx.coroutines.CoroutineScope { *; }

# Started by name as the shell user via app_process (exclusive controller)
-keep class com.opendriftcorrect.app.engine.ExclusiveInputReader { public static void main(java.lang.String[]); }
