package com.iot.tuyaapp.ui;

import android.annotation.SuppressLint;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.transition.TransitionManager;
import android.view.DragEvent;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.iot.tuyaapp.R;
import com.iot.tuyaapp.control.AllPower;
import com.iot.tuyaapp.control.Controllers;
import com.iot.tuyaapp.data.HomeRepository;
import com.iot.tuyaapp.ir.IrSender;
import com.iot.tuyaapp.model.Caps;
import com.iot.tuyaapp.mesh.MeshKeys;
import com.iot.tuyaapp.model.Device;
import com.iot.tuyaapp.model.DeviceType;
import com.iot.tuyaapp.model.Room;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Locale;

/**
 * Edit one room: its devices as tiles, and at the bottom a collapsible bar with one thumbnail per
 * device type. Tapping a thumbnail, or swiping it up and dropping it on the room, adds the device; its ID is set in its properties.
 */
public class RoomActivity extends BaseActivity implements HomeRepository.Listener, DeviceAdapter.Callbacks {
    private static final String EXTRA_ROOM = "room_id";
    private static final String PREFS = "room_screen";
    private static final String PREF_BAR_OPEN = "thumb_bar_open";

    public static Intent intent(Context c, String roomId) {
        return new Intent(c, RoomActivity.class).putExtra(EXTRA_ROOM, roomId);
    }

