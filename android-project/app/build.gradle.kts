import groovy.json.JsonSlurper
import java.io.File

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

val enableNdk = (project.findProperty("nexora.enableNdk") as String?)?.toBoolean() ?: false
val requireReleaseSigning = (project.findProperty("nexora.requireReleaseSigning") as String?)?.toBoolean() ?: false
val fullBundle = (project.findProperty("nexora.fullBundle") as String?)?.toBoolean() ?: false
val requireFullBundle = (project.findProperty("nexora.requireFullBundle") as String?)?.toBoolean() ?: false
val baseVersionCode = (project.findProperty("nexora.versionCode") as String?)?.toIntOrNull() ?: 100
val baseVersionName = (project.findProperty("nexora.versionName") as String?) ?: "0.2.0-compose-alpha"

val releaseKeystorePath = System.getenv("NEXORA_KEYSTORE_PATH").orEmpty()
val releaseKeystorePassword = System.getenv("NEXORA_KEYSTORE_PASSWORD").orEmpty()
val releaseKeyAlias = System.getenv("NEXORA_KEY_ALIAS").orEmpty()
val releaseKeyPassword = System.getenv("NEXORA_KEY_PASSWORD").orEmpty()
val hasReleaseKeystore = releaseKeystorePath.isNotEmpty() &&
    file(releaseKeystorePath).exists() &&
    releaseKeystorePassword.isNotEmpty() &&
    releaseKeyAlias.isNotEmpty() &&
    releaseKeyPassword.isNotEmpty()

