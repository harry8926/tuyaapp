package com.iot.tuyaapp.voice;

import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.k2fsa.sherpa.onnx.OfflineModelConfig;
import com.k2fsa.sherpa.onnx.OfflineRecognizer;
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OfflineStream;
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Records one sentence and turns it into text on the phone: nothing is stored or sent. Call it on the main thread;
 * the callbacks come there too.
 */
public final class VoiceListener {
    public interface Callback {
        /** @param level loudness, 0 to 1 */
        void onLevel(float level);

        /** The recording is over, the text follows. */
        void onThinking();

        /** @param text what was heard; "" when nobody spoke */
        void onText(String text);

        /** @param message for the user */
        void onError(String message);
    }

    private static final String TAG = "VoiceListener";
    private static final int RATE = 16000;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** Loads the model and recognizes: one at a time. The model needs a lot of memory, so there is only one. */
    private static final ExecutorService ENGINE = Executors.newSingleThreadExecutor();
    private static OfflineRecognizer recognizer;
    private static String loadedLanguage;

    private final Context app;
    private Recording current;

    public VoiceListener(Context context) {
        app = context.getApplicationContext();
    }

    private static final class Recording {
        /** stop: use what was recorded. cancel: forget it. */
        volatile boolean stop, cancel;
    }

    /** Listens until the speaker is silent. The permission RECORD_AUDIO must be granted. */
    public void start(VoiceLanguage language, Callback callback) {
        cancel();
        Recording r = new Recording();
        current = r;
        ENGINE.execute(() -> load(language)); // while the user speaks
        new Thread(() -> record(r, language, callback), "voice").start();
    }

    /** The user has finished speaking. */
    public void stop() {
        if (current != null) current.stop = true;
    }

    public void cancel() {
        if (current != null) current.cancel = true;
        current = null;
    }

    /** Gives the memory of the model back. */
    public void close() {
        cancel();
        ENGINE.execute(() -> {
            if (recognizer != null) recognizer.release();
            recognizer = null;
        });
    }

    private static void post(Recording r, Runnable run) {
        MAIN.post(() -> {
            if (!r.cancel) run.run();
        });
    }

    private void record(Recording r, VoiceLanguage language, Callback callback) {
        float[] all = new float[RATE * 11];
        int n = 0;
        SpeechEnd end = new SpeechEnd();
        AudioRecord mic = null;
        try {
            int size = Math.max(4 * RATE, AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT));
            mic = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_FLOAT, size);
            mic.startRecording();
            if (mic.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) throw new IllegalStateException("not recording");
            float[] block = new float[SpeechEnd.BLOCK];
            boolean over = false;
            while (!over && !r.stop && !r.cancel) {
                int got = mic.read(block, 0, block.length, AudioRecord.READ_BLOCKING);
                if (got <= 0) throw new IllegalStateException("read: " + got);
                System.arraycopy(block, 0, all, n, got);
                n += got;
                over = end.add(block, got) || n + block.length > all.length;
                float level = end.level;
                post(r, () -> callback.onLevel(level));
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "microphone", e);
            post(r, () -> callback.onError("The microphone cannot be used now. Is another app recording?"));
            return;
        } finally {
            if (mic != null) mic.release();
        }
        if (r.cancel) return;
        if (!end.heardSpeech()) {
            post(r, () -> callback.onText(""));
            return;
        }
        post(r, callback::onThinking);
        float[] samples = Arrays.copyOf(all, n);
        ENGINE.execute(() -> {
            if (r.cancel) return;
            String text = recognize(samples, language);
            post(r, () -> {
                if (text == null) callback.onError("Speech recognition does not work on this phone. It may need more free memory.");
                else callback.onText(text);
            });
        });
    }

    // ------------------------------------------------------------------ recognizer, only on the ENGINE thread

    private boolean load(VoiceLanguage language) {
        try {
            if (recognizer != null && language.code.equals(loadedLanguage)) return true;
            OfflineWhisperModelConfig whisper = OfflineWhisperModelConfig.builder().setEncoder("voice/encoder.int8.onnx")
                    .setDecoder("voice/decoder.int8.onnx").setLanguage(language.code).setTask("transcribe").build();
            OfflineModelConfig model = OfflineModelConfig.builder().setWhisper(whisper).setTokens("voice/tokens.txt")
                    .setNumThreads(Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors() / 2))).build();
            OfflineRecognizerConfig config = OfflineRecognizerConfig.builder().setOfflineModelConfig(model).build();
            if (recognizer == null) recognizer = new OfflineRecognizer(app.getAssets(), config);
            else recognizer.setConfig(config); // only another language, the model stays
            loadedLanguage = language.code;
            return true;
        } catch (RuntimeException | LinkageError e) {
            Log.e(TAG, "load", e);
            return false;
        }
    }

    /** @param samples 16 kHz, -1 to 1 */
    private String recognize(float[] samples, VoiceLanguage language) {
        if (!load(language)) return null;
        OfflineStream stream = recognizer.createStream();
        try {
            stream.acceptWaveform(samples, RATE);
            recognizer.decode(stream);
            return fromHex(recognizer.getResult(stream).getText());
        } catch (RuntimeException e) {
            Log.e(TAG, "recognize", e);
            return null;
        } finally {
            stream.release();
        }
    }

    /**
     * assets/voice/tokens.txt has every piece of text in hexadecimal. With the normal table the engine drops each piece
     * that is only a part of a character, and with it many Chinese, Japanese and Korean characters.
     */
    static String fromHex(String hex) {
        String s = hex.replaceAll("[^0-9a-f]", "");
        byte[] bytes = new byte[s.length() / 2];
        for (int i = 0; i < bytes.length; i++) bytes[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
        return new String(bytes, StandardCharsets.UTF_8).replace("\uFFFD", "").trim();
    }
}
