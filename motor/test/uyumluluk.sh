#!/usr/bin/env bash
# Uyumluluk testi: populer plugin'leri Modrinth'ten indirip motorda (varsayilan ayarlarla: LivaNs-JarGuard rapor modu) acar.
# Basarisizlik: plugin yuklenemezse/etkinlesemezse veya sunucu acilmazsa.
# Kullanim: motor/test/uyumluluk.sh motor/dist/livanscore-1.21.11.jar
set -euo pipefail
# JAVA_BIN: sunucuyu calistiracak java (varsayilan: PATH'teki java)
SERVER=$(readlink -f "$1")
MC=${MC_VERSION:-1.21.11}
W=${UYUM_DIR:-$(mktemp -d)}
mkdir -p "$W/plugins" && cd "$W"
echo "==> Test klasoru: $W"
PLUGINS=(luckperms essentialsx towny worldedit coreprotect viaversion placeholderapi chunky spark)

echo "==> Plugin'ler indiriliyor (Modrinth, paper, $MC)"
: > indirilen.txt
for slug in "${PLUGINS[@]}"; do
    url=$(curl -fsSL -G "https://api.modrinth.com/v2/project/$slug/version" \
            --data-urlencode 'loaders=["paper","bukkit","spigot"]' \
            --data-urlencode "game_versions=[\"$MC\"]" 2>/dev/null \
          | jq -r '[.[] | select(.version_type=="release")] + . | .[0].files | (map(select(.primary)) + .)[0].url // empty' 2>/dev/null || true)
    if [[ -z $url ]]; then echo "    - $slug: $MC icin surum yok, atlandi"; continue; fi
    curl -fsSL -o "plugins/$slug.jar" "$url" && echo "$slug" >> indirilen.txt && echo "    + $slug"
done

echo "eula=true" > eula.txt
printf 'online-mode=false\nserver-port=25598\nlevel-type=minecraft\\:flat\ngenerate-structures=false\nview-distance=2\nsimulation-distance=2\n' > server.properties

echo "==> Sunucu baslatiliyor (varsayilan ayarlar)"
: > server.log
set +e
# shellcheck disable=SC2094  # log bilerek ayni anda okunuyor (Done bekleniyor)
{ for _ in $(seq 1 300); do grep -qE "Done \(|Sunucu haz(ı|i)r \(" server.log && break; sleep 2; done; sleep 15; echo "livans durum"; sleep 2; echo "livans jarguard"; sleep 2; echo "livans lag"; sleep 2; echo "livans oyuncu"; sleep 2; echo "livans pluginler"; sleep 2; echo "livans otopilot"; sleep 2; echo "livans harita"; sleep 2; echo "livans kalkan"; sleep 2; echo "livans savas"; sleep 2; echo "livans discord"; sleep 2; echo "livans yedek al"; sleep 8; echo "livans yedek"; sleep 2; echo "livans rapor"; sleep 2; echo "livans neden"; sleep 3; echo "stop"; sleep 60; } \
  | timeout 900 "${JAVA_BIN:-java}" -Xms1G -Xmx3G -jar "$SERVER" --nogui > server.log 2>&1
code=$?
set -e

# Kontroller renk kodlari temizlenmis kopya uzerinde yapilir
sed -E 's/\x1b\[[0-9;]*m//g' server.log > server.txt
fail=0
grep -qE "Sunucu haz(ı|i)r \(" server.txt || { echo "HATA: sunucu acilmadi (veya Turkce 'Sunucu hazir' satiri yok)"; fail=1; }
JG=$(unzip -l "$SERVER" | grep -c "META-INF/livans/jarguard.jar" || true)
if (( JG > 0 )); then
grep -q "\[LivaNs-JarGuard\] Aktif. Mod: RAPOR" server.txt || { echo "HATA: LivaNs-JarGuard rapor modunda baslamadi"; fail=1; }
fi
if grep -q "\[Kalkan\] Aktif" server.txt; then echo "HATA: calisma zamani Kalkan acik olmamali"; fail=1; fi
YUKLEME_HATASI="Error occurred while enabling|Could not load '|Could not load plugin|Ambiguous plugin name|klasöründen yüklenemedi|klasorunden yuklenemedi"
if grep -qE "$YUKLEME_HATASI" server.txt; then
    echo "HATA: plugin yukleme hatasi:"
    grep -A25 -E "$YUKLEME_HATASI" server.txt | head -80 | sed 's/^/    /'
    fail=1
