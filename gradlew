#!/usr/bin/env bash
# Minimal bootstrap: this repo does not commit the binary gradle-wrapper.jar.
# On first run, if it's missing, regenerate it with a system-installed Gradle
# (Android Studio ships one; CI installs it via gradle/actions/setup-gradle).
set -e
DIR="$(cd "$(dirname "$0")" && pwd)"
WRAPPER_JAR="$DIR/gradle/wrapper/gradle-wrapper.jar"

if [[ ! -f "$WRAPPER_JAR" ]]; then
  echo "gradle-wrapper.jar missing — generating it with the system 'gradle' command..."
  if ! command -v gradle >/dev/null 2>&1; then
    echo "ERROR: no system 'gradle' found. Install Gradle once (or open this project in" >&2
    echo "Android Studio, which bootstraps the wrapper automatically), then re-run." >&2
    exit 1
  fi
  (cd "$DIR" && gradle wrapper --gradle-version 8.9)
  # `gradle wrapper` just overwrote this very script with the official one.
  exec "$DIR/gradlew" "$@"
fi

exec java -jar "$WRAPPER_JAR" "org.gradle.wrapper.GradleWrapperMain" "$@"
