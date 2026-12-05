# verification.md — Push-уведомления на всех платформах

**Дата:** 2026-12-05
**Задача:** «Реализуй push-уведомления на всех платформах через Fairbace».
**Согласованный объём:** mobile — существующий FCM/APNs без изменений кода;
Desktop — SSE `GET /v1/notifications/stream`; production APNs — внешний блокер
(нет Apple Developer-аккаунта). Превышение бюджета и публичный контракт
разрешены пользователем явно. Второй раунд — по требованию пользователя
«Выполни всё то, что нужно, чтобы был у нас пасс».

**Вердикт:** `pass`. Повторное ревью подтвердило закрытие трёх блокирующих
Major первого раунда; два новых Major второго раунда (перезапуск SSE на refresh
токена, ложное evidence-утверждение) исправлены и подтверждены follow-up
ревью. Остались только принятые долги, не блокирующие AC (см. §5, §6).

---

## 1. Checks

Все команды выполнены в `/Users/vyacheslav/dev/SyncClip`. Финальный лог:
`/private/var/folders/1r/xsj60hsn2qb_gtdzlb9kvvzc0000gn/T/opencode/syncclip-check-final4.log`.

| # | Команда | Exit | Результат |
|---|---|---|---|
| 1 | `make check` | **0** | client `./gradlew check` + backend `./gradlew check` (detekt/ktlint/тесты) |
| 2 | `make check-graph` | **0** | «Граф модулей корректен: 17 модулей с зависимостями, 82 зависимостей» |
| 3 | `make check-arch` | **0** | Konsist: слои, состояние, Compose |
| 4 | `cd syncclip-client && ./gradlew :app:androidApp:assembleDebug` | **0** | `BUILD SUCCESSFUL`, APK собран |
| 5 | `cd syncclip-client && ./gradlew :shared:network:compileKotlinIosArm64` | **0** | `BUILD SUCCESSFUL` (iOS ARM64) |

Первый прогон `make check` упал на ktlint нового route-теста (отступы
многострочного выражения). После форматирования `:server:feature:notifications:ktlintTestSourceSetCheck`
и `:server:feature:notifications:test` выполнены заново (exit 0), затем полный
`make check` — exit 0. Финальный лог фиксирует именно зелёный прогон.

JUnit XML (все 0 failures / 0 errors):

| Тест | tests |
|---|---|
| `NotificationStreamRouteTest` (реальный route, guest 403) | 1 |
| `NotificationStreamAccessTest` | 2 |
| `SseForbiddenBeforeStreamTest` | 1 |
| `NotificationHubTest` | 2 |
| `PushNotifierTest` | 2 |
| `NotificationStreamEventTest` (вектор JSON) | 2 |
| `NotificationStreamClientTest[jvm]` (и iOS-таргет) | 7 + 7 |
| `DesktopNotificationServiceTest` | 7 |
| `DesktopSecurityNotifierTest` | 1 |
| `DesktopNotificationPolicyTest` | 5 |
| `StatusPagesContentTypeTest` (401/404 при SSE-Accept) | 2 |
| **Итого уникальных** | **32** |

## 2. AC → evidence

### AC-1 — серверный контракт SSE

**Статус: выполнен.**

- `GET /v1/notifications/stream` объявлен в `ApiPaths.NOTIFICATIONS_STREAM`,
  зарегистрирован внутри `authenticate(JWT)` (`NotificationRoutes.kt`).
- Гость → `403`: SSE вынесен в `notificationStreamRoute`; route-scoped
  `createRouteScopedPlugin("NotificationStreamAccess") { onCall { … } }`
  выполняет `resolveContext` → `ensureNotificationStreamAccess` →
  `attributes.put` в фазе `Plugins`, **до** `call.respond(SSEServerContent)`.
  - Evidence: `NotificationStreamRouteTest` 1/1 — монтирует **реальную**
    `notificationStreamRoute`, `Accept: text/event-stream`, проверяет
    `403`, отсутствие `text/event-stream` в Content-Type и тело
    `forbidden_for_guest`. Удаление `.install(streamAccess)` или возврат
    проверки внутрь `sse { }` ломает этот тест.
  - `NotificationStreamAccessTest` 2/2: guest бросает `FORBIDDEN_FOR_GUEST`,
    permanent проходит.
  - `SseForbiddenBeforeStreamTest` 1/1 — дополнительная проверка порядка
    статусов (синтетический роут; основная регрессия — выше).
