# Верификация: адаптивность и доступность (итерация 1)

- **ID:** adaptive-a11y-2026-12-05
- **Дата:** 2026-12-05
- **Изменено файлов:** 6 (5 компонентов + 1 тест), +17/−6 в компонентах, тест 7 кейсов
- **Вердикт:** PASS (ревью: pass, единственный Major закрыт дополнительными тестами)

## AC → доказательство

| AC | Команда | Exit | Доказательство |
|---|---|---|---|
| AC1 `SectionHeader` title → `Heading` | `./gradlew :core:designsystem:jvmTest --tests "*AccessibilitySemanticsTest*"` | 0 | `TEST-...AccessibilitySemanticsTest.xml`: `tests="5" failures="0"`; тест `sectionHeaderTitleIsHeading` |
| AC2 `Role.Button` у кликабельных строк/действий | та же команда | 0 | 6 поверхностей, 6 тестов: `sectionHeaderTrailingActionIsButton`, `clickableSettingsRowIsButton`, `clickableDeviceRowIsButton`, `clipboardCardPinActionIsLabeledButton`, `clickableClipboardCardIsButton`, `searchFieldClearActionIsButton` |
| AC3 Визуал не изменился | `make check-visual` | 0 | `BUILD SUCCESSFUL in 6s`, 162 задачи; Roborazzi-сравнение с нетронутыми baseline'ами |
| AC4 Нет зависимостей/публичных изменений | `git diff --stat`; `make check` (граф) | 0 | изменены только 5 `component/*.kt`; `gradle/libs.versions.toml` и `*.gradle.kts` не тронуты; `make check-graph` → «Граф модулей корректен: 17 модулей, 81 зависимостей» |
| AC5 Детерминированные semantics-тесты | `./gradlew :core:designsystem:jvmTest` | 0 | 7 тестов на `runDesktopComposeUiTest` + `SemanticsMatcher`, без пиксельных сравнений |

## Прогоны проверок

| Команда | Exit | Результат |
|---|---|---|
| `./gradlew :core:designsystem:jvmTest` (baseline до правок) | 0 | `BUILD SUCCESSFUL` |
| `./gradlew :core/designsystem:jvmTest --tests "*AccessibilitySemanticsTest*"` | 0 | 7/7 passed (`tests="7" failures="0"`) |
| `make check-graph` | 0 | граф корректен |
| `make check-arch` | 0 | Konsist зелёный |
| `make check-visual` | 0 | Roborazzi: расхождений нет |
| `ANDROID_HOME=~/Library/Android/sdk make check-client` | 0 | дважды: `BUILD SUCCESSFUL` (1013 задач), после добавления тестов — 1008 задач, 77 executed; оба exit 0 |

Примечание по окружению: без `ANDROID_HOME` `make check-client` падает на
`:app:androidApp:lintReportDebug` с «SDK location not found» — это отсутствие
локального `local.properties`, а не следствие изменений (`local.properties`
в `.gitignore`). С `ANDROID_HOME=/Users/vyacheslav/Library/Android/sdk` полный
`check` клиента зелёный.

## Изменённые файлы

```
syncclip-client/core/designsystem/src/commonMain/kotlin/.../component/SectionHeader.kt
syncclip-client/core/designsystem/src/commonMain/kotlin/.../component/SettingsRow.kt
syncclip-client/core/designsystem/src/commonMain/kotlin/.../component/DeviceRow.kt
syncclip-client/core/designsystem/src/commonMain/kotlin/.../component/ClipboardCard.kt
syncclip-client/core/designsystem/src/commonMain/kotlin/.../component/SearchField.kt
syncclip-client/core/designsystem/src/jvmTest/kotlin/.../AccessibilitySemanticsTest.kt (новый)
```

## Ревью

Независимый `reviewer` (read-only) перезапустил `:core:designsystem:jvmTest`,
`verifyRoborazziJvm`, `checkModuleDependencies` и `:core:architecture-tests:test`.
**Вердикт: pass.** Findings:

