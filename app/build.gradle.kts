plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

val releaseVersion = providers.gradleProperty("releaseVersion").orElse("0.2.0").get()
val releaseVersionCode = providers.gradleProperty("releaseVersionCode").orElse("2000").get().toInt()
val updateRepository = System.getenv("GITHUB_REPOSITORY")
    ?: providers.gradleProperty("updateRepository").orElse("scshiv29-dev/screenreader").get()
require(Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+").matches(updateRepository)) { "Use owner/repository for updateRepository." }
val releaseKeystore = System.getenv("ANDROID_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }
if (System.getenv("CI") == "true" && releaseKeystore == null && gradle.startParameter.taskNames.any { it.contains("Release", ignoreCase = true) }) {
    error("CI release builds require the repository signing secrets.")
}

android {
    namespace = "com.readerh.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.readerh.app"
        minSdk = 36
        targetSdk = 36
        versionCode = releaseVersionCode
        versionName = releaseVersion
        buildConfigField("String", "UPDATE_REPOSITORY", "\"$updateRepository\"")
        testInstrumentationRunner = "com.readerh.app.ReaderTestRunner"
    }

    buildFeatures { compose = true; buildConfig = true }
    signingConfigs {
        if (releaseKeystore != null) create("repositoryRelease") {
            storeFile = file(releaseKeystore)
            storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD") ?: error("Missing ANDROID_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("ANDROID_KEY_ALIAS") ?: error("Missing ANDROID_KEY_ALIAS")
            keyPassword = System.getenv("ANDROID_KEY_PASSWORD") ?: error("Missing ANDROID_KEY_PASSWORD")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildTypes {
        release {
            isMinifyEnabled = false
            // CI receives the existing identity through secrets; local builds keep this machine's key.
            signingConfig = signingConfigs.getByName(if (releaseKeystore != null) "repositoryRelease" else "debug")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    testOptions {
        unitTests.all {
            it.systemProperty("reader.fixtureDir", rootProject.file("private-library-test-data").absolutePath)
        }
    }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.06.01"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.1")
    implementation("androidx.lifecycle:lifecycle-process:2.9.1")
    implementation("androidx.fragment:fragment-ktx:1.8.8")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.webkit:webkit:1.13.0")
    implementation("androidx.room:room-runtime:2.7.2")
    implementation("androidx.room:room-ktx:2.7.2")
    ksp("androidx.room:room-compiler:2.7.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.06.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
