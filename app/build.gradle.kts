import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.you.plot.hilt)
    alias(libs.plugins.devtools.ksp)
    id("kotlin-parcelize")
    alias(libs.plugins.io.sentry)
}

val keystoreProperties = Properties()
val keystorePropertiesFile = project.file("keystore/key.properties")
if (keystorePropertiesFile.isFile) {
    keystorePropertiesFile.inputStream().use(keystoreProperties::load)
}

val localProperties = Properties()
val localPropertiesFile = rootProject.file("local.properties")
if (localPropertiesFile.isFile) {
    localPropertiesFile.inputStream().use(localProperties::load)
}

val releaseKeyAlias = keystoreProperties.getProperty("KEY_ALIAS")
    ?: keystoreProperties.getProperty("keyAlias")
val releaseKeyPassword = keystoreProperties.getProperty("KEY_PASSWORD")
    ?: keystoreProperties.getProperty("keyPassword")
val releaseStorePassword = keystoreProperties.getProperty("KEYSTORE_PASSWORD")
    ?: keystoreProperties.getProperty("storePassword")
val releaseStoreFilePath = keystoreProperties.getProperty("STORE_FILE")
    ?: keystoreProperties.getProperty("storeFile")
val releaseSigningAvailable = listOf(
    releaseKeyAlias,
    releaseKeyPassword,
    releaseStorePassword,
    releaseStoreFilePath
).all { !it.isNullOrBlank() } && project.file(releaseStoreFilePath.orEmpty()).isFile

android {
    compileSdk = 37
    namespace = "com.you.plot"

    defaultConfig {
        applicationId = "com.you.plot"
        versionCode = 6
        versionName = "1.0.6"
        minSdk = 26
        targetSdk = 37

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "OsmUserAgent", "\"${localProperties.getProperty("OSM_USER_AGENT") ?: ""}\"")
        buildConfigField("String", "SupabaseUrl", "\"${localProperties.getProperty("SUPABASE_URL") ?: ""}\"")
        buildConfigField("String", "SupabaseAnonKey", "\"${localProperties.getProperty("SUPABASE_ANON_KEY") ?: ""}\"")
        buildConfigField("String", "YouPlotWebUrl", "\"${localProperties.getProperty("YOUPLOT_WEB_URL") ?: ""}\"")
        buildConfigField("String", "GoogleWebClientId", "\"${localProperties.getProperty("GOOGLE_WEB_CLIENT_ID") ?: ""}\"")
    }

    signingConfigs {
        if (releaseSigningAvailable) {
            create("release") {
                keyAlias = requireNotNull(releaseKeyAlias)
                keyPassword = requireNotNull(releaseKeyPassword)
                storePassword = requireNotNull(releaseStorePassword)
                storeFile = project.file(requireNotNull(releaseStoreFilePath))
            }
        }
    }

    buildTypes {
        getByName("debug") {
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
            isDebuggable = true
        }
        getByName("release") {
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (releaseSigningAvailable) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    lint {
        disable += "NullSafeMutableLiveData"
    }

    sourceSets.getByName("androidTest").assets.directories.add("$projectDir/../core/database/schemas")
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
    }
}

sentry {
    org.set("futuristicken")
    projectName.set("youplot-android")
    includeSourceContext.set(true)
}

dependencies {
    // Core modules
    implementation(project(":core:common"))
    implementation(project(":core:data"))
    implementation(project(":core:database"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:domain"))
    implementation(project(":core:ui"))

    // Feature modules
    implementation(project(":feature:dashboard"))
    implementation(project(":feature:route"))
    implementation(project(":feature:plan"))
    implementation(project(":feature:tracker"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:extra"))
    implementation(project(":feature:startpoint"))
    implementation(project(":feature:trash"))

    // Android Room
    implementation(libs.androidx.room.runtime)

    // Navigation
    implementation(libs.compose.navigation)
    implementation(libs.compose.hilt.navigation)

    // Activity + Lifecycle
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.googleid)
    implementation(libs.androidx.lifecycle.runtime.ktx)

    // WorkManager — initialized in YouPlotApp with Hilt-provided Configuration
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    // Testing
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    androidTestImplementation(libs.androidx.room.testing)
    debugImplementation(libs.androidx.ui.test.manifest)
}
