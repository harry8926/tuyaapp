package com.iot.tuyaapp.mesh;

import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.SecureRandom;
import java.util.Arrays;

import static com.iot.tuyaapp.mesh.MeshCrypto.big;
import static com.iot.tuyaapp.mesh.MeshCrypto.concat;
import static com.iot.tuyaapp.mesh.MeshCrypto.k1;

/**
 * Gives a new device the network key and an address (Mesh Profile, section 5.4). The two sides agree on a secret with
 * P-256, so a listener does not learn the key. No code is compared: the devices this app is for have no display.
 */
final class Provisioner {
    private static final int INVITE = 0, CAPABILITIES = 1, START = 2, PUBLIC_KEY = 3, CONFIRMATION = 5, RANDOM = 6, DATA = 7,
            COMPLETE = 8, FAILED = 9;
    private static final int[] SIZES = {1, 11, 5, 64, 0, 16, 16, 33, 0, 1};

    interface Listener {
        /** Sends one message (type and content) to the device. */
        void send(byte[] pdu);

        void onDone(MeshNode node);

        void onFailed(String error);
    }

    private final MeshKeys keys;
    private final KeyPair own;
    private final byte[] random;
    private final Listener listener;

    private final byte[] invite = {5}; // the device draws attention to itself for 5 seconds
    private byte[] capabilities, start, secret, salt, deviceConfirmation;
    private final MeshNode node = new MeshNode();
    private int expected = CAPABILITIES;

    Provisioner(MeshKeys keys, Listener listener) throws GeneralSecurityException {
        this(keys, MeshCrypto.newKeyPair(), randomBytes(), listener);
    }

    /** For the test with the profile's sample data. */
    Provisioner(MeshKeys keys, KeyPair own, byte[] random, Listener listener) {
        this.keys = keys;
        this.own = own;
        this.random = random;
        this.listener = listener;
    }

    private static byte[] randomBytes() {
        byte[] b = new byte[16];
        new SecureRandom().nextBytes(b);
        return b;
    }

    void begin() {
        send(INVITE, invite);
    }

    private void send(int type, byte[] content) {
        listener.send(concat(new byte[]{(byte) type}, content));
    }

    void receive(byte[] pdu) {
        if (expected < 0 || pdu.length == 0) return;
        int type = pdu[0];
        byte[] content = Arrays.copyOfRange(pdu, 1, pdu.length);
        if (type == FAILED) {
            fail("The device refused the pairing (reason " + (content.length > 0 ? content[0] : 0) + ").");
        } else if (type != expected || content.length != SIZES[type]) {
            fail("The device gave an unexpected answer.");
        } else {
            try {
                next(type, content);
            } catch (GeneralSecurityException e) {
                fail("The device sent a wrong key.");
            }
        }
    }

    private void next(int type, byte[] c) throws GeneralSecurityException {
        switch (type) {
            case CAPABILITIES:
                capabilities = c;
                node.elements = Math.max(1, c[0] & 0xFF);
                if ((c[2] & 1) == 0) {
                    fail("The device needs an encryption that this app does not support.");
                    return;
                }
                if ((c[4] & 2) != 0) {
                    fail("The device only accepts pairing with a code from its maker.");
                    return;
                }
                start = new byte[5]; // P-256 and AES-CMAC, no public key by other means, no code
                send(START, start);
                expected = PUBLIC_KEY;
                send(PUBLIC_KEY, MeshCrypto.encode(own.getPublic()));
                break;
            case PUBLIC_KEY:
                byte[] ours = MeshCrypto.encode(own.getPublic());
                if (Arrays.equals(ours, c)) throw new GeneralSecurityException("Our own key came back");
                secret = MeshCrypto.ecdh(own.getPrivate(), MeshCrypto.decode(c));
                salt = MeshCrypto.s1(concat(invite, capabilities, start, ours, c));
                expected = CONFIRMATION;
                send(CONFIRMATION, confirmation(random));
                break;
            case CONFIRMATION:
                if (Arrays.equals(c, confirmation(random))) throw new GeneralSecurityException("Our own answer came back");
                deviceConfirmation = c;
                expected = RANDOM;
                send(RANDOM, random);
                break;
            case RANDOM:
                if (!MeshCrypto.same(confirmation(c), deviceConfirmation)) {
                    fail("The device could not prove who it is. Try again.");
                    return;
                }
                byte[] provisioningSalt = MeshCrypto.s1(concat(salt, random, c));
                byte[] nonce = Arrays.copyOfRange(k1(secret, provisioningSalt, "prsn"), 3, 16);
                node.deviceKey = k1(secret, provisioningSalt, "prdk");
                node.address = keys.freeAddress(node.elements);
                byte[] data = concat(keys.netKey, new byte[]{0, 0, (byte) (keys.ivUpdating ? 2 : 0)},
                        big(keys.ivIndex, 4), big(node.address, 2));
                expected = COMPLETE;
                send(DATA, MeshCrypto.encrypt(k1(secret, provisioningSalt, "prsk"), nonce, data, 8));
                break;
            default:
                expected = -1;
                listener.onDone(node);
        }
    }

    /** No code: 16 zero bytes in its place. */
    private byte[] confirmation(byte[] r) {
        return MeshCrypto.cmac(k1(secret, salt, "prck"), concat(r, new byte[16]));
    }

    private void fail(String error) {
        expected = -1;
        listener.onFailed(error);
    }
}
