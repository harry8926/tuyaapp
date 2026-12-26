package com.iot.tuyaapp.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.iot.tuyaapp.R;
import com.iot.tuyaapp.control.Controllers;
import com.iot.tuyaapp.control.DeviceController;
import com.iot.tuyaapp.control.EventLog;
import com.iot.tuyaapp.data.HomeRepository;
import com.iot.tuyaapp.model.Device;

import java.util.ArrayList;
import java.util.List;

/** Every command sent and report received, newest first; optionally for one device only. */
public class SignalLogActivity extends BaseActivity implements EventLog.Listener {
    private static final String EXTRA_DEVICE = "device_id";

    public static Intent intent(Context c, String deviceIdOrNull) {
        return new Intent(c, SignalLogActivity.class).putExtra(EXTRA_DEVICE, deviceIdOrNull);
    }

    private HomeRepository repo;
    private DeviceController controller;
    private String deviceId;
    private final List<EventLog.Entry> shown = new ArrayList<>();
    private final Adapter adapter = new Adapter();
    private RecyclerView list;
    private View empty;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_signal_log);
        repo = HomeRepository.get(this);
        if (!repo.isOpen()) {
            finish();
            return;
        }
        controller = Controllers.get(this);
        deviceId = getIntent().getStringExtra(EXTRA_DEVICE);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());
        Device d = deviceId == null ? null : repo.getDevice(deviceId);
        if (d != null) toolbar.setSubtitle(d.name);
        toolbar.setSubtitleTextColor(0xFF9E9E9E);
        toolbar.getMenu().add("Clear");
        toolbar.setOnMenuItemClickListener(item -> {
            EventLog.clear();
            reload();
            return true;
        });
        empty = findViewById(R.id.signalEmpty);
        list = findViewById(R.id.signalList);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(adapter);
    }

    @Override
    protected void onStart() {
        super.onStart();
        controller.startUpdates(); // keep simulated devices reporting while the log is open
        EventLog.addListener(this);
        reload();
    }

    @Override
    protected void onStop() {
        super.onStop();
        controller.stopUpdates();
        EventLog.removeListener(this);
    }

    private void reload() {
        shown.clear();
        for (EventLog.Entry e : EventLog.entries()) if (keep(e)) shown.add(0, e);
        adapter.notifyDataSetChanged();
        empty.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private boolean keep(EventLog.Entry e) {
        return deviceId == null || deviceId.equals(e.deviceId);
    }

    @Override
    public void onEvent(EventLog.Entry e) {
        if (!keep(e)) return;
        shown.add(0, e);
        if (shown.size() > EventLog.MAX) shown.remove(shown.size() - 1);
        adapter.notifyItemInserted(0);
        empty.setVisibility(View.GONE);
        if (!list.canScrollVertically(-1)) list.scrollToPosition(0);
    }

    private class Adapter extends RecyclerView.Adapter<Adapter.Holder> {
        @Override
        public int getItemCount() {
            return shown.size();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_signal, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            EventLog.Entry e = shown.get(position);
            Device d = repo.getDevice(e.deviceId);
            String time = DateFormat.format("HH:mm:ss", e.time).toString()
                    + String.format(".%03d", e.time % 1000);
            h.head.setText(time + (e.sent ? "  →  " : "  ←  ") + (d == null ? e.deviceId : d.name));
            h.text.setText(e.text);
            h.hex.setText(e.data);
            h.hex.setVisibility(e.data.isEmpty() ? View.GONE : View.VISIBLE);
        }

        class Holder extends RecyclerView.ViewHolder {
            final TextView head, text, hex;

            Holder(View v) {
                super(v);
                head = v.findViewById(R.id.signalHead);
                text = v.findViewById(R.id.signalText);
                hex = v.findViewById(R.id.signalHex);
            }
        }
    }
}
