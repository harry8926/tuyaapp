package com.iot.tuyaapp.mesh;

import com.iot.tuyaapp.data.HomeShare;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class HomeShareTest {
    private static HomeShare home(int devices) {
        HomeShare h = new HomeShare();
        for (String name : new String[]{"Living Room", "Küche", "Empty"}) h.rooms.get(h.roomNamed(name)).color = 4;
        for (int i = 0; i < devices; i++) {
            HomeShare.SharedDevice d = new HomeShare.SharedDevice();
            d.name = "Device " + i;
            d.type = i == 1 ? "TV" : "LAMP";
            d.id = i == 1 ? "" : "bf1234567890abcdef" + (1000 + i);
            d.room = i % 2;
            d.hub = i == 1 ? 0 : -1;
            d.gangs = 3;
            d.missing = 2048;
            d.alarm = false;
            d.reversed = true;
            d.tempMin = 17.5;
            d.tempMax = 28;
            if (i == 1) d.ir = "{\"brand\":\"Samsung\"}";
            h.devices.add(d);
        }
        return h;
    }

    @Test
    public void sharedHomeArrivesWithoutKeys() throws Exception {
        KeyBackup.Content c = KeyBackup.open(KeyBackup.seal(null, home(3), "Anna", "correct horse"), "anna", "correct horse");
        assertNull(c.keys);
        assertEquals(3, c.home.rooms.size());
        assertEquals("Küche", c.home.rooms.get(1).name);
        assertEquals(4, c.home.rooms.get(2).color);
        HomeShare.SharedDevice d = c.home.devices.get(1);
        assertEquals("TV", d.type);
        assertEquals("{\"brand\":\"Samsung\"}", d.ir);
        assertEquals(1, d.room);
        assertEquals(0, d.hub);
        assertEquals(-1, c.home.devices.get(2).hub);
        assertEquals(3, d.gangs);
        assertEquals(2048, d.missing);
        assertEquals(17.5, d.tempMin, 0);
        assertFalse(d.alarm);
        assertTrue(d.reversed);
    }

    @Test
    public void firstVersionStillOpens() throws Exception {
        MeshKeys k = MeshKeys.create();
        MeshNode n = new MeshNode();
        n.address = 0x1234;
        n.name = "Lamp";
        n.type = "LAMP";
        n.room = "Kitchen";
        k.nodes.add(n);
        KeyBackup.Content c = KeyBackup.fromBytes(k.toBytes(true));
        assertTrue(c.keys.isSameNetwork(k));
        assertEquals("Kitchen", c.home.rooms.get(c.home.devices.get(0).room).name);
        assertEquals(k.idOf(n), c.home.devices.get(0).id);
    }

    /** 40 devices still make a number of codes that somebody is willing to scan. */
    @Test
    public void largeHomeFitsInAFewCodes() {
        assertTrue(KeyBackup.toQr(KeyBackup.seal(MeshKeys.create(), home(40), "Anna", "correct horse")).size() <= 4);
    }

    @Test
    public void damagedDataIsRefused() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        home(3).write(new DataOutputStream(out));
        byte[] all = out.toByteArray();
        for (int n = 0; n < all.length; n++) {
            try {
                HomeShare.read(new DataInputStream(new ByteArrayInputStream(Arrays.copyOf(all, n))));
                throw new AssertionError("accepted " + n + " of " + all.length + " bytes");
            } catch (IOException expected) {
                // cut off
            }
        }
    }
}
