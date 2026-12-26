package com.iot.tuyaapp.data;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Rooms and devices as they are given to another phone, in the order of the home. Contains no state (on, off,
 * temperature), alarms or room pictures. See {@link HomeRepository#share} and {@link HomeRepository#addShared}.
 */
public final class HomeShare {
    public static final class SharedRoom {
        public String name = "";
        public int color;
    }

    public static final class SharedDevice {
        public String name = "", type = "", model = "";
        /** The device ID, or "". */
        public String id = "";
        /** Positions in {@link #rooms} and, for infrared appliances, of the hub in {@link #devices}; -1: none. */
        public int room, hub = -1;
        public int gangs, missing;
        public boolean alarm = true, reversed;
        public double tempMin, tempMax;
        /** Settings of an infrared appliance as JSON, or "". */
        public String ir = "";
    }

    public final List<SharedRoom> rooms = new ArrayList<>();
    public final List<SharedDevice> devices = new ArrayList<>();

    public int roomNamed(String name) {
        for (int i = 0; i < rooms.size(); i++) if (rooms.get(i).name.equalsIgnoreCase(name)) return i;
        SharedRoom r = new SharedRoom();
        r.name = name;
        r.color = rooms.size() % 6;
        rooms.add(r);
        return rooms.size() - 1;
    }

    public void write(DataOutputStream out) throws IOException {
        out.writeShort(rooms.size());
        for (SharedRoom r : rooms) {
            write(out, r.name);
            out.writeByte(r.color);
        }
        out.writeShort(devices.size());
        for (SharedDevice d : devices) {
            write(out, d.name);
            write(out, d.type);
            write(out, d.model);
            write(out, d.id);
            out.writeShort(d.room);
            out.writeShort(d.hub);
            out.writeByte(d.gangs);
            out.writeShort(d.missing);
            out.writeBoolean(d.alarm);
            out.writeBoolean(d.reversed);
            out.writeFloat((float) d.tempMin);
            out.writeFloat((float) d.tempMax);
            write(out, d.ir);
        }
    }

    public static HomeShare read(DataInputStream in) throws IOException {
        HomeShare h = new HomeShare();
        for (int n = in.readUnsignedShort(); n > 0; n--) {
            SharedRoom r = new SharedRoom();
            r.name = string(in);
            r.color = in.readUnsignedByte();
            h.rooms.add(r);
        }
        int count = in.readUnsignedShort();
        for (int i = 0; i < count; i++) {
            SharedDevice d = new SharedDevice();
            d.name = string(in);
            d.type = string(in);
            d.model = string(in);
            d.id = string(in);
            d.room = in.readShort();
            d.hub = in.readShort();
            d.gangs = in.readUnsignedByte();
            d.missing = in.readUnsignedShort();
            d.alarm = in.readBoolean();
            d.reversed = in.readBoolean();
            d.tempMin = in.readFloat();
            d.tempMax = in.readFloat();
            d.ir = string(in);
            if (d.room < 0 || d.room >= h.rooms.size() || d.hub >= count) throw new IOException("Wrong position");
            h.devices.add(d);
        }
        return h;
    }

    /** Not writeUTF: learned infrared signals can be longer than its limit. */
    private static void write(DataOutputStream out, String s) throws IOException {
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        out.writeInt(b.length);
        out.write(b);
    }

    private static String string(DataInputStream in) throws IOException {
        int n = in.readInt();
        if (n < 0 || n > in.available()) throw new IOException("Wrong length");
        byte[] b = new byte[n];
        in.readFully(b);
        return new String(b, StandardCharsets.UTF_8);
    }
}
