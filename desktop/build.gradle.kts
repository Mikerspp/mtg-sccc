import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

val buildNumber = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
    sourceSets["main"].kotlin.srcDir("../shared/src")
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.foundation)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
    implementation("io.coil-kt.coil3:coil-compose:3.2.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.2.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.json:json:20240303")
    implementation("androidx.room:room-common:2.7.1")
    implementation("org.jmdns:jmdns:3.5.9")
    implementation("org.openpnp:openpnp-capture-java:0.0.28-0")
    implementation("net.sourceforge.tess4j:tess4j:5.21.0") {
        exclude(group = "org.apache.pdfbox")
    }
    testImplementation(kotlin("test"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}

compose.desktop {
    application {
        mainClass = "com.mikerspp.mtglibrary.desktop.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            packageName = "MTG Library"
            packageVersion = "1.0.$buildNumber"
            description = "MTG card library with phone sync"
            vendor = "Mikerspp"
            includeAllModules = true
            windows {
                menu = true
                menuGroup = "MTG Library"
                shortcut = true
                perUserInstall = true
                dirChooser = false
                upgradeUuid = "e0c8161a-13c8-432a-af94-0bb698f7a143"
                iconFile.set(project.file("icon.ico"))
            }
        }
    }
}