- Формат события: `event: notification`, `data` — `NotificationStreamEvent`
  (`type`, `title`, `body`, `data`). `NotificationStreamEventTest` 2/2 сверяет
  точную JSON-строку и decode с дефолтным `data = emptyMap()`.
- Heartbeat 20 с (`heartbeat { period = 20.seconds }`) — короче клиентского
  socket timeout 45 с.
- `Compression` исключает `text/event-stream`, чтобы gzip-прокси не буферизовал
  поток (`HttpPlugins.kt`).
- `StatusPages`: ошибки сериализуются `ServerJson` и отдаются `respondText` —
  иначе `Accept: text/event-stream` давал `406` вместо `403`. Покрыто
  `StatusPagesContentTypeTest` 2/2 (401 и 404, `application/json`, тело ошибки)
  и `SseForbiddenBeforeStreamTest`. Важно: HTTP-тесты, требующие БД,
  **skipped** без `TEST_DB_URL` (43 теста), поэтому «все error-тесты зелёные»
  было бы ложным утверждением.
- Инвентаризация путей: `ApiContractTest` обновлён (`/notifications/stream`),
  проходит в составе `make check`.

**Ограничение:** живого SSE-теста с реальным PostgreSQL нет (`TEST_DB_URL` не
задан). HTTP-тест 403 не требует БД; поток событий проверен юнит-тестами
hub/notifier/формата.

### AC-2 — fan-out и неизменность FCM

**Статус: выполнен.**

- `PushNotifier.notifyUserAwait` сначала `publishToHub(userId, message)`, затем
  `tokenStore.tokensFor(...)`; при пустых токенах возвращает `PushResult(0)`.
  - Evidence: `PushNotifierTest` 2/2: «publishes to hub when user has no fcm
    tokens», «publishes before querying fcm tokens».
- `NotificationHub.stream(userId)` фильтрует по userId; порядок событий
  сохраняется — `NotificationHubTest` 2/2.
- Оба триггера (`AuthService` ×2, `MasterPasswordService`) не менялись: они
  по-прежнему вызывают `PushNotifier`, который теперь дополнительно публикует
  в hub. FCM-отправка, retry, метрики и удаление invalid-токенов не изменены;
  SQL вынесен в `DatabaseFcmTokenStore` с той же `tx(...)`-семантикой.

### AC-3 — Desktop

**Статус: выполнен.**

- `NotificationStreamClient`: `client.sse(...)` с
  `requestTimeoutMillis = INFINITE`, внешний цикл переподключения 5→60 с;
  `CancellationException` пробрасывается; битый кадр не рвёт поток.
  - Evidence: `NotificationStreamClientTest` 7/7 (парсинг, unknown fields,
    чужие event, пустой data, битый JSON, backoff, цикл `[5s,10s,5s]` со
    сбросом после события).
- `DesktopNotificationService`: единый `collect` по `SessionState` с ключом
  `userId to isGuest`; подписка
  только для `SignedIn` и не-гостя; `SignedOut` отменяет поток; настройки
  читаются на каждое событие; ошибки чтения настроек логируются.
  - Evidence: `DesktopNotificationServiceTest` 7/7 — guest не подписывается,
    SignedIn получает событие, SignedOut прекращает доставку, `start`
    идемпотентен, выключенный `newDevice` подавляет уведомление, refresh
    access-токена не перезапускает поток, sign-out/sign-in перезапускает.
- `DesktopNotificationPolicy`: `new_device → newDevice`,
  `master_password_failed → failedSignIn`, неизвестный тип скрыт; звук только
  для показанного события. Evidence: 5/5.
- `DesktopSecurityNotifier`: `SystemTray`/`TrayIcon.displayMessage`, `beep` при
  sound; headless/без трея — no-op; ошибки ловятся и логируются.
  Evidence: `DesktopSecurityNotifierTest` 1/1 (no-tray ветка).
- DI: `SecurityNotifier` (Noop) в `core:di`, desktop-override в `Main.kt`;
  `NotificationStreamClient` и сервис — Koin-синглтоны; `start(appScope)`
  рядом с `SyncRuntime`.

### AC-4 — mobile

**Статус: выполнен в согласованном объёме; production APNs — BLOCKED внешне.**

- FCM/APNs-код не менялся: `git status --porcelain` не содержит
  `androidApp|iosApp|androidMain|iosMain` (0 файлов).
- Android: `:app:androidApp:assembleDebug` exit 0; `SyncClipMessagingService`
  в манифесте (`AndroidManifest.xml:55`) на месте.
