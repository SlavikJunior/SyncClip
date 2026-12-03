---
name: SyncClip Architecture
description: Use when changing SyncClip modules, layers, MVI state, DI, navigation, Gradle build, or checks in the KMP client and Ktor backend. Covers the two independent builds, module graph, state contract, Koin, Navigation 3, forbidden stack, and verification.
metadata:
  version: "1.0.0"
---

# SyncClip Architecture

Read `AGENTS.md` and `docs/PROFILE.md` first. The profile records accepted deviations; do not "fix" them without approval.

## Two builds
- `syncclip-client/` and `syncclip-backend/` are independent Gradle builds. Run `./gradlew` inside the affected build; run `make check` from the repo root.
- Client: `:shared:{model,network,crypto}`, `:core:*`, `:feature:*:{api,impl}`, `:app:*`.
- Server: `:server:contracts`, `:server:core:*`, `:server:feature:*`, `:server:app`.

## Hard boundaries
- No `feature -> feature`; `feature:X:api` never depends on `impl`.
- `core:*` never depends on `feature:*` or `:app`; server contracts have no project dependencies.
- Domain is pure Kotlin; no Ktor, Room, Compose, or Android types in domain.
- Cross-feature contracts go to `core`; `:core:cache` is the only place Kache is visible.
- Forbidden: Spring Boot, SQLDelight, Hilt. Only Koin. New dependencies need approval.

## State and UI
- `UiState` + `UiIntent` + `UiEffect`; the project uses `UiIntent`, not `UiEvent`.
- One public `StateFlow<UiState>` per screen; mutate with `_state.update { }`.
- One-shot effects via `Channel`; UI is stateless `*Content`; `collectAsState()` in commonMain.
- Koin constructor injection; `koinInject()` only in `SyncClipApp`.
- Navigation 3: `@Serializable` `NavKey`; a new route must be registered in `AppNavSavedState`.

## Data
- Room KMP `AppDatabase` v3 with `BundledSQLiteDriver`; migrations in `ClipboardMigrations.ALL`.
- History defaults: 10 entries / 7 days / 10 MiB; evict only unpinned.

## Verify
- `make check`, `make check-graph`, `make check-arch`; `make check-visual` for UI.
- Backend: `make -C syncclip-backend check`; integration needs `TEST_DB_URL`.
