package com.iot.tuyaapp.mesh;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import static com.iot.tuyaapp.mesh.MeshCrypto.big;
import static com.iot.tuyaapp.mesh.MeshCrypto.concat;

/**
 * Encrypts, sends and receives mesh messages through one connected device, the proxy, which passes them on (Mesh
 * Profile, sections 3.4 to 3.9). Requests go out one after the other and are repeated until the answer comes.
 * Knows nothing of Android, so MeshNetworkTest can run it against a simulated device. One thread only.
 */
final class MeshNetwork {
    static final int TTL = 7;
    private static final int MIC = 4;
    private static final int SEGMENT = 12;
    private static final int TRIES = 3;
    private static final long ANSWER_MS = 2000, ACK_MS = 1500;

    interface Link {
        /** Sends one message to the proxy; {@code type} as in {@link ProxyPackets}. */
        void send(int type, byte[] message);
    }

    interface Clock {
        void after(long ms, Runnable r);
    }

    interface Listener {
        void onMessage(int source, int opcode, byte[] parameters);
    }

    interface Answer {
        /** @param parameters of the answer, or null when none came */
        void onAnswer(byte[] parameters);
    }

    private static final class Request {
        int to, answerOpcode, tries;
        byte[] message;
        byte[] deviceKey; // null: the application key
        Answer answer;
        // while a long message is being sent
        byte[] sealed;
        int first;
        int missing; // one bit for each part that the device has not confirmed
    }

    private static final class Partial {
        long id;
        byte[][] parts;
        long complete = -1;
    }

    private final MeshKeys keys;
    private final Link link;
    private final Clock clock;
    private final Listener listener;
    private final int nid, aid;
    private final byte[] encryptionKey, privacyKey, networkId, beaconKey;

    private final ArrayDeque<Request> queue = new ArrayDeque<>();
    private Request current;
    private int timer; // only the newest timer counts
    private boolean closed;
    private final Map<Integer, Partial> partials = new HashMap<>();
    /** Highest message number of each sender: older ones are copies that an attacker might have recorded. */
    private final Map<Integer, Long> newest = new HashMap<>();

    MeshNetwork(MeshKeys keys, Link link, Clock clock, Listener listener) {
        this.keys = keys;
        this.link = link;
        this.clock = clock;
        this.listener = listener;
        byte[][] k = MeshCrypto.k2(keys.netKey);
        nid = k[0][0];
        encryptionKey = k[1];
        privacyKey = k[2];
        networkId = MeshCrypto.k3(keys.netKey);
        beaconKey = MeshCrypto.beaconKey(keys.netKey);
        aid = MeshCrypto.k4(keys.appKey);
    }

    void close() {
        closed = true;
        timer++;
        Request r = current;
        current = null;
        if (r != null) r.answer.onAnswer(null);
        while (!queue.isEmpty()) queue.poll().answer.onAnswer(null);
    }

    // ------------------------------------------------------------------ requests

    /**
     * @param deviceKey of the device for setup messages, or null for the application key
     * @param urgent    before the waiting ones, for what the user just tapped
     */
    void request(int to, byte[] message, byte[] deviceKey, int answerOpcode, boolean urgent, Answer answer) {
        if (closed) {
            answer.onAnswer(null);
            return;
        }
        Request r = new Request();
        r.to = to;
        r.message = message;
        r.deviceKey = deviceKey;
        r.answerOpcode = answerOpcode;
        r.answer = answer;
        if (urgent) queue.addFirst(r);
        else queue.addLast(r);
        if (current == null) next();
    }

    private void next() {
        current = queue.poll();
        if (current != null) transmit();
    }

    private void finish(byte[] parameters) {
        Request r = current;
        timer++;
        current = null;
        r.answer.onAnswer(parameters);
        if (current == null) next();
    }

    private void timeout(long ms, Runnable r) {
        int mine = ++timer;
        clock.after(ms, () -> {
            if (!closed && mine == timer) r.run();
        });
    }

    private void transmit() {
        Request r = current;
        r.tries++;
        r.first = keys.nextSequence();
        r.sealed = MeshCrypto.encrypt(r.deviceKey != null ? r.deviceKey : keys.appKey,
                accessNonce(r.deviceKey != null, r.first, keys.address, r.to, keys.sendIv()), r.message, MIC);
        if (r.sealed.length <= 15) {
            sendNetwork(false, r.first, r.to, concat(new byte[]{(byte) keyByte(r)}, r.sealed));
            timeout(ANSWER_MS, this::repeat);
        } else {
            r.missing = (1 << segments(r)) - 1;
            sendSegments(0);
        }
    }

