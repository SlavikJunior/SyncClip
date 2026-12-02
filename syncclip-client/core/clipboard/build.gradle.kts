plugins {
    id("convention.kmp.library")
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            // Журнал рантайма (AppLog) — только контракт, платформенные sink'и
            // подключает точка входа.
            implementation(project(":core:platform"))
        }
    }
}

/**
 * Доступ к системному буферу обмена.
 *
 * Модуль инфраструктурный: контракт и правила (эхо, лимит размера, дедупликация)
 * живут в `commonMain`, платформенные реализации — в `androidMain`, `iosMain`,
 * `jvmMain`. Фичи видят только [io.github.slavikjunior.syncclip.core.clipboard.ClipboardGateway].
 */
