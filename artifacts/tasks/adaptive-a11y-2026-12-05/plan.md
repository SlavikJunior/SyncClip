# План: адаптивность и доступность (итерация 1)

- **ID:** adaptive-a11y-2026-12-05
- **Дата:** 2026-12-05
- **Профиль:** feature
- **Исполнитель:** developer
- **Бюджет:** 30 мин, 15 файлов / 400 строк, 1 retry на шаг

## Аудит перед изменениями

Адаптивность в клиенте уже реализована (проверено по коду и тестам):

| Шаг скилла `adaptive` | Статус | Где |
|---|---|---|
| 1. Превью форм-факторов | есть | `FormFactorPreviews`, Roborazzi-тесты |
| 2. Адаптивная навигация (bar ↔ rail) | есть | `SyncClipNavigationScaffold`, `SyncClipNavigationBar/Rail` |
| 3. Multi-pane (list-detail, Nav3 SceneStrategy) | есть | `SyncClipApp`, `ListDetailSceneTest` |
| 4. Адаптивные списки (`GridCells.Adaptive(300.dp)`) | есть | `HistoryContent` |
| 5. Скрытие app bar при скролле | **нет** | — |

Доступность: `contentDescription` у иконок-действий есть, системный font scale
уважается (`sp` + пользовательский множитель поверх). Пробелы:
- заголовки секций не помечены `heading()` — TalkBack не даёт навигацию по заголовкам;
- кликабельные строки и иконки-действия не объявляют `Role.Button` —
  скринридер читает их как текст без действия.

## Решение об объёме

Пользователь выбрал вариант **A11y без изменения визуала**: правим только
семантику, baseline'ы Roborazzi не трогаем. Шаг 5 (scroll behavior) и
увеличение тач-таргетов до 48dp вынесены в долг: они меняют пиксели и требуют
перезаписи baseline'ов человеком.

## Acceptance Criteria

- **AC1.** Заголовок `SectionHeader` несёт `Heading` в semantics.
- **AC2.** Кликабельные `SectionHeader` (trailing), `SettingsRow`, `DeviceRow`,
  карточка и pin-действие `ClipboardCard`, clear в `SearchField` объявляются
  с `Role.Button`.
- **AC3.** Визуал не меняется: нет изменений size/padding/color/layout,
  `make check-visual` зелёный без перезаписи baseline'ов.
- **AC4.** Нет новых зависимостей, публичные сигнатуры не меняются, правки
  только в `core/designsystem`.
- **AC5.** Добавлены детерминированные Compose-semantics тесты (не скриншоты),
  все проходят.

## Шаги

1. Baseline: `:core:designsystem:jvmTest` — зелёный.
2. `SectionHeader`: `heading()` на заголовок, `Role.Button` на trailing.
3. `SettingsRow`, `DeviceRow`: `clickable(role = Role.Button)`.
4. `ClipboardCard`: роль у карточки и у `CardAction`; `SearchField`: роль у clear.
5. Новый `AccessibilitySemanticsTest` (5 тестов; после ревью добавлены ещё 2 — итого 7).
6. Проверки: `make check-arch`, `make check-visual`, `make check-graph`,
   `make check-client` (с `ANDROID_HOME`).
7. Ревью `reviewer`, артефакты, вердикт.

## Границы

Разрешено менять только 5 компонентов дизайн-системы + 1 новый тестовый файл.
Запрещено: обновлять Roborazzi baseline'ы, менять публичные сигнатуры,
добавлять зависимости, трогать `feature/*`, `app/*`, backend.

## Откат

`git checkout -- syncclip-client/core/designsystem/src/commonMain/...` для 5
файлов и удаление нового тестового файла. Миграций и данных нет.

## Итерация 2 (2026-12-05): оставшиеся шаги

1. `CardAction`, clear `SearchField`, trailing `SectionHeader` — тач-таргет
   48dp через `sizeIn`; добавлены 3 теста на размер.
2. Шаг 5 `adaptive` уже был в `HistoryDetailContent` (`enterAlwaysScrollBehavior`)
   — добавлен регрессионный тест `detailAppBarHidesOnScroll`.
3. `MainActivity`: `adjustResize`; реальная проверка на эмуляторе Android 17
   (TalkBack + IME), доказательства в `verification.md`.
4. Новые baseline'ы Roborazzi не записывались: 7 diff'ов должен просмотреть и
   записать человек (`make record-visual`).
5. Скилл `styles` не применялся: экспериментальный API + изменение публичного
   контракта, нужно отдельное согласование.

