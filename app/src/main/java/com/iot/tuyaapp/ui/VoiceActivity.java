package com.iot.tuyaapp.ui;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.icu.text.Transliterator;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipDrawable;
import com.google.android.material.chip.ChipGroup;
import com.iot.tuyaapp.R;
import com.iot.tuyaapp.control.Controllers;
import com.iot.tuyaapp.data.AppSettings;
import com.iot.tuyaapp.data.HomeRepository;
import com.iot.tuyaapp.voice.VoiceCommand;
import com.iot.tuyaapp.voice.VoiceLanguage;
import com.iot.tuyaapp.voice.VoiceListener;
import com.iot.tuyaapp.voice.VoiceParser;
import com.iot.tuyaapp.voice.VoiceRunner;

/** Listens to one command at a time and carries it out; asks first when it is not sure. Works without internet. */
public class VoiceActivity extends BaseActivity implements VoiceListener.Callback {
    private static final String EXTRA_ROOM = "room_id";

    private enum State {IDLE, LISTENING, THINKING}

    private HomeRepository repo;
    private AppSettings settings;
    private VoiceListener listener;
    private VoiceParser parser;
    private VoiceLanguage language;
    private State state = State.IDLE;
    /** The microphone is running. */
    private boolean started;
    private ActivityResultLauncher<String> permission;

    private ImageView button;
    private View level, result, doIt;
    private TextView status, heard, answer;

    /** @param roomId the room on the screen: "the light" then means the one in this room; or null */
    public static Intent intent(Context c, String roomId) {
        return new Intent(c, VoiceActivity.class).putExtra(EXTRA_ROOM, roomId);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        repo = HomeRepository.get(this);
        if (!repo.isOpen()) {
            finish();
            return;
        }
        setContentView(R.layout.activity_voice);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        ((MaterialToolbar) findViewById(R.id.toolbar)).setNavigationOnClickListener(v -> finish());
        button = findViewById(R.id.voiceButton);
        level = findViewById(R.id.voiceLevel);
        status = findViewById(R.id.voiceStatus);
        result = findViewById(R.id.voiceResult);
        heard = findViewById(R.id.voiceHeard);
        answer = findViewById(R.id.voiceAnswer);
        doIt = findViewById(R.id.voiceDoIt);

        listener = new VoiceListener(this);
        Transliterator pinyin = Transliterator.getInstance("Han-Latin");
        parser = new VoiceParser(pinyin::transliterate);
        settings = new AppSettings(this);
        language = VoiceLanguage.of(settings.voiceLanguage());
        showLanguages();
        button.setOnClickListener(v -> {
            if (state == State.IDLE) listen();
            else if (state == State.LISTENING) listener.stop();
        });
        permission = registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
            if (granted) listen();
            else show(State.IDLE, "The app may not use the microphone. Allow it in Android's settings.");
        });
        show(State.IDLE, "Tap the microphone and speak.");
        if (savedInstanceState == null) listen();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (repo.isOpen()) Controllers.get(this).startUpdates();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (repo.isOpen()) Controllers.get(this).stopUpdates();
        if (listener == null || state == State.IDLE) return;
        listener.cancel();
        show(State.IDLE, "Tap the microphone and speak.");
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (listener != null) listener.close();
    }

    private void showLanguages() {
        ChipGroup group = findViewById(R.id.voiceLanguages);
        for (VoiceLanguage l : VoiceLanguage.values()) {
            Chip chip = new Chip(this);
            chip.setChipDrawable(ChipDrawable.createFromAttributes(this, null, 0, R.style.Widget_MaterialComponents_Chip_Choice));
            chip.setId(View.generateViewId());
            chip.setText(l.label);
            chip.setCheckable(true);
            chip.setChecked(l == language);
            chip.setOnClickListener(v -> {
                language = l;
                settings.setVoiceLanguage(l.code);
                showExamples();
                listen();
            });
            group.addView(chip);
        }
        showExamples();
    }

    private void showExamples() {
        ((TextView) findViewById(R.id.voiceExamples)).setText(String.join("\n", language.examples));
    }

    // ------------------------------------------------------------------ listening

    private void listen() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            permission.launch(Manifest.permission.RECORD_AUDIO);
            return;
        }
        Ui.show(result, false);
        show(State.LISTENING, "One moment…");
        started = false;
        listener.start(language, this);
    }

    private void show(State s, String text) {
        state = s;
        status.setText(text);
        button.setAlpha(s == State.THINKING ? 0.5f : 1);
        button.setContentDescription(s == State.LISTENING ? "Finish speaking" : "Speak");
        if (s != State.LISTENING) onLevel(0);
    }

    @Override
    public void onLevel(float loudness) {
        if (state == State.LISTENING && !started) {
            started = true;
            status.setText("Listening… " + language.label);
        }
        float scale = 1 + 0.75f * loudness;
        level.animate().scaleX(scale).scaleY(scale).setDuration(100).start();
    }

    @Override
    public void onThinking() {
        show(State.THINKING, "Understanding…");
    }

    @Override
    public void onError(String message) {
        show(State.IDLE, message);
    }

    @Override
    public void onText(String text) {
        show(State.IDLE, "Tap the microphone for the next command.");
        if (!repo.isOpen()) return;
        if (text.isEmpty()) {
            status.setText("Nothing was heard. Tap the microphone and speak.");
            return;
        }
        VoiceCommand c = parser.parse(text, language, repo.getRooms(), repo.getAllDevices(), getIntent().getStringExtra(EXTRA_ROOM));
        Ui.show(result, true);
        heard.setText("“" + text + "”");
        Ui.show(doIt, c.problem == null && c.ask);
        if (c.problem != null) {
            answer.setText(c.problem);
        } else if (c.ask) {
            answer.setText("Did you mean this?\n" + c.summary);
            doIt.setOnClickListener(v -> run(c));
        } else {
            run(c);
        }
    }

    private void run(VoiceCommand c) {
        Ui.show(doIt, false);
        answer.setText(c.summary + "\n…");
        VoiceRunner.run(this, c, problems -> {
            if (state != State.IDLE) return; // already listening to the next command
            answer.setText(c.summary + (problems.isEmpty() ? "\n✓ Sent" : "\n\n" + String.join("\n", problems)));
        });
    }
}
