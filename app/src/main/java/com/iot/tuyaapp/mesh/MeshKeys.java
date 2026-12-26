package com.iot.tuyaapp.mesh;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The app's own Bluetooth Mesh network: its keys and its devices. The keys are random numbers made on this phone.
 *
 * Every phone needs its own address in the network: devices ignore a sender whose message counter goes back. So a phone
 * that imports the keys picks a new address and starts counting at 0. Addresses are picked at random, because two
 * phones with the same keys cannot ask each other which ones are taken.
 */
public final class MeshKeys {
    private static final int FORMAT = 1;
    private static final int FIRST_DEVICE = 0x0100, FIRST_PHONE = 0x7000, END = 0x7F00;
    private static final int MAX_SEQUENCE = 0xFFFFFF;
    private static final int RESERVE = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    interface Saver {
        void save(MeshKeys keys);
    }

    byte[] netKey = new byte[16];
    byte[] appKey = new byte[16];
    long created;
    long ivIndex;
    /** The network is changing to {@link #ivIndex}: send with the one before, accept both. */
    boolean ivUpdating;
    /** This phone. */
    int address;
    private int sequence;
    /** Numbers below this one may have been used. It is stored before they are, so none is used twice after a crash. */
    private int reserved;
    public final List<MeshNode> nodes = new ArrayList<>();
    Saver saver = keys -> {
    };

    public static MeshKeys create() {
        MeshKeys k = new MeshKeys();
        RANDOM.nextBytes(k.netKey);
        RANDOM.nextBytes(k.appKey);
        k.created = System.currentTimeMillis();
        k.newAddress();
        return k;
    }

    private void newAddress() {
        address = FIRST_PHONE + RANDOM.nextInt(END - FIRST_PHONE);
        sequence = 0;
        reserved = 0;
    }

    int nextSequence() {
        if (sequence >= MAX_SEQUENCE) newAddress();
        if (sequence >= reserved) {
            reserved = Math.min(MAX_SEQUENCE, sequence + RESERVE);
            saver.save(this);
        }
        return sequence++;
    }

    long sendIv() {
        return ivUpdating && ivIndex > 0 ? ivIndex - 1 : ivIndex;
    }

    /** What the network said about its IV index. Older values than ours are ignored. */
    void updateIv(long index, boolean updating) {
        if (index < ivIndex || index > ivIndex + 42 || (index == ivIndex && (updating || !ivUpdating))) return;
        long before = sendIv();
        ivIndex = index;
        ivUpdating = updating;
        if (sendIv() > before) { // the counter starts again with every new IV index
            sequence = 0;
            reserved = 0;
        }
        saver.save(this);
    }

    /** A free range of addresses for a new device. */
    int freeAddress(int elements) {
        for (; ; ) {
            int a = FIRST_DEVICE + RANDOM.nextInt(FIRST_PHONE - FIRST_DEVICE - elements);
            boolean free = true;
            for (MeshNode n : nodes) free &= a + elements <= n.address || a >= n.address + n.elements;
            if (free) return a;
        }
    }

    public MeshNode node(int elementAddress) {
        for (MeshNode n : nodes) if (elementAddress >= n.address && elementAddress < n.address + n.elements) return n;
        return null;
    }

    /** Shown to the user, to see whether two phones have the same keys. It is public: devices broadcast it. */
    public String networkId() {
        return MeshCrypto.hex(MeshCrypto.k3(netKey)).toUpperCase(Locale.ROOT);
    }

    public long created() {
        return created;
    }

    /** The ID of a device's tile. */
    public String idOf(MeshNode n) {
        return idPrefix() + String.format(Locale.US, "%04x", n.address);
    }

    private String idPrefix() {
        return ID_PREFIX + networkId().toLowerCase(Locale.ROOT).substring(0, 8) + "-";
    }

    private static final String ID_PREFIX = "mesh-";

    public static boolean isOwnId(String id) {
        return id != null && id.startsWith(ID_PREFIX);
    }

    public MeshNode byId(String id) {
        for (MeshNode n : nodes) if (idOf(n).equals(id)) return n;
        return null;
    }

    public boolean isSameNetwork(MeshKeys other) {
        return MeshCrypto.same(netKey, other.netKey);
    }

    /** Takes over the devices of a backup of the same network that are not known here. */
    public void merge(MeshKeys backup) {
        for (MeshNode n : backup.nodes) if (node(n.address) == null) nodes.add(n);
        if (backup.ivIndex > ivIndex) updateIv(Math.min(backup.ivIndex, ivIndex + 42), backup.ivUpdating);
        saver.save(this);
    }

    // ------------------------------------------------------------------ storage

    /** A copy for a backup, which is encrypted on another thread. */
    public MeshKeys copy() {
        try {
            return fromBytes(toBytes(true));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** @param backup leave out what belongs to this phone only */
    byte[] toBytes(boolean backup) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try {
            DataOutputStream out = new DataOutputStream(bytes);
            out.writeByte(FORMAT);
            out.write(netKey);
            out.write(appKey);
            out.writeLong(created);
            out.writeInt((int) ivIndex);
            out.writeBoolean(ivUpdating);
            out.writeShort(backup ? 0 : address);
            out.writeInt(backup ? 0 : reserved);
            out.writeShort(nodes.size());
            for (MeshNode n : nodes) n.write(out);
        } catch (IOException e) {
            throw new IllegalStateException(e); // not when writing to memory
        }
        return bytes.toByteArray();
    }

    static MeshKeys fromBytes(byte[] data) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(data));
        if (in.readUnsignedByte() != FORMAT) throw new IOException("Unknown version");
        MeshKeys k = new MeshKeys();
        in.readFully(k.netKey);
        in.readFully(k.appKey);
        k.created = in.readLong();
        k.ivIndex = in.readInt() & 0xFFFFFFFFL;
        k.ivUpdating = in.readBoolean();
        k.address = in.readUnsignedShort();
        k.sequence = k.reserved = in.readInt();
        int n = in.readUnsignedShort();
        for (int i = 0; i < n; i++) k.nodes.add(MeshNode.read(in));
        if (k.address == 0) k.newAddress();
        return k;
    }
}
