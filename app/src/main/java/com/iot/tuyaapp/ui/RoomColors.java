package com.iot.tuyaapp.ui;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;

/** Background gradients for room pages. */
public final class RoomColors {
    public static final String[] NAMES = {"Orange", "Green", "Blue", "Purple", "Red", "Teal"};

    private static final int[][] GRADIENTS = {
            {Color.parseColor("#F08A24"), Color.parseColor("#F7C35C")},
            {Color.parseColor("#2E9E44"), Color.parseColor("#6CC46F")},
            {Color.parseColor("#1E7FE0"), Color.parseColor("#6DB8F7")},
            {Color.parseColor("#6A45B8"), Color.parseColor("#AE97E0")},
            {Color.parseColor("#D8352F"), Color.parseColor("#F78A6A")},
            {Color.parseColor("#00897B"), Color.parseColor("#5CC2B4")},
    };

    public static int primary(int index) {
        return GRADIENTS[safe(index)][0];
    }

    public static GradientDrawable gradient(int index, float cornerPx) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, GRADIENTS[safe(index)]);
        g.setCornerRadii(new float[]{cornerPx, cornerPx, cornerPx, cornerPx, 0, 0, 0, 0});
        return g;
    }

    /** Gradient with all four corners rounded, for room tiles. */
    public static GradientDrawable tile(int index, float cornerPx) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, GRADIENTS[safe(index)]);
        g.setCornerRadius(cornerPx);
        return g;
    }

    private static int safe(int index) {
        return Math.floorMod(index, GRADIENTS.length);
    }

    private RoomColors() {
    }
}
