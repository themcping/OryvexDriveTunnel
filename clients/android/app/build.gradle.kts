import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val repoRoot = layout.projectDirectory.dir("../../..")
val mobileNotices = tasks.register<Sync>("stageMobileNotices") {
    from(repoRoot.file("clients/licenses/mobile.txt"), repoRoot.file("clients/licenses/android.txt"))
    into(layout.buildDirectory.dir("generated/oryvexdt-notices/assets/licenses"))
}
val stageCountryFlags = tasks.register<Sync>("stageCountryFlags") {
    from(repoRoot.dir("assets/flags"))
    into(layout.buildDirectory.dir("generated/oryvexdt-flags/assets/flags"))
}
val generatedOryvexDTJniLibs = layout.buildDirectory.dir("generated/oryvexdt-go/jniLibs")
val generatedHevJniLibs = layout.buildDirectory.dir("generated/hev-tun2socks/jniLibs")
val hevObjectDir = layout.buildDirectory.dir("intermediates/hev-tun2socks/obj")
val hevLibraryDir = layout.buildDirectory.dir("intermediates/hev-tun2socks/libs")
val hevSourceDir = repoRoot.dir("third_party/hev-socks5-tunnel")
val oryvexdtAppVersion = providers.gradleProperty("oryvexdt.version").orElse("1.0.3").get()
val oryvexdtNdkVersion = providers.environmentVariable("ORYVEXDT_ANDROID_NDK_VERSION").orElse("27.0.12077973").get()
val releaseKeystorePath = providers.environmentVariable("ORYVEXDT_ANDROID_KEYSTORE_FILE").orNull
val releaseKeystorePassword = providers.environmentVariable("ORYVEXDT_ANDROID_KEYSTORE_PASSWORD").orNull
val releaseKeyAlias = providers.environmentVariable("ORYVEXDT_ANDROID_KEY_ALIAS").orNull
val releaseKeyPassword = providers.environmentVariable("ORYVEXDT_ANDROID_KEY_PASSWORD").orNull
val hasReleaseSigning = listOf(
    releaseKeystorePath,
    releaseKeystorePassword,
    releaseKeyAlias,
    releaseKeyPassword,
).all { !it.isNullOrBlank() }
val androidNativeAbis = listOf("arm64-v8a", "armeabi-v7a")
val goAndroidTargets = listOf(
    Triple("arm64-v8a", "arm64", ""),
    Triple("armeabi-v7a", "arm", "7"),
)

val buildOryvexDTAndroidSidecar = tasks.register("buildOryvexDTAndroidSidecar") {
    group = "build"
    description = "Build the OryvexDriveTunnel Go engine as Android native executables packaged as JNI libs."
    inputs.dir(repoRoot.dir("cmd"))
    inputs.dir(repoRoot.dir("internal"))
    inputs.file(repoRoot.file("go.mod"))
    inputs.file(repoRoot.file("go.sum"))
    inputs.property("goVersion", providers.exec {
        workingDir(repoRoot.asFile)
        commandLine("go", "env", "GOVERSION")
    }.standardOutput.asText.map { it.trim() })
    inputs.property("ndkVersion", oryvexdtNdkVersion)
    inputs.property("oryvexdtAppVersion", oryvexdtAppVersion)
    outputs.dir(generatedOryvexDTJniLibs)

    doLast {
        val sdkRoot = androidSdkRoot()
        val ndkRoot = sdkRoot.resolve("ndk/${android.ndkVersion}")
        check(ndkRoot.exists()) { "Android NDK was not found at ${ndkRoot.absolutePath}" }
        val hostTag = when {
            org.gradle.internal.os.OperatingSystem.current().isLinux -> "linux-x86_64"
            org.gradle.internal.os.OperatingSystem.current().isMacOsX -> "darwin-x86_64"
            org.gradle.internal.os.OperatingSystem.current().isWindows -> "windows-x86_64"
            else -> error("Unsupported host OS for Android NDK clang")
        }
        val toolchainBin = ndkRoot.resolve("toolchains/llvm/prebuilt/$hostTag/bin")
        val clangSuffix = if (org.gradle.internal.os.OperatingSystem.current().isWindows) ".cmd" else ""
        val cCompilers = mapOf(
            "arm64-v8a" to toolchainBin.resolve("aarch64-linux-android26-clang$clangSuffix"),
            "armeabi-v7a" to toolchainBin.resolve("armv7a-linux-androideabi26-clang$clangSuffix"),
        )
        val compilerPath = listOfNotNull(toolchainBin.absolutePath, System.getenv("PATH")).joinToString(File.pathSeparator)
        goAndroidTargets.forEach { (abi, goArch, goArm) ->
            val compiler = cCompilers.getValue(abi)
            check(compiler.isFile) { "Android NDK compiler was not found at ${compiler.absolutePath}" }
            val outputDir = generatedOryvexDTJniLibs.get().dir(abi).asFile
            outputDir.mkdirs()
            exec {
                workingDir = repoRoot.asFile
                executable = "go"
                args(
                    "build",
                    "-trimpath",
                    "-buildmode=pie",
                    "-ldflags",
                    "-s -w -X main.version=android-$oryvexdtAppVersion -linkmode=external -extldflags=-Wl,-z,max-page-size=16384,-z,common-page-size=16384",
                    "-o",
                    outputDir.resolve("liboryvexdt.so").absolutePath,
                    "./cmd/oryvexdt",
                )
                environment("GOOS", "android")
                environment("GOARCH", goArch)
                if (goArm.isNotBlank()) {
                    environment("GOARM", goArm)
                }
                environment("CGO_ENABLED", "1")
                // cgo parses CC as a command line. Keep spaces in the SDK path out of that command.
                environment("CC", compiler.name)
                environment("PATH", compilerPath)
            }
        }
    }
}

