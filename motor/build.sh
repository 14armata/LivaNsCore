#!/usr/bin/env bash
# LivaNsCore motorunu derler: Leaf (upstream.env) + motor/patches + kaynak yamalari + LivaNsCore ajani (+ istege bagli JarGuard).
# Cikti: motor/dist/livanscore-<surum>.jar
# Not: Maven/PaperMC/Mojang erisimi gerektirir (GitHub Actions'ta calisir).
set -euo pipefail
M=$(cd "$(dirname "$0")" && pwd)
# shellcheck source=upstream.env
source "$M/upstream.env"
WORK=$M/work/leaf
mkdir -p "$WORK" "$M/dist"

echo "==> Leaf $LEAF_BRANCH @ ${LEAF_COMMIT:0:10}"
if [[ ! -d $WORK/.git ]]; then git -C "$WORK" init -q; git -C "$WORK" remote add origin "$LEAF_REPO"; fi
git -C "$WORK" fetch -q --depth 1 origin "$LEAF_COMMIT"
git -C "$WORK" checkout -q -f FETCH_HEAD
git -C "$WORK" clean -qfdx -e .gradle

shopt -s nullglob
patches=("$M"/patches/*.patch)
if (( ${#patches[@]} )); then
    echo "==> ${#patches[@]} yama uygulaniyor"
    git -C "$WORK" -c user.name=livanscore -c user.email=livans@localhost am --3way "${patches[@]}"
fi

echo "==> Leaf yamalari uygulaniyor (applyAllPatches)"
(cd "$WORK" && chmod +x gradlew && ./gradlew applyAllPatches --no-daemon --stacktrace)

# LivaNs kaynak yamalari: Leaf'in uygulanmis kaynaklarina (Minecraft/Paper/Leaf kodu) dogrudan uygulanir.
# Yollar Leaf deposu kokune gore yazilir (or. leaf-server/src/minecraft/java/net/minecraft/...).
kaynak=("$M"/kaynak-yamalari/*.patch)
if (( ${#kaynak[@]} )); then
    echo "==> ${#kaynak[@]} LivaNs kaynak yamasi uygulaniyor"
    for k in "${kaynak[@]}"; do
        echo "    - $(basename "$k")"
        git -C "$WORK" apply --whitespace=nowarn --unsafe-paths --directory=. "$k" 2>/dev/null \
          || (cd "$WORK" && patch -p1 --forward --no-backup-if-mismatch < "$k") \
          || { echo "HATA: $k uygulanamadi" >&2; exit 1; }
    done
fi
if [[ ${LIVANS_SADECE_KAYNAK:-0} == 1 ]]; then echo "==> Sadece kaynak hazirlandi"; exit 0; fi

echo "==> Leaf derleniyor (createMojmapPaperclipJar)"
(cd "$WORK" && ./gradlew createMojmapPaperclipJar --no-daemon --stacktrace)
PAPERCLIP=$WORK/leaf-server/build/libs/leaf-paperclip-$MC_VERSION-R0.1-SNAPSHOT-mojmap.jar
[[ -f $PAPERCLIP ]] || { echo "HATA: $PAPERCLIP olusmadi" >&2; exit 1; }

echo "==> LivaNsCore ajani gomuluyor"
"$M/livans-ajan/build.sh"
# LivaNs-JarGuard (kapali kaynak, istege bagli): sadece ozel depoda guvenlik/ klasoru varsa gomulur.
JG=()
if [[ ${LIVANS_JARGUARD:-1} == 1 && -x "$M/../guvenlik/kalkan-agent/build.sh" ]]; then
    "$M/../guvenlik/kalkan-agent/build.sh"
    JG=("$M/../guvenlik/kalkan-agent/build/kalkan-agent.jar")
fi
LIVANS_MC=$MC_VERSION LIVANS_BUILD="$(date -u +%Y%m%d)-$(git -C "$M/.." rev-parse --short HEAD 2>/dev/null || echo dev)" \
"$M/ajan-gom.sh" "$PAPERCLIP" "$M/livans-ajan/build/livans-ajan.jar" "$M/dist/livanscore-$MC_VERSION.jar" "${JG[@]}"
sha256sum "$M/dist/livanscore-$MC_VERSION.jar" | tee "$M/dist/livanscore-$MC_VERSION.jar.sha256"
cp "$M/dagitim/baslat.bat" "$M/dist/baslat.bat"
