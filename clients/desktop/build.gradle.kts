import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm") version "2.0.21"
    id("org.jetbrains.compose") version "1.7.3"
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21"
}

val appVersion = (findProperty("oryvexdt.version") as String?)?.removePrefix("v")?.ifBlank { null } ?: "1.0.0"

group = "app.oryvexdt.desktop"
version = appVersion

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("org.json:json:20240303")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")
    testImplementation(kotlin("test"))
}

tasks.named<ProcessResources>("processResources") {
    from(layout.projectDirectory.dir("../../assets/flags")) {
        into("flags")
    }
}

tasks.test {
    useJUnitPlatform()
}

compose.desktop {
    application {
        mainClass = "app.oryvexdt.desktop.MainKt"
        val updateRepo = (System.getenv("GITHUB_REPOSITORY") ?: "").ifBlank { "TheMcping/OryvexDriveTunnel" }
        jvmArgs += listOf("-Doryvexdt.version=$appVersion", "-Doryvexdt.updateRepo=$updateRepo")

        nativeDistributions {
            targetFormats(TargetFormat.Exe, TargetFormat.Msi, TargetFormat.Dmg, TargetFormat.Deb)
            modules("jdk.crypto.ec", "java.instrument", "jdk.unsupported")
            packageName = "OryvexDriveTunnel"
            packageVersion = appVersion.substringBefore("-").let { v ->
                val parts = v.split(".")
                val major = parts.firstOrNull()?.toIntOrNull() ?: 0
                if (parts.size == 3 && parts.all { it.toIntOrNull() != null } && major > 0) v else "1.0.0"
            }
            description = "Oryvex DriveTunnel — Encrypted Google Drive VPN & Proxy Tunnel"
            vendor = "Muvixo"

            windows {
                menuGroup = "Oryvex DriveTunnel"
                shortcut = true
                iconFile.set(project.file("assets/oryvexdt.ico"))
            }
            linux {
                iconFile.set(project.file("src/main/resources/logo.png"))
            }
            macOS {
                bundleID = "app.oryvexdt.desktop"
            }
        }
    }
}
