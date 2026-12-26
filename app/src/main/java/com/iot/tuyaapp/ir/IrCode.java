package com.iot.tuyaapp.ir;

import java.util.Base64;

/**
 * An infrared signal as Tuya's IR hubs store it: the lengths of light and pause in microseconds, light first,
 * each as 16 bits with the low byte first, written as Base64. It does not contain the carrier frequency.
 */
public final class IrCode {
    public static String fromPulses(int[] times) {
        byte[] b = new byte[times.length * 2];
        for (int i = 0; i < times.length; i++) {
            int t = Math.max(0, Math.min(65535, times[i]));
            b[2 * i] = (byte) t;
            b[2 * i + 1] = (byte) (t >> 8);
        }
        return Base64.getEncoder().encodeToString(b);
    }

    public static int[] toPulses(String code) {
        byte[] b = Base64.getDecoder().decode(code);
        int[] t = new int[b.length / 2];
        for (int i = 0; i < t.length; i++) t[i] = (b[2 * i] & 0xFF) | (b[2 * i + 1] & 0xFF) << 8;
        return t;
    }

    /** The SDK passes values of "raw" data points as hex text. */
    public static String toHex(String code) {
        StringBuilder sb = new StringBuilder();
        for (byte b : Base64.getDecoder().decode(code)) sb.append(String.format("%02x", b & 0xFF));
        return sb.toString();
    }

    /** A learned signal as the hub reports it, in hex or Base64; null when it is not a signal. */
    public static String fromReport(Object value) {
        String s = value == null ? "" : value.toString().trim();
        try {
            if (s.length() % 4 == 0 && s.matches("[0-9a-fA-F]{8,}")) {
                byte[] b = new byte[s.length() / 2];
                for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
                return Base64.getEncoder().encodeToString(b);
            }
            if (s.length() % 4 == 1 && s.startsWith("1")) s = s.substring(1); // the marker used when sending
            return toPulses(s).length < 4 ? null : s;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private IrCode() {
    }
}
