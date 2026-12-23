#!/usr/bin/env bash
# Anka Browser — Gradle önyükleyicisi.
# Dağıtımı bir kez indirir (~/.gradle/wrapper/dists) ve komutu çalıştırır.
# Gereksinim: Java 17 (JDK) ve internet.
set -e
GRADLE_VERSION="8.10.2"
GRADLE_HOME_DIR="${GRADLE_USER_HOME:-$HOME/.gradle}/wrapper/dists/gradle-$GRADLE_VERSION-bin"
if [ ! -x "$GRADLE_HOME_DIR/gradle-$GRADLE_VERSION/bin/gradle" ]; then
  echo "Gradle $GRADLE_VERSION indiriliyor..."
  mkdir -p "$GRADLE_HOME_DIR"
  curl -L -o "/tmp/gradle-$GRADLE_VERSION-bin.zip" \
    "https://github.com/gradle/gradle/releases/download/v$GRADLE_VERSION/gradle-$GRADLE_VERSION-bin.zip"
  unzip -q -o "/tmp/gradle-$GRADLE_VERSION-bin.zip" -d "$GRADLE_HOME_DIR"
  rm -f "/tmp/gradle-$GRADLE_VERSION-bin.zip"
fi
exec "$GRADLE_HOME_DIR/gradle-$GRADLE_VERSION/bin/gradle" "$@"
