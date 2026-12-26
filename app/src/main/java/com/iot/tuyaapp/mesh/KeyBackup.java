package com.iot.tuyaapp.mesh;

import com.iot.tuyaapp.data.HomeShare;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Rooms, devices and mesh keys, encrypted for one user, as a file or as one or more QR codes. Both hold the same bytes:
 * "TMK1", 16 bytes salt, 12 bytes nonce, then the compressed content in AES-256-GCM. The AES key is made from the user
 * name and the password with PBKDF2-HMAC-SHA256, so only somebody who knows both can open it.
 */
public final class KeyBackup {
    public static final int MIN_PASSWORD = 8;
    private static final byte[] MAGIC = MeshCrypto.ascii("TMK1");
    private static final int ROUNDS = 200_000;
    private static final int SALT = 16, NONCE = 12, HEAD = 4 + SALT + NONCE;
    private static final int MAX_SIZE = 1 << 20;

    /** A QR code with more characters gets too fine for many phone cameras. */
    private static final int QR_CHARS = 440;
    private static final String QR_START = "TMK1:";

    private static final int FORMAT = 2;

    public static final class Content {
        /** Null when the sender has no mesh keys. */
        public MeshKeys keys;
        public HomeShare home = new HomeShare();
    }

    /** The message is written for the user. */
    public static final class BackupException extends Exception {
        BackupException(String message) {
            super(message);
        }
    }

    /**
     * Slow on purpose (password guessing): not on the main thread.
     *
     * @param keys or null
     */
    public static byte[] seal(MeshKeys keys, HomeShare home, String user, String password) {
        byte[] head = new byte[HEAD];
        new SecureRandom().nextBytes(head);
        System.arraycopy(MAGIC, 0, head, 0, MAGIC.length);
        try {
            return MeshCrypto.concat(head, cipher(Cipher.ENCRYPT_MODE, head, user, password).doFinal(pack(toBytes(keys, home))));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Slow on purpose: not on the main thread. */
    public static Content open(byte[] data, String user, String password) throws BackupException {
        if (!isBackup(data)) throw new BackupException("This is not a backup of this app.");
        byte[] plain;
        try {
            plain = cipher(Cipher.DECRYPT_MODE, Arrays.copyOf(data, HEAD), user, password).doFinal(data, HEAD, data.length - HEAD);
        } catch (GeneralSecurityException e) {
            throw new BackupException("Wrong user name or password, or the backup is damaged.");
        }
        try {
            return fromBytes(unpack(plain));
        } catch (IOException | DataFormatException e) {
            throw new BackupException("This backup was made by a newer version of the app.");
        }
    }

    private static byte[] toBytes(MeshKeys keys, HomeShare home) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try {
            DataOutputStream out = new DataOutputStream(bytes);
            byte[] k = keys == null ? new byte[0] : keys.toBytes(true);
            out.writeByte(FORMAT);
            out.writeInt(k.length);
            out.write(k);
            home.write(out);
        } catch (IOException e) {
            throw new IllegalStateException(e); // not when writing to memory
        }
        return bytes.toByteArray();
    }

    static Content fromBytes(byte[] data) throws IOException {
        Content c = new Content();
        if (data.length > 0 && data[0] == 1) { // the first version: only keys, with a name and room for each device
            c.keys = MeshKeys.fromBytes(data);
            for (MeshNode n : c.keys.nodes) {
                HomeShare.SharedDevice d = new HomeShare.SharedDevice();
                d.id = c.keys.idOf(n);
                d.name = n.name;
                d.type = n.type;
                d.room = c.home.roomNamed(n.room.isEmpty() ? "Living Room" : n.room);
                d.tempMin = 16;
                d.tempMax = 30;
                c.home.devices.add(d);
            }
            return c;
        }
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(data));
        if (in.readUnsignedByte() != FORMAT) throw new IOException("Unknown version");
        int size = in.readInt();
        if (size < 0 || size > in.available()) throw new IOException("Wrong length");
        byte[] k = new byte[size];
        in.readFully(k);
        if (size > 0) c.keys = MeshKeys.fromBytes(k);
        c.home = HomeShare.read(in);
        return c;
    }

    public static boolean isBackup(byte[] data) {
        return data.length > HEAD && Arrays.equals(Arrays.copyOf(data, MAGIC.length), MAGIC);
    }

    private static Cipher cipher(int mode, byte[] head, String user, String password) throws GeneralSecurityException {
        String secret = user.trim().toLowerCase(Locale.ROOT) + "\n" + password;
        byte[] salt = Arrays.copyOfRange(head, 4, 4 + SALT);
        byte[] key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(new PBEKeySpec(secret.toCharArray(), salt, ROUNDS, 256)).getEncoded();
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, head, 4 + SALT, NONCE));
        c.updateAAD(head);
        return c;
    }

    private static byte[] pack(byte[] data) {
        Deflater d = new Deflater(Deflater.BEST_COMPRESSION);
        d.setInput(data);
        d.finish();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        while (!d.finished()) out.write(buffer, 0, d.deflate(buffer));
        d.end();
        return out.toByteArray();
    }

    private static byte[] unpack(byte[] data) throws DataFormatException {
        Inflater f = new Inflater();
        f.setInput(data);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        while (!f.finished()) {
            int n = f.inflate(buffer);
            if (n == 0 || out.size() > MAX_SIZE) throw new DataFormatException();
            out.write(buffer, 0, n);
        }
        f.end();
        return out.toByteArray();
    }

    // ------------------------------------------------------------------ QR codes

    /** The texts of the QR codes: "TMK1:(4 digits that belong together):(number)/(count):(data)". */
    public static List<String> toQr(byte[] sealed) {
        String text = Base64.getUrlEncoder().withoutPadding().encodeToString(sealed);
        String id = MeshCrypto.hex(Arrays.copyOfRange(sealed, 4, 6)); // from the salt
        int count = (text.length() + QR_CHARS - 1) / QR_CHARS;
        List<String> list = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            list.add(QR_START + id + ":" + (i + 1) + "/" + count + ":"
                    + text.substring(i * QR_CHARS, Math.min(text.length(), (i + 1) * QR_CHARS)));
        }
        return list;
    }

    /** Puts scanned QR codes together, in any order. */
    public static final class Collector {
        private String id = "";
        private String[] parts = new String[0];

        /** @return false when this is not one of the app's QR codes */
        public boolean add(String qr) {
            String[] f = qr == null || !qr.startsWith(QR_START) ? new String[0] : qr.split(":", 4);
            if (f.length != 4 || !f[2].matches("[0-9]{1,3}/[0-9]{1,3}")) return false;
            int number = Integer.parseInt(f[2].substring(0, f[2].indexOf('/')));
            int count = Integer.parseInt(f[2].substring(f[2].indexOf('/') + 1));
            if (number < 1 || number > count) return false;
            if (!f[1].equals(id) || count != parts.length) { // another backup: start again
                id = f[1];
                parts = new String[count];
            }
            parts[number - 1] = f[3];
            return true;
        }

        public int count() {
            return parts.length;
        }

        public int found() {
            int n = 0;
            for (String p : parts) if (p != null) n++;
            return n;
        }

        /** The backup, or null while parts are missing. */
        public byte[] result() {
            if (parts.length == 0 || found() < parts.length) return null;
            try {
                return Base64.getUrlDecoder().decode(String.join("", parts));
            } catch (IllegalArgumentException e) {
                return new byte[0]; // open() says that it is not a backup
            }
        }
    }

    private KeyBackup() {
    }
}
