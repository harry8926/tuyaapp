package com.iot.tuyaapp.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.Spinner;

import androidx.recyclerview.widget.RecyclerView;

import com.iot.tuyaapp.R;

import java.util.List;

/** Small helpers shared by the screens. */
final class Ui {
    /** What a tap on a tile does: NORMAL opens it, EDIT selects it (to delete); in LAYOUT tiles can only be moved. */
    enum Mode {NORMAL, EDIT, LAYOUT}

    interface OnPick {
        void pick(int index);
    }

    /** A colour of the current theme, e.g. R.attr.colorPrimary. */
    static int color(Context c, int attr) {
        TypedValue v = new TypedValue();
        c.getTheme().resolveAttribute(attr, v, true);
        return v.data;
    }

    /** Fills a list box; {@code onPick} is only called when the user chooses another entry. */
    static void fill(Spinner s, List<String> items, int selected, OnPick onPick) {
        ArrayAdapter<String> a = new ArrayAdapter<>(s.getContext(), android.R.layout.simple_spinner_item, items);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setOnItemSelectedListener(null);
        s.setAdapter(a);
        s.setSelection(selected, false);
        int[] last = {selected};
        s.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (position == last[0]) return;
                last[0] = position;
                if (onPick != null) onPick.pick(position);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
    }

    /**
     * For ItemTouchHelper.Callback.chooseDropTarget: a dragged tile takes the slot it is nearest to. The default
     * only reacts when the tile is pulled past the other one, so dropping it exactly on a tile did nothing.
     */
    static RecyclerView.ViewHolder nearestSlot(RecyclerView.ViewHolder dragged, List<RecyclerView.ViewHolder> targets, int x, int y) {
        RecyclerView.ViewHolder best = null;
        double distance = Math.hypot(x - dragged.itemView.getLeft(), y - dragged.itemView.getTop());
        for (RecyclerView.ViewHolder t : targets) {
            double d = Math.hypot(x - t.itemView.getLeft(), y - t.itemView.getTop());
            if (d < distance) {
                distance = d;
                best = t;
            }
        }
        return best;
    }

    /** The round mark of a tile: a tick or an empty ring in EDIT, in LAYOUT a handle that drags without holding. */
    @SuppressLint("ClickableViewAccessibility")
    static void showMark(ImageView mark, Mode mode, boolean selected, Runnable startDrag) {
        show(mark, mode != Mode.NORMAL);
        boolean layout = mode == Mode.LAYOUT;
        mark.setBackgroundResource(layout || selected ? R.drawable.bg_circle_accent : R.drawable.bg_circle_ring);
        mark.setImageResource(layout ? R.drawable.ic_drag : selected ? R.drawable.ic_check : 0);
        mark.setImageTintList(ColorStateList.valueOf(Color.WHITE)); // on an accent circle in every theme
        mark.setOnTouchListener(!layout ? null : (v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) startDrag.run();
            return false;
        });
    }

    static void show(View v, boolean visible) {
        v.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    private Ui() {
    }
}
