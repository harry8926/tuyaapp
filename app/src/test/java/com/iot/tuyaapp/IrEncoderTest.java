package com.iot.tuyaapp;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.iot.tuyaapp.ir.IrCode;
import com.iot.tuyaapp.ir.IrEncoder;

import org.junit.Test;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.zip.CRC32;

public class IrEncoderTest {
    private final CRC32 crc = new CRC32();
    private long count;

    private void put(int[] t) {
        count++;
        crc.update(t.length & 0xFF);
        crc.update(t.length >> 8);
        for (int x : t) {
            crc.update(x & 0xFF);
            crc.update(x >> 8);
        }
    }

    /** ir_reference.txt holds checksums made by the C code in iot/design/firmware (55,440 signals). */
    @Test
    public void sameSignalsAsTheFirmware() throws Exception {
        int lines = 0;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(getClass().getResourceAsStream("/ir_reference.txt")))) {
            for (String line; (line = in.readLine()) != null; lines++) {
                String[] f = line.split(" ");
                int p = Integer.parseInt(f[1]);
                crc.reset();
                count = 0;
                if (f[0].equals("key")) keys(p);
                else states(p);
                assertEquals(line, Long.parseLong(f[2]), count);
                assertEquals(line, f[3], String.format("%08x", crc.getValue()));
            }
        }
        assertEquals(18, lines);
    }

    private void keys(int proto) {
        int x = 12345;
        for (int i = 0; i < 4000; i++) {
            x = x * 1103515245 + 12345;
            int a = x >>> 4 & 0x3FFFFFF;
            x = x * 1103515245 + 12345;
            put(IrEncoder.key(proto, a, x >>> 8 & 0xFFFF, (i & 1) == 1));
        }
    }

    private void states(int brand) {
        for (int on = 0; on < 2; on++) {
            for (int m = 0; m < 5; m++) {
                for (int t = 8; t <= 34; t++) {
                    for (int f = 0; f < 4; f++) {
                        for (int s = 0; s < 2; s++) put(IrEncoder.ac(brand, on == 1, m, t, f, s == 1));
                    }
                }
            }
        }
    }

    @Test
    public void hubFormat() {
        int[] t = {9000, 4500, 560, 65535};
        String code = IrCode.fromPulses(t);
        assertEquals("KCOUETAC//8=", code);
        assertArrayEquals(t, IrCode.toPulses(code));
        assertEquals("282394113002ffff", IrCode.toHex(code));
        assertEquals(code, IrCode.fromReport("282394113002FFFF"));
        assertEquals(code, IrCode.fromReport(code));
        assertEquals(code, IrCode.fromReport("1" + code));
        assertNull(IrCode.fromReport(""));
        assertNull(IrCode.fromReport("not a signal"));
    }
}
