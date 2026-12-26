package com.iot.tuyaapp.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.iot.tuyaapp.R;
import com.iot.tuyaapp.data.HomeRepository;
import com.iot.tuyaapp.model.Room;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Add, rename, recolour, delete and drag-reorder rooms. */
public class ManageRoomsActivity extends BaseActivity implements HomeRepository.Listener {

    public static Intent intent(Context c) {
        return new Intent(c, ManageRoomsActivity.class);
    }

    private HomeRepository repo;
    private final List<Room> rooms = new ArrayList<>();
    private RoomsAdapter adapter;
    private ItemTouchHelper touchHelper;
    private boolean dragging;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_manage_rooms);
        repo = HomeRepository.get(this);
        if (!repo.isOpen()) {
            finish();
            return;
        }
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnAdd).setOnClickListener(v -> Dialogs.addRoom(this, repo, room -> {
        }));

        RecyclerView list = findViewById(R.id.roomList);
        list.setLayoutManager(new LinearLayoutManager(this));
        adapter = new RoomsAdapter();
        list.setAdapter(adapter);
        touchHelper = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(
                ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) {
            @Override
            public boolean onMove(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh,
                                  @NonNull RecyclerView.ViewHolder target) {
                int from = vh.getBindingAdapterPosition();
                int to = target.getBindingAdapterPosition();
                if (from < 0 || to < 0) return false;
                Collections.swap(rooms, from, to);
                adapter.notifyItemMoved(from, to);
                dragging = true;
                return true;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder vh, int direction) {
            }

            @Override
            public void clearView(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh) {
                super.clearView(rv, vh);
                if (dragging) {
                    dragging = false;
                    List<String> ids = new ArrayList<>();
                    for (Room r : rooms) ids.add(r.id);
                    repo.reorderRooms(ids);
                }
            }
        });
        touchHelper.attachToRecyclerView(list);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (!repo.isOpen()) return;
        repo.addListener(this);
        onHomeChanged();
    }

    @Override
    protected void onStop() {
        super.onStop();
        repo.removeListener(this);
    }

    @Override
    public void onHomeChanged() {
        if (dragging || !repo.isOpen()) return;
        rooms.clear();
        rooms.addAll(repo.getRooms());
        adapter.notifyDataSetChanged();
        findViewById(R.id.roomsEmpty).setVisibility(rooms.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void showRoomOptions(Room room) {
        String[] options = {"Rename", "Change colour", "Change image", "Delete"};
        new AlertDialog.Builder(this)
                .setTitle(room.name)
                .setItems(options, (d, which) -> {
                    if (which == 0) {
                        Dialogs.prompt(this, "Rename room", room.name, "Room name", n -> repo.renameRoom(room.id, n));
                    } else if (which == 1) {
                        Dialogs.pickColor(this, room.colorIndex, c -> repo.setRoomColor(room.id, c));
                    } else if (which == 2) {
                        Dialogs.roomImage(this, repo, room);
                    } else {
                        confirmDelete(room);
                    }
                })
                .show();
    }

    private void confirmDelete(Room room) {
        RoomActivity.confirmDelete(this, repo, room, null);
    }

    private class RoomsAdapter extends RecyclerView.Adapter<RoomsAdapter.Holder> {
        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_room_row, parent, false));
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            Room room = rooms.get(position);
            if (room.image.isEmpty()) {
                h.color.setBackgroundResource(R.drawable.bg_dot);
                h.color.setBackgroundTintList(ColorStateList.valueOf(RoomColors.primary(room.colorIndex)));
            } else {
                h.color.setBackgroundTintList(null);
                h.color.setBackground(RoomImages.tile(ManageRoomsActivity.this, room, Dialogs.dp(ManageRoomsActivity.this, 14)));
            }
            h.name.setText(room.name);
            int count = repo.getDevices(room.id).size();
            h.count.setText(count == 1 ? "1 device" : count + " devices");
            h.itemView.setOnClickListener(v -> showRoomOptions(room));
            h.delete.setOnClickListener(v -> confirmDelete(room));
            h.handle.setOnTouchListener((v, event) -> {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) touchHelper.startDrag(h);
                return false;
            });
        }

        @Override
        public int getItemCount() {
            return rooms.size();
        }

        class Holder extends RecyclerView.ViewHolder {
            final View color;
            final TextView name;
            final TextView count;
            final ImageView handle;
            final ImageView delete;

            Holder(View v) {
                super(v);
                color = v.findViewById(R.id.roomColor);
                name = v.findViewById(R.id.roomRowName);
                count = v.findViewById(R.id.roomRowCount);
                handle = v.findViewById(R.id.roomDrag);
                delete = v.findViewById(R.id.roomDelete);
            }
        }
    }
}
