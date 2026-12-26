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
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
}

compose.desktop {
    application {
        mainClass = "app.oryvexdt.desktop.MainKt"
        jvmArgs += listOf("-Doryvexdt.version=$appVersion")

        nativeDistributions {
            targetFormats(TargetFormat.Exe, TargetFormat.Msi, TargetFormat.Dmg, TargetFormat.Deb)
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
