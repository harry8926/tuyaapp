package com.iot.tuyaapp.mesh;

import com.iot.tuyaapp.data.HomeShare;

import org.junit.Before;
import org.junit.Test;

import java.security.KeyPair;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Random;
import java.util.Set;

import static com.iot.tuyaapp.mesh.MeshCrypto.big;
import static com.iot.tuyaapp.mesh.MeshCrypto.concat;
import static com.iot.tuyaapp.mesh.MeshCrypto.k1;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** Pairs, sets up and controls a simulated lamp, also when packets get lost. */
public class MeshNetworkTest {
    private static final class Event {
        long at, order;
        Runnable run;
    }

    /** Time that jumps from one event to the next. */
    private long now, count;
    private final PriorityQueue<Event> events = new PriorityQueue<>((a, b) ->
            a.at != b.at ? Long.compare(a.at, b.at) : Long.compare(a.order, b.order));

    private void after(long ms, Runnable r) {
        Event e = new Event();
        e.at = now + ms;
        e.order = count++;
        e.run = r;
        events.add(e);
    }

    private void runAll() {
        while (!events.isEmpty()) {
            Event e = events.poll();
            now = e.at;
            e.run.run();
        }
    }

    /** The other side of the connection: a lamp with 2 elements. */
    private final class Lamp implements MeshNetwork.Link {
        final byte[] composition = MeshCryptoTest.bytes("0200" + "d007" + "0100" + "0100" + "0a00" + "0300"
                + "0000" + "0401" + "0000" + "0200" + "0010" + "0013" + "d0070400" + "0000" + "0200" + "0010" + "0613");
        MeshNetwork tools; // only its seal()
        byte[] encryptionKey, privacyKey, appKey;
        byte[] deviceKey, netKey;
        int address, sequence = 1, lightness = 0xFFFF, kelvin = 4000, lossPercent, commands;
        long iv;
        boolean on, silent, reset;
        final Random random = new Random(7);
        final Set<Long> numbers = new HashSet<>();
        final List<byte[]> toPhone = new ArrayList<>();
        final byte[][] parts = new byte[32][];
        int partsOf = -1, done = -1;
        MeshNetwork phone;

        void start(byte[] netKey, int address, byte[] deviceKey, long iv) {
            this.netKey = netKey;
            this.address = address;
            this.deviceKey = deviceKey;
            this.iv = iv;
            MeshKeys k = new MeshKeys();
            k.netKey = netKey;
            tools = new MeshNetwork(k, null, null, null);
            encryptionKey = MeshCrypto.k2(netKey)[1];
            privacyKey = MeshCrypto.k2(netKey)[2];
        }

        @Override
        public void send(int type, byte[] p) {
            assertEquals(ProxyPackets.NETWORK, type);
            assertTrue(p.length <= 29);
            if (silent || random.nextInt(100) < lossPercent) return;
            byte[] body = Arrays.copyOfRange(p, 7, p.length);
            byte[] mask = MeshCrypto.aes(privacyKey, concat(new byte[5], big(iv, 4), Arrays.copyOf(body, 7)));
            byte[] head = MeshCrypto.xor(Arrays.copyOfRange(p, 1, 7), mask);
            boolean control = head[0] < 0;
            byte[] plain = MeshCrypto.decrypt(encryptionKey, concat(new byte[1], head, new byte[2], big(iv, 4)), body, control ? 8 : 4);
            assertNotNull("not encrypted for this network", plain);
            int seq = (int) big(head, 1, 3), from = (int) big(head, 4, 2), to = (int) big(plain, 0, 2);
            assertTrue("message number used twice", numbers.add((long) from << 24 | seq));
            if (control) return;
            byte[] t = Arrays.copyOfRange(plain, 2, plain.length);
            if (t[0] >= 0) {
                after(20, () -> access(from, to, seq, (t[0] & 0x40) != 0, Arrays.copyOfRange(t, 1, t.length)));
                return;
            }
            int bits = (int) big(t, 1, 3), zero = bits >> 10 & 0x1FFF, i = bits >> 5 & 31, last = bits & 31;
            if (zero != partsOf) {
                partsOf = zero;
                Arrays.fill(parts, null);
            }
            parts[i] = Arrays.copyOfRange(t, 4, t.length);
            int have = 0;
            for (int j = 0; j <= last; j++) if (parts[j] != null) have |= 1 << j;
            int all = have;
            reply(from, true, concat(new byte[1], big(zero << 2, 2), big(all, 4)));
            if (have != (1 << last + 1) - 1 || done == zero) return;
            done = zero;
            int first = (seq & ~0x1FFF) | zero;
            byte[] message = concat(Arrays.copyOf(parts, last + 1));
            after(20, () -> access(from, to, first, (t[0] & 0x40) != 0, message));
        }

