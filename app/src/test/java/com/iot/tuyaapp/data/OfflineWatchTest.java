package com.iot.tuyaapp.data;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

public class OfflineWatchTest {
    private static final long HOURS = 5 * 3_600_000;
    private final OfflineWatch watch = new OfflineWatch();

    @Before
    public void allOnline() {
        for (String id : new String[]{"a", "b", "c"}) watch.set(id, "tuya", true, 0);
        watch.set("own", "own", true, 0);
    }

    @Test
    public void oneMissingDeviceIsAnAlarmAfterAWhile() {
        watch.set("a", "tuya", false, 1000);
        assertFalse(watch.isAlarm("a", 20_999));
        watch.set("a", "tuya", false, 15_000); // the same again does not start the time anew
        assertTrue(watch.isAlarm("a", 21_000));
        assertFalse(watch.isAlarm("b", 21_000));
        watch.set("a", "tuya", true, 30_000);
        assertFalse(watch.isAlarm("a", 60_000));
    }

    @Test
    public void leavingHomeIsNoAlarmAndComingBackNeither() {
        for (String id : new String[]{"a", "b", "c"}) watch.set(id, "tuya", false, 1000);
        for (String id : new String[]{"a", "b", "c"}) assertFalse(watch.isAlarm(id, HOURS)); // "own" is another group

        watch.set("b", "tuya", true, HOURS);
        assertFalse(watch.isAlarm("a", HOURS));
        watch.set("c", "tuya", true, HOURS + 5000);
        assertFalse(watch.isAlarm("a", HOURS + 19_999));
        assertTrue(watch.isAlarm("a", HOURS + 20_000)); // it really stayed away
    }

    @Test
    public void removedDevicesDoNotCount() {
        watch.set("a", "tuya", false, 0);
        watch.remove("b");
        watch.remove("c");
        assertFalse(watch.isAlarm("a", HOURS));
    }
}
