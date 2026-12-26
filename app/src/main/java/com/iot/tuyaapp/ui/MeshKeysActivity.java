package com.iot.tuyaapp.ui;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.text.format.DateFormat;
import android.util.Log;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.appbar.MaterialToolbar;
import com.iot.tuyaapp.R;
import com.iot.tuyaapp.control.Controllers;
import com.iot.tuyaapp.data.HomeRepository;
import com.iot.tuyaapp.data.LocalAccounts;
import com.iot.tuyaapp.data.Session;
import com.iot.tuyaapp.mesh.KeyBackup;
import com.iot.tuyaapp.mesh.MeshController;
import com.iot.tuyaapp.mesh.MeshKeys;
import com.iot.tuyaapp.mesh.MeshNode;
import com.iot.tuyaapp.mesh.MeshStore;
import com.iot.tuyaapp.model.Device;
import com.iot.tuyaapp.model.Room;
import com.iot.tuyaapp.util.QrCodes;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.Date;
import java.util.List;

/**
 * The app's own mesh keys: create, back up to a file (phone storage, SD card, USB stick), show as QR code, and import both.
 * User name and password decide who may do that: they are checked before an export and needed to decrypt an import.
 */
public class MeshKeysActivity extends BaseActivity {
    private static final String STATE_FILE = "file";
    private static final int MAX_FILE = 1 << 20;
    private static final int MAX_PICTURE = 2000;

    public static Intent intent(Context c) {
        return new Intent(c, MeshKeysActivity.class);
    }

