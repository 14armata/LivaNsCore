#!/usr/bin/env bash
# LivaNsCore ajani testleri: Turkce log cevirisi (sabit havuzu) + bekleme sunucusu protokolu.
set -euo pipefail
cd "$(dirname "$0")/.."
[[ -f build/livans-ajan.jar ]] || ./build.sh
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
fail=0
javac -encoding UTF-8 -nowarn -d "$W/ornek" test/Ornek.java
javac -encoding UTF-8 -nowarn -cp build/classes -d "$W/ct" test/CeviriTest.java
java -cp "$W/ct:build/classes" net.livans.CeviriTest resources/livans-ceviri.tsv "$W/ornek/Ornek.class" || fail=1
javac -encoding UTF-8 -nowarn -cp build/livans-ajan.jar -d "$W/bt" test/BeklemeTest.java
BOUT=$(java -cp "build/livans-ajan.jar:$W/bt" BeklemeTest 2>&1 || true)
echo "$BOUT" | grep -E "^  |SONUC" || true
[[ $BOUT == *"bekleme sunucusu testi gecti"* ]] || { echo "HATA: bekleme sunucusu testi"; fail=1; }
if (( fail )); then echo "SONUC: BASARISIZ"; exit 1; fi
echo "SONUC: ajan testleri gecti"
