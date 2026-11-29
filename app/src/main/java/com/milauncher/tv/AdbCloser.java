package com.milauncher.tv;

import android.app.ActivityManager;
import android.content.Context;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

import javax.crypto.Cipher;

/**
 * Cliente ADB mínimo hacia el propio box (127.0.0.1:5555) para ejecutar «am force-stop paquete»
 * en silencio. Sin librerías: protocolo ADB (CNXN/AUTH/OPEN/WRTE/OKAY/CLSE) y firma RSA.
 * La clave RSA se genera una sola vez y queda en la carpeta privada de la app.
 * Trabaja en un hilo de fondo que existe solo mientras hay algo para cerrar.
 */
final class AdbCloser {

    private static final int A_CNXN = 0x4e584e43;
    private static final int A_AUTH = 0x48545541;
    private static final int A_OPEN = 0x4e45504f;
    private static final int A_OKAY = 0x59414b4f;
    private static final int A_CLSE = 0x45534c43;
    private static final int A_WRTE = 0x45545257;

    private static final long[] RETRY_MS = {4000, 12000, 30000}; // reintentos si el ADB local aún no está listo
    private static final long AUTH_COOLDOWN_MS = 10 * 60 * 1000L; // no insistir con el aviso de autorización

    private static final Object LOCK = new Object();
    private static final Object KEY_LOCK = new Object();
    private static final LinkedHashSet<String> queue = new LinkedHashSet<>();
    private static boolean running;
    private static volatile long lastAuthFail;
    private static KeyPair cachedKeys;

    private AdbCloser() {
    }

    interface TestCb {
        void done(boolean ok);
    }

    private static class AuthException extends IOException {
        AuthException() {
            super("ADB local sin autorizar");
        }
    }

    private static class Msg {
        int cmd, a0, a1;
        byte[] data;
    }

    // ---------- API ----------

