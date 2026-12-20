#!/usr/bin/env bash
# One-command macOS build:   bash build.sh          -> MintDE-Launcher.apk
#                            bash build.sh install  -> also installs to a USB-connected phone (USB debugging on)
set -euo pipefail
cd "$(dirname "$0")"

command -v brew >/dev/null || { echo "Homebrew is required: https://brew.sh"; exit 1; }

# AGP 7.4's aapt2 is x86_64-only, so Apple Silicon needs Rosetta
if [ "$(uname -m)" = "arm64" ] && ! /usr/bin/pgrep -q oahd; then
  softwareupdate --install-rosetta --agree-to-license
fi

brew list --formula openjdk@17 >/dev/null 2>&1 || brew install openjdk@17
brew list --cask android-commandlinetools >/dev/null 2>&1 || brew install --cask android-commandlinetools

export JAVA_HOME="$(brew --prefix openjdk@17)/libexec/openjdk.jdk/Contents/Home"
export ANDROID_HOME="$(brew --prefix)/share/android-commandlinetools"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH"

yes | sdkmanager --sdk_root="$ANDROID_HOME" --licenses >/dev/null || true
sdkmanager --sdk_root="$ANDROID_HOME" "platform-tools" "platforms;android-34" "build-tools;34.0.0" >/dev/null
echo "sdk.dir=$ANDROID_HOME" > local.properties

# AGP 7.4 needs Gradle 7.x, so fetch it locally instead of using brew's newer one
GV=8.5
if [ ! -x ".tools/gradle-$GV/bin/gradle" ]; then
  mkdir -p .tools
  curl -fL "https://services.gradle.org/distributions/gradle-$GV-bin.zip" -o .tools/gradle.zip
  unzip -q .tools/gradle.zip -d .tools && rm .tools/gradle.zip
fi
".tools/gradle-$GV/bin/gradle" --no-daemon assembleDebug

cp app/build/outputs/apk/debug/app-debug.apk MintDE-Launcher.apk
echo "Built: $PWD/MintDE-Launcher.apk"

if [ "${1:-}" = "install" ]; then
  adb install -r MintDE-Launcher.apk
fi
