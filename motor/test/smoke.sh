#!/usr/bin/env bash
# Gercek sunucu testi (LivaNs-JarGuard modu):
#  A) mod engelle: supheli KalkanTest plugin'i YUKLENMEZ, sunucu normal acilir
#  B) izin satiri eklenince ayni plugin yuklenir ve kodu degistirilmeden calisir (calisma zamani Kalkan kapali)
# Kullanim: motor/test/smoke.sh motor/dist/livanscore-1.21.11.jar
set -euo pipefail
# JAVA_BIN: sunucuyu calistiracak java (varsayilan: PATH'teki java)
SERVER=$(readlink -f "$1")
T=$(cd "$(dirname "$0")" && pwd)
W=${SMOKE_DIR:-$(mktemp -d)}
mkdir -p "$W" && cd "$W"
echo "==> Test klasoru: $W"
echo "eula=true" > eula.txt
cat > server.properties <<P
online-mode=false
server-port=25599
level-type=minecraft\:flat
generate-structures=false
view-distance=2
simulation-distance=2
spawn-protection=0
P

echo "==> Paperclip yamasi (patchonly)"
"${JAVA_BIN:-java}" -Dpaperclip.patchonly=true -jar "$SERVER" > patch.log 2>&1 || { cat patch.log; exit 1; }
CP=$(find versions libraries -name '*.jar' | paste -sd:)

