import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

// La llave de la versión oficial no está en el repositorio (ver README). Sin ella, «release» sale sin firmar.
val llave = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use(::load)
}

android {
    namespace = "tv.kumikitv.app"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        applicationId = "tv.kumikitv.app"
        minSdk = 24
        targetSdk = 36
        versionCode = 110
        versionName = "1.1.0"
        // Dónde mirar si hay una versión nueva (ver README). Vacío: no busca. Las de prueba no se actualizan
        // con la oficial; para probarlo: -Pversiones=http://mi-computadora:8000/version.json
        manifestPlaceholders["versiones"] = providers.gradleProperty("versiones").getOrElse("")
    }
    signingConfigs {
        if (!llave.isEmpty) create("oficial") {
            storeFile = file(llave.getProperty("archivo"))
            storePassword = llave.getProperty("clave")
            keyAlias = llave.getProperty("alias")
            keyPassword = llave.getProperty("clave")
        }
    }
    buildTypes {
        debug {
            applicationIdSuffix = ".prueba"
            versionNameSuffix = "-prueba"
        }
        release {
            signingConfig = signingConfigs.findByName("oficial")
            manifestPlaceholders["versiones"] =
                "https://raw.githubusercontent.com/jefth1/Kumiki_TV_APPS/main/movil/version.json"
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        // Igual que la versión final (optimizada), pero firmada con la
        // llave de prueba: se instala encima de la versión de prueba sin borrar la sesión.
        create("rapida") {
            initWith(getByName("release"))
            manifestPlaceholders["versiones"] = providers.gradleProperty("versiones").getOrElse("")
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".prueba"
            versionNameSuffix = "-prueba"
            matchingFallbacks += "release"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        // Cada prueba abre la app completa: se reparten entre varios procesos.
        unitTests.all {
            it.maxParallelForks = 3
            it.maxHeapSize = "1500m"
        }
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.coil.compose)
    implementation(libs.coil.network)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.lifecycle.runtime)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.hls)
    implementation(libs.media3.ui)
    implementation(libs.media3.cast)
    implementation(libs.cast.framework)
    implementation(libs.serialization.json)
    implementation(libs.coroutines.android)

    // Audio de canales (MP2), Dolby (AC3/E-AC3) y otros que el celular no trae. LGPL: ver ffmpeg/.
    implementation(project(":ffmpeg"))
    debugImplementation(libs.compose.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.test)
}
