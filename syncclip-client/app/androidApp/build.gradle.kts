plugins {
    id("convention.android.application")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
    alias(libs.plugins.google.services)
}

/**
 * Адрес сервера для реального устройства: эмулятор видит хост как `10.0.2.2`,
 * а телефон так до Mac не достучится. Пустое значение оставляет дефолт
 * `ApiEndpoint.android.kt` — поведение без флага не меняется.
 */
val apiBaseUrl: String = providers.gradleProperty("syncclip.apiBaseUrl")
    .orNull
    ?.trim()
    .orEmpty()

android {
    namespace = "io.github.slavikjunior.syncclip.app.android"

    defaultConfig {
        applicationId = "io.github.slavikjunior.syncclip"
        versionCode = 3
        versionName = "1.2.0"
        // Строка в BuildConfig, а не ресурс: значение нужно composition root
        // (Koin) и не должно попадать в UI/локализацию.
        buildConfigField(
            "String",
            "API_BASE_URL",
            "\"${apiBaseUrl.replace("\\", "\\\\").replace("\"", "\\\"")}\"",
        )
    }

    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    implementation(project(":app:common"))
    implementation(project(":feature:sync:api"))
    implementation(project(":core:firebase"))
    // Платформенные контракты Phase 2: диалог файлов, биометрия, уведомления.
    implementation(project(":core:platform"))
    implementation(project(":core:datastore"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.koin.android)

    // BOM выравнивает firebase-auth и firebase-messaging; версии пакетов — в нём.
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.messaging)

    debugImplementation(compose.uiTooling)
}