    private HomeRepository repo;
    private String roomId;
    private MaterialToolbar toolbar;
    private MenuItem layoutItem, editItem, removeItem;
    private ItemTouchHelper touchHelper;
    private View header;
    private View root;
    private TextView climate;
    private TextView empty;
    private View dropHighlight;
    private View thumbBar;
    private View allPower;
    private View thumbHint;
    private RecyclerView thumbList;
    private ImageView chevron;
    private DeviceAdapter adapter;
    private boolean dragging;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_room);
        repo = HomeRepository.get(this);
        roomId = getIntent().getStringExtra(EXTRA_ROOM);
        if (!repo.isOpen() || repo.getRoom(roomId) == null) {
            finish();
            return;
        }
        root = findViewById(R.id.roomRoot);
        header = findViewById(R.id.roomHeader);
        toolbar = findViewById(R.id.toolbar);
        climate = findViewById(R.id.roomClimate);
        empty = findViewById(R.id.roomEmpty);
        dropHighlight = findViewById(R.id.dropHighlight);
        thumbBar = findViewById(R.id.thumbBar);
        thumbHint = findViewById(R.id.thumbHint);
        thumbList = findViewById(R.id.thumbList);
        chevron = findViewById(R.id.thumbChevron);

        toolbar.setNavigationOnClickListener(v -> onBackPressed());
        MenuItem voiceItem = toolbar.getMenu().add("Voice command").setIcon(R.drawable.ic_mic);
        voiceItem.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        layoutItem = toolbar.getMenu().add("Move devices").setIcon(R.drawable.ic_drag);
        layoutItem.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        editItem = toolbar.getMenu().add("Edit devices").setIcon(R.drawable.ic_edit);
        editItem.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        removeItem = toolbar.getMenu().add("Remove selected devices").setIcon(R.drawable.ic_delete);
        removeItem.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        toolbar.inflateMenu(R.menu.room);
        toolbar.getMenu().removeItem(R.id.room_all_on); // this screen has buttons for it
        toolbar.getMenu().removeItem(R.id.room_all_off);
        allPower = findViewById(R.id.allPower);
        findViewById(R.id.btnAllOn).setOnClickListener(v -> AllPower.start(this, repo.getDevices(roomId), true));
        findViewById(R.id.btnAllOff).setOnClickListener(v -> AllPower.start(this, repo.getDevices(roomId), false));
        toolbar.setOnMenuItemClickListener(item -> {
            if (item == voiceItem) {
                startActivity(VoiceActivity.intent(this, roomId));
                return true;
            }
            if (item == editItem) {
                setMode(Ui.Mode.EDIT);
                return true;
            }
            if (item == layoutItem) {
                setMode(Ui.Mode.LAYOUT);
                return true;
            }
            if (item == removeItem) {
                removeSelected();
                return true;
            }
            Room room = repo.getRoom(roomId);
            if (room != null) handleRoomMenu(this, repo, room, item.getItemId(), this::finish);
            return true;
        });

        RecyclerView grid = findViewById(R.id.deviceGrid);
        grid.setLayoutManager(new GridLayoutManager(this, 3));
        adapter = new DeviceAdapter(this);
        grid.setAdapter(adapter);
        setMode(Ui.Mode.NORMAL);
        touchHelper = new ItemTouchHelper(new ReorderCallback());
        touchHelper.attachToRecyclerView(grid);

        thumbList.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        thumbList.setAdapter(new ThumbAdapter());
        findViewById(R.id.thumbHeader).setOnClickListener(v -> setBarOpen(thumbList.getVisibility() != View.VISIBLE, true));
        setBarOpen(prefs().getBoolean(PREF_BAR_OPEN, true), false);

        findViewById(R.id.dropZone).setOnDragListener(this::onDrag);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (repo.isOpen()) {
            repo.addListener(this);
            Controllers.get(this).startUpdates(); // live temperature / humidity while the room is open
            onHomeChanged();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (repo.isOpen()) Controllers.get(this).stopUpdates();
        repo.removeListener(this);
    }

    @Override
    public void onHomeChanged() {
        Room room = repo.getRoom(roomId);
        if (room == null) {
            finish();
            return;
        }
        showTitle();
        showAllPower();
        header.setBackground(RoomImages.header(this, room));
        List<Device> list = repo.getDevices(roomId);
        double[] c = repo.roomClimate(roomId);
        climate.setText(String.format(Locale.US, "%s  ·  %s humidity  ·  %d device%s",
                RoomsFragment.formatTemp(c), RoomsFragment.formatHumidity(c), list.size(), list.size() == 1 ? "" : "s"));
        empty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
        if (!dragging) adapter.submit(list, repo.alarmedDeviceIds());
    }

    // ------------------------------------------------------------------ edit and layout mode

    /** EDIT (pencil): a tap selects devices and the waste bin removes them. LAYOUT (hand icon): only moving. */
    private void setMode(Ui.Mode mode) {
        boolean on = mode != Ui.Mode.NORMAL;
        adapter.setMode(mode);
        for (int i = 0; i < toolbar.getMenu().size(); i++) {
            MenuItem item = toolbar.getMenu().getItem(i);
            if (item != removeItem) item.setVisible(!on);
        }
        thumbBar.setVisibility(on ? View.GONE : View.VISIBLE);
        toolbar.setNavigationIcon(on ? R.drawable.ic_close : R.drawable.ic_back);
        toolbar.setNavigationContentDescription(on ? "Close" : "Back");
        ((TextView) findViewById(R.id.roomHint)).setText(mode == Ui.Mode.LAYOUT ? "Drag a device by its handle to move it."
                : on ? "Hold a device and drag it to move it. Tap devices to select them, then the waste bin to delete them."
                : "Tap a device to control it. Hold and drag it to move it. Tap the pencil to delete devices.");
        showTitle();
        showAllPower();
    }

    /** The buttons are only there when the room has something to switch. */
    private void showAllPower() {
        Ui.show(allPower, adapter.mode() == Ui.Mode.NORMAL && !AllPower.switchable(repo.getDevices(roomId)).isEmpty());
    }

    private void showTitle() {
        Room room = repo.getRoom(roomId);
        int n = adapter.selected().size();
        removeItem.setVisible(adapter.mode() == Ui.Mode.EDIT && n > 0);
        toolbar.setTitle(adapter.mode() == Ui.Mode.EDIT ? n + " selected" : adapter.mode() == Ui.Mode.LAYOUT ? "Move devices"
                : room == null ? "" : room.name);
    }

    @Override
    public void onBackPressed() {
        if (adapter != null && adapter.mode() != Ui.Mode.NORMAL) setMode(Ui.Mode.NORMAL);
        else super.onBackPressed();
    }

    private void removeSelected() {
        List<Device> list = adapter.selected();
        if (list.isEmpty()) return;
        StringBuilder text = new StringBuilder();
        boolean paired = false, hub = false;
        for (Device d : list) {
            text.append("• ").append(d.name).append('\n');
            paired |= !d.isRemote() && d.isSetUp();
            hub |= d.type.has(Caps.IR_HUB);
        }
        if (paired) text.append("\nPaired devices also leave your Tuya home and can be paired again.");
        if (hub) text.append("\nTVs and other appliances of the IR hub need a new hub.");
        Dialogs.confirm(this, list.size() == 1 ? "Remove this device?" : "Remove " + list.size() + " devices?",
                text.toString().trim(), "Remove", () -> {
                    setMode(Ui.Mode.NORMAL);
                    removeNext(getApplicationContext(), new ArrayDeque<>(list));
                });
    }

    /** One after the other: Tuya's cloud answers each removal. */
    private static void removeNext(Context app, ArrayDeque<Device> rest) {
        Device d = rest.poll();
        if (d == null) return;
        Controllers.get(app).remove(d, error -> {
            if (error != null) Toast.makeText(app, d.name + " not removed: " + error, Toast.LENGTH_LONG).show();
            removeNext(app, rest);
        });
    }

    // ------------------------------------------------------------------ thumbnail bar

    private SharedPreferences prefs() {
        return getSharedPreferences(PREFS, MODE_PRIVATE);
    }

    private void setBarOpen(boolean open, boolean animate) {
        if (animate) TransitionManager.beginDelayedTransition((ViewGroup) root);
        thumbList.setVisibility(open ? View.VISIBLE : View.GONE);
        thumbHint.setVisibility(open ? View.VISIBLE : View.INVISIBLE);
        chevron.setRotation(open ? 0 : 180);
        prefs().edit().putBoolean(PREF_BAR_OPEN, open).apply();
    }

    /** The room area accepts device types dragged up from the thumbnail bar. */
    private boolean onDrag(View v, DragEvent e) {
        if (!(e.getLocalState() instanceof DeviceType)) return false;
        switch (e.getAction()) {
            case DragEvent.ACTION_DRAG_ENTERED:
                dropHighlight.setVisibility(View.VISIBLE);
                return true;
            case DragEvent.ACTION_DRAG_EXITED:
            case DragEvent.ACTION_DRAG_ENDED:
                dropHighlight.setVisibility(View.GONE);
                return true;
            case DragEvent.ACTION_DROP:
                dropHighlight.setVisibility(View.GONE);
                addDevice((DeviceType) e.getLocalState());
                return true;
            default:
                return true;
        }
    }

    private void addDevice(DeviceType type) {
        if (repo.getRoom(roomId) == null) return;
        startActivity(DeviceEditActivity.intent(this, repo.addDevice(type, roomId).id));
    }

    private void openControls(Device d) {
        startActivity(!d.isSetUp() ? DeviceEditActivity.intent(this, d.id)
                : d.isRemote() ? IrRemoteActivity.intent(this, d.id) : DeviceDetailActivity.intent(this, d.id));
    }

    private class ThumbAdapter extends RecyclerView.Adapter<ThumbAdapter.Holder> {
        private final DeviceType[] types = {DeviceType.LAMP, DeviceType.WALL_SWITCH, DeviceType.RELAY,
                DeviceType.SMART_PLUG, DeviceType.CURTAIN_MOTOR, DeviceType.IR_HUB, DeviceType.TV, DeviceType.AIR_CONDITIONER, DeviceType.SET_TOP_BOX,
                DeviceType.PROJECTOR, DeviceType.FAN, DeviceType.CURTAIN, DeviceType.IR_OTHER, DeviceType.TEMP_SENSOR,
                DeviceType.DOOR_SENSOR, DeviceType.FINGERBOT, DeviceType.GATEWAY, DeviceType.OTHER};

        @Override
        public int getItemCount() {
            return types.length;
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_type_thumb, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            DeviceType type = types[position];
            h.type = type;
            h.icon.setImageResource(type.icon);
            h.label.setText(type.label);
            h.itemView.setContentDescription(type.label + ". Tap or swipe up to add it to this room.");
        }

        /**
         * A thumbnail follows the finger out of the bar once it moves up more than sideways;
         * sideways moves are left to the list, which scrolls.
         */
        class Holder extends RecyclerView.ViewHolder {
            final ImageView icon;
            final TextView label;
            final int slop;
            DeviceType type;
            float downX, downY;
            boolean started;

            @SuppressLint("ClickableViewAccessibility")
            Holder(View v) {
                super(v);
                icon = v.findViewById(R.id.thumbIcon);
                label = v.findViewById(R.id.thumbLabel);
                slop = ViewConfiguration.get(v.getContext()).getScaledTouchSlop();
                v.setOnClickListener(x -> addDevice(type));
                v.setOnTouchListener((view, e) -> {
                    switch (e.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            downX = e.getRawX();
                            downY = e.getRawY();
                            started = false;
                            break;
                        case MotionEvent.ACTION_MOVE:
                            float up = downY - e.getRawY();
                            float side = Math.abs(e.getRawX() - downX);
                            if (!started && up > slop && up > side) {
                                started = true;
                                view.setPressed(false);
                                view.startDragAndDrop(ClipData.newPlainText("device-type", type.name()),
                                        new View.DragShadowBuilder(view), type, 0);
                                return true;
                            }
                            break;
                        default:
                            break;
                    }
                    return false; // keep normal click and press handling
                });
            }
        }
    }

    // ------------------------------------------------------------------ device tiles

    @Override
    public void onTileClick(Device d) {
        if (adapter.mode() == Ui.Mode.EDIT) {
            adapter.toggleSelected(d);
            showTitle();
        } else if (adapter.mode() == Ui.Mode.NORMAL) {
            openControls(d);
        }
    }

    @Override
    public void onHandleTouched(DeviceAdapter.Holder h) {
        touchHelper.startDrag(h);
    }

    @Override
    public void onPowerClick(Device d) {
        if (d.isRemote()) {
            String error = new IrSender(this).power(d);
            if (error != null) Toast.makeText(this, error, Toast.LENGTH_LONG).show();
            return;
        }
        if (!Controllers.get(this).setPower(d, !d.on)) {
            Toast.makeText(this, d.name + " is offline", Toast.LENGTH_SHORT).show();
        }
    }

    /** Asks, then unbinds the device from the home; for the device and property screens. */
    static void confirmRemove(Context c, Device d, Runnable onRemoved) {
        Dialogs.confirm(c, "Remove " + d.name + "?",
                d.isRemote() ? "Its learned buttons are deleted."
                        : !d.isSetUp() ? "It has no device ID yet."
                        : MeshKeys.isOwnId(d.tuyaId) ? "The device forgets your keys and can be paired again. Its alarm history is deleted."
                        : "The device leaves your Tuya home and can be paired again. Its alarm history is deleted.", "Remove",
                () -> Controllers.get(c).remove(d, error -> {
                    if (error != null) {
                        Toast.makeText(c, "Not removed: " + error, Toast.LENGTH_LONG).show();
                    } else if (onRemoved != null) {
                        onRemoved.run();
                    }
                }));
    }

    private class ReorderCallback extends ItemTouchHelper.SimpleCallback {
        ReorderCallback() {
            super(ItemTouchHelper.UP | ItemTouchHelper.DOWN | ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT, 0);
        }

        @Override
        public RecyclerView.ViewHolder chooseDropTarget(@NonNull RecyclerView.ViewHolder dragged,
                                                        @NonNull List<RecyclerView.ViewHolder> targets, int x, int y) {
            return Ui.nearestSlot(dragged, targets, x, y);
        }

        @Override
        public boolean onMove(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh,
                              @NonNull RecyclerView.ViewHolder target) {
            adapter.move(vh.getBindingAdapterPosition(), target.getBindingAdapterPosition());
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
                vh.itemView.animate().scaleX(1.08f).scaleY(1.08f).setDuration(120).start();
            }
        }

        @Override
        public void clearView(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh) {
            super.clearView(rv, vh);
            // At once: the tiles are redrawn now, which would stop an animation half-way.
            vh.itemView.animate().cancel();
            vh.itemView.setScaleX(1f);
            vh.itemView.setScaleY(1f);
            if (dragging) {
                dragging = false;
                repo.reorderDevices(roomId, adapter.orderedIds());
                // Holding a device also starts the layout mode; only now, because redrawing the tiles would end the drag.
                if (adapter.mode() == Ui.Mode.NORMAL) rv.post(() -> setMode(Ui.Mode.LAYOUT));
            }
        }
    }

    // ------------------------------------------------------------------ room menu

    /** Switch all devices of a room, rename it, change its colour or image, or delete it; shared with the room tiles. */
    static void handleRoomMenu(Context c, HomeRepository repo, Room room, int itemId, Runnable onDeleted) {
        if (itemId == R.id.room_all_on || itemId == R.id.room_all_off) {
            AllPower.start(c, repo.getDevices(room.id), itemId == R.id.room_all_on);
        } else if (itemId == R.id.room_rename) {
            Dialogs.prompt(c, "Rename room", room.name, "Room name", name -> repo.renameRoom(room.id, name));
        } else if (itemId == R.id.room_color) {
            Dialogs.pickColor(c, room.colorIndex, color -> repo.setRoomColor(room.id, color));
        } else if (itemId == R.id.room_image) {
            Dialogs.roomImage(c, repo, room);
        } else if (itemId == R.id.room_delete) {
            confirmDelete(c, repo, room, onDeleted);
        }
    }

    static void confirmDelete(Context c, HomeRepository repo, Room room, Runnable onDeleted) {
        if (repo.getRooms().size() < 2) {
            Toast.makeText(c, "A home needs at least one room", Toast.LENGTH_SHORT).show();
            return;
        }
        int count = repo.getDevices(room.id).size();
        Dialogs.confirm(c, "Delete " + room.name + "?",
                count == 0 ? "The room is empty." : "Its " + count + " device(s) move to another room.",
                "Delete", () -> {
                    if (repo.deleteRoom(room.id) && onDeleted != null) onDeleted.run();
                });
    }
}
