package com.iot.tuyaapp.ui;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.iot.tuyaapp.R;
import com.iot.tuyaapp.data.HomeRepository;
import com.iot.tuyaapp.model.Alarm;
import com.iot.tuyaapp.model.Device;
import com.iot.tuyaapp.model.Room;

import java.util.ArrayList;
import java.util.List;

public class AlarmsFragment extends Fragment implements HomeRepository.Listener {
    private HomeRepository repo;
    private final List<Alarm> items = new ArrayList<>();
    private RecyclerView.Adapter<RecyclerView.ViewHolder> adapter;
    private TextView subtitle;
    private View empty;

    /** Fills an item_alarm row. Also used by the device detail screen. */
    static void bindAlarm(View row, Alarm a, String deviceName, String roomName, Runnable onAcknowledge) {
        ImageView icon = row.findViewById(R.id.alarmIcon);
        TextView message = row.findViewById(R.id.alarmMessage);
        TextView meta = row.findViewById(R.id.alarmMeta);
        TextView ack = row.findViewById(R.id.alarmAck);
        int color = a.acknowledged && a.active ? Ui.color(row.getContext(), R.attr.colorPrimary)
                : a.acknowledged ? Ui.color(row.getContext(), R.attr.appMuted) : ContextCompat.getColor(row.getContext(), R.color.danger);
        icon.setImageTintList(ColorStateList.valueOf(color));
        message.setText(a.message);
        StringBuilder sb = new StringBuilder();
        if (deviceName != null) sb.append(deviceName);
        if (roomName != null) sb.append(" · ").append(roomName);
        if (sb.length() > 0) sb.append(" · ");
        sb.append(DateUtils.getRelativeTimeSpanString(a.time));
        sb.append(a.active ? " · active" : " · resolved");
        meta.setText(sb);
        ack.setVisibility(a.acknowledged ? View.GONE : View.VISIBLE);
        ack.setOnClickListener(v -> onAcknowledge.run());
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_alarms, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        repo = HomeRepository.get(requireContext());
        subtitle = view.findViewById(R.id.alarmsSubtitle);
        empty = view.findViewById(R.id.alarmsEmpty);
        view.findViewById(R.id.btnAckAll).setOnClickListener(v -> repo.acknowledgeAll());
        view.findViewById(R.id.btnClearHistory).setOnClickListener(v -> repo.clearHistory());

        RecyclerView list = view.findViewById(R.id.alarmList);
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            @NonNull
            @Override
            public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                View row = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_alarm, parent, false);
                return new RecyclerView.ViewHolder(row) {
                };
            }

            @Override
            public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
                Alarm a = items.get(position);
                Device d = repo.getDevice(a.deviceId);
                Room r = repo.getRoom(a.roomId);
                bindAlarm(holder.itemView, a, d == null ? "Removed device" : d.name,
                        r == null ? null : r.name, () -> repo.acknowledge(a.id));
                holder.itemView.setOnClickListener(v -> {
                    if (repo.getDevice(a.deviceId) != null) {
                        repo.acknowledge(a.id);
                        startActivity(DeviceDetailActivity.intent(requireContext(), a.deviceId));
                    }
                });
            }

            @Override
            public int getItemCount() {
                return items.size();
            }
        };
        list.setAdapter(adapter);
    }

    @Override
    public void onStart() {
        super.onStart();
        repo.addListener(this);
        onHomeChanged();
    }

    @Override
    public void onStop() {
        super.onStop();
        repo.removeListener(this);
    }

    @Override
    public void onHomeChanged() {
        if (!repo.isOpen() || getView() == null) return;
        items.clear();
        items.addAll(repo.getAlarms());
        adapter.notifyDataSetChanged();
        int unread = repo.unacknowledgedCount();
        subtitle.setText(unread == 0 ? "All alarms acknowledged" : unread + " new alarm(s)");
        empty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
    }
}
