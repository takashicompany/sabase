// sabase を使うアプリ（Android）の見本。アプリを作るときはこのファイルをコピーして
// namespace / applicationId / アプリ名を書き換える。
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

// プロジェクト直下の app.json と plugins/、sabase の sabera.js（sdk/）をまとめて assets/sabase/ に入れる。
// 同梱後の並び: sabase/app.json、sabase/sdk/sabera.js、sabase/plugins/<名前>/...
val sabaseDir: File = project(":sabase").projectDir.parentFile
val bundleOut = layout.buildDirectory.dir("generated/sabaseAssets")
val bundlePlugins by tasks.registering(Sync::class) {
    from(rootDir.resolve("app.json")) { into("sabase") }
    from(rootDir.resolve("plugins")) { into("sabase/plugins") }
    from(sabaseDir.resolve("sdk")) { into("sabase/sdk") }
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    into(bundleOut)
}

android {
    namespace = "glass.sabase.launcher"
    compileSdk = 37

    buildFeatures { buildConfig = true }

    defaultConfig {
        applicationId = "glass.sabase.launcher"
        minSdk = 31
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
    }

    sourceSets["main"].assets.srcDir(bundleOut.get().asFile)

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }
}

tasks.named("preBuild") { dependsOn(bundlePlugins) }
tasks.matching { it.name.endsWith("Assets") && it.name.startsWith("merge") }.configureEach { dependsOn(bundlePlugins) }

dependencies {
    implementation(project(":launcher-shared"))
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation(compose.material3)
    implementation("androidx.activity:activity-compose:1.10.0")
}
