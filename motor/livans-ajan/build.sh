#!/usr/bin/env bash
# LivaNsCore acilis ajani: build/livans-ajan.jar (sadece JDK; konsol, ceviri, bekleme sunucusu, istege bagli JarGuard yukleyici).
set -euo pipefail
cd "$(dirname "$0")"
rm -rf build && mkdir -p build/classes
javac --release 17 -encoding UTF-8 -nowarn -d build/classes $(find src -name '*.java')
cp resources/* build/classes/
jar --create --file build/livans-ajan.jar -C build/classes .
echo "Hazir: build/livans-ajan.jar ($(du -h build/livans-ajan.jar | cut -f1))"
