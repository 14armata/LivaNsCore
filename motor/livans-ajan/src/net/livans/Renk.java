package net.livans;

import java.nio.charset.Charset;

/** Konsol renkleri ve karakter seti yardimcilari. */
public final class Renk {
    private Renk() {}

    /** Varsayilan kapali; LivaNsCore motorunda livans.conf ile acilir. */
    static volatile boolean acik = false;
    static volatile boolean utf8 = konsolUtf8();

    public static final String SIFIRLA = "\u001b[0m", KALIN = "\u001b[1m", SOLUK = "\u001b[2m";
    // LivaNs paleti: kirmizi tonlari + koyu siyaha yakin griler
    public static final String KIRMIZI = "\u001b[38;5;196m", YESIL = "\u001b[38;5;252m", SARI = "\u001b[38;5;209m";
    public static final String MAVI = "\u001b[38;5;167m", MOR = "\u001b[38;5;160m", CAMGOBEGI = "\u001b[38;5;203m", GRI = "\u001b[38;5;238m";
    public static final String KOYU_KIRMIZI = "\u001b[38;5;88m", ACIK_GRI = "\u001b[38;5;250m";

    public static boolean acik() { return acik; }
    public static boolean utf8() { return utf8; }

    /** Renk acik ise metni verilen renkle boyar. */
    public static String r(String renk, String metin) { return acik ? renk + metin + SIFIRLA : metin; }

    /**
     * Konsol renk kodlarini (ANSI) destekliyor mu? Windows'un klasik konsolunda (cmd/conhost) bu ozellik
     * varsayilan kapalidir; kapaliyken kodlar "←[1;38;5;203m" gibi cop gorunur, WinKonsol acmayi dener. Windows Terminal, ConEmu, ANSICON veya TERM
     * tanimli bir ortam (panel, git-bash) varsa destekli sayilir. NO_COLOR her zaman kapatir.
     */
    static boolean ansiDestekli() {
        if (System.getenv("NO_COLOR") != null) return false;
        String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
        if (!os.contains("win")) return true;
        if (System.getenv("WT_SESSION") != null || System.getenv("ANSICON") != null
            || "ON".equalsIgnoreCase(System.getenv("ConEmuANSI")) || System.getenv("TERM") != null
            || System.getenv("TERM_PROGRAM") != null) return true;
        // Klasik cmd/conhost: Windows 10+ renk kodlarini destekler ama varsayilan kapali. Plugin'lerin renkli
        // gorunmesinin sebebi de bu: sunucunun JLine'i acilista bu modu aciyor. Biz daha erken (logo) yaziyoruz,
        // bu yuzden ayni modu kendimiz aciyoruz. Acilamazsa (eski Windows, cikti yonlendirilmis) renksiz kalir.
        return WinKonsol.vtAc();
    }

    static boolean konsolUtf8() {
        try {
            String e = System.getProperty("stdout.encoding");
            if (e == null) e = System.getProperty("sun.stdout.encoding");
            if (e == null) e = System.getProperty("native.encoding");
            if (e == null) e = Charset.defaultCharset().name();
            return Charset.forName(e).name().toUpperCase().contains("UTF");
        } catch (Exception ex) { return false; }
    }

    /** UTF-8 desteklemeyen konsollar icin Turkce harfleri ASCII'ye cevirir. */
    public static String ascii(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (char c : s.toCharArray()) {
            switch (c) {
                case 'ı' -> sb.append('i'); case 'İ' -> sb.append('I');
                case 'ş' -> sb.append('s'); case 'Ş' -> sb.append('S');
                case 'ğ' -> sb.append('g'); case 'Ğ' -> sb.append('G');
                case 'ü' -> sb.append('u'); case 'Ü' -> sb.append('U');
                case 'ö' -> sb.append('o'); case 'Ö' -> sb.append('O');
                case 'ç' -> sb.append('c'); case 'Ç' -> sb.append('C');
                case '│' -> sb.append('|'); case '•' -> sb.append('*');
                default -> sb.append(c < 0x80 ? c : '?');
            }
        }
        return sb.toString();
    }

    /** Konsola uygun metin: UTF-8 yoksa ASCII'ye indirgenir. */
    public static String k(String s) { return utf8 ? s : ascii(s); }
}
