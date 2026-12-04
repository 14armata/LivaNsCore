import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/** Kesintisiz yeniden baslatma testi icin sahte oyuncu: bekleme sunucusuna girer, Transfer paketini bekler. */
public class BeklemeIstemci {
    public static void main(String[] a) throws Exception {
        String host = a[0];
        int port = Integer.parseInt(a[1]);
        int sure = Integer.parseInt(a[2]);
        try (Socket s = new Socket(host, port)) {
            s.setSoTimeout(sure * 1000);
            OutputStream out = s.getOutputStream();
            DataInputStream in = new DataInputStream(s.getInputStream());
            paket(out, 0, b -> { varInt(b, 774); str(b, host); b.write(port >> 8); b.write(port & 0xFF); varInt(b, 2); });
            paket(out, 0, b -> { str(b, "Bekleyen"); for (int i = 0; i < 16; i++) b.write(i); });
            byte[] p = oku(in);
            if (p[0] != 0x02) { System.out.println("HATA: giris cevabi " + p[0]); System.exit(1); }
            paket(out, 0x03, b -> {});
            System.out.println("BEKLIYOR");
            while (true) {
                p = oku(in);
                if (p[0] == 0x0B) {
                    int[] i = {1};
                    int n = okuVarInt(p, i);
                    String h = new String(p, i[0], n, StandardCharsets.UTF_8);
                    i[0] += n;
                    System.out.println("TRANSFER " + h + ":" + okuVarInt(p, i));
                    return;
                }
            }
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
        int v = 0, k = 0;
        while (true) { int b = in.read(); if (b < 0) throw new IOException("EOF"); v |= (b & 0x7F) << k; if ((b & 0x80) == 0) break; k += 7; }
        byte[] b = new byte[v];
        in.readFully(b);
        return b;
    }

    static int okuVarInt(byte[] p, int[] i) {
        int v = 0, k = 0;
        while (true) { int b = p[i[0]++] & 0xFF; v |= (b & 0x7F) << k; if ((b & 0x80) == 0) return v; k += 7; }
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
}
