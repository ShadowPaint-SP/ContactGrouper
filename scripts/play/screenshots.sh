#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."

if [[ -x /usr/libexec/java_home ]]; then
    JAVA_HOME=$(/usr/libexec/java_home -v 17)
    export JAVA_HOME
fi
./gradlew -PplayScreenshots :app:testDebugUnitTest --tests '*PlayScreenshots'
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -Djava.awt.headless=true scripts/play/Render.java
