package com.iot.tuyaapp.ui;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.text.InputType;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.iot.tuyaapp.R;
import com.iot.tuyaapp.control.Controllers;
import com.iot.tuyaapp.control.DeviceController;
import com.iot.tuyaapp.control.DevicePairing;
import com.iot.tuyaapp.data.HomeRepository;
import com.iot.tuyaapp.data.Session;
import com.iot.tuyaapp.model.Device;
import com.iot.tuyaapp.model.DeviceType;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pairs a new device and gives its ID to a tile. Finds Bluetooth Mesh devices in pairing mode; hubs are
 * paired over Bluetooth too. It asks for a Wi-Fi network only if a hub cannot work without one.
 */
public class PairActivity extends BaseActivity implements DevicePairing.Listener {
    private static final String EXTRA_DEVICE = "device_id", EXTRA_OWN = "own_keys";

    /** @param deviceId the tile that gets the new device's ID */
    public static Intent intent(Context c, String deviceId) {
        return new Intent(c, PairActivity.class).putExtra(EXTRA_DEVICE, deviceId);
    }

    /** Pairs with the app's own keys instead of Tuya's. */
    public static Intent ownKeys(Context c, String deviceId) {
        return intent(c, deviceId).putExtra(EXTRA_OWN, true);
    }

    private HomeRepository repo;
    private DeviceController controller;
    private DevicePairing pairing;
    private String deviceId;
    private boolean searching;
    private AlertDialog progress;

    private TextView status, scanButton;
    private View scanProgress;
    private final List<DevicePairing.Found> found = new ArrayList<>();
    private final Adapter adapter = new Adapter();

