package com.iot.tuyaapp.ir;

import java.util.Arrays;

/**
 * Builds the infrared signal of a TV key or of a complete air conditioner state, in microseconds, light first.
 * The same code as iot/design/firmware/components/ir_core (ir_key.c, ir_ac.c) in Java; IrEncoderTest checks
 * that both give the same signals. The formats are described in iot/design/ir/IR-DESIGN.md.
 */
public final class IrEncoder {
    /** Key protocols; the numbers are used in assets/ir_codes.json. */
    public static final int NEC = 1, NEC_EXT = 2, SAMSUNG32 = 3, SONY12 = 4, SONY15 = 5, SONY20 = 6, RC5 = 7, RC6 = 8, KASEIKYO = 9;

    /** Air conditioner protocols; index 0 is not used. */
    public static final String[] AC_BRANDS = {null, "Midea / Coolix", "Gree", "LG", "LG (type 2)", "Daikin", "Samsung",
            "Mitsubishi Electric", "TCL", "Panasonic"};
    public static final int COOL = 0, HEAT = 1, FAN = 2, AUTO = 3, DRY = 4;

    /** Lowest and highest temperature of each protocol. */
    private static final int[][] AC_RANGE = {{16, 30}, {17, 30}, {16, 30}, {16, 30}, {16, 30}, {10, 32}, {16, 30}, {16, 31}, {16, 31}, {16, 30}};

    public static int minTemp(int brand) {
        return AC_RANGE[brand][0];
    }

    public static int maxTemp(int brand) {
        return AC_RANGE[brand][1];
    }

    /** Protocols without a swing command only have a toggle, so the app could not know the state. */
    public static boolean hasSwing(int brand) {
        return brand != 1 && brand != 3 && brand != 4;
    }

    private int[] t = new int[256];
    private int n;

    private void add(boolean mark, int us) {
        if (us == 0 || (n == 0 && !mark)) return; // a signal starts with light
        if (n > 0 && ((n & 1) == 1) == mark) {
            t[n - 1] = Math.min(65535, t[n - 1] + us);
            return;
        }
        if (n == t.length) t = Arrays.copyOf(t, n * 2);
        t[n++] = Math.min(65535, us);
    }

    private int[] result() {
        return Arrays.copyOf(t, n);
    }

    // ------------------------------------------------------------------ keys

    /** @param toggle RC5 and RC6: must change with every press of a key */
    public static int[] key(int proto, int addr, int cmd, boolean toggle) {
        IrEncoder e = new IrEncoder();
        int frames = proto >= SONY12 && proto <= SONY20 ? 3 : 1;
        for (int f = 0; f < frames; f++) e.keyFrame(proto, addr, cmd, toggle);
        return e.result();
    }

    private void keyFrame(int proto, int a, int c, boolean toggle) {
        int from = n;
        switch (proto) {
            case NEC:
                distance(new int[]{a, ~a, c, ~c}, 8960, 4480, 560, 1680, 560);
                pad(from, 108000, 20000);
                break;
            case NEC_EXT:
                distance(new int[]{a, a >> 8, c, c >> 8}, 8960, 4480, 560, 1680, 560);
                pad(from, 108000, 20000);
                break;
            case SAMSUNG32:
                distance(new int[]{a, a, c, ~c}, 4480, 4480, 560, 1680, 560);
                pad(from, 108000, 20000);
                break;
            case SONY12:
            case SONY15:
            case SONY20: {
                int bits = proto == SONY12 ? 12 : proto == SONY15 ? 15 : 20;
                int v = (c & 0x7F) | a << 7;
                add(true, 2400);
                add(false, 600);
                for (int i = 0; i < bits; i++) {
                    add(true, (v >> i & 1) == 1 ? 1200 : 600);
                    add(false, 600);
                }
                pad(from, 45000, 10000);
                break;
            }
            case RC5: {
                int v = 1 << 13 | ((c & 0x40) != 0 ? 0 : 1 << 12) | (toggle ? 1 << 11 : 0) | (a & 0x1F) << 6 | (c & 0x3F);
                add(true, 889); // the first half of the start bit is silence
                for (int i = 12; i >= 0; i--) halves((v >> i & 1) == 0, 889);
                pad(from, 113778, 40000);
                break;
            }
            case RC6: {
                add(true, 2664);
                add(false, 888);
                halves(true, 444);
                for (int i = 0; i < 3; i++) halves(false, 444);
                halves(toggle, 888);
                int v = (a & 0xFF) << 8 | (c & 0xFF);
                for (int i = 15; i >= 0; i--) halves((v >> i & 1) == 1, 444);
                pad(from, 106000, 40000);
                break;
            }
            case KASEIKYO: {
                int[] d = new int[6];
                d[0] = a >> 8 & 0xFF;
                d[1] = a >> 16 & 0xFF;
                int p = d[0] ^ d[1];
                d[2] = ((p & 15) ^ (p >> 4)) | (a & 0xF0);
                d[3] = (a & 0x0F) | (c & 0x0F) << 4;
                d[4] = (a >> 24 & 3) << 6 | (c >> 4 & 0x3F);
                d[5] = d[2] ^ d[3] ^ d[4];
                distance(d, 3456, 1728, 432, 1296, 432);
                pad(from, 130000, 40000);
                break;
            }
            default:
                throw new IllegalArgumentException("Unknown protocol " + proto);
        }
    }

