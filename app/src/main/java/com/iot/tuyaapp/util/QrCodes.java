package com.iot.tuyaapp.util;

import android.graphics.Bitmap;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.EncodeHintType;
import com.google.zxing.LuminanceSource;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.ReaderException;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/** Draws and reads QR codes. */
public final class QrCodes {

    /** @param size width and height of the picture in pixels */
    public static Bitmap draw(String text, int size) {
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.L); // on a screen nothing gets dirty: larger points instead
        hints.put(EncodeHintType.MARGIN, 4);
        BitMatrix m;
        try {
            m = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints);
        } catch (WriterException e) {
            throw new IllegalArgumentException(e); // too long
        }
        int[] pixels = new int[m.getWidth() * m.getHeight()];
        for (int i = 0; i < pixels.length; i++) pixels[i] = m.get(i % m.getWidth(), i / m.getWidth()) ? 0xFF000000 : 0xFFFFFFFF;
        return Bitmap.createBitmap(pixels, m.getWidth(), m.getHeight(), Bitmap.Config.RGB_565);
    }

    /** @param nv21 a camera picture. @return the text, or null */
    public static String read(byte[] nv21, int width, int height) {
        return read(new PlanarYUVLuminanceSource(nv21, width, height, 0, 0, width, height, false));
    }

    public static String read(Bitmap b) {
        int[] pixels = new int[b.getWidth() * b.getHeight()];
        b.getPixels(pixels, 0, b.getWidth(), 0, 0, b.getWidth(), b.getHeight());
        return read(new RGBLuminanceSource(b.getWidth(), b.getHeight(), pixels));
    }

    private static String read(LuminanceSource s) {
        try {
            return new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(s)),
                    Collections.singletonMap(DecodeHintType.TRY_HARDER, true)).getText();
        } catch (ReaderException e) {
            return null; // no QR code in this picture
        }
    }

    private QrCodes() {
    }
}
