package com.iot.tuyaapp.mesh;

import org.junit.Test;

import java.math.BigInteger;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.spec.ECPrivateKeySpec;
import java.util.ArrayList;
import java.util.List;

import static com.iot.tuyaapp.mesh.MeshCrypto.hex;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** Compares with the sample data in chapter 8 of the Bluetooth Mesh Profile specification. */
public class MeshCryptoTest {
    static byte[] bytes(String hex) {
        byte[] b = new byte[hex.length() / 2];
        for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(hex.substring(2 * i, 2 * i + 2), 16);
        return b;
    }

    static final String NET_KEY = "7dd7364cd842ad18c17c2b820c84c3d6", APP_KEY = "63964771734fbd76e3b40519d1d94a48",
            DEVICE_KEY = "9d6dd0e96eb25dc19a40ed9914f8f03f";

    @Test
    public void keyDerivation() {
        assertEquals("b73cefbd641ef2ea598c2b6efb62f79c", hex(MeshCrypto.s1(MeshCrypto.ascii("test"))));
        assertEquals("f6ed15a8934afbe7d83e8dcb57fcf5d7", hex(MeshCrypto.cmac(MeshCrypto.cmac(
                bytes("2ba14ffa0df84a2831938d57d276cab4"), bytes("3216d1509884b533248541792b877f98")),
                bytes("5a09d60797eeb4478aada59db3352a0d"))));
        byte[][] k = MeshCrypto.k2(bytes("f7a2a44f8e8a8029064f173ddc1e2b00"));
        assertEquals("7f", hex(k[0]));
        assertEquals("9f589181a0f50de73c8070c7a6d27f46", hex(k[1]));
        assertEquals("4c715bd4a64b938f99b453351653124f", hex(k[2]));
        assertEquals("ff046958233db014", hex(MeshCrypto.k3(bytes("f7a2a44f8e8a8029064f173ddc1e2b00"))));
        assertEquals(0x38, MeshCrypto.k4(bytes("3216d1509884b533248541792b877f98")));
        assertEquals("3ecaff672f673370", hex(MeshCrypto.k3(bytes(NET_KEY))));
        assertEquals("5423d967da639a99cb02231a83f7d254", hex(MeshCrypto.beaconKey(bytes(NET_KEY))));
        assertEquals("84396c435ac48560b5965385253e210c", hex(MeshCrypto.identityKey(bytes(NET_KEY))));
        assertEquals(0x26, MeshCrypto.k4(bytes(APP_KEY)));
    }

    /** Message #6: "AppKey Add" from 0003 to 1201 in two parts. */
    @Test
    public void networkMessage() {
        MeshKeys keys = new MeshKeys();
        keys.netKey = bytes(NET_KEY);
        keys.appKey = bytes(APP_KEY);
        MeshNetwork net = new MeshNetwork(keys, (t, m) -> {
        }, (ms, r) -> {
        }, (s, o, p) -> {
        });
        byte[] nonce = bytes("02003129ab0003120112345678");
        byte[] sealed = MeshCrypto.encrypt(bytes(DEVICE_KEY), nonce, bytes("0056341263964771734fbd76e3b40519d1d94a48"), 4);
        assertEquals("ee9dddfd2169326d23f3afdfcfdc18c52fdef772e0e17308", hex(sealed));
        assertEquals("68cab5c5348a230afba8c63d4e686364979deaf4fd40961145939cda0e", hex(net.seal(false, 4, 0x3129ab, 3, 0x1201,
                MeshCrypto.concat(bytes("8026ac01"), java.util.Arrays.copyOf(sealed, 12)), 0x12345678)));
        assertEquals("681615b5dd4a846cae0c032bf0746f44f1b8cc8ce5edc57e55beed49c0", hex(net.seal(false, 4, 0x3129ac, 3, 0x1201,
                MeshCrypto.concat(bytes("8026ac21"), java.util.Arrays.copyOfRange(sealed, 12, 24)), 0x12345678)));
        sealed[3] ^= 1;
        assertNull(MeshCrypto.decrypt(bytes(DEVICE_KEY), nonce, sealed, 4));
    }

    @Test
    public void beacon() {
        MeshKeys keys = new MeshKeys();
        keys.netKey = bytes(NET_KEY);
        keys.ivIndex = 0x12345677;
        MeshNetwork net = new MeshNetwork(keys, null, null, null);
        net.receive(ProxyPackets.BEACON, bytes("01003ecaff672f673370123456788ea261582f364f6e")); // last bit changed
        assertEquals(0x12345677, keys.ivIndex);
        net.receive(ProxyPackets.BEACON, bytes("01003ecaff672f673370123456788ea261582f364f6f"));
        assertEquals(0x12345678, keys.ivIndex);
    }