        private void reply(int to, boolean control, byte[] transport) {
            byte[] p = tools.seal(control, 5, sequence++, address, to, transport, iv);
            toPhone.add(p);
            if (random.nextInt(100) >= lossPercent) after(10, () -> phone.receive(ProxyPackets.NETWORK, p));
        }

        private void access(int from, int to, int seq, boolean app, byte[] sealed) {
            byte[] nonce = concat(new byte[]{(byte) (app ? 1 : 2), 0}, big(seq, 3), big(from, 2), big(to, 2), big(iv, 4));
            byte[] m = MeshCrypto.decrypt(app ? appKey : deviceKey, nonce, sealed, 4);
            assertNotNull("wrong key", m);
            String op = MeshCrypto.hex(Arrays.copyOf(m, 2));
            if (!app && m[0] == 0) {
                appKey = Arrays.copyOfRange(m, 4, 20);
                answer(from, false, "800300000000");
            } else if (!app && op.equals("8008")) {
                answer(from, false, MeshCrypto.hex(composition));
            } else if (!app && op.equals("803d")) {
                answer(from, false, "803e00" + MeshCrypto.hex(m).substring(4));
            } else if (!app && op.equals("8049")) {
                reset = true;
                answer(from, false, "804a");
            } else if (app && (op.equals("8201") || op.equals("8202"))) {
                if (op.equals("8202")) {
                    commands++;
                    on = m[2] != 0;
                }
                answer(from, true, on ? "820401" : "820400");
            } else if (app && op.equals("824c")) {
                lightness = MeshCrypto.little(m, 2);
                answer(from, true, "824e" + MeshCrypto.hex(MeshCrypto.little(lightness)));
            } else if (app && op.equals("8264")) {
                kelvin = MeshCrypto.little(m, 2);
                answer(from, true, "8266" + MeshCrypto.hex(MeshCrypto.little(kelvin)) + "0000");
            } else {
                throw new AssertionError("Unknown message " + MeshCrypto.hex(m));
            }
        }

        private void answer(int to, boolean app, String hex) {
            byte[] m = MeshCryptoTest.bytes(hex);
            int first = sequence;
            byte[] nonce = concat(new byte[]{(byte) (app ? 1 : 2), 0}, big(first, 3), big(address, 2), big(to, 2), big(iv, 4));
            byte[] sealed = MeshCrypto.encrypt(app ? appKey : deviceKey, nonce, m, 4);
            int keyByte = app ? 0x40 | MeshCrypto.k4(appKey) : 0;
            if (sealed.length <= 15) {
                reply(to, false, concat(new byte[]{(byte) keyByte}, sealed));
                return;
            }
            int last = (sealed.length + 11) / 12 - 1;
            // Sent three times, as a device does that waits for the confirmation.
            for (int round = 0; round < 3; round++) {
                for (int i = 0; i <= last; i++) {
                    long header = (0x80L | keyByte) << 24 | (first & 0x1FFF) << 10 | i << 5 | last;
                    reply(to, false, concat(big(header, 4), Arrays.copyOfRange(sealed, 12 * i, Math.min(sealed.length, 12 * i + 12))));
                }
            }
        }
    }

    private final MeshKeys keys = MeshKeys.create();
    private final Lamp lamp = new Lamp();
    private MeshNode node;
    private MeshNetwork net;

    /** Pairing, with the device's side played here. */
    @Before
    public void pair() throws Exception {
        KeyPair device = MeshCrypto.newKeyPair();
        byte[] capabilities = MeshCryptoTest.bytes("0200010000000000000000"), random = new byte[16];
        new Random(1).nextBytes(random);
        List<byte[]> sent = new ArrayList<>();
        Provisioner p = new Provisioner(keys, new Provisioner.Listener() {
            @Override
            public void send(byte[] pdu) {
                sent.add(pdu);
            }

            @Override
            public void onDone(MeshNode n) {
                node = n;
            }

            @Override
            public void onFailed(String error) {
                throw new AssertionError(error);
            }
        });
        p.begin();
        p.receive(concat(new byte[]{1}, capabilities));
        byte[] phoneKey = Arrays.copyOfRange(sent.get(2), 1, 65), deviceKey = MeshCrypto.encode(device.getPublic());
        byte[] secret = MeshCrypto.ecdh(device.getPrivate(), MeshCrypto.decode(phoneKey));
        p.receive(concat(new byte[]{3}, deviceKey));
        byte[] salt = MeshCrypto.s1(concat(new byte[]{5}, capabilities, new byte[5], phoneKey, deviceKey));
        byte[] key = k1(secret, salt, "prck");
        p.receive(concat(new byte[]{5}, MeshCrypto.cmac(key, concat(random, new byte[16]))));
        byte[] phoneRandom = Arrays.copyOfRange(sent.get(4), 1, 17);
        assertArrayEquals(Arrays.copyOfRange(sent.get(3), 1, 17), MeshCrypto.cmac(key, concat(phoneRandom, new byte[16])));
        p.receive(concat(new byte[]{6}, random));
        byte[] session = MeshCrypto.s1(concat(salt, phoneRandom, random));
        byte[] data = MeshCrypto.decrypt(k1(secret, session, "prsk"), Arrays.copyOfRange(k1(secret, session, "prsn"), 3, 16),
                Arrays.copyOfRange(sent.get(5), 1, 34), 8);
        assertNotNull(data);
        p.receive(new byte[]{8});
        keys.nodes.add(node);
        lamp.start(Arrays.copyOf(data, 16), (int) big(data, 23, 2), k1(secret, session, "prdk"), big(data, 19, 4));
        connect();
    }

