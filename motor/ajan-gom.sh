#!/usr/bin/env bash
# LivaNsCore ajanini sunucu jar'ina gomer.
# Kullanim: ajan-gom.sh <server.jar> <livans-ajan.jar> <cikti.jar> [jarguard.jar]
#  - livans-ajan siniflari jar kokune eklenir, Launcher-Agent-Class: net.livans.LivaNsAjan
#  - jarguard.jar verilirse (kapali kaynak, istege bagli) META-INF/livans/jarguard.jar olarak gomulur
set -euo pipefail
SERVER=$(readlink -f "$1") AJAN=$(readlink -f "$2") OUT=$(readlink -f "$3") JG=${4:-}
[[ -n $JG ]] && JG=$(readlink -f "$JG")
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
unzip -p "$SERVER" META-INF/MANIFEST.MF | grep -q '^Main-Class:' || { echo "HATA: $SERVER calistirilabilir bir jar degil" >&2; exit 1; }
if unzip -p "$SERVER" META-INF/MANIFEST.MF | grep -q '^Launcher-Agent-Class:'; then
    echo "HATA: $SERVER zaten bir Launcher-Agent-Class iceriyor" >&2; exit 1
fi
mkdir -p "$W/stage"
(cd "$W/stage" && unzip -q "$AJAN" -x 'META-INF/*')
if [[ -n $JG ]]; then mkdir -p "$W/stage/META-INF/livans" && cp "$JG" "$W/stage/META-INF/livans/jarguard.jar"; fi
{
    printf 'Launcher-Agent-Class: net.livans.LivaNsAjan\n'
    if [[ -n ${LIVANS_MC:-} ]]; then printf 'LivaNs-MC: %s\nLivaNs-Build: %s\n' "$LIVANS_MC" "${LIVANS_BUILD:-dev}"; fi
} > "$W/add.mf"
cp "$SERVER" "$OUT"
jar --update --file "$OUT" --manifest "$W/add.mf" -C "$W/stage" .
echo "LivaNsCore ajani gomuldu: $OUT${JG:+ (LivaNs-JarGuard dahil)}"
