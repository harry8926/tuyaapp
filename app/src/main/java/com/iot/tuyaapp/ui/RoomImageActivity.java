package com.iot.tuyaapp.ui;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

import com.iot.tuyaapp.data.HomeRepository;
import com.iot.tuyaapp.data.Session;

import java.io.IOException;

/** Invisible: lets the user choose a picture in Android's own picker (no permission needed) and sets it as room background. */
public class RoomImageActivity extends Activity {
    private static final String EXTRA_ROOM = "room_id";

    static Intent intent(Context c, String roomId) {
        return new Intent(c, RoomImageActivity.class).putExtra(EXTRA_ROOM, roomId);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) return; // the picker is already open
        try {
            startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*")
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .putExtra(Intent.EXTRA_LOCAL_ONLY, true), 1); // files on the phone, no online storage
        } catch (ActivityNotFoundException e) {
            done("This phone has no app to choose pictures");
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        Uri uri = result == RESULT_OK && data != null ? data.getData() : null;
        if (uri == null) {
            finish();
            return;
        }
        // Android may have ended the app while the picker was open.
        HomeRepository repo = HomeRepository.get(this);
        Session session = new Session(this);
        if (!repo.isOpen() && session.currentUser() != null) repo.open(session.currentUser(), session.isDemo());
        String roomId = getIntent().getStringExtra(EXTRA_ROOM);
        if (!repo.isOpen() || repo.getRoom(roomId) == null) {
            finish();
            return;
        }
        // The right to read the picture ends with this activity, so it closes after copying.
        new Thread(() -> {
            String file = null;
            try {
                file = RoomImages.copy(getApplicationContext(), uri, roomId);
            } catch (IOException | RuntimeException e) {
                android.util.Log.w("RoomImage", "Could not read the picture", e);
            }
            String name = file;
            runOnUiThread(() -> {
                if (name != null) repo.setRoomImage(roomId, name);
                done(name == null ? "This picture cannot be used" : null);
            });
        }).start();
    }

    private void done(String message) {
        if (message != null) Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        finish();
    }
}