    private ActivityResultLauncher<String> locationPermission;
    private ActivityResultLauncher<Intent> enableBluetooth;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_pair);
        repo = HomeRepository.get(this);
        deviceId = getIntent().getStringExtra(EXTRA_DEVICE);
        locationPermission = registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
            if (granted) {
                startSearch();
            } else {
                setStatus("Android only shows nearby Bluetooth devices to apps with the Location permission. "
                        + "Allow it in Settings › Apps › " + getString(R.string.app_name) + " › Permissions.", false);
            }
        });
        enableBluetooth = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
            if (result.getResultCode() == RESULT_OK) startSearch();
            else setStatus("Bluetooth is off. Turn it on to find devices.", false);
        });
        Device tile = repo.isOpen() ? repo.getDevice(deviceId) : null;
        if (tile == null) {
            finish();
            return;
        }
        controller = Controllers.get(this);
        DeviceType type = tile.type;
        boolean isHub = type == DeviceType.IR_HUB || type == DeviceType.GATEWAY;
        boolean own = getIntent().getBooleanExtra(EXTRA_OWN, false);
        pairing = own ? Controllers.own(this).newPairing(this, type) : controller.newPairing(this, isHub);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());
        toolbar.setTitle("Pair " + tile.name);
        ((ImageView) findViewById(R.id.pairIcon)).setImageResource(type.icon);
        ((TextView) findViewById(R.id.pairType)).setText(type.label);
        ((TextView) findViewById(R.id.pairHint)).setText(howToPair(type)
                + (own ? " If it belongs to another app, remove it there first." : ""));
        status = findViewById(R.id.scanStatus);
        scanProgress = findViewById(R.id.scanProgress);
        scanButton = findViewById(R.id.btnScan);
        scanButton.setOnClickListener(v -> {
            if (searching) {
                pairing.stopSearch();
                onSearchFinished(null);
            } else {
                startSearch();
            }
        });
        RecyclerView list = findViewById(R.id.scanList);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(adapter);
        startSearch();
    }

    private static String howToPair(DeviceType type) {
        switch (type) {
            case LAMP:
                return "Put the lamp in pairing mode: switch it off and on 3 to 5 times until it blinks fast.";
            case WALL_SWITCH:
            case RELAY:
            case SMART_PLUG:
                return "Put it in pairing mode: hold its button for about 5 seconds until the light blinks fast.";
            case IR_HUB:
            case GATEWAY:
                return "Plug the hub in and hold its button for about 5 seconds until the light blinks fast (see its manual). "
                        + "It is paired over Bluetooth: keep the phone within 2 metres. The phone needs internet.";
            default:
                return "Put it in pairing mode as its manual says; usually hold the button until the light blinks fast.";
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (pairing != null) controller.startUpdates();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (pairing == null) return;
        if (searching) {
            pairing.stopSearch();
            onSearchFinished(null);
        }
        controller.stopUpdates();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (progress != null) progress.dismiss();
        if (pairing != null) pairing.close();
    }

    // ------------------------------------------------------------------ search

    private void startSearch() {
        if (pairing == null || (!new Session(this).isDemo() && !canScan())) return;
        status.setOnClickListener(null);
        found.clear();
        adapter.notifyDataSetChanged();
        setStatus("Searching… Keep the device close to the phone.", true);
        pairing.startSearch();
    }

    /** Bluetooth, permission and location must be on; asks for what is missing. */
    private boolean canScan() {
        BluetoothAdapter bluetooth = BluetoothAdapter.getDefaultAdapter();
        if (bluetooth == null || !getPackageManager().hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)) {
            setStatus("This phone has no Bluetooth LE, so devices cannot be found.", false);
            return false;
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            locationPermission.launch(Manifest.permission.ACCESS_FINE_LOCATION);
            return false;
        }
        if (!bluetooth.isEnabled()) {
            enableBluetooth.launch(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE));
            return false;
        }
        LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        if (lm != null && !lm.isLocationEnabled()) {
            setStatus("Turn on Location: Android needs it to find Bluetooth devices. Tap here to open the setting.", false);
            status.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)));
            return false;
        }
        return true;
    }

    private void setStatus(String text, boolean isSearching) {
        searching = isSearching;
        status.setText(text);
        scanProgress.setVisibility(isSearching ? View.VISIBLE : View.GONE);
        scanButton.setText(isSearching ? "Stop" : "Search");
    }

    @Override
    public void onFound(List<DevicePairing.Found> devices) {
        found.clear();
        found.addAll(devices);
        adapter.notifyDataSetChanged();
    }

    @Override
    public void onSearchFinished(String error) {
        int n = found.size();
        setStatus(error != null ? error
                : n == 0 ? "No device in pairing mode found. Check that its light blinks fast, then tap Search."
                : String.format(Locale.US, "Found %d device%s. Tap one to add it.", n, n == 1 ? "" : "s"), false);
    }

    // ------------------------------------------------------------------ pairing

    private void pair(DevicePairing.Found f) {
        if (progress != null) return;
        if (!f.needsWifi) {
            showProgress(f.name, "Connecting over Bluetooth…");
            pairing.pair(f, null, null);
            return;
        }
        askWifi((ssid, password) -> {
            showProgress(f.name, "Sending the Wi-Fi data over Bluetooth…");
            pairing.pair(f, ssid, password);
        });
    }

    private void showProgress(String name, String text) {
        if (searching) {
            pairing.stopSearch();
            onSearchFinished(null);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        progress = new AlertDialog.Builder(this)
                .setTitle("Pairing " + name)
                .setMessage(text + " This can take up to 2 minutes.")
                .setCancelable(false)
                .setNegativeButton("Cancel", (d, w) -> finish())
                .show();
    }

    private interface WifiCallback {
        void onWifi(String ssid, String password);
    }

    /** The password goes to the hub through Tuya's SDK; this app does not store it. */
    private void askWifi(WifiCallback cb) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        EditText ssid = new EditText(this), password = new EditText(this);
        ssid.setHint("Wi-Fi name (2.4 GHz)");
        ssid.setSingleLine(true);
        ssid.setText(currentWifi());
        password.setHint("Wi-Fi password");
        password.setSingleLine(true);
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(ssid);
        box.addView(password);
        new AlertDialog.Builder(this)
                .setTitle("This hub also needs Wi-Fi")
                .setView(Dialogs.padded(this, box))
                .setPositiveButton("Pair", (d, w) -> {
                    String name = ssid.getText().toString().trim();
                    if (name.isEmpty()) setStatus("Enter the name of the Wi-Fi network.", false);
                    else cb.onWifi(name, password.getText().toString());
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Name of the phone's Wi-Fi network; "" when it is unknown. */
    private String currentWifi() {
        WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        String s = wm == null || wm.getConnectionInfo() == null ? null : wm.getConnectionInfo().getSSID();
        return s == null || !s.startsWith("\"") || s.length() < 2 ? "" : s.substring(1, s.length() - 1);
    }

    private void endProgress() {
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (progress != null) progress.dismiss();
        progress = null;
    }

    @Override
    public void onPaired(Device device) {
        endProgress();
        Device tile = repo.isOpen() ? repo.getDevice(deviceId) : null;
        if (tile != null) {
            String ownName = tile.name.startsWith(tile.type.label) ? null : tile.name;
            repo.link(tile, device.tuyaId);
            tile.copyStateFrom(device);
            repo.updateDevice(tile);
            if (ownName != null) controller.rename(tile, ownName, error -> {
            });
            Toast.makeText(this, tile.name + " paired", Toast.LENGTH_SHORT).show();
        }
        finish();
    }

    @Override
    public void onPairFailed(String error) {
        endProgress();
        setStatus("Not paired: " + error, false);
    }

    private class Adapter extends RecyclerView.Adapter<Adapter.Holder> {
        @Override
        public int getItemCount() {
            return found.size();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_ble_device, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            DevicePairing.Found f = found.get(position);
            h.name.setText(f.name);
            h.info.setText(f.mac + (f.needsWifi ? " · also needs Wi-Fi" : ""));
            h.rssi.setText(f.rssi + " dBm");
            h.itemView.setOnClickListener(v -> pair(f));
        }

        class Holder extends RecyclerView.ViewHolder {
            final TextView name, info, rssi;

            Holder(View v) {
                super(v);
                name = v.findViewById(R.id.bleName);
                info = v.findViewById(R.id.bleInfo);
                rssi = v.findViewById(R.id.bleRssi);
            }
        }
    }
}
