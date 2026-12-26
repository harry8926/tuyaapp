package com.iot.tuyaapp;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.iot.tuyaapp.model.Caps;
import com.iot.tuyaapp.model.Device;
import com.iot.tuyaapp.model.DeviceType;
import com.iot.tuyaapp.tuya.DpMapper;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class DpMapperTest {
    private static String range(int min, int max, int scale) {
        return "{\"unit\":\"\",\"min\":" + min + ",\"max\":" + max + ",\"scale\":" + scale + ",\"step\":1,\"type\":\"value\"}";
    }

    /** id, code, property, id, code, property, ... */
    private static DpMapper product(String... s) {
        List<DpMapper.Spec> list = new ArrayList<>();
        for (int i = 0; i < s.length; i += 3) list.add(new DpMapper.Spec(s[i], s[i + 1], "rw", s[i + 2]));
        return new DpMapper(list);
    }

    private static Map<String, Object> dps(Object... kv) {
        Map<String, Object> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    private static Device device(DpMapper m, String category) {
        Device d = new Device();
        d.tuyaId = "test";
        d.type = m.typeOf(category);
        d.missing = m.missingCaps(d.type);
        return d;
    }

    private static DpMapper colorLamp() {
        return product("20", "switch_led", "", "21", "work_mode", "{\"range\":[\"white\",\"colour\"],\"type\":\"enum\"}",
                "22", "bright_value_v2", range(10, 1000, 0), "23", "temp_value_v2", range(0, 1000, 0));
    }

    @Test
    public void lampReports() {
        DpMapper m = colorLamp();
        Device d = device(m, "dj");
        assertEquals(DeviceType.LAMP, d.type);
        m.apply(d, dps("20", true, "22", 500, "23", 1000));
        assertTrue(d.on);
        assertEquals(50, d.brightness);
        assertEquals(2, d.colorTemp);
        assertTrue(d.has(Caps.CCT));
    }

    @Test
    public void lampCommands() {
        DpMapper m = colorLamp();
        assertEquals(dps("20", false), m.power(device(m, "dj"), false));
        assertEquals(dps("21", "white", "22", 1000), m.brightness(100));
        assertEquals("never below the product's minimum", 10, m.brightness(1).get("22"));
        assertEquals(dps("21", "white", "23", 500), m.colorTemp(1));
    }

    @Test
    public void brightnessSurvivesTheRoundTrip() {
        DpMapper m = product("1", "switch_led", "", "2", "bright_value", range(10, 255, 0));
        Device d = device(m, "dj");
        for (int p = 4; p <= 100; p++) {
            m.apply(d, m.brightness(p));
            assertEquals(p, d.brightness);
        }
    }

    @Test
    public void lampWithoutWarmthHidesIt() {
        DpMapper m = product("1", "switch_led", "", "2", "bright_value", range(10, 1000, 0));
        Device d = device(m, "dj");
        assertFalse(d.has(Caps.CCT));
        assertTrue(d.has(Caps.DIM));
        assertTrue(m.colorTemp(0).isEmpty());
    }

    @Test
    public void switchWithThreeGangs() {
        DpMapper m = product("1", "switch_1", "", "2", "switch_2", "", "3", "switch_3", "", "7", "countdown_1", range(0, 86400, 0));
        Device d = device(m, "zig_kg");
        assertEquals(DeviceType.WALL_SWITCH, d.type);
        m.apply(d, dps("2", true));
        assertArrayEquals(new boolean[]{false, true, false}, d.gangs);
        assertTrue(d.on);
        assertEquals("1 of 3 on", d.stateText());
        m.apply(d, dps("2", false));
        assertFalse(d.on);
        assertEquals(dps("3", true), m.gang(2, true));
        assertEquals(dps("1", true, "2", true, "3", true), m.power(d, true));
    }

    @Test
    public void plugWithEnergy() {
        DpMapper m = product("1", "switch_1", "", "19", "cur_power", range(0, 50000, 1));
        Device d = device(m, "cz");
        assertFalse("no value yet", d.has(Caps.ENERGY));
        m.apply(d, dps("1", true, "19", 605));
        assertTrue(d.on);
        assertEquals(0, d.gangs.length);
        assertEquals(60.5, d.powerW, 1e-9);
        assertEquals(dps("1", false), m.power(d, false));
    }

    @Test
    public void sensors() {
        DpMapper m = product("1", "va_temperature", range(-200, 600, 1), "2", "va_humidity", range(0, 100, 0), "3", "battery_percentage", range(0, 100, 0));
        Device t = device(m, "wsdcg");
        assertFalse("an invented temperature must not be shown", t.has(Caps.TEMP));
        m.apply(t, dps("1", -15, "2", 61, "3", 80));
        assertEquals(-1.5, t.temperature, 1e-9);
        assertEquals(61, t.humidity, 1e-9);
        assertEquals(80, t.battery);
        assertTrue(t.has(Caps.TEMP) && t.has(Caps.BATTERY));

        DpMapper door = product("1", "doorcontact_state", "");
        Device c = device(door, "mcs");
        door.apply(c, dps("1", true));
        assertTrue(c.doorOpen);
    }

    @Test
    public void unknownProductsAreHarmless() {
        DpMapper m = product("101", "something", "not json");
        Device d = device(m, null);
        assertEquals(DeviceType.OTHER, d.type);
        m.apply(d, dps("101", "x", "5", true));
        assertEquals("Connected", d.stateText());
        assertTrue(m.power(d, true).isEmpty());
        assertEquals(DeviceType.OTHER, new DpMapper(Collections.emptyList()).typeOf("ble"));
    }

    @Test
    public void readOnlyPointsAreNeverSent() {
        DpMapper m = new DpMapper(Collections.singletonList(new DpMapper.Spec("1", "switch_1", "ro", "")));
        assertTrue(m.power(device(m, "kg"), true).isEmpty());
    }

    @Test
    public void irHubWithOneTextDp() {
        DpMapper m = product("201", "ir_send", "{\"type\":\"string\",\"maxlen\":255}", "202", "ir_study_code", "{\"type\":\"raw\"}");
        assertEquals(DeviceType.IR_HUB, m.typeOf("wnykq"));
        assertEquals(DeviceType.IR_HUB, m.typeOf("wg2"));
        assertEquals(dps("201", "{\"control\":\"send_ir\",\"type\":0,\"head\":\"\",\"key1\":\"1KCOUETAC//8=\"}"), m.irSend("KCOUETAC//8="));
        assertEquals(dps("201", "{\"control\":\"study\"}"), m.irLearn(true));
        assertEquals(dps("201", "{\"control\":\"study_exit\"}"), m.irLearn(false));
        assertEquals("KCOUETAC//8=", m.irLearned(dps("202", "282394113002ffff")));
        assertEquals(null, m.irLearned(dps("201", "{}")));
    }

    @Test
    public void irHubWithSeparateDps() {
        String control = "{\"range\":[\"send_ir\",\"study\",\"study_exit\",\"study_key\"],\"type\":\"enum\"}";
        DpMapper m = product("1", "control", control, "2", "study_code", "{\"type\":\"raw\"}", "7", "key_study", "{\"type\":\"raw\"}",
                "13", "type", range(0, 255, 0));
        assertEquals(DeviceType.IR_HUB, m.typeOf(null));
        assertEquals(dps("1", "study_key", "13", 0, "7", "282394113002ffff"), m.irSend("KCOUETAC//8="));
        assertEquals(dps("1", "study"), m.irLearn(true));
        assertEquals("KCOUETAC//8=", m.irLearned(dps("2", "282394113002ffff")));
    }

    @Test
    public void gatewayWithoutInfrared() {
        DpMapper m = product("4", "alarm_active", "");
        assertEquals(DeviceType.GATEWAY, m.typeOf("wg2"));
        assertTrue(m.irSend("KCOUETAC//8=").isEmpty());
        // a curtain also has a "control" DP
        assertFalse(product("1", "control", "{\"range\":[\"open\",\"stop\",\"close\"],\"type\":\"enum\"}").hasIr());
    }

    @Test
    public void curtainMotor() {
        String control = "{\"range\":[\"open\",\"stop\",\"close\",\"continue\"],\"type\":\"enum\"}";
        DpMapper m = product("1", "control", control, "2", "percent_control", range(0, 100, 0), "3", "percent_state", range(0, 100, 0));
        assertEquals(DeviceType.CURTAIN_MOTOR, m.typeOf("cl"));
        assertEquals(DeviceType.CURTAIN_MOTOR, m.typeOf(null));
        Device d = device(m, "cl");
        assertTrue(d.has(Caps.POSITION));
        assertEquals(dps("1", "open"), m.curtain("open"));
        assertEquals(dps("2", 30), m.curtainPosition(d, 70));
        m.apply(d, dps("3", 0, "2", 100));
        assertEquals("Open", d.stateText());
        m.apply(d, dps("3", 100));
        assertEquals("Closed", d.stateText());
        d.curtainReversed = true;
        assertEquals(dps("2", 70), m.curtainPosition(d, 70));
        m.apply(d, dps("3", 40));
        assertEquals("Open 40%", d.stateText());

        DpMapper simple = product("1", "control", control);
        Device s = device(simple, "clkg");
        assertFalse(s.has(Caps.POSITION));
        simple.apply(s, dps("1", "open"));
        assertEquals("Open", s.stateText());
        simple.apply(s, dps("1", "stop"));
        assertEquals("Open", s.stateText());
    }
}
