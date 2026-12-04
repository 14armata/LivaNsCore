package net.livans;

import java.io.InputStream;
import java.lang.instrument.Instrumentation;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.jar.JarFile;
import java.util.jar.Manifest;

/**
 * LivaNsCore acilisi: ayarlar (livans/livans.conf), renkli logo + bilgi kutusu,
 * Turkce/renkli konsol (log4j ayari) ve Turkce log cevirisi. Sunucu main'inden ONCE calisir.
 */
public final class LivaNs {
    private LivaNs() {}

    static final Path DIR = Path.of("livans");
    static final Path CONF = DIR.resolve("livans.conf");
    static final Path LOG4J = DIR.resolve("log4j2.xml");

    public static void start(Instrumentation inst) {
        // Kesintisiz yeniden baslatma: oyunculari tutan bekleme sunucusu ana portu birakmali (sunucu portu baglamadan once)
        if (Bekleme.anaPortuIste(DIR.resolve("bekleme.kontrol"))) {
            System.out.println("[LivaNs] Bekleme sunucusu ana portu birakti; bekleyen oyuncular sunucu hazir olunca geri alinacak.");
        }
        try {
            Files.createDirectories(DIR);
            if (!Files.exists(CONF)) copyResource("livans-default.conf", CONF);
        } catch (Exception e) { System.out.println("[LivaNs] UYARI: ayar dosyasi olusturulamadi: " + e); }

        Map<String, String> ayar = readConf();
        boolean tr = !"en".equalsIgnoreCase(ayar.getOrDefault("dil", "tr"));
        // renk: acik (varsayilan, konsol destekliyorsa) | zorla (her zaman) | kapali
        String renk = ayar.getOrDefault("renk", "acik").toLowerCase(Locale.ROOT);
        Renk.acik = renk.equals("zorla") || (!renk.equals("kapali") && Renk.ansiDestekli());
        Renk.utf8 = Renk.konsolUtf8();
        boolean logo = !"kapali".equalsIgnoreCase(ayar.getOrDefault("logo", "acik"));

        if (logo) printBanner(tr);

        // Turkce + renkli konsol: Paper'in log4j ayari yerine bizimki (kullanici kendi ayarini vermediyse)
        if (tr && System.getProperty("log4j.configurationFile") == null && System.getProperty("log4j2.configurationFile") == null) {
            try {
                if (!Files.exists(LOG4J) || !"koru".equalsIgnoreCase(ayar.getOrDefault("log-ayari", "yenile"))) writeLog4j();
                System.setProperty("log4j.configurationFile", LOG4J.toAbsolutePath().toString());
            } catch (Exception e) { log("UYARI: log ayari yazilamadi, Paper'in varsayilani kullanilacak: " + e); }
        }

        if (tr) {
            try (InputStream in = resource("livans-ceviri.tsv")) {
                if (in != null) {
                    Ceviri c = new Ceviri(Ceviri.load(in, !Renk.utf8));
                    inst.addTransformer(c, false);
                }
            } catch (Exception e) { log("UYARI: Turkce ceviri yuklenemedi: " + e); }
        }
    }

    static void log(String m) { System.out.println(Renk.r(Renk.MOR, "[LivaNs]") + " " + Renk.k(m)); }

    /* ------------------------------------------------------------------ logo */

    private static final String[] LOGO_UTF8 = {
        "██╗     ██╗██╗   ██╗ █████╗ ███╗   ██╗███████╗",
        "██║     ██║██║   ██║██╔══██╗████╗  ██║██╔════╝",
        "██║     ██║██║   ██║███████║██╔██╗ ██║███████╗",
        "██║     ██║╚██╗ ██╔╝██╔══██║██║╚██╗██║╚════██║",
        "███████╗██║ ╚████╔╝ ██║  ██║██║ ╚████║███████║",
        "╚══════╝╚═╝  ╚═══╝  ╚═╝  ╚═╝╚═╝  ╚═══╝╚══════╝",
    };
    private static final String[] LOGO_ASCII = {
        " _     _            _   _     ",
        "| |   (_)_   ____ _| \\ | |___ ",
        "| |   | \\ \\ / / _` |  \\| / __|",
        "| |___| |\\ V / (_| | |\\  \\__ \\",
        "|_____|_| \\_/ \\__,_|_| \\_|___/",
    };
    /** Satir satir parlak kirmizi -> koyu bordo gecis (256 renk) */
    private static final int[] GECIS = {203, 196, 160, 124, 88, 52};

