package com.iot.tuyaapp.control;

import com.iot.tuyaapp.mesh.MeshController;
import com.iot.tuyaapp.mesh.MeshKeys;
import com.iot.tuyaapp.model.Device;

import java.util.ArrayList;
import java.util.List;

/** A home with a Tuya account can also have devices that were paired with the app's own keys. Each goes its own way. */
final class OwnKeyRouter implements DeviceController {
    private final DeviceController tuya;
    private final MeshController own;

    OwnKeyRouter(DeviceController tuya, MeshController own) {
        this.tuya = tuya;
        this.own = own;
    }

    private DeviceController of(Device d) {
        return d != null && MeshKeys.isOwnId(d.tuyaId) ? own : tuya;
    }

    @Override
    public boolean setPower(Device d, boolean on) {
        return of(d).setPower(d, on);
    }

    @Override
    public boolean setGang(Device d, int gang, boolean on) {
        return of(d).setGang(d, gang, on);
    }

    @Override
    public boolean setBrightness(Device d, int percent) {
        return of(d).setBrightness(d, percent);
    }

    @Override
    public boolean setColorTemp(Device d, int mode) {
        return of(d).setColorTemp(d, mode);
    }

    @Override
    public boolean press(Device d) {
        return of(d).press(d);
    }

    @Override
    public boolean moveCurtain(Device d, String action) {
        return of(d).moveCurtain(d, action);
    }

    @Override
    public boolean setCurtain(Device d, int open) {
        return of(d).setCurtain(d, open);
    }

    @Override
    public void rename(Device d, String name, Callback callback) {
        of(d).rename(d, name, callback);
    }

    @Override
    public void remove(Device d, Callback callback) {
        of(d).remove(d, callback);
    }

    @Override
    public String load(Device d) {
        return of(d).load(d);
    }

    @Override
    public List<Device> homeDevices() {
        List<Device> list = new ArrayList<>(tuya.homeDevices());
        list.addAll(own.homeDevices());
        return list;
    }

    @Override
    public boolean sendIr(Device hub, String code, String description) {
        return tuya.sendIr(hub, code, description);
    }

    @Override
    public boolean learnIr(Device hub, boolean start) {
        return tuya.learnIr(hub, start);
    }

    @Override
    public void setIrListener(IrListener listener) {
        tuya.setIrListener(listener);
    }

    @Override
    public DevicePairing newPairing(DevicePairing.Listener listener, boolean hubs) {
        return tuya.newPairing(listener, hubs);
    }

    @Override
    public void refresh(Callback callback) {
        own.refresh(null);
        tuya.refresh(callback);
    }

    @Override
    public String status() {
        return own.hasDevices() ? tuya.status() + " · " + own.status() : tuya.status();
    }

    @Override
    public void startUpdates() {
        tuya.startUpdates();
        own.startUpdates();
    }

    @Override
    public void stopUpdates() {
        tuya.stopUpdates();
        own.stopUpdates();
    }

    @Override
    public void watch(boolean on) {
        tuya.watch(on);
        own.watch(on);
    }

    @Override
    public void close() {
        tuya.close();
        own.close();
    }
}
