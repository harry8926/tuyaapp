package com.iot.tuyaapp.model;

import androidx.annotation.DrawableRes;

import com.iot.tuyaapp.R;

public enum DeviceType {
    SMART_PLUG("Smart plug", R.drawable.ic_plug, Caps.POWER | Caps.ENERGY),
    RELAY("Smart relay", R.drawable.ic_relay, Caps.POWER),
    WALL_SWITCH("Wall switch", R.drawable.ic_switch, Caps.POWER),
    LAMP("Smart lamp", R.drawable.ic_bulb, Caps.POWER | Caps.DIM | Caps.CCT),
    TEMP_SENSOR("Temperature sensor", R.drawable.ic_thermo, Caps.TEMP | Caps.BATTERY),
    DOOR_SENSOR("Door sensor", R.drawable.ic_door, Caps.DOOR | Caps.BATTERY),
    FINGERBOT("Button pusher", R.drawable.ic_finger, Caps.PRESS | Caps.BATTERY),
    GATEWAY("Bluetooth Mesh gateway", R.drawable.ic_hub, 0),
    /** A curtain with its own Tuya motor; {@link #CURTAIN} is one with an infrared remote. */
    CURTAIN_MOTOR("Curtain motor", R.drawable.ic_curtain, Caps.CURTAIN | Caps.POSITION),
    IR_HUB("IR hub", R.drawable.ic_ir_hub, Caps.IR_HUB),
    TV("TV", R.drawable.ic_tv, Caps.IR),
    AIR_CONDITIONER("Air conditioner", R.drawable.ic_ac, Caps.IR | Caps.POWER),
    SET_TOP_BOX("Set-top box", R.drawable.ic_stb, Caps.IR),
    PROJECTOR("Projector", R.drawable.ic_projector, Caps.IR),
    FAN("Fan", R.drawable.ic_fan, Caps.IR),
    CURTAIN("IR curtain", R.drawable.ic_curtain, Caps.IR),
    IR_OTHER("Other IR remote", R.drawable.ic_remote, Caps.IR),
    /** A Tuya product the app has no controls for yet; only its state is shown. */
    OTHER("Other Tuya device", R.drawable.ic_bluetooth, 0);

    public final String label;
    @DrawableRes
    public final int icon;
    public final int caps;

    DeviceType(String label, int icon, int caps) {
        this.label = label;
        this.icon = icon;
        this.caps = caps;
    }

    public boolean has(int cap) {
        return (caps & cap) != 0;
    }

    public static DeviceType parse(String name) {
        try {
            return valueOf(name);
        } catch (RuntimeException e) {
            return OTHER;
        }
    }
}
