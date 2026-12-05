#!/usr/bin/env sh
set -eu

GRADLE_USER_HOME="${GRADLE_USER_HOME:-$HOME/.gradle}"
DIST_URL="https://services.gradle.org/distributions/gradle-8.7-bin.zip"
DIST_ZIP="$GRADLE_USER_HOME/wrapper/dists/gradle-8.7-bin.zip"

mkdir -p "$GRADLE_USER_HOME/wrapper/dists"

if [ -x "$GRADLE_USER_HOME/wrapper/dists/gradle-8.7/bin/gradle" ]; then
  exec "$GRADLE_USER_HOME/wrapper/dists/gradle-8.7/bin/gradle" "$@"
fi

if [ ! -f "$DIST_ZIP" ]; then
  if command -v curl >/dev/null 2>&1; then
    curl -fsSL "$DIST_URL" -o "$DIST_ZIP"
  elif command -v wget >/dev/null 2>&1; then
    wget -qO "$DIST_ZIP" "$DIST_URL"
  else
    echo "Brak curl/wget do pobrania Gradle 8.7" >&2
    exit 1
  fi
fi

if [ ! -d "$GRADLE_USER_HOME/wrapper/dists/gradle-8.7" ]; then
  unzip -qo "$DIST_ZIP" -d "$GRADLE_USER_HOME/wrapper/dists"
fi

exec "$GRADLE_USER_HOME/wrapper/dists/gradle-8.7/bin/gradle" "$@"
