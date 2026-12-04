package net.livans;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * LivaNsCore bekleme sunucusu (kesintisiz yeniden baslatma).
 * <p>
 * Ana sunucu yeniden baslarken oyunculari ayni portta tutan cok kucuk bir Minecraft sunucusu. Oyuncular
 * "yapilandirma" asamasinda bekletilir (istemci "dunyaya katiliniyor" ekraninda kalir), dunya yuklenmez. Ana sunucu
 * hazir olunca hepsi Transfer paketiyle geri gonderilir. Sadece java.base kullanir; ana sunucu jar'indan ayri bir JVM
 * olarak calistirilir:
 * <pre>java -Xmx64m -cp bekleme.jar net.livans.Bekleme &lt;port&gt; &lt;ip|*&gt; &lt;kontrol-dosyasi&gt; &lt;azami-bekleme-sn&gt;</pre>
 * Kontrol: 127.0.0.1 uzerinde rastgele bir port; numarasi kontrol dosyasina yazilir. Satir komutlari:
 * DURUM, BIRAK (ana portu birak, oyuncular kalir), GONDER (herkesi ana sunucuya gonder), KAPAT.
 */
public final class Bekleme {

    // Minecraft 1.21.11 paket numaralari (sunucu kaynagindaki *Protocols siniflarindaki kayit sirasi)
    static final int LOGIN_C_DISCONNECT = 0x00;
    static final int LOGIN_C_FINISHED = 0x02;
    static final int LOGIN_S_HELLO = 0x00;
    static final int LOGIN_S_ACK = 0x03;
    static final int CONFIG_C_DISCONNECT = 0x02;
    static final int CONFIG_C_KEEPALIVE = 0x04;
    static final int CONFIG_C_TRANSFER = 0x0B;

    private static final DateTimeFormatter SAAT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private record Oyuncu(String ad, String host, Socket soket, OutputStream out) {}

    private static final List<Oyuncu> OYUNCULAR = new CopyOnWriteArrayList<>();
    private static volatile ServerSocket ana;
    private static volatile boolean gonderildi = false;
    private static int port;
    private static int protokol = 774;

    public static void main(String[] args) throws Exception {
        port = Integer.parseInt(args[0]);
        final String ip = args.length > 1 && !args[1].isBlank() && !"*".equals(args[1]) ? args[1] : null;
        final Path kontrolDosya = Path.of(args.length > 2 ? args[2] : "livans/bekleme.kontrol");
        final long azamiMs = (args.length > 3 ? Long.parseLong(args[3]) : 300L) * 1000L;
        final long baslangic = System.currentTimeMillis();

        // 1) kontrol portu
        final ServerSocket kontrol = new ServerSocket(0, 8, InetAddress.getLoopbackAddress());
        Files.createDirectories(kontrolDosya.toAbsolutePath().getParent());
        Files.writeString(kontrolDosya, String.valueOf(kontrol.getLocalPort()), StandardCharsets.UTF_8);
        log("Bekleme sunucusu başladı (kontrol portu " + kontrol.getLocalPort() + ").");
        baslat("kontrol", () -> kontrolDongusu(kontrol, kontrolDosya));

        // 2) ana port bosalinca dinlemeye basla (ana sunucu kapatinca)
        while (ana == null) {
            try {
                final ServerSocket ss = new ServerSocket();
                ss.setReuseAddress(true);
                ss.bind(ip == null ? new InetSocketAddress(port) : new InetSocketAddress(ip, port), 128);
                ana = ss;
            } catch (IOException e) {
                if (System.currentTimeMillis() - baslangic > 60_000L) {
                    log("Ana port " + port + " 60 sn içinde boşalmadı, çıkılıyor.");
                    Files.deleteIfExists(kontrolDosya);
                    System.exit(2);
                }
                Thread.sleep(100);
            }
        }
        log("Port " + port + " dinleniyor. Oyuncular bekletilecek.");
        final ServerSocket dinleyici = ana;
        baslat("kabul", () -> {
            while (!dinleyici.isClosed()) {
                try {
                    final Socket s = dinleyici.accept();
                    baslat("istemci", () -> istemci(s));
                } catch (IOException e) {
                    // dinleyici kapandi (BIRAK)
                }
            }
        });

        // 3) canli tut, zaman asimi
        while (true) {
            Thread.sleep(10_000L);
            for (final Oyuncu o : OYUNCULAR) {
                try {
                    paket(o.out(), CONFIG_C_KEEPALIVE, b -> b.long64(System.currentTimeMillis()));
                } catch (IOException e) {
                    OYUNCULAR.remove(o);
                }
            }
            if (gonderildi && OYUNCULAR.isEmpty()) break;
            if (System.currentTimeMillis() - baslangic > azamiMs) {
                log("Ana sunucu " + (azamiMs / 1000) + " sn içinde açılmadı; oyuncular bilgilendirilip çıkarılıyor.");
                for (final Oyuncu o : OYUNCULAR) {
                    try {
                        paket(o.out(), CONFIG_C_DISCONNECT, b -> b.nbtString("Sunucu şu an açılamadı. Lütfen birazdan tekrar bağlan."));
                        o.soket().close();
                    } catch (IOException ignored) {
                        // zaten kopmus
                    }
                }
                break;
            }
        }
        Files.deleteIfExists(kontrolDosya);
        log("Bekleme sunucusu kapandı.");
        System.exit(0);
    }

