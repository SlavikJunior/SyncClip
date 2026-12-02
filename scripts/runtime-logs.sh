#!/usr/bin/env bash
#
# Сбор журналов SyncClip с устройства и рабочего стола.
#
# Приложение пишет структурированный журнал (`AppLog`) в три места:
#   1. logcat с тегом `SyncClip` (Android);
#   2. файл в приватном каталоге приложения (ротация 4 МиБ × 4);
#   3. консоль процесса (Desktop/iOS).
#
# Команды:
#   capture [секунды]   — писать logcat в файл (без аргумента — до Ctrl-C)
#   dump                — снять текущий буфер logcat
#   pull                — забрать файловые журналы приложения (debug-сборка)
#   desktop             — скопировать журналы Desktop-приложения
#   all                 — pull + dump (+ desktop)
#   status              — устройство, версия, доступность каталога журналов
#
# Всё складывается в swarm-report/logs/ (каталог в .gitignore).

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUT_DIR="${SYNCCLIP_LOG_DIR:-$ROOT_DIR/swarm-report/logs}"
PKG="${SYNCCLIP_PACKAGE:-io.github.slavikjunior.syncclip}"
ADB="${ADB:-}"

# adb часто не в PATH: ищем в стандартных каталогах Android SDK.
resolve_adb() {
    if [[ -n "$ADB" ]]; then
        echo "$ADB"
        return
    fi
    local candidate
    for candidate in \
        "${ANDROID_HOME:-}/platform-tools/adb" \
        "${ANDROID_SDK_ROOT:-}/platform-tools/adb" \
        "$HOME/Library/Android/sdk/platform-tools/adb" \
        "$HOME/Android/Sdk/platform-tools/adb"; do
        if [[ -n "$candidate" && -x "$candidate" ]]; then
            echo "$candidate"
            return
        fi
    done
    echo "adb"
}

ADB="$(resolve_adb)"
TAG="${SYNCCLIP_LOG_TAG:-SyncClip}"
DURATION="${DURATION:-}"

mkdir -p "$OUT_DIR"
STAMP="$(date +%Y%m%d-%H%M%S)"

die() {
    echo "error: $*" >&2
    exit 1
}

require_adb() {
    command -v "$ADB" >/dev/null 2>&1 || die "adb не найден в PATH (задайте ADB=/path/to/adb)"
    local state
    state="$("$ADB" get-state 2>/dev/null || true)"
    [[ "$state" == "device" ]] || die "нет подключённого устройства (adb devices)"
}

cmd_capture() {
    require_adb
    local seconds="${1:-$DURATION}"
    local file="$OUT_DIR/android-logcat-$STAMP.log"
    # Буфер побольше: журнал приложения подробный, а по умолчанию ring buffer
    # на части устройств всего 256 КБ.
    "$ADB" logcat -G 16M >/dev/null 2>&1 || true
    echo "Пишу logcat (теги $TAG, AndroidRuntime, System.out) в $file"
    # shellcheck disable=SC2064
    if [[ -n "$seconds" ]]; then
        "$ADB" logcat -v threadtime -s "$TAG":V AndroidRuntime:E System.out:V >"$file" 2>&1 &
        local pid=$!
        trap 'kill "$pid" 2>/dev/null || true' EXIT
        sleep "$seconds"
        kill "$pid" 2>/dev/null || true
        wait "$pid" 2>/dev/null || true
        trap - EXIT
        echo "Готово: $file ($(wc -l <"$file" | tr -d ' ') строк)"
    else
        echo "Остановите сбор по Ctrl-C — файл останется на диске."
        "$ADB" logcat -v threadtime -s "$TAG":V AndroidRuntime:E System.out:V | tee "$file"
    fi
}

cmd_dump() {
    require_adb
    local file="$OUT_DIR/android-dump-$STAMP.log"
    "$ADB" logcat -d -v threadtime >"$file"
    echo "Снимок logcat: $file ($(wc -l <"$file" | tr -d ' ') строк)"
}

cmd_pull() {
    require_adb
    local dir="$OUT_DIR/android-files-$STAMP"
    mkdir -p "$dir"
    local external="/sdcard/Android/data/$PKG/files/logs"
    local pulled=0

    # 1. Внешний каталог (getExternalFilesDir → files/logs) доступен без run-as.
    if "$ADB" shell "ls $external" >/dev/null 2>&1; then
        if "$ADB" pull "$external" "$dir/external" >/dev/null 2>&1; then
            pulled=1
            echo "Забрано: $dir/external"
        fi
    fi

    # 2. Внутренний каталог (filesDir/logs) — только debug-сборка через run-as.
    local names
    names="$("$ADB" shell run-as "$PKG" ls files/logs 2>/dev/null | tr -d '\r' || true)"
    if [[ -n "$names" ]]; then
        mkdir -p "$dir/internal"
        for name in $names; do
            [[ "$name" == syncclip*.log ]] || continue
            if "$ADB" exec-out run-as "$PKG" cat "files/logs/$name" >"$dir/internal/$name" 2>/dev/null; then
                pulled=1
            fi
        done
        echo "Забрано: $dir/internal"
    fi

    if [[ "$pulled" -eq 0 ]]; then
        echo "Файловых журналов нет. Проверьте, что приложение запускалось и это debug-сборка." >&2
    else
        echo "Каталог: $dir"
    fi
}

desktop_log_dir() {
    case "$(uname -s)" in
        Darwin) echo "$HOME/Library/Logs/SyncClip" ;;
        MINGW*|MSYS*|CYGWIN*) echo "${LOCALAPPDATA:-$HOME/AppData/Local}/SyncClip/logs" ;;
        *) echo "$HOME/.syncclip/logs" ;;
    esac
}

cmd_desktop() {
    local src
    src="$(desktop_log_dir)"
    if [[ ! -d "$src" ]]; then
        echo "Каталог журналов Desktop не найден: $src" >&2
        echo "Он появится после запуска приложения (./gradlew :app:desktopApp:run)." >&2
        return 1
    fi
    local dir="$OUT_DIR/desktop-$STAMP"
    mkdir -p "$dir"
    cp "$src"/syncclip*.log "$dir"/ 2>/dev/null || true
    echo "Скопировано из $src в $dir"
    ls -la "$dir"
}

cmd_status() {
    echo "Пакет:      $PKG"
    echo "Каталог логов: $OUT_DIR"
    echo "Desktop:    $(desktop_log_dir)"
    if ! command -v "$ADB" >/dev/null 2>&1; then
        echo "Android:    adb недоступен"
        return 0
    fi
    "$ADB" devices -l || true
    if [[ "$("$ADB" get-state 2>/dev/null || true)" == "device" ]]; then
        echo "Версия:     $("$ADB" shell dumpsys package "$PKG" 2>/dev/null | grep -m1 versionName || echo 'не установлено')"
        echo "Файловый журнал:"
        "$ADB" shell "ls -l /sdcard/Android/data/$PKG/files/logs" 2>/dev/null || true
    fi
}

usage() {
    sed -n '2,19p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'
}

main() {
    local command="${1:-}"
    shift || true
    case "$command" in
        capture) cmd_capture "${1:-}" ;;
        dump) cmd_dump ;;
        pull) cmd_pull ;;
        desktop) cmd_desktop ;;
        all)
            cmd_pull || true
            cmd_dump || true
            cmd_desktop || true
            ;;
        status) cmd_status ;;
        ""|-h|--help|help) usage ;;
        *) die "неизвестная команда: $command (см. --help)" ;;
    esac
}

main "$@"