- iOS: `:shared:network:compileKotlinIosArm64` exit 0 (7 тестов также прошли на
  `iosSimulatorArm64Test`); Swift-мост (`FirebaseBridge.swift`,
  `AppDelegate.swift`) не менялся; `UIBackgroundModes = remote-notification`;
  `aps-environment` в `iosApp.entitlements` = `development`.
- **Внешний блокер:** production APNs требует Apple Developer-аккаунта,
  подписанного устройства и `aps-environment=production`. В согласованный
  объём не входит.

### AC-5 — качество

**Статус: выполнен.** `make check` 0, `make check-graph` 0,
`make check-arch` 0 (см. §1).

### AC-6 — документация

**Статус: НЕ выполнен осознанно.** `docs/API_SPEC.yaml` не содержит
`/v1/notifications/stream`; `docs/` — human-owned (AGENTS: правка только по
прямой просьбе). Контракт зафиксирован в `ApiPaths`, DTO и тестах. Нужно
обновить спецификацию отдельно.

## 3. Найденные и исправленные дефекты

1. **Guest 403 был недостижим.** Проверка внутри `sse { }` выполнялась после
   `call.respond(SSEServerContent)`, т.е. после коммита 200. Перенесена в
   route-scoped `onCall`; добавлен HTTP-регрессионный тест **реального** route.
2. **406 вместо 403 при `Accept: text/event-stream`.** `StatusPages` использовал
   `call.respond`, ContentNegotiation не мог отдать JSON по SSE-Accept. Теперь
   ошибки сериализуются `ServerJson` и отдаются `respondText` с
   `application/json`. Покрыто `StatusPagesContentTypeTest` (401/404) и
   `SseForbiddenBeforeStreamTest`; HTTP-тесты с БД без `TEST_DB_URL` skipped.
3. **Клиентский гость.** `DesktopNotificationService` не подписывается для
   `session.isGuest`, чтобы не устраивать цикл переподключений на 403.
4. **Преждевременный сброс backoff.** `attempt` сбрасывался сразу после
   рукопожатия, поэтому повторные обрывы открытого потока всегда ждали 5 с.
   Теперь сброс только после полученного события; цикл покрыт тестом.
5. **gzip мог буферизовать SSE.** `Compression` исключает
   `ContentType.Text.EventStream`.
6. **SSE перезапускался на каждый refresh access-токена.** `collectLatest` по
   сырому `SessionState` рвал поток (потеря событий в окне 5 с). Заменено на
   ключ `userId to isGuest`; refresh подавляется, sign-out/sign-in
   перезапускает. Покрыто двумя новыми тестами.
7. **Ложное evidence-утверждение.** «Существующие тесты ошибок зелёные»
   исправлено: 43 HTTP-теста skipped без `TEST_DB_URL`; добавлен DB-free
   `StatusPagesContentTypeTest` на 401/404.

## 4. Изменённые файлы

38 файлов исходников: 19 отслеживаемых (+273/−27) и 19 новых (1293 строки:
backend 485, client 806), включая тесты и lockfile. Плюс два артефакта задачи.
Превышение бюджета разрешено пользователем.

**Сервер (24):** `libs.versions.toml`, `server/app/build.gradle.kts`,
`server/app/gradle.lockfile`, `ApplicationModule.kt`, `plugins/Sse.kt`,
`plugins/HttpPlugins.kt`, `plugins/StatusPages.kt`, `di/ServerModule.kt`,
`wiring/Routing.kt`, `ApiContractTest.kt`, `SseForbiddenBeforeStreamTest.kt`,
`StatusPagesContentTypeTest.kt`,
`contracts/ApiPaths.kt`, `dto/notification/NotificationStreamEvent.kt`,
`NotificationStreamEventTest.kt`, `core/push/NotificationHub.kt`,
`core/push/PushNotifier.kt`, `NotificationHubTest.kt`, `PushNotifierTest.kt`,
`feature/notifications/build.gradle.kts`, `feature/notifications/gradle.lockfile`,
`NotificationRoutes.kt`, `NotificationStreamAccessTest.kt`,
`NotificationStreamRouteTest.kt`.

**Клиент (14):** `shared/network/NotificationStreamClient.kt` + тест,
`SyncClipHttpClient.kt`, `shared/network/build.gradle.kts`,
`core/platform/SecurityNotifier.kt`, `core/di/PlatformServicesModule.kt`,
`app/desktopApp/DesktopSecurityNotifier.kt` + тест,
`DesktopNotificationService.kt` + тест, `DesktopNotificationPolicy.kt` + тест,
`Main.kt`, `app/desktopApp/build.gradle.kts`.