    private void connect() {
        net = new MeshNetwork(keys, lamp, this::after, (from, opcode, parameters) -> {
        });
        lamp.phone = net;
    }

    /** @return the answer's parameters, or null */
    private byte[] ask(byte[] message, byte[] deviceKey, int answer) {
        byte[][] got = new byte[1][];
        int[] calls = {0};
        net.request(node.address, message, deviceKey, answer, false, p -> {
            got[0] = p;
            calls[0]++;
        });
        runAll();
        assertEquals(1, calls[0]);
        return got[0];
    }

    private void setUp() {
        byte[] c = ask(MeshMessages.getComposition(), node.deviceKey, MeshMessages.COMPOSITION);
        assertNotNull(c);
        MeshMessages.readComposition(c, node);
        byte[] s = ask(MeshMessages.addAppKey(keys.appKey), node.deviceKey, MeshMessages.APP_KEY_STATUS);
        assertNotNull(s);
        assertEquals(0, s[0]);
        assertNotNull(ask(MeshMessages.bind(node.address, MeshMessages.ON_OFF), node.deviceKey, MeshMessages.BIND_STATUS));
    }

    @Test
    public void pairedDeviceCanBeControlled() {
        setUp();
        assertEquals(2, node.elements);
        assertArrayEquals(new byte[]{0}, node.switches);
        assertEquals(0, node.light);
        assertEquals(1, node.warmth);
        assertArrayEquals(keys.appKey, lamp.appKey);
        byte[] s = ask(MeshMessages.setOnOff(true, 1), null, MeshMessages.ON_OFF_STATUS);
        assertTrue(MeshMessages.isOn(s));
        assertTrue(lamp.on);
        s = ask(MeshMessages.setLightness(50, 2), null, MeshMessages.LIGHTNESS_STATUS);
        assertEquals(50, MeshMessages.percent(s));
        assertEquals(0x7FFF, lamp.lightness);
        s = ask(MeshMessages.setTemperature(2, 3), null, MeshMessages.TEMPERATURE_STATUS);
        assertEquals(2, MeshMessages.mode(s));
        assertEquals(6500, lamp.kelvin);
        assertNotNull(ask(MeshMessages.reset(), node.deviceKey, MeshMessages.RESET_STATUS));
        assertTrue(lamp.reset);
    }

    @Test
    public void worksWhenPacketsGetLost() {
        lamp.lossPercent = 20;
        int ok = 0;
        for (int i = 0; i < 200; i++) {
            if (ask(MeshMessages.addAppKey(keys.appKey), node.deviceKey, MeshMessages.APP_KEY_STATUS) != null) ok++;
        }
        assertTrue("long messages: " + ok, ok > 180);
        ok = 0;
        for (int i = 0; i < 200; i++) if (ask(MeshMessages.setOnOff(true, i), null, MeshMessages.ON_OFF_STATUS) != null) ok++;
        assertTrue("short messages: " + ok, ok > 180); // 3 tries: 95 %
    }

    @Test
    public void givesUpWhenTheDeviceIsGone() {
        lamp.silent = true;
        long from = now;
        assertNull(ask(MeshMessages.setOnOff(true, 1), null, MeshMessages.ON_OFF_STATUS));
        assertNull(ask(MeshMessages.addAppKey(keys.appKey), node.deviceKey, MeshMessages.APP_KEY_STATUS));
        assertTrue(now - from < 15_000);
    }