- **Major (закрыт):** из шести поверхностей AC2 тестами были покрыты четыре —
  роль карточки и clear в `SearchField` проверялись только чтением диффа.
  Добавлены `clickableClipboardCardIsButton` и `searchFieldClearActionIsButton`;
  повторный прогон — `tests="7" failures="0"`.
- **Style (учтено):** предварительный «PASS» стоял в документе до ревью;
  вердикт теперь опирается на отчёт reviewer.
- **Style (принято к сведению):** артефакты в `artifacts/tasks/` — процессный
  вывод, не код; AC4 относится к исходникам и сборке. Каталог `artifacts/`
  существует по конвенции репозитория (`.gitkeep`), поэтому не переносил.
- **Style (не менялось):** `runDesktopComposeUiTest` v1 deprecated; в репозитории
  все jvmTest используют его же — миграция на v2 отдельной задачей.

Положительные выводы reviewer: `heading()` стоит на узле с текстом,
`Role.Button` попадает в merging-node (поэтому тесты по тексту ловят регрессию),
пропущенных кликаблов в пяти файлах нет, визуал и публичные сигнатуры не тронуты.

## Риски и долг

1. **Тач-таргеты < 48dp.** `CardAction` 28dp, clear в `SearchField` 24dp,
   trailing у `SectionHeader` — текст без минимальной площади. Исправление
   (`minimumInteractiveComponentSize`) меняет layout и baseline'ы Roborazzi,
   поэтому вынесено в следующую итерацию с ручной перезаписью скриншотов.
2. **Шаг 5 скилла `adaptive` (скрытие app bar при скролле)** не реализован:
   меняет поведение и пиксели, нужен отдельный выбор `enterAlways` vs
   `exitUntilCollapsed` и обновление baseline'ов.
3. **Нет инструментальной проверки на Android** (Accessibility Scanner,
   TalkBack вручную). JVM-тесты проверяют семантику, но не реальное
   объявление скринридером.
4. **Вложенные кликабельные области** (например, `SettingsRow` с trailing
   switch) могут объявляться дважды — поведение существовало до правок.
5. **Расхождение документации:** скилл `syncclip-architecture` требует читать
   `AGENTS.md` и `docs/PROFILE.md`, но в корне worktree обоих файлов нет
   (действует только глобальный `AGENTS.md` agent-core). Не правил — это вне
   периметра задачи.

## Воспроизведение

```bash
cd syncclip-client
./gradlew :core:designsystem:jvmTest --tests "*AccessibilitySemanticsTest*"
cd ..
make check-graph && make check-arch && make check-visual
ANDROID_HOME=$HOME/Library/Android/sdk make check-client
```

---

# Итерация 2: шаг 5, тач-таргеты, реальная проверка (2026-12-05)