android {
    namespace = "com.nexora.launcher"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.nexora.launcher"
        // Kept at API 21 (Android 5.0+) with coreLibraryDesugaring + runtime API guards.
        // Note: ZalithLauncher2Plus upstream targets minSdk 26 — see MIGRATION_COMPATIBILITY_REPORT.md.
        minSdk = 21
        targetSdk = 35
        versionCode = baseVersionCode
        versionName = baseVersionName

        val msClientId = System.getenv("MICROSOFT_CLIENT_ID")
            .orEmpty()
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
        buildConfigField("String", "MICROSOFT_CLIENT_ID", "\"$msClientId\"")
        buildConfigField("String", "MOJANG_MANIFEST_URL", "\"https://piston-meta.mojang.com/mc/game/version_manifest_v2.json\"")
        buildConfigField("String", "FABRIC_META_URL", "\"https://meta.fabricmc.net/v2\"")
        buildConfigField("String", "QUILT_META_URL", "\"https://meta.quiltmc.org/v3\"")
        buildConfigField("String", "FORGE_PROMO_URL", "\"https://files.minecraftforge.net/net/minecraftforge/forge/promotions_slim.json\"")
        buildConfigField("String", "MODRINTH_API_URL", "\"https://api.modrinth.com/v2\"")
        buildConfigField("boolean", "IS_FULL_BUNDLE", fullBundle.toString())
        buildConfigField("boolean", "COMPOSE_ENABLED", "true")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        resourceConfigurations += listOf("en", "id")

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    androidResources {
        noCompress += listOf("xz", "gz", "tgz", "zip", "aar", "jar", "so")
    }

    flavorDimensions += "arch"
    productFlavors {
        create("arm64") {
            dimension = "arch"
            versionCode = baseVersionCode * 10 + 2
            buildConfigField("String", "TARGET_ABI", "\"arm64-v8a\"")
            buildConfigField("String", "TARGET_ARCH_LABEL", "\"ARM64 (64-bit)\"")
            buildConfigField("int", "MAX_RAM_MB", "8192")
            ndk {
                abiFilters += "arm64-v8a"
            }
            packaging {
                jniLibs {
                    excludes += listOf(
                        "lib/armeabi-v7a/**",
                        "lib/armeabi/**",
                        "lib/x86/**",
                        "lib/x86_64/**"
                    )
                }
            }
        }
        create("armv7") {
            dimension = "arch"
            versionCode = baseVersionCode * 10 + 1
            buildConfigField("String", "TARGET_ABI", "\"armeabi-v7a\"")
            buildConfigField("String", "TARGET_ARCH_LABEL", "\"ARMv7 (32-bit)\"")
            buildConfigField("int", "MAX_RAM_MB", "2048")
            ndk {
                abiFilters += "armeabi-v7a"
            }
            packaging {
                jniLibs {
                    excludes += listOf(
                        "lib/arm64-v8a/**",
                        "lib/x86/**",
                        "lib/x86_64/**"
                    )
                }
            }
        }
        create("universal") {
            dimension = "arch"
            versionCode = baseVersionCode * 10 + 3
            buildConfigField("String", "TARGET_ABI", "\"\"")
            buildConfigField("String", "TARGET_ARCH_LABEL", "\"Universal (ARM64 + ARMv7)\"")
            buildConfigField("int", "MAX_RAM_MB", "8192")
            ndk {
                abiFilters += listOf("arm64-v8a", "armeabi-v7a")
            }
            packaging {
                jniLibs {
                    excludes += listOf(
                        "lib/armeabi/**",
                        "lib/x86/**",
                        "lib/x86_64/**"
                    )
                }
            }
        }
    }

    sourceSets {
        getByName("main") {
            java.srcDirs("src/main/java", "src/main/kotlin")
        }
        getByName("arm64") {
            jniLibs.srcDirs("src/arm64/jniLibs")
            assets.srcDirs("src/arm64/assets")
        }
        getByName("armv7") {
            jniLibs.srcDirs("src/armv7/jniLibs")
            assets.srcDirs("src/armv7/assets")
        }
        getByName("universal") {
            jniLibs.srcDirs("src/arm64/jniLibs", "src/armv7/jniLibs")
        }
    }

    signingConfigs {
        create("release") {
            if (hasReleaseKeystore) {
                storeFile = file(releaseKeystorePath)
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                enableV1Signing = true
                enableV2Signing = true
            }
        }
    }

    buildTypes {
        debug {
            versionNameSuffix = "-debug"
            isDebuggable = true
            isMinifyEnabled = false
            isShrinkResources = false
            buildConfigField("boolean", "ENABLE_VERBOSE_LOGS", "true")
            buildConfigField("boolean", "ENABLE_CRASH_DETAILS", "true")
        }
        release {
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            isCrunchPngs = true
            buildConfigField("boolean", "ENABLE_VERBOSE_LOGS", "false")
            buildConfigField("boolean", "ENABLE_CRASH_DETAILS", "false")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (hasReleaseKeystore) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    applicationVariants.all {
        val variant = this
        outputs.all {
            val apkOutput = this as com.android.build.gradle.internal.api.BaseVariantOutputImpl
            val archTag = when (variant.flavorName) {
                "arm64" -> "ARM64"
                "armv7" -> "ARMv7"
                else -> "Universal"
            }
            val typeTag = if (variant.buildType.name == "release") "Release" else "Debug"
            apkOutput.outputFileName = if (fullBundle && (variant.flavorName == "arm64" || variant.flavorName == "armv7")) {
                if (variant.buildType.name == "release") "NEXORA-FULL-$archTag-Release.apk"
                else "NEXORA-FULL-$archTag-Debug.apk"
            } else {
                "NEXORA-$archTag-$typeTag.apk"
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        viewBinding = true
        buildConfig = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    if (enableNdk) {
        externalNativeBuild {
            cmake {
                path = file("src/main/cpp/CMakeLists.txt")
                version = "3.22.1"
            }
        }
    }
}

// Strict release keystore gate (never falls back to debug keystore for Release builds).
tasks.configureEach {
    val gated = setOf(
        "packageArm64Release", "packageArmv7Release", "packageUniversalRelease",
        "assembleArm64Release", "assembleArmv7Release", "assembleUniversalRelease"
    )
    if (name in gated) {
        doFirst {
            if (requireReleaseSigning && !hasReleaseKeystore) {
                throw GradleException(
                    "Release signing keystore is required! Configure NEXORA_KEYSTORE_PATH, " +
                        "NEXORA_KEYSTORE_PASSWORD, NEXORA_KEY_ALIAS, and NEXORA_KEY_PASSWORD."
                )
            }
        }
    }
}

// Full offline bundle verifier matching existing Groovy build.gradle checks.
fun registerFullBundleCheck(taskName: String, flavorDirName: String, expectedAbi: String) {
    tasks.register(taskName) {
        group = "verification"
        description = "Verify mandatory $expectedAbi offline bundle assets before packaging Full APK."
        doLast {
            if (!requireFullBundle) return@doLast
            val compDir = file("src/$flavorDirName/assets/components")
            val manifestFile = File(compDir, "components_manifest.json")
            if (!manifestFile.exists()) {
                throw GradleException(
                    "Missing $manifestFile. Run python3 android-project/scripts/bundle-full-apk-components.py --abi $expectedAbi first."
                )
            }
            @Suppress("UNCHECKED_CAST")
            val json = JsonSlurper().parse(manifestFile) as Map<String, Any?>
            if (json["targetAbi"] != expectedAbi) {
                throw GradleException("Manifest ABI mismatch in $manifestFile: ${json["targetAbi"]} != $expectedAbi")
            }
            if (json["bundleMode"] != "full-offline") {
                throw GradleException("Unexpected bundleMode in $manifestFile: ${json["bundleMode"]}")
            }
            val requiredIds = setOf("java_8", "java_17", "java_21", "caciocavallo", "lwjgl", "jna", "native_libs", "launcher_components")
            @Suppress("UNCHECKED_CAST")
            val components = (json["components"] as? Map<String, Map<String, Any?>>).orEmpty()
            val forbiddenToken = if (expectedAbi == "arm64-v8a") "armeabi-v7a" else "arm64-v8a"
            val foundIds = mutableSetOf<String>()
            components.forEach { (archiveName, meta) ->
                if (archiveName.contains(forbiddenToken) || archiveName.contains("x86")) {
                    throw GradleException("Foreign-ABI archive detected in $expectedAbi bundle: $archiveName")
                }
                val archive = File(compDir, archiveName)
                if (!archive.exists() || archive.length() <= 0L) {
                    throw GradleException("Missing or empty bundled archive: $archive")
                }
                val cid = meta["componentId"]?.toString().orEmpty()
                if (!foundIds.add(cid)) {
                    throw GradleException("Duplicate componentId in $manifestFile: $cid")
                }
            }
            val missing = requiredIds - foundIds
            if (missing.isNotEmpty()) {
                throw GradleException("Incomplete $expectedAbi full bundle! Missing mandatory components: $missing")
            }
            logger.lifecycle("Verified $expectedAbi full bundle (${foundIds.size} components in $compDir).")
        }
    }
}

registerFullBundleCheck("verifyArm64FullBundle", "arm64", "arm64-v8a")
registerFullBundleCheck("verifyArmv7FullBundle", "armv7", "armeabi-v7a")

tasks.configureEach {
    if (name in setOf("mergeArm64DebugAssets", "mergeArm64ReleaseAssets", "packageArm64Debug", "packageArm64Release")) {
        dependsOn("verifyArm64FullBundle")
    }
    if (name in setOf("mergeArmv7DebugAssets", "mergeArmv7ReleaseAssets", "packageArmv7Debug", "packageArmv7Release")) {
        dependsOn("verifyArmv7FullBundle")
    }
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.bundles.compose)
    implementation(libs.androidx.navigation.compose)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // Existing View/XML modules retained side-by-side until full Compose cutover is device-verified
    implementation(libs.bundles.legacy.views)

    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.security.crypto)
    implementation(libs.okhttp)
    implementation(libs.gson)
    implementation(libs.commons.compress)
    implementation(libs.tukaani.xz)

    testImplementation(libs.junit)
    testImplementation(libs.org.json)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.espresso)
}
