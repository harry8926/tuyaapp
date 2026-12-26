package com.iot.tuyaapp.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.TextView;

import com.google.android.material.appbar.MaterialToolbar;
import com.iot.tuyaapp.R;
import com.iot.tuyaapp.util.QrCodes;

import java.util.ArrayList;
import java.util.List;

/** Shows the QR codes of a shared home, one at a time. */
public class QrShowActivity extends BaseActivity {
    private static final String EXTRA_CODES = "codes", EXTRA_KEYS = "keys", STATE_INDEX = "index";

    static Intent intent(Context c, List<String> codes, boolean keys) {
        return new Intent(c, QrShowActivity.class).putStringArrayListExtra(EXTRA_CODES, new ArrayList<>(codes)).putExtra(EXTRA_KEYS, keys);
    }

    private List<String> codes;
    private int index;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_qr_show);
        ((MaterialToolbar) findViewById(R.id.toolbar)).setNavigationOnClickListener(v -> finish());
        boolean keys = getIntent().getBooleanExtra(EXTRA_KEYS, false);
        ((MaterialToolbar) findViewById(R.id.toolbar)).setTitle(keys ? "QR code: mesh keys" : "QR code: room info");
        codes = getIntent().getStringArrayListExtra(EXTRA_CODES);
        if (savedInstanceState != null) index = savedInstanceState.getInt(STATE_INDEX);
        // Bright, and it stays on while the other phone reads.
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowManager.LayoutParams p = getWindow().getAttributes();
        p.screenBrightness = 1;
        getWindow().setAttributes(p);

        Ui.show(findViewById(R.id.qrButtons), codes.size() > 1);
        Ui.show(findViewById(R.id.qrCount), codes.size() > 1);
        ((TextView) findViewById(R.id.qrHint)).setText("On the other phone, sign in, then open the menu > " + (keys ? "Mesh keys" : "Room info") + " > Scan QR code"
                + (codes.size() > 1 ? " and scan all " + codes.size() + " codes, in any order" : "") + ".\n\n"
                + "It asks for your user name and password."
                + (keys ? " Whoever knows both and has this code can control your devices." : ""));
        findViewById(R.id.qrPrevious).setOnClickListener(v -> show(index - 1));
        findViewById(R.id.qrNext).setOnClickListener(v -> show(index + 1));
        show(index);
    }

    private void show(int i) {
        index = i;
        ((ImageView) findViewById(R.id.qrImage)).setImageBitmap(QrCodes.draw(codes.get(i), 1000));
        ((TextView) findViewById(R.id.qrCount)).setText("Code " + (i + 1) + " of " + codes.size());
        findViewById(R.id.qrPrevious).setEnabled(i > 0);
        findViewById(R.id.qrNext).setEnabled(i < codes.size() - 1);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(STATE_INDEX, index);
    }
}