fi
echo "==> Java: $("${JAVA_BIN:-java}" -version 2>&1 | head -1)"
if grep -E "\[Kalkan\] HATA" server.txt; then echo "HATA: Kalkan donusturme hatasi"; fail=1; fi
if grep -E "VerifyError|IncompatibleClassChangeError|NoSuchMethodError: .*net\.kalkan" server.txt; then echo "HATA: bytecode hatasi"; fail=1; fi
echo "==> Etkinlesen plugin'ler:"
grep -oE "(Enabling|Etkinle[şs]tiriliyor:) [A-Za-z0-9_-]+ v[^ ]+" server.txt | sort -u | sed 's/^/    /' || true
if (( JG > 0 )); then
echo "==> LivaNs-JarGuard sonuclari (engelle moduna gecince izin gerekecekler):"
grep -E "\[LivaNs-JarGuard\]" server.txt | sed 's/^.*\[LivaNs-JarGuard\] /    /' || true
# Yanlis alarm korumasi: bu populer, guvenilir plugin'lerin hicbiri "engelle" modunda engellenmemeli
if grep -qE "ENGELLENECEKT(I|İ)" server.txt; then
    echo "HATA: JarGuard populer bir plugin'i engelleyecekti (yanlis alarm):"
    grep -E "ENGELLENECEKT(I|İ)" server.txt | sed 's/^/    /'
    fail=1
fi
# Resmi dogrulama: Modrinth'ten indirilen bu jar'lar birebir resmi dosyalar, "resmi" sayilmali
if grep -qE "Resmi do(ğ|g)rulama yap(ı|i)lamad(ı|i)" server.txt; then
    echo "UYARI: Modrinth'e ulasilamadi, resmi dogrulama denetlenemedi"
else
    RESMI=$(grep -oE "[0-9]+ resmi" server.txt | tail -1 | grep -oE "^[0-9]+" || echo 0)
    echo "==> Resmi dogrulanan jar: $RESMI / $(wc -l < indirilen.txt)"
    (( RESMI >= $(wc -l < indirilen.txt) )) || { echo "HATA: Modrinth'ten indirilen jar'larin hepsi resmi sayilmadi"; fail=1; }
fi
fi
# LivaNs yonetici komutu (yama 0004)
JGK=("Tarama sonucu yok"); (( JG > 0 )) && JGK=("JarGuard son açılış taraması" "Özet: [0-9]+ resmi")
for k in "${JGK[@]}" "Sunucu durumu" "TPS \(1dk/5dk/15dk\)" "Lag kaynakları" "Tarama [0-9.]+ ms sürdü" "Çevrimiçi oyuncu yok" "Plugin maliyeti" "ms/tick" "Oto-pilot" "Seviye: 0 / 3" "sadece oyun içinden" "Bot kalkanı" "Saldırı modu: kapalı" "Şu an süren bir PvP çatışması yok" "Discord bildirimleri" "elle yedek alındı: yedek_" "LivaNs Yedekler" "X-ray kalkanı: açık" "Haftalık rapor" "kullanım /lvn neden"; do
    grep -E "$k" server.txt >/dev/null || { echo "HATA: /livans ciktisinda yok: $k"; fail=1; }
done
grep -E "Unknown command|Bilinmeyen komut|livans.*komut hatasi" server.txt && { echo "HATA: /livans komutu calismadi"; fail=1; }
# LivaNs PvP profili: guvenli asenkron ozellikler yeni kurulumda acik olmali (yama 0002)
python3 - <<'PY' || fail=1
import sys, re
try:
    import yaml
    d = yaml.safe_load(open("config/leaf-global.yml"))["async"]
    durum = {k: bool(d[k]["enabled"]) for k in ("async-chunk-send", "async-playerdata-save", "async-pathfinding")}
    g = yaml.safe_load(open("config/leaf-global.yml"))["gameplay-mechanisms"]["livans-pvp"]
    durum["instant-knockback-sync"] = bool(g["instant-knockback-sync"])
    m = yaml.safe_load(open("config/leaf-global.yml"))["misc"]["livans"]
    durum["lag-uyarisi"] = bool(m["lag-uyarisi"])
    durum["plugin-olcum"] = bool(m["plugin-olcum"])
    durum["oto-pilot"] = bool(m["oto-pilot"]["enabled"])
    durum["bot-kalkani"] = bool(m["bot-kalkani"]["enabled"])
    durum["kesintisiz-restart"] = bool(m["kesintisiz-restart"]["enabled"])
    durum["savas-modu"] = bool(m["savas-modu"]["enabled"])
    durum["yedek"] = bool(m["yedek"]["enabled"])
    durum["xray-kalkani"] = bool(m["xray-kalkani"])
    durum["donma-raporu"] = bool(m["donma-raporu"])
    durum["discord-kapali"] = m["discord"]["webhook-url"] == ""
except ImportError:
    print("UYARI: PyYAML yok, PvP profili denetlenemedi"); sys.exit(0)
print("==> PvP profili:", durum)
if not all(durum.values()):
    print("HATA: PvP profili ayarlari acik degil"); sys.exit(1)
PY
echo "==> Ayrintili rapor:"
sed 's/^/    /' livans/jarguard-rapor.txt 2>/dev/null | head -150 || true
echo "==> Tam konsol ciktisi (renk kodlari temizlenmis, ceviri sozlugunu genisletmek icin):"
head -400 server.txt | sed 's/^/    | /'
[[ $code -eq 0 ]] || { echo "HATA: sunucu cikis kodu $code"; fail=1; }
if (( fail )); then echo "SONUC: BASARISIZ (log: $W/server.log)"; exit 1; fi
echo "SONUC: uyumluluk testi gecti ($(wc -l < indirilen.txt) plugin)"