    private void pad(int from, int period, int minGap) {
        int used = 0;
        for (int i = from; i < n; i++) used += t[i];
        add(false, used + minGap < period ? period - used : minGap);
    }

    private void halves(boolean first, int us) {
        add(first, us);
        add(!first, us);
    }

    private void distance(int[] d, int headMark, int headSpace, int mark, int one, int zero) {
        add(true, headMark);
        add(false, headSpace);
        bits(d, 0, d.length * 8, mark, one, zero);
        add(true, mark);
    }

    /** Lowest bit first. */
    private void bits(int[] d, int offset, int bits, int mark, int one, int zero) {
        for (int i = 0; i < bits; i++) {
            add(true, mark);
            add(false, (d[offset + i / 8] >> (i % 8) & 1) == 1 ? one : zero);
        }
    }

    // ------------------------------------------------------------------ air conditioners

    /** @param fan 0 auto, 1 low, 2 medium, 3 high */
    public static int[] ac(int brand, boolean on, int mode, int temp, int fan, boolean swing) {
        if (mode < 0 || mode > DRY || fan < 0 || fan > 3) throw new IllegalArgumentException("mode or fan");
        IrEncoder e = new IrEncoder();
        int p = on ? 1 : 0, s = swing ? 1 : 0;
        switch (brand) {
            case 1:
                e.coolix(p, mode, temp, fan);
                break;
            case 2:
                e.gree(p, mode, temp, fan, s);
                break;
            case 3:
            case 4:
                e.lg(p, mode, temp, fan, brand == 4);
                break;
            case 5:
                e.daikin(p, mode, temp, fan, s);
                break;
            case 6:
                e.samsung(p, mode, temp, fan, s);
                break;
            case 7:
                e.mitsubishi(p, mode, temp, fan, s);
                break;
            case 8:
                e.tcl(p, mode, temp, fan, s);
                break;
            case 9:
                e.panasonic(p, mode, temp, fan, s);
                break;
            default:
                throw new IllegalArgumentException("Unknown air conditioner protocol " + brand);
        }
        return e.result();
    }

