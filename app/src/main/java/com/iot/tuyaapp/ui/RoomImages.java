package com.iot.tuyaapp.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.util.LruCache;

import com.iot.tuyaapp.data.HomeRepository;
import com.iot.tuyaapp.model.Room;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/** Pictures as room backgrounds. The app keeps its own smaller copy, so the original may be moved or deleted. */
final class RoomImages {
    /** Longest side of the copy: enough for the width of a phone screen. */
    private static final int MAX_SIZE = 1280;
    /** Darkens the picture so that the white text stays readable. */
    private static final int SHADE = Color.argb(115, 0, 0, 0);

    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(32 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap b) {
            return b.getByteCount();
        }
    };

    /** Background of a room tile: the picture, or the colour when there is none. */
    static Drawable tile(Context c, Room room, float cornerPx) {
        Bitmap b = bitmap(c, room);
        return b == null ? RoomColors.tile(room.colorIndex, cornerPx) : new Cover(b, cornerPx);
    }

    /** Background of the top of a room page. */
    static Drawable header(Context c, Room room) {
        Bitmap b = bitmap(c, room);
        return b == null ? RoomColors.gradient(room.colorIndex, 0) : new Cover(b, 0);
    }

    private static Bitmap bitmap(Context c, Room room) {
        if (room.image.isEmpty()) return null;
        Bitmap b = CACHE.get(room.image);
        if (b == null) {
            b = BitmapFactory.decodeFile(new File(HomeRepository.get(c).roomImageDir(), room.image).getPath());
            if (b != null) CACHE.put(room.image, b);
        }
        return b;
    }

    /** Copies a picture, turned upright and made smaller. Takes a moment: not for the main thread. Returns the file name. */
    static String copy(Context c, Uri source, String roomId) throws IOException {
        Bitmap b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.getContentResolver(), source), (decoder, info, s) -> {
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            int w = info.getSize().getWidth(), h = info.getSize().getHeight();
            float scale = Math.min(1f, (float) MAX_SIZE / Math.max(w, h));
            decoder.setTargetSize(Math.max(1, Math.round(w * scale)), Math.max(1, Math.round(h * scale)));
        });
        File dir = HomeRepository.get(c).roomImageDir();
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create " + dir);
        File file = new File(dir, roomId + "-" + System.currentTimeMillis() + ".jpg");
        boolean ok = false;
        try (FileOutputStream out = new FileOutputStream(file)) {
            ok = b.compress(Bitmap.CompressFormat.JPEG, 85, out);
        } finally {
            if (!ok) file.delete();
        }
        if (!ok) throw new IOException("Cannot write " + file);
        return file.getName();
    }

    /** Fills its area with the middle of the picture, with round corners. */
    private static final class Cover extends Drawable {
        private final Bitmap bitmap;
        private final float corner;
        private final Paint picture = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF area = new RectF();

        Cover(Bitmap bitmap, float corner) {
            this.bitmap = bitmap;
            this.corner = corner;
            picture.setShader(new BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
            shade.setColor(SHADE);
        }

        @Override
        protected void onBoundsChange(Rect r) {
            area.set(r);
            float scale = Math.max(area.width() / bitmap.getWidth(), area.height() / bitmap.getHeight());
            Matrix m = new Matrix();
            m.setScale(scale, scale);
            m.postTranslate(area.centerX() - bitmap.getWidth() * scale / 2, area.centerY() - bitmap.getHeight() * scale / 2);
            picture.getShader().setLocalMatrix(m);
        }

        @Override
        public void draw(Canvas canvas) {
            canvas.drawRoundRect(area, corner, corner, picture);
            canvas.drawRoundRect(area, corner, corner, shade);
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(ColorFilter filter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    private RoomImages() {
    }
}
