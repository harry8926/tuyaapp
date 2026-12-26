package com.iot.tuyaapp.mesh;

import java.util.Arrays;

import static com.iot.tuyaapp.mesh.MeshCrypto.concat;
import static com.iot.tuyaapp.mesh.MeshCrypto.little;

/** The standard messages the app uses: setup, on/off, brightness and warmth. Numbers are sent lowest byte first. */
final class MeshMessages {
    // Models: what an element of a device can do.
    static final int ON_OFF = 0x1000, LIGHTNESS = 0x1300, TEMPERATURE = 0x1306;

    // Answers.
    static final int COMPOSITION = 0x02, APP_KEY_STATUS = 0x8003, BIND_STATUS = 0x803E, RESET_STATUS = 0x804A,
            ON_OFF_STATUS = 0x8204, LIGHTNESS_STATUS = 0x824E, TEMPERATURE_STATUS = 0x8266;

    /** Warm, neutral and cold in kelvin. */
    static final int[] KELVIN = {2700, 4000, 6500};

    static byte[] getComposition() {
        return new byte[]{(byte) 0x80, 0x08, 0};
    }

    static byte[] addAppKey(byte[] appKey) {
        return concat(new byte[4], appKey); // opcode 00, network key 0, application key 0
    }

    static byte[] bind(int element, int model) {
        return concat(new byte[]{(byte) 0x80, 0x3D}, little(element), little(0), little(model));
    }

    static byte[] reset() {
        return new byte[]{(byte) 0x80, 0x49};
    }

    static byte[] getOnOff() {
        return new byte[]{(byte) 0x82, 0x01};
    }

    static byte[] setOnOff(boolean on, int counter) {
        return new byte[]{(byte) 0x82, 0x02, (byte) (on ? 1 : 0), (byte) counter};
    }

    static byte[] getLightness() {
        return new byte[]{(byte) 0x82, 0x4B};
    }

    static byte[] setLightness(int percent, int counter) {
        return concat(new byte[]{(byte) 0x82, 0x4C}, little(Math.max(1, percent * 0xFFFF / 100)), new byte[]{(byte) counter});
    }

    static byte[] getTemperature() {
        return new byte[]{(byte) 0x82, 0x61};
    }

    static byte[] setTemperature(int mode, int counter) {
        return concat(new byte[]{(byte) 0x82, 0x64}, little(KELVIN[mode]), little(0), new byte[]{(byte) counter});
    }

    /** While a lamp fades, the status holds the value now and the value it goes to: the second one counts. */
    static boolean isOn(byte[] status) {
        return status[status.length >= 3 ? 1 : 0] != 0;
    }

    /** 0 to 100 %. */
    static int percent(byte[] status) {
        int v = little(status, status.length >= 5 ? 2 : 0);
        return v == 0 ? 0 : Math.max(1, Math.round(v * 100f / 0xFFFF));
    }

    /** The nearest of warm, neutral and cold. */
    static int mode(byte[] status) {
        int kelvin = little(status, status.length >= 9 ? 4 : 0), best = 0;
        for (int i = 1; i < KELVIN.length; i++) {
            if (Math.abs(KELVIN[i] - kelvin) < Math.abs(KELVIN[best] - kelvin)) best = i;
        }
        return best;
    }

    /** Fills in what the device can do. */
    static void readComposition(byte[] status, MeshNode node) {
        byte[] switches = new byte[0];
        node.light = node.warmth = -1;
        int i = 11; // page, company, product, version, replay list size, features
        for (int element = 0; element < node.elements && i + 4 <= status.length; element++) {
            int sig = status[i + 2] & 0xFF, vendor = status[i + 3] & 0xFF;
            i += 4;
            for (int m = 0; m < sig && i + 2 <= status.length; m++, i += 2) {
                int model = little(status, i);
                if (model == ON_OFF) switches = concat(switches, new byte[]{(byte) element});
                if (model == LIGHTNESS && node.light < 0) node.light = element;
                if (model == TEMPERATURE && node.warmth < 0) node.warmth = element;
            }
            i += 4 * vendor;
        }
        // A lamp has "on/off" on every element (brightness, warmth), but only the first one is a switch.
        node.switches = node.light >= 0 && switches.length > 1 ? Arrays.copyOf(switches, 1) : switches;
    }

    private MeshMessages() {
    }
}
