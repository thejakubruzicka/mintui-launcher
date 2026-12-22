#!/usr/bin/env bash
# Builds mintUI-Keyboard.apk on macOS without Android Studio.
# Usage: ./build.sh            (build only)
#        ./build.sh install    (build + adb install to a connected phone)
set -euo pipefail
cd "$(dirname "$0")"

say() { printf "\n\033[1;36m==> %s\033[0m\n" "$*"; }

# 1. Homebrew
if ! command -v brew >/dev/null; then
  say "Homebrew not found. Install it from https://brew.sh and re-run."; exit 1
fi

# 2. JDK 17 (no sudo needed)
if ! brew list openjdk@17 >/dev/null 2>&1; then
  say "Installing OpenJDK 17"; brew install openjdk@17
fi
export JAVA_HOME="$(brew --prefix openjdk@17)/libexec/openjdk.jdk/Contents/Home"
export PATH="$JAVA_HOME/bin:$PATH"

# 3. Android command-line tools
if ! brew list --cask android-commandlinetools >/dev/null 2>&1; then
  say "Installing Android command-line tools"; brew install --cask android-commandlinetools
fi
export ANDROID_HOME="$(brew --prefix)/share/android-commandlinetools"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
SDKM="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"

# 4. SDK packages for Android 15 (API 35)
say "Accepting licenses + installing SDK packages (first run downloads ~1 GB)"
yes | "$SDKM" --licenses >/dev/null || true
"$SDKM" "platform-tools" "platforms;android-35" "build-tools;35.0.0"
echo "sdk.dir=$ANDROID_HOME" > local.properties

# 5. Gradle wrapper (generated once)
if [ ! -f gradlew ]; then
  say "Generating Gradle wrapper"
  brew list gradle >/dev/null 2>&1 || brew install gradle
  gradle wrapper --gradle-version 8.9 --no-daemon
fi

# 6. Build
say "Building APK"
./gradlew assembleDebug --no-daemon

cp app/build/outputs/apk/debug/app-debug.apk mintUI-Keyboard.apk
say "Done: $(pwd)/mintUI-Keyboard.apk"

# 7. Optional install over USB (enable USB debugging on the phone)
if [ "${1:-}" = "install" ]; then
  say "Installing on connected device"
  "$ANDROID_HOME/platform-tools/adb" install -r mintUI-Keyboard.apk
  echo "Now open the 'mintUI Keyboard' app and follow the two buttons."
else
  echo "Copy mintUI-Keyboard.apk to your phone (AirDroid, cable, cloud) and open it,"
  echo "or run: ./build.sh install  with the phone plugged in."
fi