    /** Section 8.7: pairing without a code. */
    @Test
    public void pairing() throws Exception {
        String own = "2c31a47b5779809ef44cb5eaaf5c3e43d5f8faad4a8794cb987e9b03745c78dd919512183898dfbecd52e2408e43871fd021109117bd3ed4eaf8437743715d4f";
        String device = "f465e43ff23d3f1b9dc7dfc04da8758184dbc966204796eccf0d6cf5e16500cc0201d048bcbbd899eeefc424164e33c201c2b010ca6b4d43a8a155cad8ecb279";
        KeyPair pair = new KeyPair(MeshCrypto.decode(bytes(own)), KeyFactory.getInstance("EC").generatePrivate(new ECPrivateKeySpec(
                new BigInteger("06a516693c9aa31a6084545d0c5db641b48572b97203ddffb7ac73f7d0457663", 16), MeshCrypto.p256())));
        assertEquals("ab85843a2f6d883f62e5684b38e307335fe6e1945ecd19604105c6f23221eb69",
                hex(MeshCrypto.ecdh(pair.getPrivate(), MeshCrypto.decode(bytes(device)))));
        List<String> sent = new ArrayList<>();
        MeshNode[] done = new MeshNode[1];
        MeshKeys keys = MeshKeys.create();
        // The sample invites with 0 seconds of attention, the app with 5, so the values after that are calculated here.
        Provisioner p = new Provisioner(keys, pair, bytes("8b19ac31d58b124c946209b5db1021b9"), new Provisioner.Listener() {
            @Override
            public void send(byte[] pdu) {
                sent.add(hex(pdu));
            }

            @Override
            public void onDone(MeshNode node) {
                done[0] = node;
            }

            @Override
            public void onFailed(String error) {
                throw new AssertionError(error);
            }
        });
        byte[] secret = bytes("ab85843a2f6d883f62e5684b38e307335fe6e1945ecd19604105c6f23221eb69");
        // the sample itself
        byte[] sampleSalt = MeshCrypto.s1(bytes("00" + "0100010000000000000000" + "0000000000" + own + device));
        assertEquals("5faabe187337c71cc6c973369dcaa79a", hex(sampleSalt));
        byte[] key = MeshCrypto.k1(secret, sampleSalt, "prck");
        assertEquals("e31fe046c68ec339c425fc6629f0336f", hex(key));
        assertEquals("b38a114dfdca1fe153bd2c1e0dc46ac2", hex(MeshCrypto.cmac(key, bytes("8b19ac31d58b124c946209b5db1021b9" + "00000000000000000000000000000000"))));
        byte[] sampleSession = MeshCrypto.s1(MeshCrypto.concat(sampleSalt, bytes("8b19ac31d58b124c946209b5db1021b9" + "55a2a2bca04cd32ff6f346bd0a0c1a3a")));
        assertEquals("a21c7d45f201cf9489a2fb57145015b4", hex(sampleSession));
        assertEquals("c80253af86b33dfa450bbdb2a191fea3", hex(MeshCrypto.k1(secret, sampleSession, "prsk")));
        assertTrue(hex(MeshCrypto.k1(secret, sampleSession, "prsn")).endsWith("da7ddbe78b5f62b81d6847487e"));
        assertEquals("0520adad5e0142aa3e325087b4ec16d8", hex(MeshCrypto.k1(secret, sampleSession, "prdk")));
        assertEquals("d0bd7f4a89a2ff6222af59a90a60ad58acfe3123356f5cec2973e0ec50783b10c7", hex(MeshCrypto.encrypt(
                bytes("c80253af86b33dfa450bbdb2a191fea3"), bytes("da7ddbe78b5f62b81d6847487e"),
                bytes("efb2255e6422d330088e09bb015ed707056700010203040b0c"), 8)));
        // the app's own pairing, with the device's part from the sample
        p.begin();
        p.receive(bytes("010100010000000000000000"));
        p.receive(bytes("03" + device));
        byte[] salt = MeshCrypto.s1(bytes("05" + "0100010000000000000000" + "0000000000" + own + device));
        byte[] ck = MeshCrypto.k1(secret, salt, "prck");
        p.receive(MeshCrypto.concat(new byte[]{5}, MeshCrypto.cmac(ck, bytes("55a2a2bca04cd32ff6f346bd0a0c1a3a" + "00000000000000000000000000000000"))));
        p.receive(bytes("0655a2a2bca04cd32ff6f346bd0a0c1a3a"));
        p.receive(new byte[]{8});
        assertEquals("0005", sent.get(0));
        assertEquals("020000000000", sent.get(1));
        assertEquals("03" + own, sent.get(2));
        assertEquals("068b19ac31d58b124c946209b5db1021b9", sent.get(4));
        assertEquals(6, sent.size());
        assertEquals(33 * 2 + 2, sent.get(5).length());
        assertTrue(done[0].address >= 0x100 && done[0].address < 0x7000);
    }

    @Test(expected = GeneralSecurityException.class)
    public void refusesPointsBesideTheCurve() throws Exception {
        byte[] b = new byte[64];
        b[5] = 1;
        MeshCrypto.decode(b);
    }

    @Test
    public void proxyPackets() {
        for (int size : new int[]{20, 21, 66, 244}) {
            for (int length : new int[]{1, 19, 20, 38, 39, 65, 200}) {
                byte[] m = new byte[length];
                for (int i = 0; i < length; i++) m[i] = (byte) i;
                byte[][] got = new byte[1][];
                ProxyPackets in = new ProxyPackets();
                for (byte[] p : ProxyPackets.split(ProxyPackets.PROVISIONING, m, size)) {
                    assertTrue(p.length <= size);
                    in.receive(p, (type, message) -> {
                        assertEquals(ProxyPackets.PROVISIONING, type);
                        got[0] = message;
                    });
                }
                assertArrayEquals(m, got[0]);
            }
        }
    }
}