    private static void kontrolDongusu(final ServerSocket kontrol, final Path kontrolDosya) {
        while (true) {
            try (Socket s = kontrol.accept();
                 BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                 PrintWriter out = new PrintWriter(s.getOutputStream(), true, StandardCharsets.UTF_8)) {
                s.setSoTimeout(5000);
                final String komut = in.readLine();
                if (komut == null) continue;
                switch (komut.trim().toUpperCase()) {
                    case "DURUM" -> out.println((ana != null && !ana.isClosed() ? "DINLIYOR " : "BEKLIYOR ") + OYUNCULAR.size());
                    case "BIRAK" -> {
                        final ServerSocket a = ana;
                        if (a != null) a.close();
                        log("Ana port bırakıldı (ana sunucu açılıyor). " + OYUNCULAR.size() + " oyuncu bekliyor.");
                        out.println("TAMAM " + OYUNCULAR.size());
                    }
                    case "GONDER" -> {
                        int n = 0;
                        for (final Oyuncu o : OYUNCULAR) {
                            try {
                                paket(o.out(), CONFIG_C_TRANSFER, b -> b.string(o.host()).varInt(port));
                                n++;
                            } catch (IOException e) {
                                OYUNCULAR.remove(o);
                            }
                        }
                        gonderildi = true;
                        log(n + " oyuncu ana sunucuya geri gönderildi.");
                        out.println("TAMAM " + n);
                    }
                    case "KAPAT" -> {
                        out.println("TAMAM");
                        Files.deleteIfExists(kontrolDosya);
                        System.exit(0);
                    }
                    default -> out.println("BILINMIYOR");
                }
            } catch (IOException e) {
                // tek komut hatasi donguyu bozmasin
            }
        }
    }

    private static void istemci(final Socket s) {
        try {
            s.setTcpNoDelay(true);
            s.setSoTimeout(30_000);
            final DataInputStream in = new DataInputStream(s.getInputStream());
            final OutputStream out = s.getOutputStream();

            // Handshake
            Okuyucu p = Okuyucu.oku(in);
            if (p.id != 0x00) { s.close(); return; }
            final int surum = p.varInt();
            String host = p.string();
            p.ushort();
            final int niyet = p.varInt();
            final int sifir = host.indexOf('\0');
            if (sifir >= 0) host = host.substring(0, sifir);
            if (host.endsWith(".")) host = host.substring(0, host.length() - 1);

            if (niyet == 1) { // sunucu listesi
                protokol = surum;
                Okuyucu.oku(in); // status request
                final String json = "{\"version\":{\"name\":\"LivaNsCore\",\"protocol\":" + surum + "},"
                    + "\"players\":{\"max\":0,\"online\":" + OYUNCULAR.size() + "},"
                    + "\"description\":{\"text\":\"Sunucu yeniden başlıyor, birazdan açılacak...\",\"color\":\"red\"}}";
                paket(out, 0x00, b -> b.string(json));
                try {
                    final Okuyucu ping = Okuyucu.oku(in);
                    final long deger = ping.long64();
                    paket(out, 0x01, b -> b.long64(deger));
                } catch (IOException ignored) {
                    // ping gondermeyen istemci
                }
                s.close();
                return;
            }

            // Giris (niyet 2) ya da aktarim (niyet 3)
            p = Okuyucu.oku(in);
            if (p.id != LOGIN_S_HELLO) { s.close(); return; }
            final String ad = p.string();
            final long most = p.long64();
            final long least = p.long64();
            paket(out, LOGIN_C_FINISHED, b -> b.long64(most).long64(least).string(ad).varInt(0));
            // Login Acknowledged'i bekle
            while (true) {
                p = Okuyucu.oku(in);
                if (p.id == LOGIN_S_ACK) break;
            }
            s.setSoTimeout(0);
            final Oyuncu o = new Oyuncu(ad, host, s, out);
            OYUNCULAR.add(o);
            log(ad + " bekleme alanına alındı.");
            paket(out, CONFIG_C_KEEPALIVE, b -> b.long64(System.currentTimeMillis()));
            if (gonderildi) paket(out, CONFIG_C_TRANSFER, b -> b.string(o.host()).varInt(port));
            // Istemcinin gonderdiklerini (ayarlar, marka, canli tutma cevaplari) oku ve yok say
            while (true) Okuyucu.oku(in);
        } catch (IOException e) {
            // baglanti kapandi
        } finally {
            OYUNCULAR.removeIf(o -> o.soket() == s);
            try {
                s.close();
            } catch (IOException ignored) {
                // yok say
            }
        }
    }

