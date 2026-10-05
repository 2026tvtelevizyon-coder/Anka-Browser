/*
 * ANKA Browser (GeckoView) — uygulama derleme betiği
 *
 * Motor: Mozilla GeckoView (Firefox motoru, APK'nın içinde gelir).
 * Uzantılar: gerçek WebExtension altyapısı; AMO'dan (.xpi) kurulum desteklenir.
 *
 * Sürüm: 2.0.0 — Chromium/WebView tabanlı 1.0.x hattının yerini alır.
 */
import java.util.Properties

plugins {
    id("com.android.application")
}

val keystoreProps = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

// GeckoView sürümü: -PgeckoviewVersion=... ya da gradle.properties
val geckoVersion: String = (project.findProperty("geckoviewVersion") as String?)
    ?: providers.gradleProperty("geckoviewVersion").getOrElse("128.0.20240805091012")

// Gömülecek mimariler (APK boyutu için varsayılan: yalnızca arm64)
val abis: List<String> = ((project.findProperty("ankaAbis") as String?)
    ?: providers.gradleProperty("ankaAbis").getOrElse("arm64-v8a"))
    .split(",").map { it.trim() }.filter { it.isNotEmpty() }

android {
    namespace = "com.anka.gecko"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.anka.browser"
        minSdk = 26
        targetSdk = 34
        versionCode = 3
        versionName = "2.0.0"

        ndk {
            abiFilters.clear()
            abiFilters.addAll(abis)
        }

        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=c++_static")
                cppFlags += "-O2"
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    signingConfigs {
        create("release") {
            if (keystoreProps.getProperty("storeFile") != null) {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        jniLibs {
            // GeckoView kendi .so dosyalarını sıkıştırılmamış ister.
            useLegacyPackaging = false
        }
        resources {
            excludes += listOf("META-INF/*.version", "META-INF/MANIFEST.MF")
        }
    }

    buildFeatures {
        buildConfig = true
    }

    lint {
        abortOnError = false
    }
}

dependencies {
    // GeckoView: motoru APK'ya gömer (WebView'e bağımlı değildir).
    abis.forEach { abi ->
        implementation("org.mozilla.geckoview:geckoview-$abi:$geckoVersion")
    }
}
