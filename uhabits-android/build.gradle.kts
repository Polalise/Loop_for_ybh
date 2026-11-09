/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */

plugins {
    alias(libs.plugins.agp)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.ksp)
    alias(libs.plugins.ktlint.plugin)
    alias(libs.plugins.mokkery)
}

tasks.compileLint {
    dependsOn("updateTranslators")
}

/*
Added on top of kotlinOptions to work around this issue:
https://youtrack.jetbrains.com/issue/KTIJ-24311/task-current-target-is-17-and-kaptGenerateStubsProductionDebugKotlin-task-current-target-is-1.8-jvm-target-compatibility-should#focus=Comments-27-6798448.0-0
Updating gradle might fix this, so try again in the future to remove this and run:
./gradlew --rerun-tasks :uhabits-android:kaptGenerateStubsReleaseKotlin
If this doesn't produce any warning, try to remove it.
 */
kotlin {
    jvmToolchain(17)
}

android {
    namespace = "org.isoron.uhabits"
    compileSdk = 36

    sourceSets {
        getByName("main") {
            assets.srcDirs("src/main/assets", "../uhabits-core/assets/main")
        }
    }

    androidResources {
        // Trades APK size for memory: a compressed font is inflated into native memory for each
        // family that loads it, while a stored font is memory-mapped.
        noCompress += "ttf"
        // Setting this replaces AGP's default patterns, so they are repeated here.
        // uhabits-core's fonts directory serves only its JVM and JS canvases.
        ignoreAssetsPatterns += listOf(
            "!.svn", "!.git", "!.ds_store", "!*.scc", ".*", "<dir>_*", "!CVS", "!thumbs.db", "!picasa.ini", "!*~",
            "<dir>fonts",
        )
    }

    defaultConfig {
        versionCode = 20302
        versionName = "2.3.2"
        minSdk = 28
        targetSdk = 36
        applicationId = "org.isoron.uhabits"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (System.getenv("LOOP_KEY_ALIAS") != null) {
            create("release") {
                keyAlias = System.getenv("LOOP_KEY_ALIAS")
                keyPassword = System.getenv("LOOP_KEY_PASSWORD")
                storeFile = file(System.getenv("LOOP_KEY_STORE"))
                storePassword = System.getenv("LOOP_STORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.txt")
            if (signingConfigs.findByName("release") != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }

        debug {
            applicationIdSuffix = ".ybh"
            enableUnitTestCoverage = true
        }

        // Isolated, non-debuggable measurement target. Never replaces the user's app.
        create("motionBenchmark") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".ybh.motionbenchmark"
            isDebuggable = false
            enableUnitTestCoverage = false
            enableAndroidTestCoverage = false
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("debug")
        }

        // Shrunk release build that updates the installed debug-signed .ybh app in place.
        create("localRelease") {
            initWith(getByName("release"))
            applicationIdSuffix = ".ybh"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }

    sourceSets {
        // Same "Loop YBH 테스트" app label as the debug build.
        getByName("localRelease") { manifest.srcFile("src/debug/AndroidManifest.xml") }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        targetCompatibility(JavaVersion.VERSION_17)
        sourceCompatibility(JavaVersion.VERSION_17)
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }
    buildFeatures.viewBinding = true
    lint.abortOnError = false
}

// Connected tests uninstall the app under test and reset its data. They must never target the personal
// `.ybh` install; tools/interaction-quality.init.gradle switches the debug app to the disposable `.quality` ID.
tasks.matching { it.name.startsWith("connected") && it.name.endsWith("AndroidTest") }.configureEach {
    doFirst {
        if (android.buildTypes.getByName("debug").applicationIdSuffix == ".ybh") {
            throw GradleException(
                "계측 테스트는 실사용 앱(.ybh)을 지웁니다. " +
                    "-I tools/interaction-quality.init.gradle 을 붙여 .quality 앱으로 실행하세요."
            )
        }
    }
}

mokkery {
    defaultMockMode.set(dev.mokkery.MockMode.autofill)
    stubs.allowClassInheritance.set(true)
    stubs.allowConcreteClassInstantiation.set(true)
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)
    implementation(libs.kotlin.inject.runtime)
    implementation(libs.kotlin.stdlib.jdk8)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.appcompat)
    implementation(libs.preference)
    // material requires constraintlayout 2.0.1; keep the 2.1.4 that AppIntro used to pull in.
    implementation(libs.constraintlayout)
    constraints {
        // espresso-contrib's accessibility framework asks for guava 28.2 / checker-qual 2.5.5, which are not cached offline.
        androidTestImplementation("com.google.guava:guava:33.2.1-android")
        androidTestImplementation("org.checkerframework:checker-qual:3.42.0")
        // Guava used to lift this transitive version; pin it to the cached one so offline resolution keeps working.
        implementation("com.google.errorprone:error_prone_annotations:2.26.1")
        // Guava used to provide ListenableFuture. androidx.concurrent's ResolvableFuture (used by
        // profileinstaller at startup) implements it, so ship the real 1.0 jar, not the empty stub.
        implementation("com.google.guava:listenablefuture:1.0")
    }
    implementation(libs.material)
    implementation("androidx.dynamicanimation:dynamicanimation:1.0.0")
    implementation(libs.documentfile)
    implementation(libs.konfetti.xml)
    implementation(project(":uhabits-core"))
    ksp(libs.kotlin.inject.compiler)

    androidTestImplementation(libs.annotation)
    androidTestImplementation(libs.kotlin.inject.runtime)
    androidTestImplementation(libs.espresso.contrib)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.rules)
    androidTestImplementation(libs.uiautomator)

    testImplementation(libs.kotlin.inject.runtime)
    testImplementation(libs.junit.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