    private void repeat() {
        if (current.tries < TRIES) transmit();
        else finish(null);
    }

    private static int segments(Request r) {
        return (r.sealed.length + SEGMENT - 1) / SEGMENT;
    }

    private int keyByte(Request r) {
        return r.deviceKey != null ? 0 : 0x40 | aid;
    }

    /** Sends the parts that are still missing, and again until the device has confirmed all. */
    private void sendSegments(int round) {
        Request r = current;
        if (round > TRIES) {
            finish(null); // the device does not even confirm the parts
            return;
        }
        int last = segments(r) - 1;
        for (int i = 0; i <= last; i++) {
            if ((r.missing & 1 << i) == 0) continue;
            long header = (long) (0x80 | keyByte(r)) << 24 | (r.first & 0x1FFF) << 10 | i << 5 | last;
            int sequence = round == 0 && i == 0 ? r.first : keys.nextSequence();
            sendNetwork(false, sequence, r.to, concat(big(header, 4),
                    Arrays.copyOfRange(r.sealed, i * SEGMENT, Math.min(r.sealed.length, (i + 1) * SEGMENT))));
            if (current != r || r.missing == 0) return; // confirmed meanwhile
        }
        timeout(ACK_MS, () -> sendSegments(round + 1));
    }

    /** The device tells which parts of a long message it has. */
    private void onAck(int source, byte[] pdu) {
        Request r = current;
        if (r == null || r.sealed == null || r.sealed.length <= 15 || pdu.length != 7) return;
        int zero = (int) (big(pdu, 1, 2) >> 2) & 0x1FFF;
        if (zero != (r.first & 0x1FFF) || source != r.to) return;
        int have = (int) big(pdu, 3, 4);
        if (have == 0) { // it is busy
            finish(null);
            return;
        }
        if (r.missing == 0) return;
        r.missing &= ~have;
        if (r.missing == 0) timeout(2 * ANSWER_MS, this::repeat); // now only the answer is missing
    }

    // ------------------------------------------------------------------ network layer

    private static byte[] accessNonce(boolean device, long sequence, int from, int to, long iv) {
        return concat(new byte[]{(byte) (device ? 2 : 1), 0}, big(sequence, 3), big(from, 2), big(to, 2), big(iv, 4));
    }

    private static byte[] networkNonce(byte[] ttlSequenceSource, long iv) {
        return concat(new byte[]{0}, ttlSequenceSource, new byte[2], big(iv, 4));
    }

    private void sendNetwork(boolean control, int sequence, int to, byte[] transport) {
        link.send(ProxyPackets.NETWORK, seal(control, TTL, sequence, keys.address, to, transport, keys.sendIv()));
    }

    byte[] seal(boolean control, int ttl, int sequence, int from, int to, byte[] transport, long iv) {
        byte[] head = concat(new byte[]{(byte) ((control ? 0x80 : 0) | ttl)}, big(sequence, 3), big(from, 2));
        byte[] body = MeshCrypto.encrypt(encryptionKey, networkNonce(head, iv), concat(big(to, 2), transport), control ? 8 : 4);
        return concat(new byte[]{(byte) ((iv & 1) << 7 | nid)}, MeshCrypto.xor(head, mask(body, iv)), body);
    }

    /** Hides sender and message number from listeners. */
    private byte[] mask(byte[] body, long iv) {
        return Arrays.copyOf(MeshCrypto.aes(privacyKey, concat(new byte[5], big(iv, 4), Arrays.copyOf(body, 7))), 6);
    }

    void receive(int type, byte[] pdu) {
        if (closed) return;
        if (type == ProxyPackets.BEACON) onBeacon(pdu);
        else if (type == ProxyPackets.NETWORK) onNetwork(pdu);
    }

    /** "Secure network beacon": tells the current IV index. */
    private void onBeacon(byte[] b) {
        if (b.length != 22 || b[0] != 1 || !Arrays.equals(Arrays.copyOfRange(b, 2, 10), networkId)) return;
        byte[] proof = Arrays.copyOf(MeshCrypto.cmac(beaconKey, Arrays.copyOfRange(b, 1, 14)), 8);
        if (MeshCrypto.same(proof, Arrays.copyOfRange(b, 14, 22))) keys.updateIv(big(b, 10, 4), (b[1] & 2) != 0);
    }

