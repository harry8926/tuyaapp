package com.iot.tuyaapp.mesh;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/** A device that was paired with the app's own keys. */
public final class MeshNode {
    /** Address of its first element; the others follow. */
    public int address;
    public int elements = 1;
    /** Only this device and the app know it; used for setup and removal. */
    public byte[] deviceKey = new byte[16];
    public String mac = "";
    /** Elements (0, 1, ...) that can be switched on and off, one per gang. */
    public byte[] switches = new byte[0];
    /** Element with brightness / warmth, or -1. */
    public int light = -1, warmth = -1;
    /** Only in backups of the first version; now {@link com.iot.tuyaapp.data.HomeShare} has them. */
    public String name = "", type = "", room = "";

    void write(DataOutputStream out) throws IOException {
        out.writeShort(address);
        out.writeByte(elements);
        out.write(deviceKey);
        out.writeUTF(mac);
        out.writeByte(switches.length);
        out.write(switches);
        out.writeByte(light);
        out.writeByte(warmth);
        out.writeUTF(name);
        out.writeUTF(type);
        out.writeUTF(room);
    }

    static MeshNode read(DataInputStream in) throws IOException {
        MeshNode n = new MeshNode();
        n.address = in.readUnsignedShort();
        n.elements = in.readUnsignedByte();
        in.readFully(n.deviceKey);
        n.mac = in.readUTF();
        n.switches = new byte[in.readUnsignedByte()];
        in.readFully(n.switches);
        n.light = in.readByte();
        n.warmth = in.readByte();
        n.name = in.readUTF();
        n.type = in.readUTF();
        n.room = in.readUTF();
        return n;
    }
}
