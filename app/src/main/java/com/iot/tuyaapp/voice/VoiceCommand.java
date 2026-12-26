package com.iot.tuyaapp.voice;

import java.util.ArrayList;
import java.util.List;

/** What a sentence means: commands for devices, or a {@link #problem}. */
public final class VoiceCommand {
    enum Op {
        POWER, POWER_KEY, BRIGHTNESS, LIGHT_COLOUR, CURTAIN_OPEN, CURTAIN_CLOSE, CURTAIN_STOP, POSITION, TEMPERATURE, PRESS
    }

    static final class Step {
        final String deviceId;
        final Op op;
        /** POWER: 1 on, 0 off. BRIGHTNESS and POSITION: percent. LIGHT_COLOUR: index of Device.CCT_NAMES. TEMPERATURE: °C. */
        final int value;

        Step(String deviceId, Op op, int value) {
            this.deviceId = deviceId;
            this.op = op;
            this.value = value;
        }
    }

    final List<Step> steps = new ArrayList<>();
    /** For the user, e.g. "Turn on: Ceiling Light". */
    public String summary = "";
    /** Why nothing can be done, or null. */
    public String problem;
    /** Not heard clearly, or several devices are meant without saying "all" or a room: ask before doing it. */
    public boolean ask;

    static VoiceCommand problem(String text) {
        VoiceCommand c = new VoiceCommand();
        c.problem = text;
        return c;
    }
}