    /** Cierra estas apps con force-stop. Reintenta solo; si no hay forma, llama a onGiveUp (puede ser null). */
    static void closeAsync(Context ctx, List<String> pkgs, final Runnable onGiveUp) {
        final Context app = ctx.getApplicationContext();
        synchronized (LOCK) {
            for (String p : pkgs) if (valid(app, p)) queue.add(p);
            if (running || queue.isEmpty()) return;
            running = true;
        }
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                loop(app, onGiveUp);
            }
        }, "adb-local");
        t.setDaemon(true);
        t.start();
    }

    /** Una prueba de conexión (dispara el aviso de autorización si hace falta). */
    static void testAsync(final Context app, final TestCb cb) {
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                lastAuthFail = 0;
                boolean ok;
                try {
                    shell(app, "echo ok");
                    ok = true;
                } catch (Throwable e) {
                    ok = false;
                }
                cb.done(ok);
            }
        }, "adb-prueba");
        t.setDaemon(true);
        t.start();
    }

    // ---------- Hilo de trabajo ----------

    private static void loop(Context app, Runnable giveUp) {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
        while (true) {
            List<String> batch;
            synchronized (LOCK) {
                if (queue.isEmpty()) {
                    running = false;
                    return;
                }
                batch = new ArrayList<>(queue);
                queue.clear();
            }
            StringBuilder cmd = new StringBuilder();
            for (String p : batch) {
                if (cmd.length() > 0) cmd.append("; ");
                cmd.append("am force-stop ").append(p);
            }
            boolean ok = false;
            for (int attempt = 0; attempt <= RETRY_MS.length && !ok; attempt++) {
                try {
                    shell(app, cmd.toString());
                    ok = true;
                } catch (AuthException ae) {
                    softKill(app, batch);
                    break; // sin autorización no tiene sentido reintentar seguido
                } catch (Throwable t) {
                    if (attempt == 0) softKill(app, batch); // mientras tanto, cierre suave
                    if (attempt < RETRY_MS.length) {
                        try {
                            Thread.sleep(RETRY_MS[attempt]);
                        } catch (InterruptedException ie) {
                            break;
                        }
                    }
                }
            }
            if (!ok && giveUp != null) giveUp.run();
        }
    }

    private static void softKill(Context app, List<String> pkgs) {
        try {
            ActivityManager am = (ActivityManager) app.getSystemService(Context.ACTIVITY_SERVICE);
            for (String p : pkgs) am.killBackgroundProcesses(p);
        } catch (Throwable ignored) {
        }
    }

    /** Solo nombres de paquete normales y nunca lo crítico (ver neverClose). */
    private static boolean valid(Context app, String p) {
        if (p == null || !p.matches("[A-Za-z0-9_.]+")) return false;
        return !neverClose(app.getPackageName(), p);
    }

    /** Lo que jamás se cierra: este launcher, el sistema, ajustes, teclado, control remoto y Bluetooth. */
    static boolean neverClose(String own, String pkg) {
        if (pkg.equals(own) || pkg.equals("android")) return true;
        String p = pkg.toLowerCase();
        return p.startsWith("com.android.systemui") || p.startsWith("com.android.settings")
                || p.startsWith("com.android.tv.settings") || p.startsWith("com.droidlogic")
                || p.startsWith("com.android.inputmethod") || p.startsWith("com.android.bluetooth")
                || p.contains(".ime") || p.contains("inputmethod") || p.contains("keyboard")
                || p.contains("remote") || p.contains("bluetooth");
    }

    // ---------- Conexión ADB ----------

    private static void shell(Context app, String cmd) throws Exception {
        KeyPair kp = keys(app); // la primera vez genera la clave (unos segundos, en segundo plano)
        Socket s = new Socket();
        boolean waitingUser = false;
        try {
            s.connect(new InetSocketAddress("127.0.0.1", 5555), 2500);
            s.setSoTimeout(6000);
            s.setTcpNoDelay(true);
            InputStream in = s.getInputStream();
            OutputStream out = s.getOutputStream();
            send(out, A_CNXN, 0x01000000, 4096, "host::\0".getBytes("UTF-8"));

            int auths = 0;
            Msg m;
            while (true) {
                m = read(in);
                if (m.cmd == A_CNXN) break;
                if (m.cmd != A_AUTH || m.a0 != 1) throw new IOException("respuesta inesperada");
                if (auths == 0) {
                    send(out, A_AUTH, 2, 0, sign(kp, m.data)); // firma con la clave guardada
                    auths = 1;
                } else if (auths == 1) {
                    if (System.currentTimeMillis() - lastAuthFail < AUTH_COOLDOWN_MS) throw new AuthException();
                    send(out, A_AUTH, 3, 0, pubBlob(kp)); // clave nueva: el box pide aceptar (una sola vez)
                    auths = 2;
                    waitingUser = true;
                    s.setSoTimeout(40000);
                } else {
                    throw new AuthException();
                }
            }
            waitingUser = false;
            s.setSoTimeout(15000);

            send(out, A_OPEN, 1, 0, ("shell:" + cmd + "\0").getBytes("UTF-8"));
            while (true) {
                m = read(in);
                if (m.cmd == A_WRTE) send(out, A_OKAY, 1, m.a0, null); // se ignora la salida
                else if (m.cmd == A_CLSE) break;
            }
        } catch (IOException e) {
            if (waitingUser) { // no aceptaron a tiempo o cerraron la conexión
                lastAuthFail = System.currentTimeMillis();
                throw new AuthException();
            }
            throw e;
        } finally {
            try {
                s.close();
            } catch (IOException ignored) {
            }
        }
    }

    private static void send(OutputStream out, int cmd, int a0, int a1, byte[] data) throws IOException {
        int len = data == null ? 0 : data.length;
        int sum = 0;
        if (data != null) for (byte x : data) sum += (x & 0xff);
        ByteBuffer b = ByteBuffer.allocate(24 + len).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(cmd).putInt(a0).putInt(a1).putInt(len).putInt(sum).putInt(cmd ^ 0xffffffff);
        if (data != null) b.put(data);
        out.write(b.array());
        out.flush();
    }

    private static Msg read(InputStream in) throws IOException {
        ByteBuffer h = ByteBuffer.wrap(readFully(in, 24)).order(ByteOrder.LITTLE_ENDIAN);
        Msg m = new Msg();
        m.cmd = h.getInt();
        m.a0 = h.getInt();
        m.a1 = h.getInt();
        int len = h.getInt();
        h.getInt(); // suma de control
        int magic = h.getInt();
        if (magic != (m.cmd ^ 0xffffffff) || len < 0 || len > (1 << 20)) throw new IOException("mensaje inválido");
        m.data = len > 0 ? readFully(in, len) : new byte[0];
        return m;
    }

    private static byte[] readFully(InputStream in, int n) throws IOException {
        byte[] b = new byte[n];
        int off = 0;
        while (off < n) {
            int r = in.read(b, off, n - off);
            if (r < 0) throw new IOException("conexión cerrada");
            off += r;
        }
        return b;
    }

    // ---------- Claves RSA (guardadas en la carpeta privada de la app) ----------

    private static KeyPair keys(Context app) throws Exception {
        synchronized (KEY_LOCK) {
            if (cachedKeys != null) return cachedKeys;
            File priv = new File(app.getFilesDir(), "adb_key.pk8");
            File pub = new File(app.getFilesDir(), "adb_key.x509");
            KeyFactory kf = KeyFactory.getInstance("RSA");
            if (priv.exists() && pub.exists()) {
                try {
                    PrivateKey pr = kf.generatePrivate(new PKCS8EncodedKeySpec(readFile(priv)));
                    PublicKey pu = kf.generatePublic(new X509EncodedKeySpec(readFile(pub)));
                    cachedKeys = new KeyPair(pu, pr);
                    return cachedKeys;
                } catch (Exception ignored) {
                    // archivo dañado: se genera uno nuevo
                }
            }
            KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
            g.initialize(2048);
            KeyPair kp = g.generateKeyPair();
            writeFile(priv, kp.getPrivate().getEncoded());
            writeFile(pub, kp.getPublic().getEncoded());
            cachedKeys = kp;
            return kp;
        }
    }

    private static byte[] readFile(File f) throws IOException {
        FileInputStream in = new FileInputStream(f);
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[1024];
            int r;
            while ((r = in.read(buf)) > 0) bo.write(buf, 0, r);
            return bo.toByteArray();
        } finally {
            in.close();
        }
    }

    private static void writeFile(File f, byte[] data) throws IOException {
        FileOutputStream out = new FileOutputStream(f);
        try {
            out.write(data);
        } finally {
            out.close();
        }
    }

    /** Firma del «token» de ADB: PKCS#1 v1.5 con el prefijo de SHA-1, sin hashear de nuevo. */
    private static byte[] sign(KeyPair kp, byte[] token) throws Exception {
        byte[] prefix = {0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14};
        byte[] block = new byte[256];
        int psLen = 256 - 3 - prefix.length - token.length;
        block[0] = 0;
        block[1] = 1;
        for (int i = 0; i < psLen; i++) block[2 + i] = (byte) 0xff;
        block[2 + psLen] = 0;
        System.arraycopy(prefix, 0, block, 3 + psLen, prefix.length);
        System.arraycopy(token, 0, block, 3 + psLen + prefix.length, token.length);
        Cipher c = Cipher.getInstance("RSA/ECB/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, kp.getPrivate());
        return c.doFinal(block);
    }

    /** Clave pública en el formato propio de ADB (estructura RSAPublicKey en base64). */
    private static byte[] pubBlob(KeyPair kp) throws Exception {
        RSAPublicKey pk = (RSAPublicKey) kp.getPublic();
        BigInteger n = pk.getModulus();
        BigInteger two32 = BigInteger.ONE.shiftLeft(32);
        int n0inv = two32.subtract(n.mod(two32).modInverse(two32)).intValue(); // -1/n0 mod 2^32
        BigInteger rr = BigInteger.ONE.shiftLeft(4096).mod(n);                  // R^2 mod n, R = 2^2048
        ByteBuffer b = ByteBuffer.allocate(4 + 4 + 256 + 256 + 4).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(64);
        b.putInt(n0inv);
        b.put(littleEndian(n, 256));
        b.put(littleEndian(rr, 256));
        b.putInt(pk.getPublicExponent().intValue());
        byte[] key = Base64.encode(b.array(), Base64.NO_WRAP);
        byte[] tail = " milauncher@tv\0".getBytes("UTF-8");
        byte[] out = new byte[key.length + tail.length];
        System.arraycopy(key, 0, out, 0, key.length);
        System.arraycopy(tail, 0, out, key.length, tail.length);
        return out;
    }

    private static byte[] littleEndian(BigInteger v, int len) {
        byte[] be = v.toByteArray();
        byte[] out = new byte[len];
        for (int i = 0; i < len; i++) {
            int idx = be.length - 1 - i;
            out[i] = idx >= 0 ? be[idx] : 0;
        }
        return out;
    }
}