echo "==> Test plugin'i derleniyor"
mkdir -p tp plugins livans
javac --release 21 -nowarn -cp "$CP" -d tp "$T"/plugin/src/sk/kalkantest/*.java 2>&1 | grep -v -E '^(Note|warning)' || true
cp "$T/plugin/plugin.yml" tp/
jar cf plugins/KalkanTest.jar -C tp .
SHA=$(sha256sum plugins/KalkanTest.jar | cut -c1-16)

fail=0
# Kontroller renk kodlari temizlenmis metin uzerinde, genisletilmis regex ile yapilir
plain() { sed -E 's/\x1b\[[0-9;]*m//g' "$1"; }
# Not: 'grep -q' boru hattinda erken cikip sed'e SIGPIPE verir; pipefail bunu hata sayar. Bu yuzden tum girdi okunur.
need() { plain "$1" | grep -E -- "$2" >/dev/null || { echo "HATA ($1): bulunamadi: $2"; fail=1; }; }
none() { if plain "$1" | grep -E -- "$2" >/dev/null; then echo "HATA ($1): olmamali: $2"; fail=1; fi; }

# LivaNs-JarGuard (kapali kaynak, istege bagli) sadece ozel derlemede gomulu
JG=$(unzip -l "$SERVER" | grep -c "META-INF/livans/jarguard.jar" || true)
if (( JG > 0 )); then echo "==> A) mod engelle"; else echo "==> A) acilis (JarGuard'siz derleme)"; fi
echo "mod engelle" > livans/jarguard.conf
: > a.log
set +e
# shellcheck disable=SC2094  # log bilerek ayni anda okunuyor (Done bekleniyor)
{ for _ in $(seq 1 200); do grep -qE "Done \(|Sunucu haz(ı|i)r \(" a.log && break; sleep 2; done; sleep 5; echo "stop"; sleep 30; } \
  | timeout 600 "${JAVA_BIN:-java}" -Xms1G -Xmx2G -jar "$SERVER" --nogui > a.log 2>&1
set -e
grep -E 'LivaNs|KalkanTest|Sunucu haz|Done \(' a.log | sed 's/^/    /' | head -20
need a.log "Sunucu haz"
none a.log "\[Kalkan\] Aktif"
if (( JG > 0 )); then
need a.log "\[LivaNs-JarGuard\] Aktif. Mod: ENGELLE"
need a.log "ENGELLEND(I|İ) KalkanTest.jar"
none a.log "KALKAN-TEST exec"
need livans/jarguard-rapor.txt "KalkanTest.jar"

echo "==> B) izin $SHA"
printf 'mod engelle\nizin %s\n' "$SHA" > livans/jarguard.conf
set +e
timeout 600 "${JAVA_BIN:-java}" -Xms1G -Xmx2G -jar "$SERVER" --nogui < /dev/null > b.log 2>&1
code=$?
set -e
grep -E 'LivaNs|KALKAN-TEST|Sunucu haz|Done \(' b.log | sed 's/^/    /' | head -20
need b.log "Sunucu haz"
# Calisma zamani Kalkan kapali: plugin'in kodu degistirilmeden calisir
need b.log "KALKAN-TEST exec -> CALISTI"
need b.log "KALKAN-TEST own-folder -> CALISTI"
need b.log "KALKAN-TEST bitti"
none b.log "ENGELLEND(I|İ) KalkanTest.jar"
[[ $code -eq 0 ]] || { echo "HATA: sunucu cikis kodu $code"; fail=1; }
else
none a.log "\[LivaNs-JarGuard\]"
fi

# LivaNs: logo, Turkce loglar, Turkce seviye adlari (log dosyasinda)
need a.log "LivaNsCore 1.21.11"
need a.log "Minecraft sunucusu ba"
need logs/latest.log "/B(İ|I)LG(İ|I)\]"
if grep -q $'\e\[' logs/latest.log; then echo "HATA: log dosyasinda renk kodu var"; fail=1; fi
INNER=$(find versions -name '*.jar' | head -1)
# Kaynak yamasi (aninda knockback) derlenmis sinifta olmali
unzip -p "$INNER" net/minecraft/server/level/ServerEntity.class | grep -a "LivaNsPvP" >/dev/null || { echo "HATA: aninda knockback kaynak yamasi derlenmemis"; fail=1; }
# Windows konsol rengi (WinKonsol) icin JLine yerel kutuphanesi sunucu jar'inda olmali
unzip -l "$SERVER" | grep -E "META-INF/libraries/.*jline-native.*\.jar" >/dev/null || { echo "HATA: jline-native sunucu jar'inda yok (Windows renk acma calismaz)"; fail=1; }
unzip -p "$SERVER" META-INF/MANIFEST.MF | grep "^Launcher-Agent-Class: net.livans.LivaNsAjan" >/dev/null || { echo "HATA: LivaNsCore ajani gomulu degil"; fail=1; }
unzip -p "$INNER" META-INF/MANIFEST.MF | grep "^Brand-Name: LivaNsCore" >/dev/null || { echo "HATA: marka LivaNsCore degil"; fail=1; }
unzip -p "$INNER" META-INF/MANIFEST.MF | grep "^Brand-Id: winds-studio:leaf" >/dev/null || { echo "HATA: Brand-Id degismis (uyumluluk)"; fail=1; }


echo "==> C) kesintisiz yeniden baslatma: bekleme sunucusundaki oyuncu, sunucu acilinca geri alinir"
cp "$SERVER" bekleme.jar  # bekleme sunucusu siniflari (net.livans.Bekleme) sunucu jar'inin kokunde
mkdir -p bi && javac -nowarn -d bi "$T/BeklemeIstemci.java"
"${JAVA_BIN:-java}" -Xmx64m -cp bekleme.jar net.livans.Bekleme 25599 '*' livans/bekleme.kontrol 300 > bekleme.log 2>&1 &
BP=$!
for _ in $(seq 1 50); do [[ -f livans/bekleme.kontrol ]] && break; sleep 0.2; done
"${JAVA_BIN:-java}" -cp bi BeklemeIstemci 127.0.0.1 25599 240 > istemci.log 2>&1 &
IP=$!
sleep 3
: > c.log
set +e
# shellcheck disable=SC2094
{ for _ in $(seq 1 200); do grep -qE "Done \(|Sunucu haz(ı|i)r \(" c.log && break; sleep 2; done; sleep 15; echo "stop"; sleep 30; } \
  | timeout 600 "${JAVA_BIN:-java}" -Xms1G -Xmx2G -jar "$SERVER" --nogui > c.log 2>&1
wait "$IP"; kill "$BP" 2>/dev/null
set -e
sed 's/^/    istemci: /' istemci.log; sed 's/^/    bekleme: /' bekleme.log | tail -6
grep -E "Kesintisiz|Bekleme sunucusu" c.log | sed 's/^/    /'
need istemci.log "^BEKLIYOR"
need istemci.log "^TRANSFER 127.0.0.1:25599"
need c.log "Bekleme sunucusu ana portu birakti"
need c.log "bekleyen oyuncular geri"
need c.log "Sunucu haz"
if grep -q "^TRANSFER" istemci.log; then :; else
    echo "    --- c.log (LivaNs/hata satirlari) ---"
    plain c.log | grep -iE "LivaNs|kesintisiz|bekleme|bind|exception|hata|error" | head -40 | sed 's/^/    /' || true
    echo "    --- bekleme.log ---"; sed 's/^/    /' bekleme.log
fi

if (( fail )); then echo "SONUC: BASARISIZ (loglar: $W/a.log, $W/b.log)"; exit 1; fi
echo "SONUC: gercek sunucu testi gecti (JarGuard engelledi, izinle yukledi, marka dogru)"
