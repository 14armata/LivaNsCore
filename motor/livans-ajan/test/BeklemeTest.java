import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Bekleme sunucusu (kesintisiz yeniden baslatma) protokol testi. Gercek bir 1.21.11 istemcisinin yaptigini taklit eder:
 * sunucu listesi ping'i, giris, yapilandirma asamasinda bekleme, BIRAK sonrasi baglantinin korunmasi, GONDER ile
 * Transfer paketi. Kullanim: java -cp kalkan-agent.jar:. BeklemeTest
 */
public class BeklemeTest {
    static int fail = 0;

    static void kontrol(boolean k, String mesaj) {
        System.out.println((k ? "  OK   " : "  HATA ") + mesaj);
        if (!k) fail++;
    }

    public static void main(String[] a) throws Exception {
        int port;
        try (ServerSocket s = new ServerSocket(0)) { port = s.getLocalPort(); }
        Path dir = Files.createTempDirectory("bekleme");
        Path kontrolDosya = dir.resolve("bekleme.kontrol");
        Thread t = new Thread(() -> {
            try { net.livans.Bekleme.main(new String[]{String.valueOf(port), "127.0.0.1", kontrolDosya.toString(), "60"}); }
            catch (Exception e) { e.printStackTrace(); }
        });
        t.setDaemon(true);
        t.start();
        for (int i = 0; i < 50 && !Files.exists(kontrolDosya); i++) Thread.sleep(100);
        kontrol(Files.exists(kontrolDosya), "kontrol dosyasi yazildi");
        int kport = Integer.parseInt(Files.readString(kontrolDosya).trim());
        String durum = "";
        for (int i = 0; i < 50; i++) { durum = komut(kport, "DURUM"); if (durum.startsWith("DINLIYOR")) break; Thread.sleep(100); }
        kontrol(durum.startsWith("DINLIYOR"), "ana port dinleniyor: " + durum);

        // 1) sunucu listesi
        try (Socket s = new Socket("127.0.0.1", port)) {
            OutputStream out = s.getOutputStream();
            DataInputStream in = new DataInputStream(s.getInputStream());
            paket(out, 0, b -> { varInt(b, 774); str(b, "oyna.ornek.com"); b.write(port >> 8); b.write(port & 0xFF); varInt(b, 1); });
            paket(out, 0, b -> {});
            byte[] p = oku(in);
            String json = new String(p, 3, p.length - 3, StandardCharsets.UTF_8);
            kontrol(p[0] == 0 && json.contains("yeniden"), "sunucu listesi cevabi: " + json.substring(0, Math.min(60, json.length())));
        }

        // 2) giris ve bekleme
        Socket oyuncu = new Socket("127.0.0.1", port);
        oyuncu.setSoTimeout(15000);
        OutputStream out = oyuncu.getOutputStream();
        DataInputStream in = new DataInputStream(oyuncu.getInputStream());
        paket(out, 0, b -> { varInt(b, 774); str(b, "oyna.ornek.com\0FML3\0"); b.write(port >> 8); b.write(port & 0xFF); varInt(b, 3); });
        paket(out, 0, b -> { str(b, "Testci"); long64(b, 0x1234L); long64(b, 0x5678L); });
        byte[] bitti = oku(in);
        kontrol(bitti[0] == 0x02, "Login Finished (0x02) geldi");
        paket(out, 0x03, b -> {});
        paket(out, 0x00, b -> { str(b, "tr_tr"); }); // istemci ayarlari (eksik ama sunucu yok sayar)
        byte[] ka = oku(in);
        kontrol(ka[0] == 0x04, "yapilandirma Keep Alive (0x04) geldi");
        Thread.sleep(300);
        kontrol(komut(kport, "DURUM").endsWith(" 1"), "1 oyuncu bekliyor");

        // 3) BIRAK: port bosalmali, oyuncu kopmamali
        String birak = komut(kport, "BIRAK");
        kontrol(birak.startsWith("TAMAM"), "BIRAK cevabi: " + birak);
        boolean bos;
        try (ServerSocket ss = new ServerSocket(port, 1, InetAddress.getByName("127.0.0.1"))) { bos = true; } catch (IOException e) { bos = false; }
        kontrol(bos, "BIRAK sonrasi ana port bos (ana sunucu baglanabilir)");

        // 4) GONDER: Transfer paketi, host FML eki olmadan
        String gonder = komut(kport, "GONDER");
        kontrol(gonder.equals("TAMAM 1"), "GONDER cevabi: " + gonder);
        byte[] tr;
        do { tr = oku(in); } while (tr[0] == 0x04);
        int[] i = {1};
        String host = okuStr(tr, i);
        int tport = okuVarInt(tr, i);
        kontrol(tr[0] == 0x0B && host.equals("oyna.ornek.com") && tport == port, "Transfer (0x0B) -> " + host + ":" + tport);
        oyuncu.close();


        System.out.println(fail == 0 ? "SONUC: bekleme sunucusu testi gecti" : "SONUC: " + fail + " hata");
        System.exit(fail == 0 ? 0 : 1);
    }

    static String komut(int kport, String k) throws IOException {
        try (Socket s = new Socket("127.0.0.1", kport);
             PrintWriter w = new PrintWriter(s.getOutputStream(), true);
             BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream()))) {
            w.println(k);
            String c = r.readLine();
            return c == null ? "" : c;
        } catch (IOException e) {
            return "";
        }
    }

    interface Y { void y(ByteArrayOutputStream b) throws IOException; }

    static void paket(OutputStream out, int id, Y y) throws IOException {
        ByteArrayOutputStream g = new ByteArrayOutputStream();
        varInt(g, id);
        y.y(g);
        ByteArrayOutputStream t = new ByteArrayOutputStream();
        varInt(t, g.size());
        t.write(g.toByteArray());
        out.write(t.toByteArray());
        out.flush();
    }

    static byte[] oku(DataInputStream in) throws IOException {
        int n = varIntOku(in);
        byte[] b = new byte[n];
        in.readFully(b);
        return b;
    }

    static int varIntOku(InputStream in) throws IOException {
        int v = 0, k = 0;
        while (true) { int b = in.read(); if (b < 0) throw new IOException("EOF"); v |= (b & 0x7F) << k; if ((b & 0x80) == 0) return v; k += 7; }
    }

    static int okuVarInt(byte[] p, int[] i) {
        int v = 0, k = 0;
        while (true) { int b = p[i[0]++] & 0xFF; v |= (b & 0x7F) << k; if ((b & 0x80) == 0) return v; k += 7; }
    }

    static String okuStr(byte[] p, int[] i) {
        int n = okuVarInt(p, i);
        String s = new String(p, i[0], n, StandardCharsets.UTF_8);
        i[0] += n;
        return s;
    }

    static void varInt(ByteArrayOutputStream b, int v) {
        while ((v & ~0x7F) != 0) { b.write((v & 0x7F) | 0x80); v >>>= 7; }
        b.write(v);
    }

    static void str(ByteArrayOutputStream b, String s) throws IOException {
        byte[] x = s.getBytes(StandardCharsets.UTF_8);
        varInt(b, x.length);
        b.write(x);
    }

    static void long64(ByteArrayOutputStream b, long v) {
        for (int i = 7; i >= 0; i--) b.write((int) (v >>> (i * 8)) & 0xFF);
    }
}