    /**
     * Ana sunucu acilirken (agent premain, port baglanmadan once) cagrilir: calisan bir bekleme sunucusu varsa
     * ana portu birakmasini ister. Oyuncular baglantida kalir; sunucu hazir olunca GONDER ile geri alinir.
     */
    public static boolean anaPortuIste(final Path kontrolDosya) {
        try {
            if (!Files.exists(kontrolDosya)) return false;
            final int kport = Integer.parseInt(Files.readString(kontrolDosya, StandardCharsets.UTF_8).trim());
            try (Socket s = new Socket()) {
                s.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), kport), 2000);
                s.setSoTimeout(5000);
                final PrintWriter w = new PrintWriter(s.getOutputStream(), true, StandardCharsets.UTF_8);
                final BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                w.println("BIRAK");
                final String c = r.readLine();
                return c != null && c.startsWith("TAMAM");
            }
        } catch (Exception e) {
            return false; // bekleme sunucusu yok ya da kapanmis
        }
    }

    // ------------------------------------------------------------------ protokol yardimcilari

    interface Yazan {
        void yaz(Yazici b) throws IOException;
    }

    static void paket(final OutputStream out, final int id, final Yazan icerik) throws IOException {
        final Yazici govde = new Yazici();
        govde.varInt(id);
        icerik.yaz(govde);
        final Yazici tam = new Yazici();
        tam.varInt(govde.size());
        tam.write(govde.toByteArray());
        synchronized (out) {
            out.write(tam.toByteArray());
            out.flush();
        }
    }

    static final class Yazici extends ByteArrayOutputStream {
        Yazici varInt(int v) {
            while ((v & ~0x7F) != 0) {
                write((v & 0x7F) | 0x80);
                v >>>= 7;
            }
            write(v);
            return this;
        }

        Yazici long64(final long v) {
            for (int i = 7; i >= 0; i--) write((int) (v >>> (i * 8)) & 0xFF);
            return this;
        }

        Yazici string(final String s) {
            final byte[] b = s.getBytes(StandardCharsets.UTF_8);
            varInt(b.length);
            write(b, 0, b.length);
            return this;
        }

        /** Ag NBT'si: isimsiz kok String etiketi (metin bileseni olarak gecerli). */
        Yazici nbtString(final String s) {
            final byte[] b = s.getBytes(StandardCharsets.UTF_8);
            write(0x08);
            write((b.length >>> 8) & 0xFF);
            write(b.length & 0xFF);
            write(b, 0, b.length);
            return this;
        }
    }

    static final class Okuyucu {
        final int id;
        private final byte[] veri;
        private int i;

        private Okuyucu(final byte[] veri) throws IOException {
            this.veri = veri;
            this.id = varInt();
        }

        static Okuyucu oku(final DataInputStream in) throws IOException {
            final int uzunluk = varInt(in);
            if (uzunluk <= 0 || uzunluk > 2_097_151) throw new IOException("gecersiz paket uzunlugu");
            final byte[] b = new byte[uzunluk];
            in.readFully(b);
            return new Okuyucu(b);
        }

        private static int varInt(final InputStream in) throws IOException {
            int deger = 0, kaydir = 0;
            while (true) {
                final int b = in.read();
                if (b < 0) throw new EOFException();
                deger |= (b & 0x7F) << kaydir;
                if ((b & 0x80) == 0) return deger;
                kaydir += 7;
                if (kaydir > 35) throw new IOException("VarInt cok uzun");
            }
        }

        private int bayt() throws IOException {
            if (i >= veri.length) throw new EOFException();
            return veri[i++] & 0xFF;
        }

        int varInt() throws IOException {
            int deger = 0, kaydir = 0;
            while (true) {
                final int b = bayt();
                deger |= (b & 0x7F) << kaydir;
                if ((b & 0x80) == 0) return deger;
                kaydir += 7;
                if (kaydir > 35) throw new IOException("VarInt cok uzun");
            }
        }

        String string() throws IOException {
            final int n = varInt();
            if (n < 0 || i + n > veri.length) throw new IOException("gecersiz metin");
            final String s = new String(veri, i, n, StandardCharsets.UTF_8);
            i += n;
            return s;
        }

        int ushort() throws IOException {
            return (bayt() << 8) | bayt();
        }

        long long64() throws IOException {
            long v = 0;
            for (int k = 0; k < 8; k++) v = (v << 8) | bayt();
            return v;
        }
    }

    private static void baslat(final String ad, final Runnable r) {
        final Thread t = new Thread(r, "LivaNs Bekleme " + ad);
        t.setDaemon(true);
        t.start();
    }

    static synchronized void log(final String s) {
        System.out.println("[" + LocalTime.now().format(SAAT) + "] [LivaNs Bekleme] " + s);
    }
}
