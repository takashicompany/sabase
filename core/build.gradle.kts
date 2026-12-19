plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.library")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// sdk/sabera.js を Kotlin の文字列にする（端末で動かすテストで、プラグインに配るため）
val generateTestSdk by tasks.registering {
    val src = projectDir.parentFile.resolve("sdk/sabera.js")
    val out = layout.buildDirectory.dir("generated/testSdk")
    inputs.file(src)
    outputs.dir(out)
    doLast {
        val text = src.readText().replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$").replace("\n", "\\n")
        val f = out.get().file("glass/sabase/plugin/TestSdk.kt").asFile
        f.parentFile.mkdirs()
        f.writeText("package glass.sabase.plugin\n\ninternal const val TEST_SABERA_JS: String = \"" + text + "\"\n")
    }
}

kotlin {
    compilerOptions { freeCompilerArgs.add("-Xexpect-actual-classes") }
    androidTarget {
        compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
    // iOS のフレームワーク（Swift から使う SaberaAppSDK）は、sabase を使うアプリの側で作る
    iosArm64()
    iosSimulatorArm64()
    sourceSets {
        commonMain.dependencies {
            api("jp.jig.sabera.app.sdk:sabera-app-core:1.3.1")
            // プラグインの WebView（PluginWebView）をアプリの Compose の画面に置けるようにするためだけに使う
            implementation(compose.runtime)
            implementation(compose.ui)
            api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
            api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")
            api("com.squareup.okio:okio:3.18.2")
        }
        androidMain.dependencies {
            implementation("androidx.activity:activity-ktx:1.10.0")
            implementation("androidx.webkit:webkit:1.14.0")
        }
        iosMain.dependencies {
            api("jp.jig.sabera.app.sdk:sabera-app-core:1.3.1")
        }
        // 端末で動かすテスト（試運転）が sabera.js を読めるように、中身を Kotlin の文字列にして入れる
        androidInstrumentedTest.get().kotlin.srcDir(generateTestSdk)
        androidInstrumentedTest.dependencies {
            implementation("androidx.test:runner:1.6.2")
            implementation("androidx.test.ext:junit:1.2.1")
            implementation(kotlin("test-junit"))
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
            implementation("androidx.test:core-ktx:1.6.1")
            implementation("androidx.activity:activity-compose:1.10.0")
            implementation(compose.foundation)
        }
        androidUnitTest.dependencies {
            implementation(kotlin("test-junit"))
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
            implementation("com.squareup.okio:okio-fakefilesystem:3.18.2")
        }
    }
}

android {
    namespace = "glass.sabase.core"
    compileSdk = 37
    defaultConfig {
        minSdk = 31
        consumerProguardFiles("consumer-rules.pro")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

