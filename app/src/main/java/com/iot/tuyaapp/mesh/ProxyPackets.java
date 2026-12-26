package com.iot.tuyaapp.mesh;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Cuts messages into pieces that fit into one Bluetooth packet and puts received ones together (Mesh Profile, section 6.3). */
final class ProxyPackets {
    static final int NETWORK = 0, BEACON = 1, PROVISIONING = 3;
    private static final int COMPLETE = 0, FIRST = 1, NEXT = 2, LAST = 3;
    private static final int MAX = 1024;

    interface Receiver {
        void onMessage(int type, byte[] message);
    }

    static List<byte[]> split(int type, byte[] message, int packetSize) {
        List<byte[]> list = new ArrayList<>();
        int room = packetSize - 1;
        for (int i = 0; i < message.length; i += room) {
            boolean last = i + room >= message.length;
            int part = i == 0 ? last ? COMPLETE : FIRST : last ? LAST : NEXT;
            list.add(MeshCrypto.concat(new byte[]{(byte) (part << 6 | type)},
                    Arrays.copyOfRange(message, i, Math.min(message.length, i + room))));
        }
        return list;
    }

    private final ByteArrayOutputStream open = new ByteArrayOutputStream();
    private int openType = -1;

    void receive(byte[] packet, Receiver r) {
        if (packet.length == 0) return;
        int part = (packet[0] & 0xFF) >> 6, type = packet[0] & 0x3F;
        if (part == COMPLETE || part == FIRST) {
            open.reset();
            openType = type;
        } else if (type != openType) {
            openType = -1;
            return;
        }
        open.write(packet, 1, packet.length - 1);
        if (open.size() > MAX) {
            openType = -1;
        } else if (part == COMPLETE || part == LAST) {
            openType = -1;
            r.onMessage(type, open.toByteArray());
        }
    }
}
