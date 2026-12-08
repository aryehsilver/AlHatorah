import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    // Only the home-screen widget uses Compose (through Glance); the app itself is plain views.
    alias(libs.plugins.kotlin.compose)
}

// site.properties holds everything that changes from one wrapped site to the next.
val site = Properties().apply { rootProject.file("site.properties").inputStream().use { load(it) } }
fun site(key: String): String = site.getProperty(key)?.trim() ?: error("site.properties has no $key")
fun site(key: String, default: String): String = site.getProperty(key)?.trim()?.takeIf { it.isNotEmpty() } ?: default
fun javaString(value: String) = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

// "https://www.example.com/path" and "Example.com" both become "example.com"-style host names.
val internalHosts = site("internalHosts").split(',')
    .map { it.trim().lowercase().substringAfter("://").substringBefore('/').substringBefore(':') }
    .filter { it.isNotEmpty() }

// Release signing. keystore.properties (git-ignored) points at the key the store build is signed
// with; it has to be the same key the MAUI build used for this app to install over it:
//   storeFile=C:/path/to/key.keystore
//   storePassword=...
//   keyAlias=...
//   keyPassword=...
// Without it (or with the password left blank), release builds fall back to the debug key.
val signingProps = rootProject.file("keystore.properties").takeIf { it.exists() }?.let { file ->
    Properties().apply { file.inputStream().use { load(it) } }
}?.takeIf { !it.getProperty("storePassword").isNullOrBlank() }

android {
    namespace = "com.alldev.sitewrapper"
    compileSdk {
        version = release(37)
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = site("applicationId")
        minSdk {
            // The MAUI build's minimum.
            version = release(30)
        }
        targetSdk {
            version = release(37)
        }
        versionCode = site("versionCode").toInt()
        versionName = site("versionName")

        manifestPlaceholders["appName"] = site("appName")
        manifestPlaceholders["deepLinkHost"] = site("deepLinkHost")
        resValue("color", "brand", site("brandColor"))
        resValue("color", "accent", site("accentColor", site("brandColor")))
        buildConfigField("String", "PREFS_KEY_PREFIX", javaString(site("prefsKeyPrefix", "ST")))
        buildConfigField("String", "START_URL", javaString(site("startUrl")))
        buildConfigField("String[]", "INTERNAL_HOSTS", internalHosts.joinToString(", ", "{", "}") { javaString(it) })
        buildConfigField("boolean", "ALLOW_URL_EDIT", site("allowUrlEdit").toBoolean().toString())
    }

    signingConfigs {
        if (signingProps != null) {
            create("store") {
                storeFile = file(signingProps.getProperty("storeFile"))
                storePassword = signingProps.getProperty("storePassword")
                keyAlias = signingProps.getProperty("keyAlias")
                keyPassword = signingProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        getByName("debug") {
            // Installs beside the store build (signed with another key) instead of clashing with
            // it, so testing never means uninstalling the real app and losing its logins.
            applicationIdSuffix = ".debug"
            manifestPlaceholders["appName"] = site("appName") + " (debug)"
        }
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (signingProps != null) "store" else "debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
        resValues = true
        compose = true
    }
}

dependencies {
    implementation(libs.androidx.activity)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.swiperefreshlayout)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.work.runtime)
}
