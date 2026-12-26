package com.iot.tuyaapp.ui;

import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;

import com.iot.tuyaapp.R;
import com.iot.tuyaapp.control.AllPower;
import com.iot.tuyaapp.control.Controllers;
import com.iot.tuyaapp.data.HomeRepository;
import com.iot.tuyaapp.data.Session;
import com.iot.tuyaapp.model.Room;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * All rooms as tiles: name, temperature and humidity. Tap a tile to open the room.
 * Top bar: the microphone listens to a voice command; the hand icon starts the layout mode, which only moves rooms; the pencil starts the edit mode: add a
 * room, drag rooms to move them, select rooms and delete them.
 */
public class RoomsFragment extends Fragment implements HomeRepository.Listener {
    private static final int TYPE_ROOM = 0;
    private static final int TYPE_ADD = 1;

    private HomeRepository repo;
    private TextView greeting;
    private TextView summary;
    private final List<Room> rooms = new ArrayList<>();
    private final RoomTileAdapter adapter = new RoomTileAdapter();
    private TextView hint;
    private View allPower;
    private MenuItem voiceItem, layoutItem, editItem, deleteItem;
    private ItemTouchHelper touchHelper;
    private Ui.Mode mode = Ui.Mode.NORMAL;
    private final Set<String> selected = new HashSet<>();
    /** Back leaves the edit or layout mode first. */
    private final OnBackPressedCallback backCallback = new OnBackPressedCallback(false) {
        @Override
        public void handleOnBackPressed() {
            setMode(Ui.Mode.NORMAL);
        }
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_rooms, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        repo = HomeRepository.get(requireContext());
        greeting = view.findViewById(R.id.greeting);
        summary = view.findViewById(R.id.roomsSummary);
        RecyclerView grid = view.findViewById(R.id.roomGrid);
        grid.setLayoutManager(new GridLayoutManager(requireContext(), 2));
        grid.setAdapter(adapter);
        touchHelper = new ItemTouchHelper(new MoveCallback());
        touchHelper.attachToRecyclerView(grid);

        hint = view.findViewById(R.id.roomsHint);
        allPower = view.findViewById(R.id.allPower);
        view.findViewById(R.id.btnAllOn).setOnClickListener(v -> allOn());
        view.findViewById(R.id.btnAllOff).setOnClickListener(v -> AllPower.start(requireContext(), repo.getAllDevices(), false));
        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(), backCallback);
        voiceItem = main().toolbarMenu().add(Menu.NONE, View.generateViewId(), Menu.NONE, "Voice command").setIcon(R.drawable.ic_mic);
        voiceItem.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        voiceItem.setOnMenuItemClickListener(item -> {
            startActivity(VoiceActivity.intent(requireContext(), null));
            return true;
        });
        layoutItem = main().toolbarMenu().add(Menu.NONE, View.generateViewId(), Menu.NONE, "Move rooms").setIcon(R.drawable.ic_drag);
        layoutItem.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        layoutItem.setOnMenuItemClickListener(item -> {
            setMode(Ui.Mode.LAYOUT);
            return true;
        });
        editItem = main().toolbarMenu().add(Menu.NONE, View.generateViewId(), Menu.NONE, "Edit rooms").setIcon(R.drawable.ic_edit);
        editItem.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        editItem.setOnMenuItemClickListener(item -> {
            setMode(Ui.Mode.EDIT);
            return true;
        });
        deleteItem = main().toolbarMenu().add(Menu.NONE, View.generateViewId(), Menu.NONE, "Delete selected rooms").setIcon(R.drawable.ic_delete);
        deleteItem.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        deleteItem.setOnMenuItemClickListener(item -> {
            deleteSelected();
            return true;
        });
        setMode(Ui.Mode.NORMAL);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        // The top bar belongs to the activity and is shared with the other pages.
        main().toolbarMenu().removeItem(voiceItem.getItemId());
        main().toolbarMenu().removeItem(layoutItem.getItemId());
        main().toolbarMenu().removeItem(editItem.getItemId());
        main().toolbarMenu().removeItem(deleteItem.getItemId());
        main().setEditTitle(null);
    }

    private MainActivity main() {
        return (MainActivity) requireActivity();
    }

    // ------------------------------------------------------------------ edit and layout mode

    private void setMode(Ui.Mode m) {
        mode = m;
        boolean on = m != Ui.Mode.NORMAL;
        selected.clear();
        backCallback.setEnabled(on);
        hint.setText(m == Ui.Mode.LAYOUT ? "Drag a room by its handle to move it."
                : "Hold a room and drag it to move it. Tap rooms to select them, then the waste bin to delete them.");
        Ui.show(hint, on);
        Ui.show(allPower, !on);
        showEditBar();
        adapter.notifyDataSetChanged();
    }

    private void showEditBar() {
        voiceItem.setVisible(mode == Ui.Mode.NORMAL);
        layoutItem.setVisible(mode == Ui.Mode.NORMAL);
        editItem.setVisible(mode == Ui.Mode.NORMAL);
        deleteItem.setVisible(mode == Ui.Mode.EDIT && !selected.isEmpty());
        main().setEditTitle(mode == Ui.Mode.EDIT ? selected.size() + " selected" : mode == Ui.Mode.LAYOUT ? "Move rooms" : null);
    }

    private void toggleSelected(Room room) {
        if (!selected.remove(room.id)) selected.add(room.id);
        adapter.notifyItemChanged(rooms.indexOf(room));
        showEditBar();
    }

    private void deleteSelected() {
        Room target = repo.roomAfterDeleting(selected);
        if (target == null) {
            Toast.makeText(requireContext(), "A home needs at least one room", Toast.LENGTH_SHORT).show();
            return;
        }
        List<String> ids = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        int devices = 0;
        for (Room r : rooms) {
            if (!selected.contains(r.id)) continue;
            ids.add(r.id);
            text.append("• ").append(r.name).append('\n');
            devices += repo.getDevices(r.id).size();
        }
        if (devices > 0) {
            text.append('\n').append(devices == 1 ? "1 device moves" : devices + " devices move")
                    .append(" to ").append(target.name).append('.');
        }
        Dialogs.confirm(requireContext(), ids.size() == 1 ? "Delete this room?" : "Delete " + ids.size() + " rooms?",
                text.toString().trim(), "Delete", () -> {
                    if (!repo.isOpen() || getView() == null) return;
                    setMode(Ui.Mode.NORMAL);
                    repo.deleteRooms(ids);
                });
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
        if (!repo.isOpen() || getView() == null || dragging) return;
        String name = new Session(requireContext()).displayName();
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        String hello = hour < 12 ? "Good morning" : hour < 18 ? "Good afternoon" : "Good evening";
        greeting.setText(name.isEmpty() ? hello : hello + ", " + name);

        rooms.clear();
        rooms.addAll(repo.getRooms());
        Set<String> existing = new HashSet<>();
        for (Room r : rooms) existing.add(r.id);
        if (selected.retainAll(existing)) showEditBar();
        int devices = repo.getAllDevices().size();
        summary.setText(String.format(Locale.US, "%d room%s · %d device%s · %s", rooms.size(),
                rooms.size() == 1 ? "" : "s", devices, devices == 1 ? "" : "s",
                Controllers.get(requireContext()).status()));
        adapter.notifyDataSetChanged();
    }

    private boolean dragging;

    /** Edit and layout mode: moves a room tile; the others make place for it. The "Add room" tile stays last. */
    private class MoveCallback extends ItemTouchHelper.SimpleCallback {
        MoveCallback() {
            super(ItemTouchHelper.UP | ItemTouchHelper.DOWN | ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT, 0);
        }

        @Override
        public int getDragDirs(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh) {
            return mode == Ui.Mode.NORMAL || vh.getItemViewType() == TYPE_ADD ? 0 : super.getDragDirs(rv, vh);
        }

        @Override
        public boolean canDropOver(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder current,
                                   @NonNull RecyclerView.ViewHolder target) {
            return target.getItemViewType() != TYPE_ADD;
        }

        @Override
        public RecyclerView.ViewHolder chooseDropTarget(@NonNull RecyclerView.ViewHolder dragged,
                                                        @NonNull List<RecyclerView.ViewHolder> targets, int x, int y) {
            return Ui.nearestSlot(dragged, targets, x, y);
        }

        @Override
        public boolean onMove(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh,
                              @NonNull RecyclerView.ViewHolder target) {
            int from = vh.getBindingAdapterPosition(), to = target.getBindingAdapterPosition();
            if (from < 0 || to < 0 || from >= rooms.size() || to >= rooms.size()) return false;
            rooms.add(to, rooms.remove(from));
            adapter.notifyItemMoved(from, to);
            return true;
        }

        @Override
        public void onSwiped(@NonNull RecyclerView.ViewHolder vh, int direction) {
        }

        @Override
        public void onSelectedChanged(RecyclerView.ViewHolder vh, int actionState) {
            super.onSelectedChanged(vh, actionState);
            if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && vh != null) {
                dragging = true;
                vh.itemView.animate().scaleX(1.06f).scaleY(1.06f).setDuration(120).start();
            }
        }

        @Override
        public void clearView(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh) {
            super.clearView(rv, vh);
            // At once: the tiles are redrawn now, which would stop an animation half-way.
            vh.itemView.animate().cancel();
            vh.itemView.setScaleX(1f);
            vh.itemView.setScaleY(1f);
            if (!dragging) return;
            dragging = false;
            List<String> ids = new ArrayList<>();
            for (Room r : rooms) ids.add(r.id);
            rv.post(() -> {
                if (repo.isOpen()) repo.reorderRooms(ids);
            });
        }
    }

    /** Asks first: a relay or plug may start something nobody is watching. */
    private void allOn() {
        int n = AllPower.switchable(repo.getAllDevices()).size();
        if (n == 0) {
            AllPower.start(requireContext(), repo.getAllDevices(), true); // only shows the message
            return;
        }
        Context app = requireContext().getApplicationContext();
        Dialogs.confirm(requireContext(), "Turn everything on?", (n == 1 ? "1 device" : n + " devices")
                        + " in all rooms: lamps, switches, relays, plugs and air conditioners.", "Turn on",
                () -> {
                    if (repo.isOpen()) AllPower.start(app, repo.getAllDevices(), true);
                });
    }

    private void addRoom() {
        Dialogs.addRoom(requireContext(), repo, room -> {
        }); // the new tile appears through onHomeChanged
    }

    private void showRoomMenu(Room room, View anchor) {
        PopupMenu menu = new PopupMenu(requireContext(), anchor);
        menu.inflate(R.menu.room);
        menu.setOnMenuItemClickListener(item -> {
            RoomActivity.handleRoomMenu(requireContext(), repo, room, item.getItemId(), null);
            return true;
        });
        menu.show();
    }

    static String formatTemp(double[] climate) {
        return climate == null ? "--°C" : String.format(Locale.US, "%.1f°C", climate[0]);
    }

    static String formatHumidity(double[] climate) {
        return climate == null ? "--%" : String.format(Locale.US, "%.0f%%", climate[1]);
    }

    private class RoomTileAdapter extends RecyclerView.Adapter<RoomTileAdapter.Holder> {
        @Override
        public int getItemCount() {
            return rooms.size() + (mode == Ui.Mode.EDIT ? 1 : 0); // in edit mode the last tile adds a room
        }

        @Override
        public int getItemViewType(int position) {
            return position < rooms.size() ? TYPE_ROOM : TYPE_ADD;
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_room_tile, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            boolean add = getItemViewType(position) == TYPE_ADD;
            h.tile.setVisibility(add ? View.GONE : View.VISIBLE);
            h.menu.setVisibility(add || mode != Ui.Mode.NORMAL ? View.GONE : View.VISIBLE);
            h.addTile.setVisibility(add ? View.VISIBLE : View.GONE);
            if (add) {
                h.alarm.setVisibility(View.GONE);
                h.check.setVisibility(View.GONE);
                h.addTile.setOnClickListener(v -> addRoom());
                return;
            }
            Room room = rooms.get(position);
            double[] climate = repo.roomClimate(room.id);
            h.tile.setBackground(RoomImages.tile(h.itemView.getContext(), room, Dialogs.dp(h.itemView.getContext(), 20)));
            h.name.setText(room.name);
            h.temp.setText(formatTemp(climate));
            h.humidity.setText(formatHumidity(climate));
            h.alarm.setVisibility(mode == Ui.Mode.NORMAL && repo.unacknowledgedCount(room.id) > 0 ? View.VISIBLE : View.GONE);
            boolean isSelected = selected.contains(room.id);
            Ui.showMark(h.check, mode, isSelected, () -> touchHelper.startDrag(h));
            h.tile.setContentDescription(mode == Ui.Mode.EDIT ? room.name + (isSelected ? ", selected" : ", not selected")
                    : room.name + ", temperature " + h.temp.getText() + ", humidity " + h.humidity.getText());
            h.tile.setOnClickListener(v -> {
                if (mode == Ui.Mode.EDIT) toggleSelected(room);
                else if (mode == Ui.Mode.NORMAL) startActivity(RoomActivity.intent(requireContext(), room.id));
            });
            h.menu.setOnClickListener(v -> showRoomMenu(room, v));
            h.menu.setContentDescription("Menu of " + room.name);
        }

        class Holder extends RecyclerView.ViewHolder {
            final View tile;
            final View addTile;
            final View alarm;
            final View menu;
            final ImageView check;
            final TextView name;
            final TextView temp;
            final TextView humidity;

            Holder(View v) {
                super(v);
                tile = v.findViewById(R.id.roomTile);
                addTile = v.findViewById(R.id.roomTileAdd);
                menu = v.findViewById(R.id.roomTileMenu);
                alarm = v.findViewById(R.id.roomTileAlarm);
                check = v.findViewById(R.id.roomTileCheck);
                name = v.findViewById(R.id.roomTileName);
                temp = v.findViewById(R.id.roomTileTemp);
                humidity = v.findViewById(R.id.roomTileHumidity);
            }
        }
    }
}
