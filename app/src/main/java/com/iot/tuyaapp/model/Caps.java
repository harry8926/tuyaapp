package com.iot.tuyaapp.model;

/** Capability flags: what a device type can show or do. */
public final class Caps {
    public static final int POWER = 1;      // on / off
    public static final int DIM = 1 << 1;   // brightness 1-100 %
    public static final int CCT = 1 << 2;   // colour temperature warm / neutral / cold
    public static final int TEMP = 1 << 3;  // temperature + humidity readings
    public static final int DOOR = 1 << 4;  // open / closed contact
    public static final int PRESS = 1 << 5; // button pusher
    public static final int IR = 1 << 6;    // an appliance controlled by infrared through an IR hub
    public static final int ENERGY = 1 << 7;// power metering (W)
    public static final int BATTERY = 1 << 8;
    public static final int IR_HUB = 1 << 9;// sends infrared
    public static final int CURTAIN = 1 << 10; // open / stop / close
    public static final int POSITION = 1 << 11;// how far a curtain is open

    private Caps() {
    }
}
