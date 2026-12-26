package com.iot.tuyaapp.voice;

/** Finds out from the loudness when a sentence is over. Feed it blocks of {@link #BLOCK} samples at 16 kHz. */
final class SpeechEnd {
    static final int BLOCK = 1600; // 0.1 s
    private static final int SILENCE_BLOCKS = 10, SPEECH_BLOCKS = 2, WAIT_BLOCKS = 60, MAX_BLOCKS = 100;
    private static final double MIN_LEVEL = 0.008, ABOVE_NOISE = 3;

    private double noise = -1;
    private int blocks, loud, quiet;

    /** Loudness of the last block, 0 to 1, for the display. */
    float level;

    /** @return true when the recording can stop */
    boolean add(float[] block, int n) {
        double sum = 0;
        for (int i = 0; i < n; i++) sum += block[i] * block[i];
        double rms = Math.sqrt(sum / Math.max(1, n));
        level = (float) Math.min(1, rms * 8);
        // The noise of the room: follows quiet blocks at once and louder ones slowly.
        noise = noise < 0 ? Math.min(rms, MIN_LEVEL) : rms < noise ? rms : noise + 0.02 * (rms - noise);
        blocks++;
        if (rms > Math.max(MIN_LEVEL, ABOVE_NOISE * noise)) {
            loud++;
            quiet = 0;
        } else {
            quiet++;
        }
        return blocks >= MAX_BLOCKS || (heardSpeech() ? quiet >= SILENCE_BLOCKS : blocks >= WAIT_BLOCKS);
    }

    boolean heardSpeech() {
        return loud >= SPEECH_BLOCKS;
    }
}
