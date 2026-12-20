import java.io.FileInputStream
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// مفتاح التوقيع الخاص بـ Hero دفتر فقط: ../signing/keystore.properties
val keystoreFile = rootProject.file("signing/keystore.properties")
val keystoreProps = Properties().apply {
    if (keystoreFile.exists()) FileInputStream(keystoreFile).use { load(it) }
}

android {
    namespace = "com.hero.ledger"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.hero.ledger"
        minSdk = 24
        targetSdk = 35
        versionCode = 13
        versionName = "0.1.12"
    }

    signingConfigs {
        if (keystoreFile.exists()) {
            create("release") {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (keystoreFile.exists()) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    testOptions {
        unitTests.all { it.jvmArgs("-Djava.net.preferIPv4Stack=true") }
    }

    packaging {
        jniLibs.useLegacyPackaging = true
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
        resources.excludes += "/META-INF/versions/**"
    }
}

dependencies {
    // بدون أي مكتبات خارجية في التطبيق نفسه: Views + SQLite فقط
    implementation(project(":whisperlib"))
    testImplementation("junit:junit:4.13.2")
}
