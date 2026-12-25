import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.sanjeevmaharjan.gallery"
    compileSdk = 35

    defaultConfig {
        // Change this if you want a different package name.
        applicationId = "com.sanjeevmaharjan.gallery"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "0.4.0"
    }

    // Release signing: credentials come from environment variables (CI
    // secrets) or a local, gitignored keystore.properties. No key material
    // is committed. Without them, release builds stay unsigned.
    signingConfigs {
        create("release") {
            val propsFile = rootProject.file("keystore.properties")
            val props = Properties()
            if (propsFile.exists()) {
                propsFile.inputStream().use { props.load(it) }
            }
            fun setting(name: String): String? =
                System.getenv(name) ?: props.getProperty(name)
            val storePath = setting("GALLERY_KEYSTORE_PATH")
            if (storePath != null) {
                storeFile = file(storePath)
                storePassword = setting("GALLERY_KEYSTORE_PASSWORD")
                keyAlias = setting("GALLERY_KEY_ALIAS")
                keyPassword = setting("GALLERY_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            if (signingConfigs.getByName("release").storeFile != null) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.exifinterface)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    // No material3. Ever. See README "Design principles".

    testImplementation(libs.junit)
    testImplementation(libs.mockito.core)
}
