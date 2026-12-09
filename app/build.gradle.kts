import java.io.FileInputStream
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val versionNameProp = (project.findProperty("APP_VERSION_NAME") as? String)?.takeIf { it.isNotBlank() } ?: "0.0.5"
val versionCodeProp = (project.findProperty("APP_VERSION_CODE") as? String)?.toIntOrNull() ?: 5

val keystoreProps = Properties()
val keystorePropsFile = rootProject.file("keystore.properties")
if (keystorePropsFile.exists()) {
    FileInputStream(keystorePropsFile).use { keystoreProps.load(it) }
}

val buildAbi = (project.findProperty("BUILD_ABI") as? String)?.trim().orEmpty()

android {
    namespace = "com.lesonos.launcher"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.lesonos.launcher"
        minSdk = 26
        targetSdk = 35
        versionCode = versionCodeProp
        versionName = versionNameProp

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
        buildConfigField("String", "SITE_URL", "\"https://leson-os.online\"")
        buildConfigField("String", "DISTRO_URL", "\"https://leson-os.online/launcher/distribution.json\"")
        buildConfigField("String", "RSS_URL", "\"https://leson-os.online/launcher/rss.xml\"")
        buildConfigField("String", "GITHUB_REPO", "\"jlecu4ka/LesonOS-Launcher-Mobile\"")
    }

    signingConfigs {
        create("release") {
            val storeFilePath = System.getenv("ANDROID_KEYSTORE_PATH")
                ?: keystoreProps.getProperty("storeFile")
            val storePwd = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                ?: keystoreProps.getProperty("storePassword")
            val keyAliasVal = System.getenv("ANDROID_KEY_ALIAS")
                ?: keystoreProps.getProperty("keyAlias")
            val keyPwd = System.getenv("ANDROID_KEY_PASSWORD")
                ?: keystoreProps.getProperty("keyPassword")

            if (!storeFilePath.isNullOrBlank() && file(storeFilePath).exists()) {
                storeFile = file(storeFilePath)
                storePassword = storePwd
                keyAlias = keyAliasVal
                keyPassword = keyPwd
            } else {
                // Fallback to debug signing if no release keystore provided locally
                initWith(getByName("debug"))
            }
        }
    }

    if (buildAbi == "arm64-v8a") {
        splits {
            abi {
                isEnable = true
                reset()
                include("arm64-v8a")
                isUniversalApk = false
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isDebuggable = true
            applicationIdSuffix = ""
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.animation:animation")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-gif:2.7.0")
    implementation("androidx.browser:browser:1.8.0")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("androidx.documentfile:documentfile:1.0.1")

    // Google Play Store API (AuroraOSS GPlayAPI) for licensed Minecraft Bedrock APK/Split-APK downloads
    implementation("com.aurora:gplayapi:+")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
