#!/usr/bin/env bash
# RWX Android 模拟器回归测试（Windows Git Bash / Android SDK 28 x86_64 + Hyper-V）
#
# 一次性准备（已装好可跳过）：
#   bash scripts/android-emulator-test.sh setup
# 启动模拟器（本命令会前台占用；agent 环境请用 run_in_background 调用）：
#   bash scripts/android-emulator-test.sh start
# 构建并安装 x86_64 测试包：
#   bash scripts/android-emulator-test.sh install
# 启动游戏并等待若干秒，抓取 logcat：
#   bash scripts/android-emulator-test.sh run 75
# 把应用内 rwx.log / rwx-full.log / rwx-prof.log 拉到本地：
#   bash scripts/android-emulator-test.sh logs
# 写入探针开关（默认全量探针 + 周期探针）：
#   bash scripts/android-emulator-test.sh flags
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SDK="${ANDROID_SDK_ROOT:-D:/Game/tools/android-sdk}"
ADB="$SDK/platform-tools/adb.exe"
EMULATOR="$SDK/emulator/emulator.exe"
SDKMGR="$SDK/cmdline-tools/latest/bin/sdkmanager.bat"
AVDMGR="$SDK/cmdline-tools/latest/bin/avdmanager.bat"
AVD_NAME="rwx_test"
IMAGE="system-images;android-28;google_apis;x86_64"
PKG="io.github.rwx"
ACTIVITY="io.github.rwx/.MainActivity"
APP_LOGDIR="/sdcard/Android/data/$PKG/files/logs"
# adb.exe 是 Windows 程序，收不到 Git Bash 的 /d/... 路径，转成 D:/...
LOCAL_ROOT="$(cygpath -m "$ROOT" 2>/dev/null || echo "$ROOT")"
LOCAL_LOGDIR="$LOCAL_ROOT/emulator-logs"
# adb.exe 是 Windows 程序，安装 APK 时同样必须使用 D:/... 形式，不能传 /d/...
LOCAL_APK="$LOCAL_ROOT/android/build/outputs/apk/debug/android-debug.apk"

# Git Bash 会把 /sdcard/... 误转成 MSYS 路径，所有 adb 命令都关掉路径转换
adb_cmd() { MSYS_NO_PATHCONV=1 "$ADB" "$@"; }
wait_device() {
  adb_cmd wait-for-device
  adb_cmd shell 'i=0; while [ "$(getprop sys.boot_completed)" != "1" ] && [ $i -lt 100 ]; do sleep 2; i=$((i+1)); done; getprop sys.boot_completed'
}

case "${1:-help}" in
  setup)
    yes | "$SDKMGR" --licenses >/dev/null 2>&1 || true
    "$SDKMGR" "emulator" "$IMAGE"
    "$AVDMGR" create avd -n "$AVD_NAME" -k "$IMAGE" --device pixel_3a --force
    echo "AVD $AVD_NAME ready"
    ;;
  start)
    exec "$EMULATOR" -avd "$AVD_NAME" -no-snapshot -no-boot-anim -gpu swiftshader_indirect -memory 4096
    ;;
  wait)
    wait_device
    adb_cmd shell "echo SDK=\$(getprop ro.build.version.sdk) ABI=\$(getprop ro.product.cpu.abi)"
    ;;
  install)
    BUILD_LOG="$ROOT/build-emulator-x86.log" bash "$ROOT/scripts/build.sh" -Prwx.android.abi=x86_64 :android:assembleDebug
    wait_device
    adb_cmd install -r "$LOCAL_APK"
    ;;
  flags)
    wait_device
    adb_cmd shell "mkdir -p /sdcard/Android/data/$PKG/files/logs && printf 'RWX_FULL_PROBE=1\nRWX_FULL_INTERVAL=30\nRWX_FULL_SPIKE_MS=10\nRWX_PROBE=1\n' > /sdcard/Android/data/$PKG/files/rwx-flags.txt && cat /sdcard/Android/data/$PKG/files/rwx-flags.txt"
    ;;
  run)
    WAIT_SEC="${2:-60}"
    wait_device
    adb_cmd logcat -c
    adb_cmd shell am force-stop "$PKG"
    adb_cmd shell am start -n "$ACTIVITY"
    sleep "$WAIT_SEC"
    adb_cmd logcat -d > "$ROOT/emulator-logcat.log" 2>&1
    echo "logcat -> $ROOT/emulator-logcat.log ($(wc -l < "$ROOT/emulator-logcat.log") lines)"
    ;;
  logs)
    wait_device
    mkdir -p "$LOCAL_LOGDIR"
    adb_cmd pull "$APP_LOGDIR/" "$LOCAL_LOGDIR/"
    echo "logs -> $LOCAL_LOGDIR"
    ;;
  stop)
    adb_cmd emu kill || true
    ;;
  *)
    sed -n '2,20p' "$0"
    ;;
esac
