package net.livans;

import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Enumeration;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Windows klasik konsolunda (cmd/conhost) renk kodlarini (VT) acar.
 *
 * Java 21'de yerel Windows API'sine dogrudan erisim yok (FFM Java 22'de geldi). Sunucunun kendisi bunu JLine'in
 * yerel kutuphanesiyle (jline-native, Kernel32.SetConsoleMode) yapiyor; o kutuphane sunucu jar'inin icinde
 * (META-INF/libraries) zaten var. Ayni kutuphaneyi ayri bir loader'da yukleyip modu acilista biz aciyoruz.
 * Herhangi bir adim basarisiz olursa false doner ve konsol renksiz kalir (eski davranis).
 */
final class WinKonsol {
    private WinKonsol() {}

    private static final int ENABLE_PROCESSED_OUTPUT = 0x0001;
    private static final int ENABLE_VIRTUAL_TERMINAL_PROCESSING = 0x0004;

    static boolean vtAc() {
        String jar = System.getProperty("livans.server.jar");
        if (jar == null) return false;
        try (JarFile jf = new JarFile(jar)) {
            JarEntry lib = null;
            for (Enumeration<JarEntry> en = jf.entries(); en.hasMoreElements(); ) {
                JarEntry x = en.nextElement();
                String n = x.getName();
                if (n.startsWith("META-INF/libraries/") && n.contains("jline-native") && n.endsWith(".jar")) { lib = x; break; }
            }
            if (lib == null) return false;
            Path tmp = Files.createTempFile("livans-jline-native-", ".jar");
            tmp.toFile().deleteOnExit();
            try (InputStream in = jf.getInputStream(lib)) {
                Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
            }
            // Ust loader null: sunucunun kendi JLine'iyle cakismaz (yerel kutuphane her yuklemede ayri dosyaya cikarilir)
            @SuppressWarnings("resource")
            URLClassLoader cl = new URLClassLoader(new URL[] {tmp.toUri().toURL()}, null);
            Class<?> k = Class.forName("org.jline.nativ.Kernel32", true, cl);
            int stdout = k.getField("STD_OUTPUT_HANDLE").getInt(null);
            int stderr = k.getField("STD_ERROR_HANDLE").getInt(null);
            if (stdout == 0) return false; // yerel kutuphane yuklenemedi
            boolean ok = ac(k, stdout);
            ac(k, stderr);
            return ok;
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean ac(Class<?> k, int std) throws Exception {
        long h = (long) k.getMethod("GetStdHandle", int.class).invoke(null, std);
        long invalid = k.getField("INVALID_HANDLE_VALUE").getLong(null);
        if (h == 0 || h == invalid) return false;
        int[] mode = new int[1];
        int r = (int) k.getMethod("GetConsoleMode", long.class, int[].class).invoke(null, h, mode);
        if (r == 0) return false; // konsol degil (cikti dosyaya/panele yonlendirilmis)
        if ((mode[0] & ENABLE_VIRTUAL_TERMINAL_PROCESSING) != 0) return true;
        int yeni = mode[0] | ENABLE_PROCESSED_OUTPUT | ENABLE_VIRTUAL_TERMINAL_PROCESSING;
        return (int) k.getMethod("SetConsoleMode", long.class, int.class).invoke(null, h, yeni) != 0;
    }
}
