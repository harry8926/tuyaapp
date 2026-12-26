package com.iot.tuyaapp.ui;

import android.content.Context;
import android.text.InputType;
import android.util.TypedValue;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;

import androidx.appcompat.app.AlertDialog;

import com.iot.tuyaapp.data.HomeRepository;
import com.iot.tuyaapp.model.Room;

/** Small reusable dialogs. */
public final class Dialogs {

    public interface TextCallback {
        void onText(String text);
    }

    public interface IntCallback {
        void onValue(int value);
    }

    public static int dp(Context c, float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                c.getResources().getDisplayMetrics()));
    }

    public static void prompt(Context c, String title, String initial, String hint, TextCallback cb) {
        EditText input = new EditText(c);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        input.setHint(hint);
        if (initial != null) {
            input.setText(initial);
            input.setSelection(initial.length());
        }
        new AlertDialog.Builder(c)
                .setTitle(title)
                .setView(padded(c, input))
                .setPositiveButton("OK", (d, w) -> {
                    String text = input.getText().toString().trim();
                    if (!text.isEmpty()) cb.onText(text);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    public static void confirm(Context c, String title, String message, String action, Runnable onYes) {
        new AlertDialog.Builder(c)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton(action, (d, w) -> onYes.run())
                .setNegativeButton("Cancel", null)
                .show();
    }

    public static void pickColor(Context c, int current, IntCallback cb) {
        new AlertDialog.Builder(c)
                .setTitle("Room colour")
                .setSingleChoiceItems(RoomColors.NAMES, current, (d, which) -> {
                    cb.onValue(which);
                    d.dismiss();
                })
                .show();
    }

    /** Chooses a picture from the phone as room background; with one set, it can also go back to the colour. */
    public static void roomImage(Context c, HomeRepository repo, Room room) {
        if (room.image.isEmpty()) {
            c.startActivity(RoomImageActivity.intent(c, room.id));
            return;
        }
        String[] items = {"Choose another image", "Remove image"};
        new AlertDialog.Builder(c)
                .setTitle("Room image")
                .setItems(items, (d, which) -> {
                    if (which == 0) c.startActivity(RoomImageActivity.intent(c, room.id));
                    else repo.setRoomColor(room.id, room.colorIndex);
                })
                .show();
    }

    /** Asks for a room name and colour, adds the room and returns it to the callback. */
    public static void addRoom(Context c, HomeRepository repo, java.util.function.Consumer<Room> done) {
        prompt(c, "New room", "", "Room name", name ->
                pickColor(c, repo.getRooms().size() % RoomColors.NAMES.length,
                        color -> done.accept(repo.addRoom(name, color))));
    }

    static View padded(Context c, View content) {
        LinearLayout frame = new LinearLayout(c);
        int h = dp(c, 22);
        frame.setPadding(h, dp(c, 8), h, 0);
        frame.addView(content, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return frame;
    }

    private Dialogs() {
    }
}