    private void onNetwork(byte[] p) {
        if (p.length < 14 || (p[0] & 0x7F) != nid) return;
        long iv = (keys.ivIndex & 1) == (p[0] & 0xFF) >> 7 ? keys.ivIndex : keys.ivIndex - 1;
        if (iv < 0) return;
        byte[] body = Arrays.copyOfRange(p, 7, p.length);
        byte[] head = MeshCrypto.xor(Arrays.copyOfRange(p, 1, 7), mask(body, iv));
        boolean control = head[0] < 0;
        byte[] plain = MeshCrypto.decrypt(encryptionKey, networkNonce(head, iv), body, control ? 8 : 4);
        if (plain == null || plain.length < 3) return;
        int sequence = (int) big(head, 1, 3), source = (int) big(head, 4, 2), to = (int) big(plain, 0, 2);
        if (to != keys.address || source == keys.address) return;
        long number = iv << 24 | sequence;
        Long before = newest.get(source);
        if (before != null && number <= before) return;
        newest.put(source, number);
        onTransport(control, sequence, source, iv, Arrays.copyOfRange(plain, 2, plain.length));
    }

    // ------------------------------------------------------------------ transport layer

    private void onTransport(boolean control, int sequence, int source, long iv, byte[] t) {
        boolean segmented = t[0] < 0;
        if (control) {
            if (!segmented && (t[0] & 0x7F) == 0) onAck(source, t);
            return;
        }
        boolean appKey = (t[0] & 0x40) != 0;
        if (appKey && (t[0] & 0x3F) != aid) return;
        if (!segmented) {
            onAccess(source, iv, sequence, appKey, Arrays.copyOfRange(t, 1, t.length), MIC);
            return;
        }
        if (t.length < 5) return;
        int bits = (int) big(t, 1, 3);
        int zero = bits >> 10 & 0x1FFF, i = bits >> 5 & 31, last = bits & 31;
        long first = (sequence & ~0x1FFF) | zero;
        if (first > sequence) first -= 0x2000;
        if (i > last || first < 0) return;
        long id = iv << 24 | first;
        Partial p = partials.get(source);
        if (p == null || p.id < id) {
            p = new Partial();
            p.id = id;
            p.parts = new byte[last + 1][];
            partials.put(source, p);
        } else if (p.id > id || (p.parts != null && p.parts.length != last + 1)) {
            return;
        }
        if (p.complete >= 0) { // our confirmation was lost
            ack(source, zero, p.complete);
            return;
        }
        byte[] part = Arrays.copyOfRange(t, 4, t.length);
        if (part.length != SEGMENT && i < last) return;
        p.parts[i] = part;
        long have = 0;
        for (int j = 0; j <= last; j++) if (p.parts[j] != null) have |= 1L << j;
        if (have != (1L << last + 1) - 1) {
            if (i == last) ack(source, zero, have); // so that the device repeats what is missing
            return;
        }
        byte[] all = concat(p.parts);
        p.complete = have;
        p.parts = null;
        ack(source, zero, have);
        onAccess(source, iv, first, appKey, all, (bits & 0x800000) != 0 ? 8 : MIC);
    }

    private void ack(int to, int zero, long have) {
        sendNetwork(true, keys.nextSequence(), to, concat(new byte[1], big(zero << 2, 2), big(have, 4)));
    }

    private void onAccess(int source, long iv, long sequence, boolean appKey, byte[] sealed, int micSize) {
        MeshNode node = keys.node(source);
        byte[] deviceKey = current != null && current.to == source && current.deviceKey != null ? current.deviceKey
                : node == null ? null : node.deviceKey;
        if (!appKey && deviceKey == null) return;
        byte[] nonce = accessNonce(!appKey, sequence, source, keys.address, iv);
        if (micSize == 8) nonce[1] = (byte) 0x80;
        byte[] m = MeshCrypto.decrypt(appKey ? keys.appKey : deviceKey, nonce, sealed, micSize);
        if (m == null || m.length == 0) return;
        int size = m[0] >= 0 ? 1 : (m[0] & 0x40) == 0 ? 2 : 3;
        if (m.length < size) return;
        int opcode = (int) big(m, 0, size);
        byte[] parameters = Arrays.copyOfRange(m, size, m.length);
        listener.onMessage(source, opcode, parameters);
        if (current != null && current.to == source && current.answerOpcode == opcode) finish(parameters);
    }
}
