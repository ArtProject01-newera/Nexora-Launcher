# Keep Gson serialized models
-keep class com.nexora.launcher.minecraft.** { *; }
-keep class com.nexora.launcher.auth.** { *; }
-keep class com.nexora.launcher.controls.** { *; }
-keep class com.nexora.launcher.launch.** { *; }

# Keep MinecraftEngineProvider implementations loaded via ServiceLoader
-keep interface com.nexora.launcher.engine.MinecraftEngineProvider { *; }
-keep class * implements com.nexora.launcher.engine.MinecraftEngineProvider { *; }

# Keep JNI entry points when PojavLauncher / LWJGL native bridges are linked
-keepclasseswithmembernames class * {
    native <methods>;
}
