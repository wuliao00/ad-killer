#!/bin/sh
# SDK-free safety checks. Needs JDK 17+ and JSON-java 20240303 on the local filesystem.
set -eu
cd "$(dirname "$0")/.."
: "${JSON_JAR:?Set JSON_JAR to an existing json-20240303.jar}"
case "$JSON_JAR" in /*) ;; *) JSON_JAR="$(pwd)/$JSON_JAR" ;; esac
[ -f "$JSON_JAR" ] || { echo "JSON_JAR does not exist" >&2; exit 1; }
JAVA=java
JAVAC=javac
if [ -n "${JAVA_HOME:-}" ]; then
    JAVA="$JAVA_HOME/bin/java"
    JAVAC="$JAVA_HOME/bin/javac"
fi
classes=$(mktemp -d)
trap 'rm -rf "$classes"' EXIT HUP INT TERM
"$JAVAC" -encoding UTF-8 --release 17 -cp "$JSON_JAR" -d "$classes" \
    app/src/main/java/io/github/adkiller/core/*.java \
    app/src/main/java/io/github/adkiller/data/Config.java \
    app/src/test/java/io/github/adkiller/core/SafetyChecks.java
"$JAVA" -cp "$classes:$JSON_JAR" io.github.adkiller.core.SafetyChecks