    @Test
    public void ignoresRepeatedAndForeignMessages() {
        setUp();
        int[] messages = {0};
        net = new MeshNetwork(keys, lamp, this::after, (from, opcode, parameters) -> messages[0]++);
        lamp.phone = net;
        assertNotNull(ask(MeshMessages.getOnOff(), null, MeshMessages.ON_OFF_STATUS));
        assertEquals(1, messages[0]);
        for (byte[] p : lamp.toPhone) net.receive(ProxyPackets.NETWORK, p); // an attacker plays them again
        MeshNetwork other = new MeshNetwork(MeshKeys.create(), null, null, (from, opcode, parameters) -> messages[0]++);
        for (byte[] p : lamp.toPhone) other.receive(ProxyPackets.NETWORK, p); // another home
        assertEquals(1, messages[0]);
        net.receive(ProxyPackets.NETWORK, new byte[20]);
        net.receive(ProxyPackets.BEACON, new byte[3]);
    }

    /** The backup opens on another phone, which gets its own address and can control the lamp. */
    @Test
    public void backupWorksOnAnotherPhone() throws Exception {
        setUp();
        node.name = "Küche";
        node.type = "LAMP";
        node.room = "Kitchen";
        for (int i = 0; i < 30; i++) {
            MeshNode n = new MeshNode();
            n.address = keys.freeAddress(3);
            n.elements = 3;
            new Random(i).nextBytes(n.deviceKey);
            n.name = "Device " + i;
            keys.nodes.add(n);
        }
        byte[] sealed = KeyBackup.seal(keys, new HomeShare(), "Anna", "correct horse");
        assertFalse(MeshCrypto.hex(sealed).contains(MeshCrypto.hex(keys.netKey)));
        List<String> codes = KeyBackup.toQr(sealed);
        assertTrue(codes.size() > 1);
        KeyBackup.Collector c = new KeyBackup.Collector();
        assertFalse(c.add("https://example.com"));
        assertFalse(c.add("TMK1:ab:0/2:x"));
        assertTrue(c.add(KeyBackup.toQr(KeyBackup.seal(MeshKeys.create(), new HomeShare(), "Anna", "something")).get(0))); // another backup
        java.util.Collections.reverse(codes);
        for (String s : codes) {
            assertTrue(c.add(s));
            if (c.found() < codes.size()) assertNull(c.result());
            assertTrue(c.add(s)); // seen twice
        }
        assertArrayEquals(sealed, c.result());
        for (String[] wrong : new String[][]{{"Anna", "wrong horse"}, {"Bob", "correct horse"}}) {
            try {
                KeyBackup.open(sealed, wrong[0], wrong[1]);
                throw new AssertionError("opened by the wrong user");
            } catch (KeyBackup.BackupException expected) {
                assertTrue(expected.getMessage().startsWith("Wrong user name or password"));
            }
        }
        MeshKeys second = KeyBackup.open(c.result(), " anna", "correct horse").keys;
        assertTrue(second.isSameNetwork(keys));
        assertEquals(31, second.nodes.size());
        assertEquals("Küche", second.nodes.get(0).name);
        assertEquals(keys.idOf(node), second.idOf(second.nodes.get(0)));
        assertTrue(second.address >= 0x7000 && second.address < 0x7F00);
        assertNotEquals(keys.address, second.address);
        net = new MeshNetwork(second, lamp, this::after, (from, opcode, parameters) -> {
        });
        lamp.phone = net;
        assertTrue(MeshMessages.isOn(ask(MeshMessages.setOnOff(true, 9), null, MeshMessages.ON_OFF_STATUS)));

        keys.nodes.remove(5);
        keys.merge(second);
        assertEquals(31, keys.nodes.size());
        sealed[sealed.length / 2] ^= 1;
        try {
            KeyBackup.open(sealed, "Anna", "correct horse");
            throw new AssertionError("opened a damaged backup");
        } catch (KeyBackup.BackupException expected) {
            assertNotNull(expected.getMessage());
        }
    }

    /** After a crash the stored counter must be ahead of every number that was sent. */
    @Test
    public void neverReusesNumbers() throws Exception {
        byte[][] stored = {keys.toBytes(false)};
        MeshKeys k = MeshKeys.fromBytes(stored[0]);
        Set<Integer> used = new HashSet<>();
        for (int restart = 0; restart < 20; restart++) {
            k.saver = x -> stored[0] = x.toBytes(false);
            for (int i = 0; i < 50 * restart; i++) assertTrue(used.add(k.nextSequence()));
            k = MeshKeys.fromBytes(stored[0]);
        }
        k.updateIv(1, true);
        assertEquals(0, k.sendIv());
        assertTrue(used.add(k.nextSequence()));
        k.updateIv(1, false);
        assertEquals(1, k.sendIv());
        assertEquals(0, k.nextSequence());
        k.updateIv(0, false);
        assertEquals(1, k.ivIndex);
    }
}
