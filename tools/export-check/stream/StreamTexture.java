package com.nodeframe.mobile;

import static android.media.MediaMetadataRetriever.*;

import android.graphics.Bitmap;

import java.io.IOException;
import java.util.function.BooleanSupplier;

/** Only the GL boundary is substituted. The app still drives its real codec input/output loop. */
final class StreamTexture {
    static boolean reject;
    static long readbackBytes;

    android.view.Surface start(int w, int h, int r) {
        return null;
    }

    Bitmap read(long pts, int width, int height, BooleanSupplier cancelled) throws IOException {
        if (reject) throw new IOException("simulated texture timeout");
        readbackBytes+=4L*width*height;
        Bitmap b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        b.setHasAlpha(false);
        b.eraseColor(0xff000000 | (int) ((pts * fps + 999999L) / 1000000L) * 0x10101);
        return b;
    }

    Bitmap draw(long pts, int width, int height, boolean latch) throws IOException {
        if(latch) throw new AssertionError("Unexpected second latch");
        return read(pts,width,height,()->false);
    }

    void close() {}
}