- **Изменено файлов:** 7 (+ новый тест), `+67/−10` по `git diff --stat`
- **Вердикт:** **FAIL по формальному критерию** — `make check-visual` exit 2
  (7 baseline'ов отличаются ожидаемо). Функциональные AC пройдены; нужна
  ручная запись скриншотов человеком (`make record-visual`), скилл `adaptive`
  запрещает обновлять reference images агенту.

## AC → доказательство

| AC | Команда / артефакт | Exit | Доказательство |
|---|---|---|---|
| AC1 Шаг 5: app bar скрывается при скролле | `./gradlew :feature:history:impl:jvmTest --tests "*HistoryContentScreenshotTest.detailAppBarHidesOnScroll*"` | 0 | `TEST-...HistoryContentScreenshotTest.xml`: `tests="8" failures="0"`; тест `detailAppBarHidesOnScroll` (swipe вверх → `boundsInRoot.top` заголовка уменьшился). Поведение было в `HistoryDetailContent.kt:47-51` (`enterAlwaysScrollBehavior` + `nestedScroll`), добавлен регрессионный тест. Остальные экраны не имеют `TopAppBar` — заголовки внутри скролла, скрывать нечего. |
| AC2 Тач-таргет `CardAction` ≥ 48dp | `./gradlew :core:designsystem:jvmTest --tests "*AccessibilitySemanticsTest*"` | 0 | `tests="10" failures="0"`; `cardActionMeetsMinTouchTarget` — `assertHeightIsAtLeast/WidthIsAtLeast(48.dp)`. Иконка остаётся 16dp, кликабельная область — `sizeIn(48.dp)`. |
| AC3 Тач-таргет clear `SearchField` ≥ 48dp | та же команда | 0 | `searchFieldClearMeetsMinTouchTarget`; высота поля 48dp не меняется, крестик 16dp. |
| AC4 Тач-таргет trailing `SectionHeader` ≥ 48dp | та же команда | 0 | `sectionHeaderTrailingActionMeetsMinTouchTarget`. |
| AC5 IME не перекрывает поле (edge-to-edge) | эмулятор Pixel_9_Pro (Android 17, API 37), TalkBack + IME | — | `MainActivity` уже вызывает `enableEdgeToEdge()`; добавлен `android:windowSoftInputMode="adjustResize"`. На устройстве: `mInputShown=true`, поле пароля `[60,560][1220,752]` (1160×192 px @ 480 dpi = 386×64 dp) полностью над клавиатурой; скриншот `/tmp/screen-ime.png`. |
| AC6 Реальная проверка TalkBack | `adb shell dumpsys accessibility` | 0 | `Bound services: Service[label=TalkBack ...]`, `Enabled services: TalkBackService`; скриншот с зелёной рамкой фокуса TalkBack на заголовке `Unlock E2EE` (`/tmp/screen-ime.png`). Кнопка `Unlock` — кликабельный узел 1160×144 px = 386×48 dp. После проверки TalkBack выключен. |
| AC7 Регрессий нет | `make check-client`, `make check-backend`, `make check-graph`, `make check-arch` | 0/0/0/0 | `check-client` — BUILD SUCCESSFUL (23 s); backend — 6 s; граф «17 модулей, 81 зависимостей»; Konsist зелёный. |
| AC8 Визуальные baseline'ы | `make check-visual` | 2 | Ожидаемые 7 diff'ов: `gallery-{light,dark}`; `history-{compact-light,compact-dark,foldable-grid-light,wide-grid-light,desktop-grid-light}`. Compare-изображения в `*/build/outputs/roborazzi/*_compare.png`. Не обновлял — по правилу скилла. |

## Изменённые файлы итерации 2

```
syncclip-client/core/designsystem/src/commonMain/kotlin/.../component/ClipboardCard.kt
syncclip-client/core/designsystem/src/commonMain/kotlin/.../component/SearchField.kt
syncclip-client/core/designsystem/src/commonMain/kotlin/.../component/SectionHeader.kt
syncclip-client/core/designsystem/src/jvmTest/kotlin/.../AccessibilitySemanticsTest.kt
syncclip-client/feature/history/impl/src/jvmTest/kotlin/.../HistoryContentScreenshotTest.kt
syncclip-client/app/androidApp/src/main/AndroidManifest.xml
```

## Ограничения и долг

1. **Скилл `styles` не применялся.** API экспериментальный (`ExperimentalFoundationStyleApi`), требует opt-in в Gradle и меняет публичные сигнатуры компонентов (`style: Style`), т.е. публичный контракт `core:designsystem`. По правилам это отдельное согласование; к AC итерации не относится.
2. **Компоненты за E2EE-экраном на устройстве не проверены** — приложение останавливается на вводе мастер-пароля (секрет не запрашивал). Для них доказательство — JVM-тесты с реальным Compose layout.
3. **7 baseline'ов требуют ручной записи** после визуального просмотра diff'ов: `make record-visual`, затем `make check-visual` должен дать 0.
4. Accessibility Scanner не установлен и требует Play Store/сеть; TalkBack-проверка выполнена вручную через ADB на эмуляторе.

