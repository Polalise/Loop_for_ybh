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

import java.security.KeyStore
import java.security.MessageDigest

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

// The phone's .ybh app was first installed from this PC's ~/.android/debug.keystore. Name that file
// explicitly instead of trusting ANDROID_USER_HOME, which work/env.ps1 points at a different key.
val ybhKeystore: File = file(System.getenv("LOOP_YBH_KEYSTORE") ?: "${System.getProperty("user.home")}/.android/debug.keystore")
val ybhKeyAlias = "androiddebugkey"
val ybhStorePassword = "android"

android {
    namespace = "org.isoron.uhabits"
    compileSdk = 36
    testOptions.unitTests.isIncludeAndroidResources = true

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
        if (ybhKeystore.isFile) {
            // The personal .ybh app's key. These are AGP's published debug-keystore defaults, not secrets.
            create("ybh") {
                storeFile = ybhKeystore
                storePassword = ybhStorePassword
                keyAlias = ybhKeyAlias
                keyPassword = ybhStorePassword
            }
        }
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
            // Same key as the installed app wherever it exists; CI and other machines keep AGP's debug key.
            signingConfigs.findByName("ybh")?.let { signingConfig = it }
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
        // verifyYbhSigner stops the build when the key is missing or is not the installed app's key.
        create("localRelease") {
            initWith(getByName("release"))
            applicationIdSuffix = ".ybh"
            signingConfig = signingConfigs.findByName("ybh") ?: signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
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

// The quality init script changes the debug application ID without changing the build type.
androidComponents.onVariants { variant ->
    variant.manifestPlaceholders.put(
        "launcherLabel",
        variant.applicationId.map { id ->
            when (id) {
                "org.isoron.uhabits.ybh" -> "Loop YBH"
                "org.isoron.uhabits.quality" -> "Loop YBH 테스트"
                else -> "@string/main_activity_title"
            }
        },
    )
}

// A localRelease signed with another key cannot update the phone's app, and reinstalling it erases the app's data.
// AGP silently creates a new debug key when none is found (another PC, or work/env.ps1's ANDROID_USER_HOME),
// so the key file and its certificate are checked before anything is packaged.
val verifyYbhSigner by tasks.registering {
    description = "Checks that localRelease is signed with the installed .ybh app's key."
    val keystore = ybhKeystore
    val expected = providers.gradleProperty("loop.ybh.signerSha256").orNull?.replace(":", "")?.lowercase()
    doLast {
        if (!keystore.isFile) {
            throw GradleException(
                "서명 키가 없습니다: $keystore\n" +
                    "휴대폰 앱을 설치한 PC의 ~/.android/debug.keystore를 이 위치에 복사하거나 LOOP_YBH_KEYSTORE로 지정하세요. " +
                    "다른 키로 서명하면 업데이트가 거부되고, 앱을 지우고 다시 설치하면 앱 기록이 사라집니다."
            )
        }
        val store = KeyStore.getInstance(keystore, ybhStorePassword.toCharArray())
        val certificate = store.getCertificate(ybhKeyAlias) ?: throw GradleException("$keystore 에 $ybhKeyAlias 키가 없습니다.")
        val actual = MessageDigest.getInstance("SHA-256").digest(certificate.encoded).joinToString("") { "%02x".format(it) }
        if (expected != null && actual != expected) {
            throw GradleException(
                "$keystore 는 휴대폰에 설치된 앱의 서명 키가 아닙니다.\n" +
                    "  설치된 앱: $expected\n  이 키:     $actual\n" +
                    "이 APK는 업데이트로 설치되지 않습니다. 앱을 지우지 말고, 원래 PC의 debug.keystore를 LOOP_YBH_KEYSTORE로 지정하세요."
            )
        }
    }
}
tasks.matching { it.name == "validateSigningLocalRelease" || it.name == "packageLocalRelease" }.configureEach {
    dependsOn(verifyYbhSigner)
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
    implementation("androidx.health.connect:connect-client:1.1.0")
    // Health Connect pulls in Guava at runtime, but AbstractFuture's ReflectionSupport
    // annotation is only in Guava's API variant. Supply it to R8 without packaging it.
    compileOnly("com.google.j2objc:j2objc-annotations:3.0.0")
    implementation(libs.appcompat)
    implementation(libs.preference)
    // material requires constraintlayout 2.0.1; keep the 2.1.4 that AppIntro used to pull in.
    implementation(libs.constraintlayout)
    constraints {
        // Health Connect brings Guava at runtime. Keep the app and Espresso on the
        // same versions so Android's consistent test resolution can use the app classes.
        implementation("com.google.guava:guava:33.2.1-android")
        implementation("org.checkerframework:checker-qual:3.42.0")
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
    testImplementation("org.robolectric:robolectric:4.16")
    testImplementation(libs.kotlinx.coroutines.test)
    // Build legacy meal fixtures as real, disposable SQLite files on the JVM.
    testImplementation(libs.sqlite.jdbc)
    // Real org.json for JVM tests of SyncMerge; android.jar only has stubs. Never packaged into the APK.
    testImplementation("org.json:json:20240303")
}
