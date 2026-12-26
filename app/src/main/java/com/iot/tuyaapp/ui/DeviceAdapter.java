package com.iot.tuyaapp.ui;

import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.card.MaterialCardView;
import com.iot.tuyaapp.R;
import com.iot.tuyaapp.model.Caps;
import com.iot.tuyaapp.model.Device;
import com.iot.tuyaapp.model.DeviceType;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Accessory tiles of one room. In edit mode a tap selects tiles instead of opening them. */
public class DeviceAdapter extends RecyclerView.Adapter<DeviceAdapter.Holder> {

    public interface Callbacks {
        void onTileClick(Device d);

        /** The round on/off button of a device that can be switched. */
        void onPowerClick(Device d);
    }

    private final Callbacks callbacks;
    private final List<Device> items = new ArrayList<>();
    // Devices are mutable shared objects, so DiffUtil compares these snapshots instead.
    private final List<String> snapshots = new ArrayList<>();
    private Set<String> alarmed = new HashSet<>();
    private boolean editMode;
    private final Set<String> selected = new HashSet<>();

    public DeviceAdapter(Callbacks callbacks) {
        this.callbacks = callbacks;
        setHasStableIds(true);
    }

    public boolean isEditMode() {
        return editMode;
    }

    public void setEditMode(boolean on) {
        editMode = on;
        selected.clear();
        notifyDataSetChanged();
    }

    public void toggleSelected(Device d) {
        if (!selected.remove(d.id)) selected.add(d.id);
        for (int i = 0; i < items.size(); i++) if (items.get(i).id.equals(d.id)) notifyItemChanged(i);
    }

    public List<Device> selected() {
        List<Device> list = new ArrayList<>();
        for (Device d : items) if (selected.contains(d.id)) list.add(d);
        return list;
    }

    public void submit(List<Device> newItems, Set<String> alarmedIds) {
        alarmed = alarmedIds;
        List<String> newSnapshots = new ArrayList<>();
        for (Device d : newItems) newSnapshots.add(snapshot(d, alarmedIds));
        List<Device> oldItems = new ArrayList<>(items);
        List<String> oldSnapshots = new ArrayList<>(snapshots);
        DiffUtil.DiffResult diff = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override
            public int getOldListSize() {
                return oldItems.size();
            }

            @Override
            public int getNewListSize() {
                return newItems.size();
            }

            @Override
            public boolean areItemsTheSame(int o, int n) {
                return oldItems.get(o).id.equals(newItems.get(n).id);
            }

            @Override
            public boolean areContentsTheSame(int o, int n) {
                return oldSnapshots.get(o).equals(newSnapshots.get(n));
            }
        });
        replace(newItems, newSnapshots);
        diff.dispatchUpdatesTo(this);
    }

    private void replace(List<Device> newItems, List<String> newSnapshots) {
        items.clear();
        items.addAll(newItems);
        snapshots.clear();
        snapshots.addAll(newSnapshots);
    }

    private String snapshot(Device d, Set<String> alarmedIds) {
        return d.name + '|' + d.stateText() + '|' + canSwitch(d) + '|' + d.type + '|' + d.isActive() + '|' + d.online + '|' + alarmedIds.contains(d.id);
    }

    /** A TV has a power key too, but nobody knows whether it is on. */
    private static boolean canSwitch(Device d) {
        return d.has(Caps.POWER) || (d.type == DeviceType.TV && d.isSetUp() && d.hasBrand());
    }

    /** Moves a tile while it is being dragged. */
    public void move(int from, int to) {
        if (from < 0 || to < 0 || from >= items.size() || to >= items.size()) return;
        items.add(to, items.remove(from));
        snapshots.add(to, snapshots.remove(from));
        notifyItemMoved(from, to);
    }

    public List<String> orderedIds() {
        List<String> ids = new ArrayList<>();
        for (Device d : items) ids.add(d.id);
        return ids;
    }

    @Override
    public long getItemId(int position) {
        return items.get(position).id.hashCode();
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_device_tile, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        Device d = items.get(position);
        boolean active = d.isActive();
        int textOn = ContextCompat.getColor(h.itemView.getContext(), R.color.tile_text_on);
        int textOff = ContextCompat.getColor(h.itemView.getContext(), android.R.color.white);
        int accent = Ui.color(h.itemView.getContext(), R.attr.colorPrimary);

        h.card.setCardBackgroundColor(ContextCompat.getColor(h.itemView.getContext(),
                active ? R.color.tile_on : R.color.tile_off));
        h.icon.setImageResource(d.type.icon);
        h.icon.setImageTintList(ColorStateList.valueOf(active ? accent : textOff));
        h.name.setText(d.name);
        h.name.setTextColor(active ? textOn : textOff);
        h.state.setText(d.stateText());
        h.state.setTextColor(active ? textOn : textOff);
        h.state.setAlpha(active ? 0.7f : 0.85f);
        h.itemView.setAlpha(d.online ? 1f : 0.55f);
        boolean isSelected = selected.contains(d.id);
        h.alarmDot.setVisibility(alarmed.contains(d.id) && !editMode ? View.VISIBLE : View.GONE);
        h.check.setVisibility(editMode ? View.VISIBLE : View.GONE);
        h.check.setBackgroundResource(isSelected ? R.drawable.bg_circle_accent : R.drawable.bg_circle_ring);
        h.check.setImageResource(isSelected ? R.drawable.ic_check : 0);
        h.itemView.setContentDescription(!editMode ? null : d.name + (isSelected ? ", selected" : ", not selected"));

        h.itemView.setOnClickListener(v -> callbacks.onTileClick(d));
        // In edit mode a long press starts a drag (handled by ItemTouchHelper).
        boolean canSwitch = canSwitch(d) && !editMode;
        h.power.setVisibility(canSwitch ? View.VISIBLE : View.GONE);
        h.power.setBackgroundResource(active ? R.drawable.bg_circle_accent : R.drawable.bg_circle_surface);
        h.power.setContentDescription((d.on ? "Turn off " : "Turn on ") + d.name);
        h.power.setOnClickListener(v -> callbacks.onPowerClick(d));
    }

    static class Holder extends RecyclerView.ViewHolder {
        final MaterialCardView card;
        final ImageView icon;
        final TextView name;
        final TextView state;
        final View alarmDot;
        final ImageView check;
        final ImageView power;

        Holder(View v) {
            super(v);
            card = v.findViewById(R.id.tileCard);
            icon = v.findViewById(R.id.tileIcon);
            name = v.findViewById(R.id.tileName);
            state = v.findViewById(R.id.tileState);
            alarmDot = v.findViewById(R.id.tileAlarm);
            check = v.findViewById(R.id.tileCheck);
            power = v.findViewById(R.id.tilePower);
        }
    }
}