    private HomeRepository repo;
    private MeshStore store;
    private Session session;
    /** The encrypted backup while the user chooses where to save it. */
    private byte[] file;
    private AlertDialog busy;
    private ActivityResultLauncher<String> saveFile, location;
    private ActivityResultLauncher<String[]> openFile, openPictures;
    private ActivityResultLauncher<Intent> scan;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_mesh_keys);
        repo = HomeRepository.get(this);
        session = new Session(this);
        if (session.currentUser() == null) {
            finish();
            return;
        }
        repo.open(session.currentUser(), session.isDemo()); // Android may have ended the app while a file was chosen
        store = MeshStore.get(this);
        if (savedInstanceState != null) file = savedInstanceState.getByteArray(STATE_FILE);

        saveFile = registerForActivityResult(new ActivityResultContracts.CreateDocument(), uri -> {
            if (uri != null && file != null) write(uri, file);
            file = null;
        });
        openFile = registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
            if (uri != null) read(uri);
        });
        openPictures = registerForActivityResult(new ActivityResultContracts.OpenMultipleDocuments(), uris -> {
            if (uris != null && !uris.isEmpty()) readPictures(uris);
        });
        scan = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
            if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                importBackup(result.getData().getByteArrayExtra(QrScanActivity.EXTRA_BACKUP));
            }
        });
        location = registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> restart());

        ((MaterialToolbar) findViewById(R.id.toolbar)).setNavigationOnClickListener(v -> finish());
        findViewById(R.id.btnCreateKeys).setOnClickListener(v -> {
            store.create();
            show();
            Toast.makeText(this, "Keys created. Make a backup after pairing your devices.", Toast.LENGTH_LONG).show();
        });
        findViewById(R.id.btnBackup).setOnClickListener(v -> export(sealed -> {
            file = sealed;
            pick(() -> saveFile.launch("TuyaHome-keys-" + DateFormat.format("yyyyMMdd-HHmm", new Date()) + ".tmk"));
        }));
        findViewById(R.id.btnShowQr).setOnClickListener(v -> export(sealed ->
                startActivity(QrShowActivity.intent(this, KeyBackup.toQr(sealed)))));
        findViewById(R.id.btnRestore).setOnClickListener(v -> pick(() -> openFile.launch(new String[]{"*/*"})));
        findViewById(R.id.btnScanQr).setOnClickListener(v -> scan.launch(QrScanActivity.intent(this)));
        findViewById(R.id.btnPictureQr).setOnClickListener(v -> pick(() -> openPictures.launch(new String[]{"image/*"})));
        show();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putByteArray(STATE_FILE, file);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (busy != null) busy.dismiss();
    }

    private void show() {
        MeshKeys k = store.keys();
        ((TextView) findViewById(R.id.keysTitle)).setText(k == null ? "No keys yet" : "Your keys are ready");
        ((TextView) findViewById(R.id.keysInfo)).setText(k == null
                ? "The app creates its own keys and gives them to a device when it is paired. Then only phones with these keys can control it. "
                + "No internet is needed.\n\nIf you have a backup, import it instead of creating new keys."
                : "Network ID: " + k.networkId() + "\nCreated: " + DateFormat.getMediumDateFormat(this).format(new Date(k.created()))
                + "\nDevices: " + k.nodes.size()
                + "\n\nWithout a backup, the keys are lost with this phone or when the app is removed. Make a new backup after pairing a device.");
        Ui.show(findViewById(R.id.btnCreateKeys), k == null);
        Ui.show(findViewById(R.id.exportSection), k != null);
    }

    // ------------------------------------------------------------------ user name and password

    private interface UserCallback {
        void onUser(String name, String password);
    }

    /**
     * @param export true: the signed-in user; without a phone account the password is typed twice, because it cannot be
     *               checked. False: the user who made the backup.
     */
    private void askUser(boolean export, UserCallback cb) {
        boolean twice = export && !session.isLocal();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView text = new TextView(this);
        text.setTextColor(Ui.color(this, R.attr.appMuted));
        text.setText(!export ? "User name and password of the person who made the backup."
                : twice ? "Choose the password that opens this backup (at least " + KeyBackup.MIN_PASSWORD + " characters). Without it the backup is useless."
                : "Enter your password. The backup opens only with this user name and password.");
        box.addView(text);
        EditText name = field(box, "User name", InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        name.setText(session.displayName());
        name.setEnabled(!export);
        EditText password = field(box, "Password", InputType.TYPE_TEXT_VARIATION_PASSWORD);
        EditText again = twice ? field(box, "Password again", InputType.TYPE_TEXT_VARIATION_PASSWORD) : null;
        TextView error = new TextView(this);
        error.setTextColor(getColor(R.color.danger));
        box.addView(error);
        AlertDialog d = new AlertDialog.Builder(this).setTitle(export ? "Is it you?" : "Open the backup")
                .setView(Dialogs.padded(this, box)).setPositiveButton("Continue", null).setNegativeButton("Cancel", null).show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> { // stays open after a mistake
            String n = name.getText().toString().trim(), p = password.getText().toString();
            if (n.isEmpty() || p.isEmpty()) {
                error.setText("Enter user name and password.");
            } else if (twice && p.length() < KeyBackup.MIN_PASSWORD) {
                error.setText("The password needs at least " + KeyBackup.MIN_PASSWORD + " characters.");
            } else if (twice && !p.equals(again.getText().toString())) {
                error.setText("The two passwords are different.");
            } else {
                d.dismiss();
                cb.onUser(n, p);
            }
        });
        (export ? password : name).requestFocus();
    }

    private EditText field(LinearLayout box, String hint, int variation) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | variation);
        box.addView(e);
        return e;
    }

    // ------------------------------------------------------------------ export

    private interface Sealed {
        void onSealed(byte[] backup);
    }

    private void export(Sealed next) {
        askUser(true, (name, password) -> {
            MeshKeys copy = store.keys().copy();
            for (MeshNode n : copy.nodes) {
                Device d = repo.getByTuyaId(copy.idOf(n));
                if (d == null) continue;
                Room room = repo.getRoom(d.roomId);
                n.name = d.name;
                n.type = d.type.name();
                n.room = room == null ? "" : room.name;
            }
            boolean local = session.isLocal();
            work(() -> {
                String problem = local ? new LocalAccounts(this).check(name, password) : null;
                byte[] sealed = problem == null ? KeyBackup.seal(copy, name, password) : null;
                return () -> {
                    if (problem != null) tell("Not exported", problem);
                    else next.onSealed(sealed);
                };
            });
        });
    }

    private void write(Uri uri, byte[] data) {
        work(() -> {
            boolean ok = false;
            try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                out.write(data);
                ok = true;
            } catch (IOException | RuntimeException e) {
                Log.w("MeshKeys", "Could not write the backup", e);
            }
            boolean good = ok && Arrays.equals(data, readAll(uri)); // a backup that cannot be read is worse than none
            return () -> tell(good ? "Backup saved" : "Backup not saved", good
                    ? "Keep the file outside this phone, for example on an SD card or USB stick. It opens only with your user name and password."
                    : "The file could not be written. Choose another place.");
        });
    }

    // ------------------------------------------------------------------ import

    /** Null when it cannot be read. */
    private byte[] readAll(Uri uri) {
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) > 0 && out.size() <= MAX_FILE; ) out.write(buffer, 0, n);
            return out.toByteArray();
        } catch (IOException | RuntimeException e) {
            Log.w("MeshKeys", "Could not read the file", e);
            return null;
        }
    }

    private void read(Uri uri) {
        work(() -> {
            byte[] data = readAll(uri);
            return () -> importBackup(data);
        });
    }

    private void readPictures(List<Uri> uris) {
        work(() -> {
            KeyBackup.Collector codes = new KeyBackup.Collector();
            int bad = 0;
            for (Uri u : uris) {
                String code = null;
                try {
                    Bitmap b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), u), (decoder, info, source) -> {
                        decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                        int large = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
                        decoder.setTargetSampleSize(Math.max(1, (large + MAX_PICTURE - 1) / MAX_PICTURE));
                    });
                    code = QrCodes.read(b);
                } catch (IOException | RuntimeException e) {
                    Log.w("MeshKeys", "Could not read the picture", e);
                }
                if (!codes.add(code)) bad++;
            }
            int unreadable = bad;
            return () -> {
                if (codes.result() != null) importBackup(codes.result());
                else if (codes.count() == 0) tell("Nothing found", "There is no QR code with mesh keys in " + (uris.size() == 1 ? "this picture." : "these pictures."));
                else tell("Codes are missing", "Found " + codes.found() + " of " + codes.count() + " codes"
                            + (unreadable > 0 ? "; " + unreadable + " of the pictures could not be read" : "") + ". Select the pictures of all codes together.");
            };
        });
    }

    private void importBackup(byte[] data) {
        if (data == null || !KeyBackup.isBackup(data)) {
            tell("Not a key backup", "This file or QR code does not contain mesh keys of this app.");
            return;
        }
        askUser(false, (name, password) -> work(() -> {
            MeshKeys keys;
            try {
                keys = KeyBackup.open(data, name, password);
            } catch (KeyBackup.BackupException e) {
                return () -> new AlertDialog.Builder(this).setTitle("Not imported").setMessage(e.getMessage())
                        .setPositiveButton("Try again", (d, w) -> importBackup(data)).setNegativeButton("Cancel", null).show();
            }
            return () -> confirmImport(keys);
        }));
    }

    private void confirmImport(MeshKeys backup) {
        MeshKeys now = store.keys();
        if (now == null || now.isSameNetwork(backup) || now.nodes.isEmpty()) {
            use(backup);
            return;
        }
        int n = now.nodes.size();
        Dialogs.confirm(this, "Replace your keys?", "This backup has other keys. Your " + n + (n == 1 ? " device that is" : " devices that are")
                + " paired with the present keys can then no longer be controlled. Make a backup of the present keys first.", "Replace", () -> use(backup));
    }

    private void use(MeshKeys backup) {
        if (store.keys() != null && store.keys().isSameNetwork(backup)) store.keys().merge(backup);
        else store.set(backup);
        MeshKeys keys = store.keys();
        for (Device d : repo.getAllDevices()) {
            if (MeshKeys.isOwnId(d.tuyaId) && keys.byId(d.tuyaId) == null) repo.removeDevice(d.id); // of the replaced keys
        }
        int added = 0;
        for (MeshNode n : keys.nodes) {
            if (repo.getByTuyaId(keys.idOf(n)) != null) continue;
            repo.importDevice(MeshController.describe(keys, n), n.room);
            added++;
        }
        show();
        tell("Keys imported", added == 0 ? "All devices of the backup are already in your home."
                : added + (added == 1 ? " device was" : " devices were") + " added to your home.");
        if (!session.isDemo() && !keys.nodes.isEmpty()
                && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            location.launch(Manifest.permission.ACCESS_FINE_LOCATION); // Android needs it to find Bluetooth devices
        } else {
            restart();
        }
    }

    private void restart() {
        MeshController own = Controllers.own(this);
        if (own != null) own.restart();
    }

    // ------------------------------------------------------------------ helpers

    private interface Work {
        /** Runs in the background. @return what to do on the main thread afterwards */
        Runnable run();
    }

    private void work(Work w) {
        if (busy != null) return;
        busy = new AlertDialog.Builder(this).setMessage("Please wait…").setCancelable(false).show();
        new Thread(() -> {
            Runnable after = w.run();
            runOnUiThread(() -> {
                if (busy != null && !isDestroyed()) busy.dismiss();
                busy = null;
                if (!isDestroyed()) after.run();
            });
        }).start();
    }

    private void pick(Runnable launch) {
        try {
            launch.run();
        } catch (ActivityNotFoundException e) {
            tell("Not possible", "This phone has no app to choose files.");
        }
    }

    private void tell(String title, String message) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(message).setPositiveButton("OK", null).show();
    }
}
