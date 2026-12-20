#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
umask 077
if [[ -z "${JAVA_HOME:-}" && -x /opt/homebrew/opt/openjdk/bin/javac ]]; then
  JAVA_HOME=/opt/homebrew/opt/openjdk
fi
if [[ -n "${JAVA_HOME:-}" ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
app=${MOTIVEWAVE_HOME:-/Applications/MotiveWave.app/Contents}
sdk=${MW_SDK:-"$app/Java/mwave_sdk.jar"}
runtime=${MW_RUNTIME:-"$app/Java/*:$app/javafx/*"}
[[ -f "$sdk" ]] || { echo "Set MW_SDK to mwave_sdk.jar" >&2; exit 1; }
[[ "$#" == 0 || ( "$#" == 1 && "$1" == "--jar-only" ) ]] || { echo "Usage: ./build.sh [--jar-only]" >&2; exit 1; }
mkdir -p build dist
run=$(mktemp -d "$PWD/build/run.XXXXXXXX")
mkdir -p "$run/classes" "$run/home" "$run/tests"
jarname=ReverseFibonacciClusters.jar
opts=(--release 25 -encoding UTF-8 -Xlint:all -Werror)
javac "${opts[@]}" -cp "$sdk" -d "$run/classes" src/com/qseworks/reversefib/*.java
jar --create --file "$run/$jarname" --no-manifest --date=2026-01-01T00:00:00Z -C "$run/classes" com
if [[ "${1:-}" != "--jar-only" ]]; then
  javac "${opts[@]}" -cp "$run/$jarname:$sdk" -d "$run/tests" test/com/qseworks/reversefib/*.java
  # Test the actual JAR with an isolated home and SDK services, without launching MotiveWave.
  java -Djava.awt.headless=true -Duser.home="$run/home" -Djava.util.prefs.userRoot="$run/home" \
    -cp "$run/tests:$run/$jarname:$sdk:$runtime" com.qseworks.reversefib.StudyTest "$run"
  cp "$run"/{up,down}.png build/
fi
cp "$run/$jarname" "dist/$jarname"
echo "Created dist/$jarname"