## 5. Риски и долги

1. **Hub in-memory, single instance, без replay.** Нет межнодового fan-out;
   при отсутствии подписчика событие теряется. История — `/notifications/unread`
   (retention 7 дней), но Desktop её пока не опрашивает.
2. **SSE не привязан к `SessionRegistry`.** После отзыва устройства поток
   продолжит получать security-события до переподключения (WS-сессии
   закрываются). Отдельный тикет; AC не блокирует.
3. **`exceptDeviceId` не применяется к SSE.** Инициатор `new_device` увидит
   событие (FCM исключает устройство). Нужно решение продукта.
4. **Нет живого SSE-теста с реальным сервером/БД.** `TEST_DB_URL` не задан;
   SSE-поток проверен юнит-тестами + HTTP-тестом 403.
5. **`StatusPages` — глобальное изменение.** Все ошибки теперь идут через
   `respondText`; тело и Content-Type сохранены, но это точка внимания при
   будущих изменениях сериализации.
6. **Трей-иконка.** Compose `Tray` не отдаёт `TrayIcon`; при раннем старте
   сервис создаёт свою — возможна вторая иконка.
7. **AWT из фонового потока.** `SystemTray`/`Toolkit` вызываются из
   `Dispatchers.Default`; используемые операции потокобезопасны, но GUI-инструменты
   могут предупреждать.
8. **iOS/Android настройки уведомлений.** iOS foreground/background и Android
   background игнорируют тумблеры — существующее поведение, вне объёма.
9. **Документация.** `docs/API_SPEC.yaml` отстаёт (human-owned).
10. **Production APNs.** Внешний блокер; `aps-environment=development`.

## 6. Reviewer

### Раунд 1 (read-only, `ses_dbadd3b43ffdoW6bXefmYDZD4D`): `fail`

Critical: 0. Major: (1) route-тест синтетический, не ловит удаление
`streamAccess`; (2) цикл реконнекта не покрыт, `attempt` сбрасывался слишком
рано; (3) нет тестов `DesktopNotificationService`/no-tray notifier; (4) SSE не
привязан к `SessionRegistry`; (5) hub теряет события без метрики.
Style: `publishToHub`, мёртвый `reconnectionTime`, глобальный `StatusPages`,
`Compression`, векторный тест DTO, настройки из flow.

### Раунд 2 (`ses_dba85f0eaffelxaWday9D6oBGY`): `pass`

Закрыты Major 1–3 первого раунда (см. §3 и AC-1/AC-3), а также style-пункты
`reconnectionTime`, `Compression`, векторный тест DTO. Ревьюер перезапустил
целевые тесты: `:app:desktopApp:test --rerun-tasks` и
`:server:app:test --rerun-tasks --tests *StatusPagesContentTypeTest` — зелёные.

Ревьюер нашёл два новых Major и оба закрыты:
1. **SSE перезапускался на refresh access-токена** (`collectLatest` по сырому
   `SessionState`): заменено на ключ `userId to isGuest`; refresh подавляется,
   `SignedOut → SignedIn` перезапускает. Тесты 7/7. Дополнительно
   `cancelAndJoin()` исключает кратковременное сосуществование подписок.
2. **Ложное evidence-утверждение** про «зелёные error-тесты»: исправлено,
   43 HTTP-теста skipped без `TEST_DB_URL`; добавлен DB-free
   `StatusPagesContentTypeTest` 2/2.

Follow-up ревью: **`pass`**, новых блокирующих дефектов нет. Замечания
`cancelAndJoin` и мёртвая KDoc-ссылка на `collectLatest` исправлены после
ревью; повторный `make check` — exit 0.

Major 3 первого раунда остаётся осознанным долгом (SSE не привязан к
`SessionRegistry`; hub in-memory/no replay/`exceptDeviceId`) — не блокирует AC,
нужен отдельный тикет. Style-пункты (глобальный `StatusPages`, happy-path SSE,
`publishToHub`, tray-иконка) не блокируют вердикт.

## 7. Бюджет

Лимит 30 мин / 15 файлов / 400 строк превышен: 38 файлов, 1293 новые строки
плюс 273 в отслеживаемых. Пользователь разрешил превышение явно
(«Разрешить превышение бюджета»). Работа велась двумя независимыми
Gradle-сборками; внешних зависимостей, кроме согласованного `ktor-server-sse`,
нет.
