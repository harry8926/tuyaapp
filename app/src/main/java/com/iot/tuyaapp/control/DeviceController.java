package com.iot.tuyaapp.control;

import com.iot.tuyaapp.model.Device;

import java.util.List;

/**
 * Sends commands to devices. The boolean methods return false when the command could not be sent (the
 * device is offline). The new state reaches the HomeRepository when the device reports it.
 * Implementations: tuya/TuyaController (real devices) and demo/DemoController.
 */
public interface DeviceController {
    interface Callback {
        /** @param error a message for the user, or null when it worked */
        void onDone(String error);
    }

    boolean setPower(Device device, boolean on);

    boolean setGang(Device device, int gang, boolean on);

    boolean setBrightness(Device device, int percent);

    boolean setColorTemp(Device device, int mode);

    boolean press(Device device);

    /** @param action "open", "stop" or "close" */
    boolean moveCurtain(Device device, String action);

    /** @param open 0 closed to 100 fully open */
    boolean setCurtain(Device device, int open);

    void rename(Device device, String name, Callback callback);

    /** Removes the device from the home and unbinds it, so it can be paired again. */
    void remove(Device device, Callback callback);

    /**
     * Reads the device with this tile's Tuya ID into it.
     *
     * @return a message for the user when the home has no such device, else null
     */
    String load(Device device);

    /** All devices of the Tuya home, to choose an ID from. */
    List<Device> homeDevices();

    interface IrListener {
        /** @param code see {@link com.iot.tuyaapp.ir.IrCode} */
        void onLearned(String hubId, String code);
    }

    /** Sends one infrared signal. */
    boolean sendIr(Device hub, String code, String description);

    /** The hub waits for a signal from another remote and reports it to the listener. */
    boolean learnIr(Device hub, boolean start);

    void setIrListener(IrListener listener);

    /** @param hubs search for hubs instead of Bluetooth Mesh devices */
    DevicePairing newPairing(DevicePairing.Listener listener, boolean hubs);

    /** Loads the home again. */
    void refresh(Callback callback);

    /** One line about the connection, e.g. "Mesh connected". */
    String status();

    /** Each visible screen calls this in onStart; the mesh stays connected while a screen is visible. */
    void startUpdates();

    /** Call in onStop, once per startUpdates(). */
    void stopUpdates();

    /** The service stays connected while no screen is visible. Call it once with true, later once with false. */
    default void watch(boolean on) {
        if (on) startUpdates();
        else stopUpdates();
    }

    /** Signing out: disconnects and forgets everything. */
    void close();
}
