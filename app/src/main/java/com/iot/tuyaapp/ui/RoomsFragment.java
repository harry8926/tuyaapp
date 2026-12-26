package com.iot.tuyaapp.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.PopupMenu;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;

import com.iot.tuyaapp.R;
import com.iot.tuyaapp.control.Controllers;
import com.iot.tuyaapp.data.HomeRepository;
import com.iot.tuyaapp.data.Session;
import com.iot.tuyaapp.model.Room;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/** All rooms as tiles: name, temperature and humidity. Tap a tile to open the room, hold and drag it to move it. */
public class RoomsFragment extends Fragment implements HomeRepository.Listener {
    private static final int TYPE_ROOM = 0;
    private static final int TYPE_ADD = 1;

    private HomeRepository repo;
    private TextView greeting;
    private TextView summary;
    private final List<Room> rooms = new ArrayList<>();
    private final RoomTileAdapter adapter = new RoomTileAdapter();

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
        new ItemTouchHelper(new MoveCallback()).attachToRecyclerView(grid);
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
        int devices = repo.getAllDevices().size();
        summary.setText(String.format(Locale.US, "%d room%s · %d device%s · %s", rooms.size(),
                rooms.size() == 1 ? "" : "s", devices, devices == 1 ? "" : "s",
                Controllers.get(requireContext()).status()));
        adapter.notifyDataSetChanged();
    }

    private boolean dragging;

    /** Moves a room tile; the others make place for it. The "Add room" tile stays last. */
    private class MoveCallback extends ItemTouchHelper.SimpleCallback {
        MoveCallback() {
            super(ItemTouchHelper.UP | ItemTouchHelper.DOWN | ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT, 0);
        }

        @Override
        public int getDragDirs(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh) {
            return vh.getItemViewType() == TYPE_ADD ? 0 : super.getDragDirs(rv, vh);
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
            vh.itemView.animate().scaleX(1f).scaleY(1f).setDuration(120).start();
            if (!dragging) return;
            dragging = false;
            List<String> ids = new ArrayList<>();
            for (Room r : rooms) ids.add(r.id);
            rv.post(() -> {
                if (repo.isOpen()) repo.reorderRooms(ids);
            });
        }
    }

    private void addRoom() {
        Dialogs.addRoom(requireContext(), repo, room -> startActivity(RoomActivity.intent(requireContext(), room.id)));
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
            return rooms.size() + 1; // the last tile adds a room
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
            h.menu.setVisibility(add ? View.GONE : View.VISIBLE);
            h.addTile.setVisibility(add ? View.VISIBLE : View.GONE);
            if (add) {
                h.alarm.setVisibility(View.GONE);
                h.addTile.setOnClickListener(v -> addRoom());
                return;
            }
            Room room = rooms.get(position);
            double[] climate = repo.roomClimate(room.id);
            h.tile.setBackground(RoomColors.tile(room.colorIndex, Dialogs.dp(h.itemView.getContext(), 20)));
            h.name.setText(room.name);
            h.temp.setText(formatTemp(climate));
            h.humidity.setText(formatHumidity(climate));
            h.alarm.setVisibility(repo.unacknowledgedCount(room.id) > 0 ? View.VISIBLE : View.GONE);
            h.tile.setContentDescription(room.name + ", temperature " + h.temp.getText()
                    + ", humidity " + h.humidity.getText());
            h.tile.setOnClickListener(v -> startActivity(RoomActivity.intent(requireContext(), room.id)));
            h.menu.setOnClickListener(v -> showRoomMenu(room, v));
            h.menu.setContentDescription("Menu of " + room.name);
        }

        class Holder extends RecyclerView.ViewHolder {
            final View tile;
            final View addTile;
            final View alarm;
            final View menu;
            final TextView name;
            final TextView temp;
            final TextView humidity;

            Holder(View v) {
                super(v);
                tile = v.findViewById(R.id.roomTile);
                addTile = v.findViewById(R.id.roomTileAdd);
                menu = v.findViewById(R.id.roomTileMenu);
                alarm = v.findViewById(R.id.roomTileAlarm);
                name = v.findViewById(R.id.roomTileName);
                temp = v.findViewById(R.id.roomTileTemp);
                humidity = v.findViewById(R.id.roomTileHumidity);
            }
        }
    }
}