    static void printBanner(boolean tr) {
        StringBuilder sb = new StringBuilder("\n");
        String[] logo = Renk.utf8() ? LOGO_UTF8 : LOGO_ASCII;
        for (int i = 0; i < logo.length; i++) {
            String renk = "\u001b[1;38;5;" + GECIS[Math.min(i, GECIS.length - 1)] + "m";
            sb.append("   ").append(Renk.r(renk, logo[i])).append('\n');
        }

        Manifest mf = ownManifest();
        String mc = attr(mf, "LivaNs-MC", "1.21.11");
        String build = attr(mf, "LivaNs-Build", "dev");
        Runtime rt = Runtime.getRuntime();
        String java = Runtime.version().feature() + " (" + System.getProperty("java.vendor", "?") + ")";
        long ramMb = rt.maxMemory() / (1024 * 1024);
        String ram = ramMb >= 1024 ? String.format(Locale.ROOT, "%.1f GB", ramMb / 1024.0) : ramMb + " MB";
        String os = System.getProperty("os.name", "?") + " " + System.getProperty("os.arch", "");

        List<String[]> rows = List.of(
            new String[]{tr ? "Motor" : "Engine", "LivaNsCore " + mc + "  (" + build + ")"},
            new String[]{"Java", java},
            new String[]{tr ? "Bellek" : "Memory", ram + "  •  " + rt.availableProcessors() + (tr ? " çekirdek" : " cores")},
            new String[]{tr ? "Sistem" : "System", os.trim()},
            new String[]{tr ? "Dil" : "Lang", tr ? "Türkçe" : "English"}
        );
        int w = 0;
        for (String[] r : rows) w = Math.max(w, Math.max(7, r[0].length()) + 3 + Renk.k(r[1]).length());
        w = Math.max(w, 46);
        boolean u = Renk.utf8();
        String tl = u ? "╭" : "+", tr_ = u ? "╮" : "+", bl = u ? "╰" : "+", br = u ? "╯" : "+", h = u ? "─" : "-", v = u ? "│" : "|";
        String kenar = Renk.acik() ? Renk.GRI : "";
        sb.append("   ").append(Renk.r(kenar, tl + h.repeat(w + 2) + tr_)).append('\n');
        for (String[] r : rows) {
            String label = String.format("%-7s", r[0]);
            String val = Renk.k(r[1]);
            int pad = w - (label.length() + 3 + val.length());
            sb.append("   ").append(Renk.r(kenar, v)).append(' ')
              .append(Renk.r(Renk.CAMGOBEGI, label)).append(Renk.r(Renk.KOYU_KIRMIZI, " : ")).append(Renk.r(Renk.KALIN + Renk.ACIK_GRI, val))
              .append(" ".repeat(Math.max(0, pad))).append(' ').append(Renk.r(kenar, v)).append('\n');
        }
        sb.append("   ").append(Renk.r(kenar, bl + h.repeat(w + 2) + br)).append('\n');
        System.out.println(sb);
    }

    /* ------------------------------------------------------------------ log4j */

    static void writeLog4j() throws Exception {
        String x;
        try (InputStream in = resource("livans-log4j2.xml")) {
            if (in == null) throw new IllegalStateException("livans-log4j2.xml bulunamadi");
            x = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        String seviye = "%-5level{WARN=UYARI, ERROR=HATA, INFO=BİLGİ, FATAL=KRİTİK, DEBUG=AYIKLA, TRACE=İZ}";
        boolean c = Renk.acik();
        // Kirmizi/siyah palet: saat soluk gri, seviye kirmizi tonlari, hata kirmizi zemin, ayrac koyu kirmizi
        x = x.replace("@@RENK_ZAMAN@@", c ? "%style{%d{HH:mm:ss}}{bright black}" : "%d{HH:mm:ss}")
             .replace("@@RENK_SEVIYE@@", c ? "%highlight{" + seviye + "}{FATAL=bright white bg_red, ERROR=bright white bg_red, WARN=bright red, INFO=red, DEBUG=bright black, TRACE=bright black}" : seviye)
             .replace("@@AYRAC@@", c ? "%style{│}{red}" : "│")
             .replace("@@RENK_KAYNAK@@", c ? "%style{[%logger]}{bright red}" : "[%logger]")
             .replace("@@RENK_MESAJ@@", c ? "%highlight{%msg}{FATAL=bright red, ERROR=bright red, WARN=red, INFO=normal, DEBUG=bright black, TRACE=bright black}" : "%msg");
        if (!Renk.utf8()) x = Renk.ascii(x);
        Files.writeString(LOG4J, x, StandardCharsets.UTF_8);
    }

    /* ------------------------------------------------------------------ yardimcilar */

    static Map<String, String> readConf() {
        Map<String, String> m = new HashMap<>();
        try {
            for (String line : Files.readAllLines(CONF, StandardCharsets.UTF_8)) {
                line = line.replaceAll("#.*", "").trim();
                if (line.isEmpty()) continue;
                String[] t = line.split("\\s+", 2);
                if (t.length == 2) m.put(t[0].toLowerCase(Locale.ROOT), t[1].trim());
            }
        } catch (Exception ignored) {}
        return m;
    }

    private static Manifest ownManifest() {
        // Sunucu jar'i (java -jar ile acilan) sistem class path'indedir
        try {
            String cp = System.getProperty("java.class.path", "");
            String first = cp.split(java.io.File.pathSeparator)[0];
            if (first.endsWith(".jar")) try (JarFile jf = new JarFile(first)) { return jf.getManifest(); }
        } catch (Exception ignored) {}
        return null;
    }

    private static String attr(Manifest mf, String k, String def) {
        String v = mf == null ? null : mf.getMainAttributes().getValue(k);
        return v == null ? def : v;
    }

    static void copyResource(String name, Path to) throws Exception {
        try (InputStream in = resource(name)) { if (in != null) Files.copy(in, to); }
    }

    /** Bootstrap'a eklenmis siniflar jar kaynaklarini goremez; jar'dan dogrudan okunur. */
    static InputStream resource(String name) throws java.io.IOException {
        InputStream in = LivaNs.class.getResourceAsStream("/" + name);
        if (in != null) return in;
        String jar = System.getProperty("kalkan.runtime.jar");
        if (jar == null) return null;
        JarFile jf = new JarFile(jar);
        java.util.zip.ZipEntry e = jf.getEntry(name);
        if (e == null) { jf.close(); return null; }
        return new java.io.FilterInputStream(jf.getInputStream(e)) {
            @Override public void close() throws java.io.IOException { super.close(); jf.close(); }
        };
    }
}