fun androidSdkRoot(): File {
    val path = providers.gradleProperty("android.sdk.path").orNull
        ?: System.getenv("ANDROID_HOME")
        ?: System.getenv("ANDROID_SDK_ROOT")
        ?: rootProject.file("local.properties").takeIf { it.isFile }?.reader()?.use { reader ->
            Properties().apply { load(reader) }.getProperty("sdk.dir")
        }
        ?: error("Android SDK path was not found")
    return File(path)
}

val buildHevTun2socks = tasks.register("buildHevTun2socks") {
    group = "build"
    description = "Build the Android TUN-to-SOCKS bridge used by VPN mode."
    inputs.dir(hevSourceDir)
    outputs.dir(hevObjectDir)
    outputs.dir(hevLibraryDir)
    outputs.dir(generatedHevJniLibs)

    doLast {
        val sdkRoot = androidSdkRoot()
        val ndkBuild = sdkRoot.resolve("ndk/${android.ndkVersion}/ndk-build")
        check(ndkBuild.exists()) { "ndk-build was not found at ${ndkBuild.absolutePath}" }

        val appMk = temporaryDir.resolve("OryvexDTApplication.mk")
        appMk.writeText(
            """
            APP_PLATFORM := android-26
            APP_OPTIM := release
            APP_ABI := ${androidNativeAbis.joinToString(" ")}
            APP_CFLAGS := -O3 "-ffile-prefix-map=${repoRoot.asFile.canonicalPath}=." -DPKGNAME=app/oryvexdt/client -DCLSNAME=HevTun2Socks
            APP_SUPPORT_FLEXIBLE_PAGE_SIZES := true
            NDK_TOOLCHAIN_VERSION := clang
            """.trimIndent() + "\n",
        )

        exec {
            environment("ANDROID_HOME", sdkRoot.absolutePath)
            environment("ANDROID_SDK_ROOT", sdkRoot.absolutePath)
            workingDir = hevSourceDir.asFile
            commandLine(
                ndkBuild.absolutePath,
                "NDK_PROJECT_PATH=.",
                "NDK_APPLICATION_MK=${appMk.absolutePath}",
                "APP_BUILD_SCRIPT=${hevSourceDir.file("Android.mk").asFile.absolutePath}",
                "NDK_OUT=${hevObjectDir.get().asFile.absolutePath}",
                "NDK_LIBS_OUT=${hevLibraryDir.get().asFile.absolutePath}",
                "V=0",
            )
        }

        androidNativeAbis.forEach { abi ->
            val outputDir = generatedHevJniLibs.get().dir(abi).asFile
            outputDir.mkdirs()
            hevLibraryDir.get().file("$abi/libhev-socks5-tunnel.so").asFile
                .copyTo(outputDir.resolve("libhev-socks5-tunnel.so"), overwrite = true)
        }
    }
}

android {
    namespace = "app.oryvexdt.client"
    compileSdk = 35
    ndkVersion = oryvexdtNdkVersion

    defaultConfig {
        applicationId = "app.oryvexdt.client"
        minSdk = 26
        targetSdk = 35
        versionCode = 10003 + (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0)
        versionName = oryvexdtAppVersion
        val updateRepo = (System.getenv("GITHUB_REPOSITORY") ?: "").ifBlank { "TheMcping/OryvexDriveTunnel" }
        buildConfigField("String", "UPDATE_REPO", "\"$updateRepo\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ndk {
            abiFilters += androidNativeAbis
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include(*androidNativeAbis.toTypedArray())
            isUniversalApk = true
        }
    }

    signingConfigs {
        getByName("debug") {
            val fixedDebugKeystore = file("debug.keystore")
            if (fixedDebugKeystore.isFile) {
                storeFile = fixedDebugKeystore
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(requireNotNull(releaseKeystorePath))
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    sourceSets {
        getByName("main") {
            assets.srcDir(layout.buildDirectory.dir("generated/oryvexdt-notices/assets"))
            assets.srcDir(layout.buildDirectory.dir("generated/oryvexdt-flags/assets"))
            jniLibs.srcDir(generatedOryvexDTJniLibs)
            jniLibs.srcDir(generatedHevJniLibs)
        }
        getByName("test") {
            java.srcDir(layout.projectDirectory.dir("../tests"))
        }
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }
}

tasks.named("preBuild") {
    dependsOn(mobileNotices)
    dependsOn(stageCountryFlags)
    dependsOn(buildOryvexDTAndroidSidecar)
    dependsOn(buildHevTun2socks)
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.security:security-crypto:1.1.0")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
}