    private void block(int[] d, int offset, int bytes, int headMark, int headSpace, int mark, int one, int zero, int gap) {
        add(true, headMark);
        add(false, headSpace);
        bits(d, offset, bytes * 8, mark, one, zero);
        add(true, mark);
        add(false, gap);
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static int sum(int[] d, int from, int count, int start) {
        int s = start;
        for (int i = from; i < from + count; i++) s += d[i];
        return s & 0xFF;
    }

    private void coolix(int power, int mode, int temp, int fan) {
        int[] temps = {0, 1, 3, 2, 6, 7, 5, 4, 12, 13, 9, 8, 10, 11}, modes = {0, 3, 1, 2, 1}, fans = {5, 4, 2, 1};
        int v = 0xB27BE0; // power off
        if (power == 1) {
            int t = mode == FAN ? 14 : temps[clamp(temp, 17, 30) - 17];
            int f = mode == AUTO || mode == DRY ? 0 : fans[fan];
            v = 0xB21F00 | f << 13 | t << 4 | modes[mode] << 2;
        }
        for (int r = 0; r < 2; r++) {
            add(true, 4692);
            add(false, 4416);
            for (int i = 2; i >= 0; i--) {
                int x = v >> (8 * i) & 0xFF;
                for (int inv = 0; inv < 2; inv++, x = ~x) {
                    for (int k = 7; k >= 0; k--) {
                        add(true, 552);
                        add(false, (x >> k & 1) == 1 ? 1656 : 552);
                    }
                }
            }
            add(true, 552);
            add(false, 5244);
        }
    }

    private void gree(int power, int mode, int temp, int fan, int swing) {
        int[] modes = {1, 4, 3, 0, 2};
        int[] d = {0, 0, 0x20, 0x50, 0, 0x20, 0, 0};
        int t = mode == AUTO ? 25 : clamp(temp, 16, 30);
        int f = mode == DRY ? 1 : fan;
        d[0] = modes[mode] | power << 3 | f << 4 | swing << 6;
        d[1] = t - 16;
        if (power == 1) d[2] |= 0x40;
        d[4] = swing;
        int s = 10;
        for (int i = 0; i < 4; i++) s += d[i] & 15;
        for (int i = 4; i < 7; i++) s += d[i] >> 4;
        d[7] = (s & 15) << 4;
        add(true, 9000);
        add(false, 4500);
        bits(d, 0, 32, 620, 1600, 540);
        bits(new int[]{2}, 0, 3, 620, 1600, 540);
        add(true, 620);
        add(false, 19980);
        bits(d, 4, 32, 620, 1600, 540);
        add(true, 620);
    }

    private void lg(int power, int mode, int temp, int fan, boolean type2) {
        int[] modes = {0, 4, 2, 3, 1}, fans = {5, 0, 2, 4};
        int v = 0x88C0051;
        if (power == 1) {
            v = 0x8800000 | modes[mode] << 12 | (clamp(temp, 16, 30) - 15) << 8 | fans[fan] << 4;
            v |= ((v >> 4 & 15) + (v >> 8 & 15) + (v >> 12 & 15) + (v >> 16 & 15)) & 15;
        }
        int mark = type2 ? 480 : 550;
        add(true, type2 ? 3200 : 8500);
        add(false, type2 ? 9900 : 4250);
        for (int i = 27; i >= 0; i--) {
            add(true, mark);
            add(false, (v >> i & 1) == 1 ? 1600 : 550);
        }
        add(true, mark);
    }

    private void daikin(int power, int mode, int temp, int fan, int swing) {
        int[] modes = {3, 4, 6, 0, 2}, fans = {0xA, 3, 5, 7};
        int[] d = new int[35];
        int[] head = {0x11, 0xDA, 0x27};
        for (int start : new int[]{0, 8, 16}) System.arraycopy(head, 0, d, start, 3);
        d[4] = 0xC5;
        d[12] = 0x42;
        d[21] = power | 0x08 | modes[mode] << 4;
        d[22] = clamp(temp, 10, 32) * 2;
        d[24] = fans[fan] << 4 | (swing == 1 ? 15 : 0);
        d[27] = 0x06;
        d[28] = 0x60;
        d[31] = 0xC0;
        d[7] = sum(d, 0, 7, 0);
        d[15] = sum(d, 8, 7, 0);
        d[34] = sum(d, 16, 18, 0);
        bits(new int[]{0}, 0, 5, 428, 1280, 428);
        add(true, 428);
        add(false, 29428);
        block(d, 0, 8, 3650, 1623, 428, 1280, 428, 29428);
        block(d, 8, 8, 3650, 1623, 428, 1280, 428, 29428);
        block(d, 16, 19, 3650, 1623, 428, 1280, 428, 29428);
    }

    private void samsung(int power, int mode, int temp, int fan, int swing) {
        int[] modes = {1, 4, 3, 0, 2}, fans = {0, 2, 4, 5};
        int[] d = {0x02, 0x92, 0x0F, 0, 0, 0, 0xC0, 0x01, 0xD2, 0x0F, 0, 0, 0, 0, 0x01, 0x02, 0x0E, 0x71, 0, 0x01, 0xC0};
        if (power == 1) {
            d[6] |= 0x30;
            d[20] |= 0x30;
        }
        d[16] = 0x8E | (swing == 1 ? 2 : 7) << 4;
        d[18] = (clamp(temp, 16, 30) - 16) << 4;
        d[19] = 0x01 | (mode == AUTO ? 6 : fans[fan]) << 1 | modes[mode] << 4;
        add(true, 690);
        add(false, 17844);
        for (int s = 0; s < 21; s += 7) {
            int c = Integer.bitCount(d[s]) + Integer.bitCount(d[s + 1] & 15) + Integer.bitCount(d[s + 2] >> 4);
            for (int i = 3; i < 7; i++) c += Integer.bitCount(d[s + i]);
            int k = ~c & 0xFF;
            d[s + 1] = (d[s + 1] & 0x0F) | (k & 15) << 4;
            d[s + 2] = (d[s + 2] & 0xF0) | k >> 4;
            block(d, s, 7, 3086, 8864, 586, 1432, 436, 2886);
        }
    }

    private void mitsubishi(int power, int mode, int temp, int fan, int swing) {
        int[] modes = {3, 1, 7, 4, 2}, wide = {0x36, 0x30, 0x37, 0x30, 0x32}, fans = {0, 1, 2, 4};
        int[] d = new int[18];
        System.arraycopy(new int[]{0x23, 0xCB, 0x26, 0x01}, 0, d, 0, 4);
        d[5] = power == 1 ? 0x20 : 0;
        d[6] = modes[mode] << 3;
        d[7] = clamp(temp, 16, 31) - 16;
        d[8] = wide[mode];
        d[9] = fans[fan] | (swing == 1 ? 7 : 0) << 3 | 0x40 | (fan == 0 ? 0x80 : 0);
        d[17] = sum(d, 0, 17, 0);
        for (int r = 0; r < 2; r++) {
            add(true, 3400);
            add(false, 1750);
            bits(d, 0, 144, 450, 1300, 420);
            add(true, 440);
            add(false, 15500);
        }
    }

    private void tcl(int power, int mode, int temp, int fan, int swing) {
        int[] modes = {3, 1, 7, 8, 2}, fans = {0, 2, 3, 5};
        int[] d = new int[14];
        System.arraycopy(new int[]{0x23, 0xCB, 0x26, 0x01, 0x00, 0x20}, 0, d, 0, 6);
        if (power == 1) d[5] |= 0x04;
        d[6] = modes[mode];
        d[7] = 31 - clamp(temp, 16, 31);
        d[8] = (mode == FAN && fan == 0 ? 5 : fans[fan]) | (swing == 1 ? 7 << 3 : 0);
        d[13] = sum(d, 0, 13, 0);
        block(d, 0, 14, 3000, 1650, 500, 1050, 325, 40000);
    }

    private void panasonic(int power, int mode, int temp, int fan, int swing) {
        int[] modes = {3, 4, 6, 0, 2}, fans = {7, 1, 2, 4};
        int[] d = {0x02, 0x20, 0xE0, 0x04, 0, 0, 0, 0x06, 0x02, 0x20, 0xE0, 0x04, 0, 0, 0, 0x80, 0,
                0, 0, 0x0E, 0xE0, 0, 0, 0x81, 0, 0, 0};
        d[13] = power | modes[mode] << 4;
        d[14] = (mode == FAN ? 27 : clamp(temp, 16, 30)) << 1;
        d[16] = (fans[fan] + 3) << 4 | (swing == 1 ? 15 : 3);
        d[17] = 0x06;
        d[23] = 0x01;
        d[25] = 0x06;
        d[26] = sum(d, 0, 26, 0xF4);
        block(d, 0, 8, 3456, 1728, 432, 1296, 432, 10000);
        block(d, 8, 19, 3456, 1728, 432, 1296, 432, 40000);
    }

    private IrEncoder() {
    }
}
