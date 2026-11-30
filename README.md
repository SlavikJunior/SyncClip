# SyncClip

Кроссплатформенное приложение для мгновенной и безопасной синхронизации буфера обмена между личными устройствами с E2EE-шифрованием.

[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.21-blue.svg)](https://kotlinlang.org)
[![KMP](https://img.shields.io/badge/Kotlin_Multiplatform-2.4.21-blue.svg)](https://kotlinlang.org/docs/multiplatform.html)
[![Compose](https://img.shields.io/badge/Compose_Multiplatform-1.12.2-green.svg)](https://www.jetbrains.com/lp/compose-multiplatform/)
[![License](https://img.shields.io/badge/License-Proprietary-red.svg)]()

---

## 🎯 Обзор

SyncClip автоматически синхронизирует текстовый буфер обмена между вашими устройствами:
- 📱 **Android** — автоматический захват, Share Sheet, Quick Settings Tile
- 🍎 **iOS** — автоматический захват при активном приложении, Share Extension с немедленной E2EE-отправкой (fallback — очередь в App Group)
- 💻 **Desktop** (Windows, macOS, Linux) — трей со статусом и паузой, автозапуск, глобальный `Ctrl/Cmd+Shift+V`, захват при скрытом окне

**Ключевые особенности:**
- 🔒 **E2EE (AES-256-GCM)** — сервер не видит содержимое буфера; ключ из мастер-пароля (PBKDF2 100k) и canary
- ☁️ **WAN Relay** — WebSocket `/v1/sync`, офлайн-очередь, ACK, реконнект с backoff
- ⚡ **LAN P2P** — mDNS/NSD, параллельный unicast, ACK ≤ 300 мс, fallback на сервер
- 📝 **Локальная история** — настраиваемые лимиты (5–200 записей, 1 ч–30 дней, 1–100 МБ), закрепление, поиск
- 🏷 **Категории/теги** — пресеты и кастомные, фильтр истории и пикер в детали
- 🙈 **Privacy mode** — маска текста до тапа (3 секунды), копирование работает
- 📊 **Статистика и дубликаты** — агрегаты Room, график 7 дней, очистка повторов
- ⌨️ **Desktop shortcuts** — `Ctrl/Cmd+Shift+V`, `Ctrl/Cmd+F`, `Ctrl/Cmd+1…9`, `Ctrl/Cmd+P`, `Delete`, `Esc`
- ⏱ **Автовыход и пауза** — 15/30/60 минут бездействия, пауза синхронизации 15 мин / 1 час
- 🔐 **Гостевой доступ** — QR-приглашение на 1 час и обмен токена на гостевую сессию
- 🔕 **Offline режим** — остановка синхронизации одним кликом
- 🔄 **Авто-refresh токена** — `401` на REST повторяется после ротации пары, WebSocket переподключается отдельно
- 🔐 **Защита мастер-пароля** — остаток попыток и таймер блокировки (3/5 мин → 3/5 мин → 3/2 ч), без запросов во время lockout

---

## 🏗️ Архитектура

### High-Level Overview

```
┌─────────────┐         ┌─────────────┐         ┌─────────────┐
│   Desktop   │◄───────►│   Android   │◄───────►│     iOS     │
│   Client    │  LAN P2P│   Client    │  LAN P2P│   Client    │
└──────┬──────┘         └──────┬──────┘         └──────┬──────┘
       │                       │                       │
       │         WebSocket (WAN Relay)                 │
       │                       │                       │
       └───────────────────────┼───────────────────────┘
                               │
                        ┌──────▼──────┐
                        │ Ktor Server │
                        │  WebSocket  │
                        │   Relay +   │
                        │   Offline   │
                        │    Queue    │
                        └──────┬──────┘
                               │
                        ┌──────▼──────┐
                        │ PostgreSQL  │
                        └─────────────┘
```

### Клиентская архитектура (Clean Architecture + MVI)

```
┌─────────────────────────────────────────────────────────┐
│                   Presentation Layer                    │
│         (Compose UI + ViewModels MVI)                   │
├─────────────────────────────────────────────────────────┤
│                    Domain Layer                         │
│            (Use Cases, Business Logic)                  │
├─────────────────────────────────────────────────────────┤
│                     Data Layer                          │
│  (Repositories, Room, DataStore, Ktor Client, Kache)   │
└─────────────────────────────────────────────────────────┘
```

---

## 📋 Захват буфера

Конвейер реализован в `:core:clipboard` + `:feature:sync:impl`:

```
системный буфер → SystemClipboard (Android listener / iOS changeCount / AWT)
    → ClipboardGateway: пустой текст, 512 КиБ, эхо собственной вставки, дубли
    → debounce 100 мс → Room (история) → исходящий поток (только в Online)
```

- **Android:** `ClipboardManager.addPrimaryClipChangedListener`; Android 10+ отдаёт
  буфер только приложению с фокусом — фоновый захват не делаем (запрещено
  паспортом, §5.4).
- **iOS:** опрос `UIPasteboard.changeCount` каждые 400 мс; iOS 14+ показывает
  системную плашку при чтении — работает при активном приложении.
- **Desktop:** опрос AWT-буфера каждые 300 мс (`FlavorListener` ненадёжен).
- **Входящий текст** обрабатывает `DefaultClipboardIncomingSink`: дедупликация по
  `eventId`, запрет вставки в течение 500 мс после локального копирования, учёт
  тумблеров Online/авто-вставки; доставка — LAN TCP или WAN WebSocket.

Проверка:

```bash
cd syncclip-client
./gradlew :core:clipboard:jvmTest        # правила + реальный буфер macOS/Windows/Linux
./gradlew :core:clipboard:iosSimulatorArm64Test  # очередь Share Extension (pending/sent)
./gradlew :shared:crypto:jvmTest         # векторы NIST + сверка с javax.crypto
./gradlew :shared:network:jvmTest        # exp из JWT, авто-refresh по 401 (MockEngine)
./gradlew :core:di:jvmTest                # DI-граф без циклов, refresh через SessionRefresher
./gradlew :core:lan:jvmTest              # кадры + TCP loopback; mDNS: SYNCCLIP_MDNS_TEST=1
./gradlew :core:datastore:jvmTest        # ключ 600/hydrate, лимиты истории и диапазоны
./gradlew :feature:auth:impl:jvmTest     # canary, refresh, Desktop email/пароль
./gradlew :feature:history:impl:jvmTest  # история, вытеснение по настройкам
./gradlew :feature:settings:impl:jvmTest # устройства, тема, лимиты истории FR-4.3
./gradlew :app:common:jvmTest            # таймер блокировки мастер-пароля FR-1.4
./gradlew :feature:sync:impl:jvmTest     # конвейер, LAN+WAN транспорт, два клиента
./gradlew :core:database:jvmTest         # миграции 1→2→3, перф-бюджеты 1000 записей
./gradlew :app:desktopApp:test           # глобальный хоткей Ctrl/Cmd+Shift+V
```

Проверка QR-приглашения внешним декодером (macOS, CoreImage):

```bash
cd syncclip-client
./gradlew :feature:settings:impl:jvmTest --tests '*QrEncoderTest*'
swift scripts/verify-qr.swift feature/settings/impl/build/qr/qr-short.png
```

E2E против настоящего сервера (нужны Docker и PostgreSQL — см. `docs/DATA_FLOWS.md`, раздел 3.4):

```bash
SYNCCLIP_E2E_URL=http://localhost:18080 ./gradlew :feature:sync:impl:jvmTest --tests '*BackendRelayE2eTest*'
SYNCCLIP_E2E_URL=http://localhost:18080 ./gradlew :feature:sync:impl:jvmTest --tests '*MasterPasswordLockoutE2eTest*'
SYNCCLIP_E2E_URL=http://localhost:18080 ./gradlew :feature:auth:impl:jvmTest --tests '*DesktopPasswordAuthE2eTest*'
SYNCCLIP_E2E_URL=http://localhost:18080 ./gradlew :feature:auth:impl:jvmTest --tests '*BackendTokenRefreshE2eTest*'
```

---

## 🔒 Безопасность

### E2EE Flow (реализовано)

1. **Разблокировка:**
   ```
   Мастер-пароль → PBKDF2-HMAC-SHA256(salt=userId, 100k) → ключ 32 Б
   → GET /v1/auth/canary → AES-GCM-decrypt → проверка "syncclip-canary-"
   (первое устройство: canary создаётся через POST /v1/auth/canary)
   ```
   Ключ сохраняется в защищённом хранилище: Android Keystore (envelope AES/GCM),
   iOS Keychain, Desktop — файл `~/.syncclip/e2ee.key` с правами `rw-------`.
   Повторный ввод мастер-пароля нужен только на новом устройстве.

2. **Отправка пакета:**
   ```
   Текст → AES-256-GCM → Base64(IV 12 + ciphertext + tag 16) = encryptedPayload
   payloadHash = SHA-256(открытый текст, hex)
   SYNC_EVENT {eventId, originDeviceId, encryptedPayload, payloadHash, timestamp}
   ```

3. **Получение пакета:**
   ```
   decrypt(encryptedPayload) → SHA-256(текст) == payloadHash?
   дедупликация eventId (5 мин) → история → авто-вставка → ACK
   ```

Криптография — `:shared:crypto` на чистом Kotlin (CryptoKit недоступен из
Kotlin/Native, javax.crypto — только JVM/Android). На JVM она сверяется с
`javax.crypto` на 50 случайных пакетах и векторах NIST.

**Что сервер НЕ знает:**
- ❌ Содержимое текста (только зашифрованный payload)
- ❌ Мастер-пароль или ключ E2EE
- ❌ История буфера (хранится только локально)

---

## 🚀 Стек технологий

### Клиент (syncclip-client)

| Категория | Технология                                          |
|-----------|-----------------------------------------------------|
| **Язык** | Kotlin 2.4.21+                                      |
| **UI** | Compose Multiplatform 1.12.2                        |
| **Архитектура** | Clean Architecture + MVI                            |
| **DI** | Koin                                                |
| **Сеть** | Ktor Client (HTTP/WebSocket)                        |
| **БД** | Room KMP 2.8.5                                      |
| **Настройки** | Jetpack DataStore (Preferences)                     |
| **Кэш** | io.github.slavikjunior.kache                        |
| **Авторизация** | Firebase Auth (Email/Password, Google) → JWT сервера; Desktop — серверный email/пароль (`AUTH_PROVIDER=both`) |
| **Push** | Firebase Cloud Messaging (Android, iOS)             |
| **Криптография** | AES-256-GCM + PBKDF2-HMAC-SHA256 + SHA-256 (`:shared:crypto`, чистый Kotlin) |
| **Транспорт** | WAN: Ktor Client WebSockets `/v1/sync`; LAN: TCP-unicast с ACK и fallback на сервер |
| **LAN Discovery** | mDNS/NSD (Android NsdManager, Apple NSNetService, JmDNS) |

### Сервер (syncclip-backend)

| Категория | Технология |
|-----------|---------|
| **Язык** | Kotlin 2.4.21 |
| **Фреймворк** | Ktor 3.6.1 (Netty) |
| **БД** | PostgreSQL 16+ |
| **ORM** | Exposed 1.6.1 |
| **Авторизация** | JWT (ktor-auth-jwt) |
| **Push** | Firebase Cloud Messaging (Admin SDK) |
| **Мониторинг** | Micrometer + Prometheus |

---

## 📦 Структура репозитория

Репозиторий — контейнер с двумя независимыми Gradle-проектами:

```
SyncClip/                  # корень: общие файлы, без Gradle-сборки
├── syncclip-client/       # KMP-клиент (Android, iOS, Desktop)
├── syncclip-backend/      # Ktor-сервер (JVM)
├── docs/                  # общая документация (PASSPORT, ARCHITECTURE, ADR)
├── .github/               # CI (backend.yml)
├── .opencode/             # конфигурация агентов
├── Makefile               # make check — проверки обоих проектов
└── README.md
```

Каждый проект открывается в IDE отдельно и имеет собственные `settings.gradle.kts`,
`gradle/`, `build-logic/`, `local.properties`, `.idea/`, `.gradle/`.

### syncclip-client

```
syncclip-client/
├── :shared                    # Общий код для всех платформ
│   ├── :model                # Модели и маршруты (ClipboardPayload, Device, NavKey)
│   ├── :network              # Единственная точка создания Ktor-клиента (+ WebSocket)
│   └── :crypto               # AES-256-GCM, PBKDF2, SHA-256 (чистый Kotlin + CSPRNG)
├── :core                      # Инфраструктурный слой
│   ├── :clipboard            # Системный буфер: Android/iOS/JVM, эхо, лимит 512 КиБ
│   ├── :lan                  # LAN P2P: mDNS/NSD, TCP-сервер/клиент, кадры
│   ├── :database             # Room KMP (история, избранное, категории, статистика, отложенные изменения)
│   ├── :datastore            # DataStore (сессия, deviceId, лимиты, тема, приватность, пауза, автовыход)
│   ├── :archive              # Экспорт/импорт истории: JSON/CSV, лимит 1000 записей
│   ├── :platform             # Контракты платформы: файловый диалог, биометрия, уведомления
│   ├── :firebase             # Firebase Auth + FCM (Android SDK / iOS Swift-мост)
│   ├── :cache                # Kache wrapper
│   ├── :designsystem         # Тема (включая Random), шрифт, компоненты Compose
│   ├── :di                   # Koin-модули (composition root)
│   └── :architecture-tests   # Konsist-проверки инвариантов
├── :feature                   # Feature-модули (MVI), у каждой api/impl
│   ├── :auth                 # Вход через Firebase → JWT сервера
│   ├── :sync                 # Захват буфера, статус, дедупликация, адресная отправка
│   ├── :history              # История, поиск, избранное, категории, приватность, отправка на устройство
│   └── :settings             # Устройства, тема, статистика, дубликаты, гости, архив
└── :app                       # Платформенные точки входа
    ├── :common               # Общий Compose-shell и composition root
    ├── :androidApp           # Application, MainActivity, FCM-сервис
    ├── :iosApp               # SwiftUI-обёртка
    └── :desktopApp           # Compose Desktop main
```

### syncclip-backend

```
syncclip-backend/
├── server/contracts            # DTO, ErrorCode, WS-сообщения, порты
├── server/core/{config,security,database,auth,push}
├── server/feature/{auth,devices,sync,notifications}
└── server/app                  # Main, Ktor-плагины, Koin, health, метрики, jobs
```

---

## 🎯 Roadmap

### MVP (Must Have) — закрыт 2026-11-29

- [x] Документация (PASSPORT.md, ARCHITECTURE.md, ADR)
- [x] Клиент: авторизация через Firebase Auth (Email/Password) → JWT сервера
- [x] Клиент: FCM-токен и регистрация на сервере (`POST /fcm/register`)
- [x] Клиент: захват буфера (Android/iOS/Desktop), защита от эха, лимит 512 КиБ
- [x] Клиент: локальная история (Room KMP, вытеснение, поиск, pin)
- [x] Клиент: тумблеры Online/Offline и авто-вставки (DataStore)
- [x] Клиент: E2EE (мастер-пароль, PBKDF2, canary, AES-256-GCM)
- [x] Клиент: WAN-транспорт (WebSocket `/v1/sync`, ACK, backoff, canary)
- [x] Клиент: LAN P2P (mDNS/NSD + параллельный unicast, ACK ≤ 300 мс, fallback)
- [x] Клиент: Android Share Sheet, Quick Settings Tile, iOS Share Extension (немедленная отправка через общий Keychain + App Group)
- [x] Сервер: REST API (auth, devices, pending packets)
- [x] Сервер: WebSocket Relay + офлайн-очередь
- [x] Сервер: FCM-уведомления (неудачные попытки входа)
- [x] Desktop: системный трей, автозапуск, глобальный хоткей

### Phase 2 (Should Have) — реализовано 2026-11-29

- [x] Гибкие настройки уведомлений (US-009): 5 тумблеров, локальные push-политики
- [x] Мультиязычность RU/EN (US-010): 100% строк, все модули
- [x] Настройка шрифта (US-011): 4 шага, множитель типографики
- [x] Темы: Aqua, Winter, Monochrome, Dynamic, Random (US-012…US-015), сохранение в DataStore
- [x] Отправка на конкретное устройство (US-016): FAB + `targetDeviceIds`
- [x] Избранное (US-017), swipe-to-pin (US-019), double-tap copy (US-020)
- [x] Экспорт/импорт истории JSON/CSV (US-018/US-024), лимит 1000 записей
- [x] Автоочистка чувствительных данных (US-021): эвристика + TTL 5 минут
- [x] Биометрическая блокировка (US-022): Android Keyguard, iOS LocalAuthentication
- [x] Пауза синхронизации на 15 мин / 1 час (`pauseUntilMillis`)
- [ ] Unit-тесты: измерение покрытия (сейчас 800+ тестов, падений 0) — CI-метрика
- [ ] E2E-тесты на реальных устройствах — метрика внедрения

### Phase 3 (Could Have) — реализовано 2026-11-29

- [x] Категории/теги (US-023): Room v3, многие-ко-многим, фильтр и пикер
- [x] Импорт истории (US-024): JSON/CSV, дубли по id пропускаются
- [x] QR-код и гостевой доступ (US-025): приглашение, QR, обмен токена
- [x] Keyboard shortcuts Desktop (US-026): глобальный + внутренние, таблица в настройках
- [x] Privacy mode (US-027): маска текста, раскрытие на 3 секунды
- [x] Session timeout (US-028): 15/30/60 минут, стирание сессии и ключа
- [x] Статистика (US-029): агрегаты Room, график 7 дней на Canvas
- [x] Поиск и удаление дубликатов (US-030)
- ⚪ Синхронизация изображений и Premium — вне Phase 3, без апрува не начинаются

---

## 🧪 Разработка

### Требования

- **JDK:** 21+
- **Kotlin:** 2.4.21
- **Android Studio:** Ladybug | 2024.2.1+
- **Xcode:** 15+ (для iOS)
- **PostgreSQL:** 16+ (для локальной разработки сервера)

### Открытие в Android Studio / IntelliJ IDEA

Корень репозитория открывается как один workspace с двумя **linked Gradle-проектами**:

1. `File → Open` → каталог `SyncClip` (корень).
2. Если проекты не подхватились автоматически: окно **Gradle** → `+` → **Link Gradle Project** → `syncclip-client`, затем `syncclip-backend`.
3. **Sync Project with Gradle Files**.

В дереве появятся оба проекта: `syncclip-client` (Android/iOS/Desktop-приложения, модуль `:app:androidApp`) и `syncclip-backend` (Ktor-сервер, модуль `:server:app`). Настройка хранится в локальном `.idea/` и в git не входит — на новой машине шаги 2–3 нужно повторить.

Готовые конфигурации запуска: `androidApp` (модуль `SyncClip.app.androidApp`), `desktopApp`, `backend`, `iosApp`.

Если дерево проекта выглядит неверно (виден весь домашний каталог, старые модули, ошибки `Module not specified`): закрыть IDE, выполнить `make ide-reset`, открыть корень заново и сделать Sync. Команда удаляет модель проекта (`workspace.xml`, `.iml`, кэш модели IDE), но сохраняет привязку Gradle-проектов (`gradle.xml`) и run-конфигурации.

### Запуск клиента

```bash
cd syncclip-client

# Android
./gradlew :app:androidApp:assembleDebug
./gradlew :app:androidApp:installDebug

# Адрес сервера на реальном устройстве (эмулятор видит хост как 10.0.2.2
# автоматически). Значение — на этапе сборки, после смены нужен rebuild:
./gradlew :app:androidApp:installDebug -Psyncclip.apiBaseUrl=http://192.168.1.10:8080

# iOS (через Xcode, проект генерируется XcodeGen)
cd app/iosApp && xcodegen generate && open iosApp.xcodeproj

# Desktop: вход по email/паролю через сервер (Firebase на JVM недоступен),
# трей, автозапуск, Ctrl/Cmd+Shift+V.
# Адрес сервера по умолчанию https://51-38-100-102.sslip.io; локальный
# сервер задаётся через SYNCCLIP_API_BASE_URL=http://localhost:8080.
./gradlew :app:desktopApp:run
./gradlew :app:desktopApp:createDistributable  # упакованное приложение
```

### Запуск сервера

```bash
cd syncclip-backend

# Запуск PostgreSQL (Docker)
docker run -d --name syncclip-db \
  -e POSTGRES_PASSWORD=syncclip \
  -e POSTGRES_DB=syncclip \
  -p 5432:5432 postgres:16

# Запуск сервера
./gradlew run
```

---

## 📄 Лицензия

Proprietary — все права защищены. Проект предназначен для личного использования автора.
