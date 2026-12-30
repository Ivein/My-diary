plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
    id("com.google.dagger.hilt.android")
}
android {
    namespace = "dev.mydiary"
    compileSdk = 35
    dependenciesInfo { includeInApk = false; includeInBundle = false }
    defaultConfig {
        applicationId = "dev.mydiary"
        minSdk = 26
        targetSdk = 35
        versionCode = 37
        versionName = "2.7.4"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    flavorDimensions += "distribution"
    productFlavors {
        create("play") {
            dimension = "distribution"
            buildConfigField("boolean", "HAS_DRIVE", "true")
        }
        create("fdroid") {
            dimension = "distribution"
            applicationIdSuffix = ".fdroid"
            versionCode = 41
            versionName = "2.8.0-beta1"
            buildConfigField("boolean", "HAS_DRIVE", "false")
        }
    }
    sourceSets["main"].jniLibs.setSrcDirs(emptyList<String>())
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    sourceSets["androidTest"].assets.srcDir("$projectDir/schemas")
    testOptions { unitTests.isReturnDefaultValues = true; unitTests.all { it.systemProperty("user.language", "ru") } }
}
ksp { arg("room.schemaLocation", "$projectDir/schemas") }
dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.04.01"))
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.fragment:fragment-ktx:1.8.6")
    implementation("androidx.loader:loader:1.1.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.0")
    implementation("androidx.navigation:navigation-compose:2.8.9")
    implementation("androidx.hilt:hilt-navigation-compose:1.2.0")
    implementation("com.google.dagger:hilt-android:2.56.2")
    ksp("com.google.dagger:hilt-compiler:2.56.2")
    implementation("androidx.room:room-runtime:2.7.1")
    implementation("androidx.room:room-ktx:2.7.1")
    ksp("androidx.room:room-compiler:2.7.1")
    implementation("net.zetetic:sqlcipher-android:4.10.0@aar")
    implementation("androidx.sqlite:sqlite-ktx:2.5.0")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    "playImplementation"("com.google.android.gms:play-services-auth:21.3.0")
    implementation("com.tom-roush:pdfbox-android:2.0.27.0") {
        // No signing or encrypted PDF support needed for MyDiary text exports.
        exclude(group = "org.bouncycastle")
    }
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    "playImplementation"("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.04.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
}

// F-Droid builds the Rust modules from the locked sources for all four Android ABIs.
val nativeOutput = layout.buildDirectory.dir("generated/fdroidJni")
val fdroidNative = tasks.register("fdroidNative") {
    val sources = rootProject.file("native")
    inputs.files(fileTree(sources) { include("*/src/**", "*/Cargo.*", "*/build.sh") })
    outputs.dir(nativeOutput)
    doLast {
        val ndk = System.getenv("ANDROID_NDK_HOME") ?: System.getenv("ANDROID_NDK_ROOT")
            ?: rootProject.file(".tools/android-ndk-r27d").absolutePath
        for (module in listOf("pin", "recap", "export")) {
            project.exec {
                environment("ANDROID_NDK_HOME", ndk)
                environment("DIARY_JNI_OUT", nativeOutput.get().asFile.absolutePath)
                environment("CARGO_TARGET_DIR", layout.buildDirectory.dir("cargo/$module").get().asFile.absolutePath)
                if (gradle.startParameter.isOffline) environment("CARGO_NET_OFFLINE", "true")
                commandLine("bash", sources.resolve("$module/build.sh").absolutePath)
            }
        }
    }
}
android.sourceSets["main"].jniLibs.srcDir(nativeOutput)
tasks.matching { it.name.startsWith("merge") && it.name.endsWith("JniLibFolders") }.configureEach {
    dependsOn(fdroidNative)
}
