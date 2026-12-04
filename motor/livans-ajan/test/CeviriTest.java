package net.livans;

import java.nio.file.*;
import java.util.*;

/** Ceviri: sabit havuzu degisimi sonrasi sinif yuklenebilmeli ve metinler Turkce donmeli. */
public class CeviriTest {
    public static void main(String[] a) throws Exception {
        Map<String, String> dict;
        try (var in = Files.newInputStream(Path.of(a[0]))) { dict = Ceviri.load(in, false); }
        Ceviri c = new Ceviri(dict);
        byte[] orig = Files.readAllBytes(Path.of(a[1]));
        byte[] tr = c.rewrite(orig);
        if (tr == null) throw new AssertionError("eslesme bulunamadi");
        ClassLoader l = new ClassLoader(CeviriTest.class.getClassLoader()) {
            @Override protected Class<?> findClass(String n) { return defineClass(n, tr, 0, tr.length); }
        };
        Class<?> k = l.loadClass("Ornek");
        String s1 = (String) k.getMethod("durdur").invoke(null);
        String s2 = (String) k.getMethod("hazir").invoke(null);
        String s3 = (String) k.getMethod("birlesik", String.class).invoke(null, "Towny");
        String s4 = (String) k.getMethod("dokunma").invoke(null);
        double d = (double) k.getMethod("sayi").invoke(null);
        check(s1, "Sunucu durduruluyor");
        check(s2, "Sunucu hazır ({})! Komutlar için \"help\" yazın");
        check(s3, "Etkinleştiriliyor: Towny");
        check(s4, "Stopping server now");      // birebir eslesmeyen metne dokunulmaz
        if (d != 3.25) throw new AssertionError("double sabiti bozuldu: " + d);
        System.out.println("CeviriTest: " + s1 + " | " + s2 + " | " + s3);
    }
    static void check(String got, String want) { if (!got.equals(want)) throw new AssertionError("beklenen '" + want + "', gelen '" + got + "'"); }
}
