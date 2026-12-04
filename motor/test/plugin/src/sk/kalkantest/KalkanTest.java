package sk.kalkantest;

import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;

/** Gercek Leaf sunucusunda Kalkan'i dener: her satir "KALKAN-TEST <ad> -> <sonuc>" yazar, sonra sunucuyu kapatir. */
public class KalkanTest extends JavaPlugin {

    interface TC { Object call() throws Throwable; }
    interface ExecFn { Process apply(String s) throws IOException; }

    private void t(String name, TC c) {
        String r;
        try { c.call(); r = "CALISTI"; }
        catch (SecurityException e) { r = "ENGELLENDI"; }
        catch (Throwable e) { r = "CALISTI (hata: " + e.getClass().getSimpleName() + ")"; }
        getLogger().info("KALKAN-TEST " + name + " -> " + r);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onEnable() {
        t("exec", () -> Runtime.getRuntime().exec(new String[]{"id"}));
        t("exec-methodref", () -> { ExecFn f = Runtime.getRuntime()::exec; return f.apply("id"); });
        t("reflection-exec", () -> Runtime.class.getMethod("exec", String.class).invoke(Runtime.getRuntime(), "id"));
        t("network", () -> new Socket("1.1.1.1", 80));
        t("ops-json", () -> Files.writeString(Path.of("ops.json"), "[]"));
        t("setop", () -> { getServer().getOfflinePlayer("saldirgan").setOp(true); return null; });
        t("op-command", () -> getServer().dispatchCommand(getServer().getConsoleSender(), "op saldirgan"));
        t("own-folder", () -> { getDataFolder().mkdirs(); return Files.writeString(getDataFolder().toPath().resolve("veri.yml"), "ok: true"); });
        t("say-command", () -> getServer().dispatchCommand(getServer().getConsoleSender(), "say Kalkan testi"));
        t("config-save", () -> { getConfig().set("deneme", 1); saveConfig(); return null; });
        getServer().getScheduler().runTaskLater(this, () -> {
            getLogger().info("KALKAN-TEST bitti");
            getServer().shutdown();
        }, 40L);
    }
}
