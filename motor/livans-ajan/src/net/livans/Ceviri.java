package net.livans;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.instrument.ClassFileTransformer;
import java.nio.charset.StandardCharsets;
import java.security.ProtectionDomain;
import java.util.*;

/**
 * Sunucu siniflarindaki log metinlerini Turkceye cevirir.
 *
 * Yontem: sinif dosyasinin sabit havuzundaki (constant pool) CONSTANT_Utf8 girdilerinden, sozlukteki
 * bir metinle BIREBIR eslesenler degistirilir. Sinifin geri kalani sabit havuzuna indeksle baktigi icin
 * girdinin uzunlugunun degismesi guvenlidir; bytecode'a, metotlara, frame'lere dokunulmaz.
 *
 * Sadece sunucunun kendi siniflari (Minecraft, Paper, Leaf...) cevrilir. Plugin siniflarina ve JDK'ya dokunulmaz.
 */
public final class Ceviri implements ClassFileTransformer {

    /** Bayt uzunluguna gore gruplanmis sozluk: uzunluk -> (orijinal bayt, yeni bayt) */
    private final Map<Integer, List<byte[][]>> byLen = new HashMap<>();
    private final int count;
    private volatile int translatedClasses;

    private static final String[] PREFIXES = {
        "net/minecraft/", "com/mojang/", "org/bukkit/", "io/papermc/", "com/destroystokyo/", "org/spigotmc/",
        "org/purpurmc/", "org/dreeam/", "gg/pufferfish/", "org/galemc/", "co/aikar/", "ca/spottedleaf/"
    };

    Ceviri(Map<String, String> dict) {
        dict.forEach((k, v) -> {
            byte[] a = mutf8(k), b = mutf8(v);
            if (a.length > 0 && b.length <= 65535) byLen.computeIfAbsent(a.length, x -> new ArrayList<>()).add(new byte[][]{a, b});
        });
        count = dict.size();
    }

    int size() { return count; }
    int translatedClasses() { return translatedClasses; }

    /** Sozluk dosyasini okur. ascii=true ise Turkce harfler ASCII karsiliklarina cevrilir (UTF-8 olmayan konsollar icin). */
    static Map<String, String> load(InputStream in, boolean ascii) throws Exception {
        Map<String, String> m = new LinkedHashMap<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.isEmpty() || line.startsWith("#")) continue;
                int tab = line.indexOf('\t');
                if (tab <= 0) continue;
                String k = unescape(line.substring(0, tab)), v = unescape(line.substring(tab + 1));
                m.put(k, ascii ? Renk.ascii(v) : v);
            }
        }
        return m;
    }

    private static String unescape(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                if (n == 'u' && i + 4 < s.length()) { sb.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16)); i += 4; }
                else sb.append(n == 'n' ? '\n' : n == 't' ? '\t' : n);
            } else sb.append(c);
        }
        return sb.toString();
    }

    @Override
    public byte[] transform(ClassLoader loader, String className, Class<?> redefined, ProtectionDomain pd, byte[] b) {
        if (loader == null || className == null || redefined != null) return null;
        boolean ours = false;
        for (String p : PREFIXES) if (className.startsWith(p)) { ours = true; break; }
        if (!ours || isPluginLoader(loader)) return null;
        try {
            byte[] out = rewrite(b);
            if (out != null) translatedClasses++;
            return out;
        } catch (Throwable t) {
            return null; // ceviri asla sunucuyu bozmamali
        }
    }

    private static boolean isPluginLoader(ClassLoader l) {
        for (int d = 0; l != null && d < 16; l = l.getParent(), d++)
            if (l.getClass().getName().endsWith("PluginClassLoader")) return true;
        return false;
    }

    /** @return degismis sinif dosyasi veya hic eslesme yoksa null */
    byte[] rewrite(byte[] b) {
        if (b.length < 10 || (b[0] & 0xFF) != 0xCA || (b[1] & 0xFF) != 0xFE || (b[2] & 0xFF) != 0xBA || (b[3] & 0xFF) != 0xBE) return null;
        int n = u2(b, 8), off = 10;
        List<int[]> hits = null;          // {girdi baslangici, girdi sonu, sozluk grubu indeksi, grup ici indeks}
        for (int i = 1; i < n; i++) {
            int tag = b[off] & 0xFF;
            switch (tag) {
                case 1 -> {
                    int len = u2(b, off + 1);
                    List<byte[][]> cands = byLen.get(len);
                    if (cands != null) {
                        for (int k = 0; k < cands.size(); k++) {
                            byte[] key = cands.get(k)[0];
                            if (Arrays.equals(b, off + 3, off + 3 + len, key, 0, len)) {
                                if (hits == null) hits = new ArrayList<>();
                                hits.add(new int[]{off, off + 3 + len, len, k});
                                break;
                            }
                        }
                    }
                    off += 3 + len;
                }
                case 3, 4 -> off += 5;
                case 5, 6 -> { off += 9; i++; }
                case 7, 8, 16, 19, 20 -> off += 3;
                case 9, 10, 11, 12, 17, 18 -> off += 5;
                case 15 -> off += 4;
                default -> { return null; } // bilinmeyen sabit turu: dokunma
            }
        }
        if (hits == null) return null;
        int delta = 0;
        for (int[] h : hits) delta += byLen.get(h[2]).get(h[3])[1].length - h[2];
        byte[] out = new byte[b.length + delta];
        int src = 0, dst = 0;
        for (int[] h : hits) {
            System.arraycopy(b, src, out, dst, h[0] - src);
            dst += h[0] - src;
            byte[] val = byLen.get(h[2]).get(h[3])[1];
            out[dst++] = 1;
            out[dst++] = (byte) (val.length >> 8);
            out[dst++] = (byte) val.length;
            System.arraycopy(val, 0, out, dst, val.length);
            dst += val.length;
            src = h[1];
        }
        System.arraycopy(b, src, out, dst, b.length - src);
        return out;
    }

    private static int u2(byte[] b, int o) { return ((b[o] & 0xFF) << 8) | (b[o + 1] & 0xFF); }

    /** Java'nin sinif dosyalarinda kullandigi "modified UTF-8" kodlamasi. */
    static byte[] mutf8(String s) {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != 0 && c < 0x80) o.write(c);
            else if (c < 0x800) { o.write(0xC0 | (c >> 6)); o.write(0x80 | (c & 0x3F)); }
            else { o.write(0xE0 | (c >> 12)); o.write(0x80 | ((c >> 6) & 0x3F)); o.write(0x80 | (c & 0x3F)); }
        }
        return o.toByteArray();
    }
}
