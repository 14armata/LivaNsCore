package net.livans;

import java.io.File;
import java.io.InputStream;
import java.lang.instrument.Instrumentation;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;

/**
 * LivaNsCore acilis ajani (sunucu jar'inin Launcher-Agent-Class'i). Sunucu baslamadan once calisir:
 * <ol>
 * <li>Konsol: logo, renk, Turkce log cevirisi; bekleme sunucusundan portu geri alma (LivaNs.start).</li>
 * <li>Istege bagli LivaNs-JarGuard (kapali kaynak, ayri dagitilir): jar'a gomulu
 * {@code META-INF/livans/jarguard.jar} ya da sunucu klasorunde {@code livans/LivaNs-JarGuard.jar} varsa yuklenir.</li>
 * </ol>
 * Herhangi bir adim basarisiz olursa sunucu yine normal acilir.
 */
public final class LivaNsAjan {
    private LivaNsAjan() {}

    static final String GOMULU_JARGUARD = "META-INF/livans/jarguard.jar";
    static final Path DIS_JARGUARD = Path.of("livans", "LivaNs-JarGuard.jar");

    public static void premain(String args, Instrumentation inst) { basla(inst); }

    public static void agentmain(String args, Instrumentation inst) { basla(inst); }

    private static synchronized void basla(Instrumentation inst) {
        if (System.getProperty("livans.ajan") != null) return; // iki kez yuklenmesin
        System.setProperty("livans.ajan", "1");
        File self = null;
        try {
            self = new File(LivaNsAjan.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            System.setProperty("livans.server.jar", self.getAbsolutePath());
        } catch (Exception ignored) {
            // jar yolu alinamadi: renk acma ve bekleme sunucusu kendi yolunu bulamaz, gerisi calisir
        }
        try {
            LivaNs.start(inst);
        } catch (Throwable t) {
            System.out.println("[LivaNs] UYARI: baslangic ayarlari uygulanamadi: " + t);
        }
        jarguard(inst, self);
    }

    private static void jarguard(Instrumentation inst, File self) {
        if (Boolean.getBoolean("livans.jarguard.kapali")) return;
        File jar = null;
        try {
            if (self != null && self.isFile()) {
                try (JarFile jf = new JarFile(self)) {
                    ZipEntry e = jf.getEntry(GOMULU_JARGUARD);
                    if (e != null) {
                        Path hedef = Path.of("cache", "livans", "jarguard.jar");
                        Files.createDirectories(hedef.getParent());
                        try (InputStream in = jf.getInputStream(e)) {
                            Files.copy(in, hedef, StandardCopyOption.REPLACE_EXISTING);
                        }
                        jar = hedef.toFile();
                    }
                }
            }
            if (jar == null && Files.isRegularFile(DIS_JARGUARD)) jar = DIS_JARGUARD.toFile();
        } catch (Exception e) {
            System.out.println("[LivaNs] UYARI: LivaNs-JarGuard okunamadi: " + e);
        }
        if (jar == null) return; // JarGuard istege bagli
        try {
            System.setProperty("kalkan.runtime.jar", jar.getAbsolutePath());
            // Ust loader: bu sinifin loader'i, boylece JarGuard ayni net.livans.Renk'i (renk ayari) kullanir
            ClassLoader cl = new URLClassLoader(new URL[] {jar.toURI().toURL()}, LivaNsAjan.class.getClassLoader());
            Class.forName("net.kalkan.agent.JarGuardOnly", true, cl).getMethod("start", Instrumentation.class).invoke(null, inst);
        } catch (Throwable t) {
            Throwable c = t instanceof java.lang.reflect.InvocationTargetException ite && ite.getCause() != null ? ite.getCause() : t;
            System.out.println("[LivaNs-JarGuard] UYARI: acilis taramasi calismadi: " + c);
        }
    }
}
