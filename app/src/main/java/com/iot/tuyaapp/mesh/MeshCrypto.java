package com.iot.tuyaapp.mesh;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.AlgorithmParameters;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECFieldFp;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPublicKeySpec;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.spec.SecretKeySpec;

/** The cryptography of the Bluetooth Mesh Profile, section 3.8. MeshCryptoTest checks it with the profile's sample data. */
final class MeshCrypto {

    static byte[] aes(byte[] key, byte[] block) {
        try {
            Cipher c = Cipher.getInstance("AES/ECB/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"));
            return c.doFinal(block);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e); // part of every Android version
        }
    }

    /** AES-CMAC, RFC 4493. */
    static byte[] cmac(byte[] key, byte[] m) {
        byte[] k = twice(aes(key, new byte[16]));
        int blocks = Math.max(1, (m.length + 15) / 16);
        byte[] last = Arrays.copyOfRange(m, (blocks - 1) * 16, blocks * 16); // padded with zeros
        int rest = m.length - (blocks - 1) * 16;
        if (rest < 16) {
            last[rest] = (byte) 0x80;
            k = twice(k);
        }
        byte[] x = new byte[16];
        for (int i = 0; i < blocks - 1; i++) x = aes(key, xor(x, Arrays.copyOfRange(m, i * 16, i * 16 + 16)));
        return aes(key, xor(x, xor(last, k)));
    }

    private static byte[] twice(byte[] a) {
        byte[] r = new byte[16];
        for (int i = 0; i < 16; i++) r[i] = (byte) (a[i] << 1 | (i < 15 ? (a[i + 1] & 0xFF) >> 7 : 0));
        if (a[0] < 0) r[15] ^= (byte) 0x87;
        return r;
    }

    static byte[] xor(byte[] a, byte[] b) {
        byte[] r = new byte[a.length];
        for (int i = 0; i < r.length; i++) r[i] = (byte) (a[i] ^ b[i]);
        return r;
    }

    // ------------------------------------------------------------------ AES-CCM with a 13-byte nonce, RFC 3610

    static byte[] encrypt(byte[] key, byte[] nonce, byte[] data, int micSize) {
        return concat(ctr(key, nonce, data), mic(key, nonce, data, micSize));
    }

    /** @return the data, or null when the key does not fit or the message was changed */
    static byte[] decrypt(byte[] key, byte[] nonce, byte[] sealed, int micSize) {
        if (sealed.length < micSize) return null;
        int n = sealed.length - micSize;
        byte[] data = ctr(key, nonce, Arrays.copyOf(sealed, n));
        return same(mic(key, nonce, data, micSize), Arrays.copyOfRange(sealed, n, sealed.length)) ? data : null;
    }

    private static byte[] ctr(byte[] key, byte[] nonce, byte[] data) {
        byte[] r = new byte[data.length];
        for (int i = 0; i < data.length; i += 16) {
            byte[] s = aes(key, block(1, nonce, i / 16 + 1));
            for (int j = i; j < Math.min(i + 16, data.length); j++) r[j] = (byte) (data[j] ^ s[j - i]);
        }
        return r;
    }

    private static byte[] mic(byte[] key, byte[] nonce, byte[] data, int size) {
        byte[] x = aes(key, block(1 + 8 * ((size - 2) / 2), nonce, data.length));
        for (int i = 0; i < data.length; i += 16) x = aes(key, xor(x, Arrays.copyOfRange(data, i, i + 16)));
        return Arrays.copyOf(xor(x, aes(key, block(1, nonce, 0))), size);
    }

    private static byte[] block(int flags, byte[] nonce, int count) {
        byte[] b = new byte[16];
        b[0] = (byte) flags;
        System.arraycopy(nonce, 0, b, 1, 13);
        b[14] = (byte) (count >> 8);
        b[15] = (byte) count;
        return b;
    }

    // ------------------------------------------------------------------ key derivation

    static byte[] s1(byte[] m) {
        return cmac(new byte[16], m);
    }

    static byte[] k1(byte[] n, byte[] salt, String p) {
        return cmac(cmac(salt, n), ascii(p));
    }

    /** For the network key itself. @return NID (1 byte), encryption key, privacy key */
    static byte[][] k2(byte[] netKey) {
        byte[] t = cmac(s1(ascii("smk2")), netKey);
        byte[] t1 = cmac(t, new byte[]{0, 1});
        byte[] t2 = cmac(t, concat(t1, new byte[]{0, 2}));
        byte[] t3 = cmac(t, concat(t2, new byte[]{0, 3}));
        return new byte[][]{{(byte) (t1[15] & 0x7F)}, t2, t3};
    }

    /** Network ID, 8 bytes. */
    static byte[] k3(byte[] netKey) {
        byte[] t = cmac(cmac(s1(ascii("smk3")), netKey), concat(ascii("id64"), new byte[]{1}));
        return Arrays.copyOfRange(t, 8, 16);
    }

    /** AID of an application key, 6 bits. */
    static int k4(byte[] appKey) {
        return cmac(cmac(s1(ascii("smk4")), appKey), concat(ascii("id6"), new byte[]{1}))[15] & 0x3F;
    }

    static byte[] beaconKey(byte[] netKey) {
        return k1(netKey, s1(ascii("nkbk")), "id128\u0001");
    }

    static byte[] identityKey(byte[] netKey) {
        return k1(netKey, s1(ascii("nkik")), "id128\u0001");
    }

    // ------------------------------------------------------------------ P-256

    static KeyPair newKeyPair() throws GeneralSecurityException {
        KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
        g.initialize(new ECGenParameterSpec("secp256r1"));
        return g.generateKeyPair();
    }

    static ECParameterSpec p256() throws GeneralSecurityException {
        AlgorithmParameters a = AlgorithmParameters.getInstance("EC");
        a.init(new ECGenParameterSpec("secp256r1"));
        return a.getParameterSpec(ECParameterSpec.class);
    }

    /** X and Y, 64 bytes. */
    static byte[] encode(PublicKey key) {
        ECPoint w = ((ECPublicKey) key).getW();
        return concat(fixed(w.getAffineX()), fixed(w.getAffineY()));
    }

    /** Refuses points that are not on the curve: with those, an attacker could find out the shared secret. */
    static PublicKey decode(byte[] xy) throws GeneralSecurityException {
        BigInteger x = new BigInteger(1, Arrays.copyOf(xy, 32)), y = new BigInteger(1, Arrays.copyOfRange(xy, 32, 64));
        ECParameterSpec spec = p256();
        BigInteger p = ((ECFieldFp) spec.getCurve().getField()).getP();
        BigInteger right = x.pow(3).add(spec.getCurve().getA().multiply(x)).add(spec.getCurve().getB()).mod(p);
        if (x.compareTo(p) >= 0 || y.compareTo(p) >= 0 || !y.multiply(y).mod(p).equals(right)) {
            throw new GeneralSecurityException("Not a point of the curve");
        }
        return KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(new ECPoint(x, y), spec));
    }

    static byte[] ecdh(PrivateKey own, PublicKey other) throws GeneralSecurityException {
        KeyAgreement a = KeyAgreement.getInstance("ECDH");
        a.init(own);
        a.doPhase(other, true);
        return a.generateSecret();
    }

    private static byte[] fixed(BigInteger v) {
        byte[] b = v.toByteArray(), r = new byte[32];
        int n = Math.min(32, b.length);
        System.arraycopy(b, b.length - n, r, 32 - n, n);
        return r;
    }

    // ------------------------------------------------------------------ bytes

    static byte[] ascii(String s) {
        return s.getBytes(StandardCharsets.US_ASCII);
    }

    static byte[] concat(byte[]... parts) {
        int n = 0;
        for (byte[] p : parts) n += p.length;
        byte[] r = new byte[n];
        n = 0;
        for (byte[] p : parts) {
            System.arraycopy(p, 0, r, n, p.length);
            n += p.length;
        }
        return r;
    }

    /** Highest byte first. */
    static byte[] big(long v, int size) {
        byte[] r = new byte[size];
        for (int i = size - 1; i >= 0; i--, v >>= 8) r[i] = (byte) v;
        return r;
    }

    static long big(byte[] b, int from, int size) {
        long v = 0;
        for (int i = from; i < from + size; i++) v = v << 8 | b[i] & 0xFF;
        return v;
    }

    /** Lowest byte first, 2 bytes. */
    static byte[] little(int v) {
        return new byte[]{(byte) v, (byte) (v >> 8)};
    }

    static int little(byte[] b, int from) {
        return b[from] & 0xFF | (b[from + 1] & 0xFF) << 8;
    }

    /** Compares in constant time. */
    static boolean same(byte[] a, byte[] b) {
        return java.security.MessageDigest.isEqual(a, b);
    }

    static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(String.format("%02x", x));
        return s.toString();
    }

    private MeshCrypto() {
    }
}
