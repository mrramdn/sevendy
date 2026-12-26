import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

// Raise this with every update, and say in CHANGELOG.md what is different. A phone refuses an APK with a lower number
// than the one it has.
val version = "1.1.2"

val serverProperty = providers.gradleProperty("sevendy.server")
if (!serverProperty.isPresent) {
    logger.warn("sevendy.server is not set: this build of the app cannot read announcements.")
}

// Without the property an address that cannot exist, so that everything except reading can still be tried.
val serverUrl = serverProperty.getOrElse("https://sevendy.invalid").trim().trimEnd('/')
require(Regex("https?://\\S+").matches(serverUrl)) { "sevendy.server is no http:// or https:// address: $serverUrl" }
if (serverUrl.startsWith("http://")) logger.warn("sevendy.server is plain http: only a debug build can reach it.")

// The file with the key of Sevendy. A phone takes an update only when it is signed with the same key as the app it has.
val keystore: String? = System.getenv("SEVENDY_KEYSTORE")

// The APK is called sevendy-<version>-release.apk then.
base.archivesName = "sevendy-$version"

android {
    namespace = "io.github.mrramdn.sevendy"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.mrramdn.sevendy"
        minSdk = 26
        targetSdk = 35
        // 1.2.3 is 10203.
        versionCode = version.split(".").map(String::toInt).fold(0) { code, number -> code * 100 + number }
        versionName = version
        buildConfigField("String", "SERVER_URL", "\"$serverUrl\"")
        // The pickers of Material bring their words in some eighty languages, a fifth of the whole app. Every screen is
        // Indonesian, also on a phone in another language.
        resourceConfigurations += "in"
    }

    buildFeatures {
        buildConfig = true
    }

    signingConfigs {
        if (keystore != null) {
            create("release") {
                storeFile = file(keystore)
                storePassword = System.getenv("SEVENDY_KEYSTORE_PASSWORD")
                keyAlias = "sevendy"
                keyPassword = storePassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Without the key of Sevendy the one of this laptop is used. That is enough to try it, but not to share it.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        // Robolectric runs the parts that need Android on the laptop.
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // Every screen that is drawn stays in memory. A new process now and then gives that back.
            it.maxHeapSize = "1g"
            it.setForkEvery(12)
        }
    }

    lint {
        // This check comes with lifecycle and crashes the lint of this Android plugin. The app has no LiveData.
        disable += "NullSafeMutableLiveData"
        // Indonesian has one form for one and for many.
        disable += "PluralsCandidate"
        // An older Android leaves out what it does not know. The weight of the letters comes from AppCompat there.
        disable += "UnusedAttribute"
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":core"))
    implementation(libs.coroutines.android)
    implementation(libs.androidx.core)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.fragment)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.recyclerview)
    implementation(libs.androidx.viewpager2)
    implementation(libs.material)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
}
