# Keep source file and line numbers for readable Release crash symbolication (mapping.txt)
-keepattributes SourceFile,LineNumberTable
-keepattributes Signature,*Annotation*,EnclosingMethod,InnerClasses

# Keep Gson serialized models across launcher subsystems
-keep class com.nexora.launcher.minecraft.** { *; }
-keep class com.nexora.launcher.auth.** { *; }
-keep class com.nexora.launcher.controls.** { *; }
-keep class com.nexora.launcher.launch.** { *; }
-keep class com.nexora.launcher.runtime.ComponentInstallerManager$* { *; }
-keep class com.nexora.launcher.runtime.ComponentInstallCoordinator$* { *; }
-keep class com.nexora.launcher.runtime.ComponentInstallWorker { *; }
-keep class com.nexora.launcher.runtime.ComponentDownloadManifest$* { *; }
-keep class com.nexora.launcher.runtime.JavaRuntimeManager$* { *; }
-keep class com.nexora.launcher.runtime.AbiDetector$* { *; }
-keep class com.nexora.launcher.content.** { *; }
-keep class com.nexora.launcher.engine.** { *; }

# Keep MinecraftEngineProvider implementations loaded via ServiceLoader
-keep interface com.nexora.launcher.engine.MinecraftEngineProvider { *; }
-keep class * implements com.nexora.launcher.engine.MinecraftEngineProvider { *; }

# Keep JNI entry points when PojavLauncher / LWJGL native bridges are linked
-keepclasseswithmembernames class * {
    native <methods>;
}

# OkHttp 4 & Gson safety
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-keepclassmembers,allowobfuscation class * {
    @com.google.gson.annotations.SerializedName <fields>;
}

# Pure-Java archive extraction (.tar.xz / .tar.gz / .zip) safety under R8
-keep class org.tukaani.xz.** { *; }
-dontwarn org.tukaani.xz.**
-keep class org.apache.commons.compress.archivers.tar.** { *; }
-keep class org.apache.commons.compress.compressors.xz.** { *; }
-keep class org.apache.commons.compress.compressors.gzip.** { *; }
-dontwarn org.apache.commons.compress.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.brotli.**
-dontwarn org.apache.commons.codec.**

# Keep AndroidX Security Crypto (Keystore / Tink) internals safe under R8
-keep class com.google.crypto.tink.** { *; }
-dontwarn com.google.crypto.tink.**
