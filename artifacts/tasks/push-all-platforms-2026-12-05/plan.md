# plan.md — Push-уведомления на всех платформах

**Дата:** 2026-12-05
**Задача:** «Реализуй push-уведомления на всех платформах через Fairbace».
**Профиль:** feature. Бюджет 30 мин / 15 файлов / 400 строк — превышение разрешено
пользователем явно.

**Согласованный объём (ответы пользователя):**
> «Полный объём, Android/iOS hardening (production APNs, доводка, desktop - sse»
> «Разрешить превышение бюджета и публичный контракт GET /v1/notifications/stream
> + зависимость ktor-*-sse … вместо APNs на iOS можно ведь тоже FCM взять?»
> «Хорошо, а через SSE на iOS можно реализовать?»
> «О'кей, приступай к реализации.»
> «Выполни всё то, что нужно, чтобы был у нас пасс.»

Итоговое решение: mobile — существующий FCM/APNs (код транспорта не меняется);
Desktop — новый SSE-канал `GET /v1/notifications/stream`; SSE также является
foreground/in-app каналом, но не заменой APNs (iOS в фоне приостанавливает
приложение и рвёт сокеты). Production APNs остаётся внешним блокером: нет
Apple Developer-аккаунта и подписанного устройства.

---

## 1. Архитектурное решение

```
AuthService.newDevice ─┐
MasterPasswordService ─┴─> PushNotifier.notifyUserAwait
                              ├─ NotificationHub.publish(userId, message)   (до FCM)
                              └─ FCM (как раньше; токенов нет → delivered=0)
                                        │
GET /v1/notifications/stream (JWT) ─────┘  SSE: event=notification, heartbeat 20s
        │
        ├─ Desktop: NotificationStreamClient → DesktopNotificationService
        │            → DesktopNotificationPolicy (newDevice/failedSignIn/sound)
        │            → DesktopSecurityNotifier (SystemTray)
        └─ mobile: не подключается; FCM/APNs без изменений
```

Почему hub в `core:push`, а не в `feature:notifications`: `PushNotifier` уже
живёт в `core:push` и не должен зависеть от фичи; фича получает hub как
Koin-синглтон. Направление зависимостей (INV-01…03) сохранено.

Почему публикация до проверки FCM-токенов: Desktop не регистрирует FCM-токен,
но обязан получать security-события.

### Публичный контракт (согласован)

`GET /v1/notifications/stream`
- `Authorization: Bearer <jwt>`; гость → `403 FORBIDDEN_FOR_GUEST` **до** коммита
  SSE-ответа (route-scoped plugin в фазе `Plugins`, не внутри `sse { }`).
- `Content-Type: text/event-stream`.
- Событие: `event: notification`, `data: {"type","title","body","data"}`;
  `type` ∈ `new_device` | `master_password_failed`.
- Heartbeat: SSE-comment каждые 20 с (клиентский socket timeout 45 с).
- Переподключение — клиентское, с экспоненциальным backoff 5→60 с; попытка
  сбрасывается только после полученного события.
- Gzip для `text/event-stream` исключён (`Compression.excludeContentType`).

## 2. AC и проверки

| ID | Критерий | Команда/доказательство |
|---|---|---|
| **AC-1** | Сервер: SSE под JWT, гость получает 403 до потока, формат события и heartbeat соответствуют контракту; регрессия покрывает реальный route | `:server:feature:notifications:test` (`NotificationStreamRouteTest`, `NotificationStreamAccessTest`), `:server:app:test`, `:server:contracts:test`, `ApiContractTest` |
| **AC-2** | `PushNotifier` публикует в hub до работы с FCM; hub фильтрует по `userId`; FCM send/retry/metrics не изменены | `:server:core:push:test` (`PushNotifierTest`, `NotificationHubTest`) |
| **AC-3** | Desktop: SSE-клиент парсит `notification` и переподключается с backoff; сервис активен только для `SignedIn` не-гостя; политика учитывает `newDevice`/`failedSignIn`/`sound`; без трея — no-op | `:shared:network:jvmTest`, `:app:desktopApp:test`, `:core:di:jvmTest`, компиляция |
| **AC-4** | Mobile: FCM/APNs-транспорт не сломан; Android собирается, iOS shared-код компилируется; production APNs — внешний блокер | `:app:androidApp:assembleDebug`, `:shared:network:compileKotlinIosArm64`, инспекция |
| **AC-5** | Качество: полные проверки проекта зелёные | `make check`, `make check-graph`, `make check-arch` |
| **AC-6** | Документация публичного контракта обновлена | **Не выполняется осознанно:** `docs/` — human-owned; расхождение зафиксировано |

## 3. Изменённые файлы (факт)

**38 файлов исходников:** 19 отслеживаемых (+273/−27) и 19 новых (1293 строки),
включая тесты и lockfile. Плюс два артефакта задачи в `artifacts/`.
Превышение бюджета разрешено пользователем явно.

**Сервер (24 файла):**
- Сборка/контракт: `gradle/libs.versions.toml`, `server/app/build.gradle.kts`,
  `app/gradle.lockfile`, `feature/notifications/build.gradle.kts` + lockfile,
  `contracts/.../ApiPaths.kt`,
  `contracts/.../dto/notification/NotificationStreamEvent.kt` + тест.
- Поток: `core/push/NotificationHub.kt` + тест, `core/push/PushNotifier.kt`
  (+ `FcmTokenStore`/`DatabaseFcmTokenStore`) + тест,
  `feature/notifications/.../api/NotificationRoutes.kt` + `NotificationStreamAccessTest`
  + `NotificationStreamRouteTest`.
- Проводка: `app/.../plugins/Sse.kt`, `plugins/HttpPlugins.kt`
  (`Compression` исключает SSE), `plugins/StatusPages.kt` (ошибки не зависят от
  `Accept`), `ApplicationModule.kt`, `di/ServerModule.kt`, `wiring/Routing.kt`,
  `app/.../ApiContractTest.kt`, `app/.../SseForbiddenBeforeStreamTest.kt`,
  `app/.../StatusPagesContentTypeTest.kt`.

**Клиент (14 файлов):**
- `shared/network/NotificationStreamClient.kt` + `NotificationStreamClientTest.kt`,
  `SyncClipHttpClient.kt` (`install(SSE)`), `build.gradle.kts`.
- `core/platform/SecurityNotifier.kt`, `core/di/PlatformServicesModule.kt`.
- `app/desktopApp/DesktopNotificationService.kt` + тест,
  `DesktopSecurityNotifier.kt` + тест, `DesktopNotificationPolicy.kt` + тест,
  `Main.kt`, `build.gradle.kts`.

## 4. Второй раунд (после `fail` первого ревью)

Закрыты три блокирующих Major:
1. **Route-level регрессия.** SSE вынесен в `notificationStreamRoute`;
   `NotificationStreamRouteTest` монтирует реальную функцию (не синтетический
   `sse`), проверяет 403 + `forbidden_for_guest` + отсутствие
   `text/event-stream` при `Accept: text/event-stream`.
2. **Цикл реконнекта.** Логика вынесена в `notificationEventFlow` с инъекцией
   `openStream`/`wait`; тест проверяет рост `[5s,10s,5s]` и сброс после события;
   преждевременный `attempt=0` убран.
3. **Гейтинг/notifier.** `DesktopNotificationServiceTest` (5) и
   `DesktopSecurityNotifierTest` (1) проверяют реальные классы.
4. **Перезапуск SSE на refresh токена.** `DesktopNotificationService` больше не
   использует `collectLatest` по сырому `SessionState`: ключ
   `userId to isGuest` подавляет перезапуск при обновлении access-токена, но
   `SignedOut` (null) → `SignedIn` снова открывает поток. Тесты: refresh не
   перезапускает (subscriptions = 1), sign-out/sign-in перезапускает (= 2).
5. **Глобальный `StatusPages`.** Добавлен DB-free `StatusPagesContentTypeTest`
   (2): 401 и 404 при `Accept: text/event-stream` остаются
   `application/json` с телом ошибки. Заявление «все error-тесты зелёные»
   исправлено: часть HTTP-тестов **skipped** без `TEST_DB_URL`.
6. **gzip мог буферизовать SSE.** `Compression` исключает
   `ContentType.Text.EventStream`.

Major 4–5 первого ревью остаются долгом (не блокируют AC): SSE не привязан к
`SessionRegistry`; `NotificationHub` теряет события без replay/метрики.

## 5. Риски и долги

1. **Hub in-memory, single instance, без replay.** Нет межнодового fan-out;
   при отсутствии подписчика событие теряется. История — `/notifications/unread`
   (retention 7 дней), но Desktop её пока не опрашивает.
2. **SSE не привязан к `SessionRegistry`.** После отзыва устройства поток
   продолжит получать security-события до переподключения (WS-сессии
   закрываются). Отдельный тикет.
3. **`exceptDeviceId` не применяется к SSE.** Инициатор `new_device` тоже
   увидит уведомление (FCM исключает устройство). Нужно решение продукта.
4. **Нет живого SSE-теста с PostgreSQL.** `TEST_DB_URL` не задан; SSE-логика
   проверена юнит/HTTP-тестами без БД.
5. **`StatusPages` — глобальное изменение.** Все ошибки теперь сериализуются
   `ServerJson` + `respondText`; тело и Content-Type сохранены, но это точка
   внимания.
6. **Трей-иконка.** Compose `Tray` не отдаёт `TrayIcon`; при раннем старте
   сервис создаёт свою — возможна вторая иконка.
7. **`docs/API_SPEC.yaml` не обновлён** (human-owned). Контракт зафиксирован в
   `ApiPaths` + DTO + тестах.
8. **Production APNs** — внешний блокер; в репозитории
   `aps-environment=development`.
9. **iOS/Android настройки уведомлений.** iOS foreground/background и Android
   background игнорируют тумблеры — существующее поведение, вне объёма.

## 6. Вне согласованного объёма (не делалось)

- Production APNs: `aps-environment=production`, Push capability, подписанное
  устройство — нужен Apple Developer-аккаунт.
- Android/iOS hardening сверх транспорта: конкретный список не задан; изменения
  Swift/Android не вносились, чтобы не ломать проверенный FCM-путь.
- Обновление `docs/` (human-owned).
