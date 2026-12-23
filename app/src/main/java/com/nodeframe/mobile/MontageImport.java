package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** Metadata probes run off the main thread. No frame decoding, copying or export is needed. */
final class MontageImport {
    static final int FPS = 30;
    private MontageImport() {}

    static MontageProject read(MainActivity ui, List<Uri> files) throws IOException {
        List<MontageProject.Item> shots = new ArrayList<>();
        for (Uri uri : files) {
            if (Thread.currentThread().isInterrupted()) throw new IOException();
            String label = ui.displayName(uri);
            try {
                if (ui.isSupportedMedia(GraphDocument.Type.IMAGE, uri, label)) {
                    shots.add(image(ui, uri, label));
                } else if (ui.isSupportedMedia(GraphDocument.Type.VIDEO, uri, label)) {
                    shots.add(video(ui, uri, label));
                } else throw new IOException("Unsupported media");
            } catch (IOException | RuntimeException error) {
                throw new IOException(tr("Can't open ", "Не удалось открыть ") + label
                        + tr(". Use MP4, MOV, MKV, AVI, MXF, PNG or JPEG.", ". Выбери MP4, MOV, MKV, AVI, MXF, PNG или JPEG."), error);
            }
        }
        return new MontageProject(shots, FPS);
    }

    private static MontageProject.Item image(MainActivity ui, Uri uri, String name) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (InputStream input = ui.getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(input, null, options);
        }
        if (options.outWidth <= 0 || options.outHeight <= 0) throw new IOException("No image dimensions");
        int orientation = VideoPreview.photoOrientation(ui, uri);
        boolean swap = orientation >= 5 && orientation <= 8;
        return new MontageProject.Item(uri.toString(), name, false, 3 * FPS,
                swap ? options.outHeight : options.outWidth, swap ? options.outWidth : options.outHeight);
    }

    private static MontageProject.Item video(MainActivity ui, Uri uri, String name) throws IOException {
        MediaMetadataRetriever info = new MediaMetadataRetriever();
        try {
            info.setDataSource(ui, uri);
            long ms = Long.parseLong(info.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
            int width = Integer.parseInt(info.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
            int height = Integer.parseInt(info.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
            String rotation = info.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
            boolean swap = "90".equals(rotation) || "270".equals(rotation);
            if (ms < 1 || ms > Integer.MAX_VALUE || width < 1 || height < 1) throw new IOException("Invalid video");
            return new MontageProject.Item(uri.toString(), name, true, (int) ((ms * FPS + 999) / 1000),
                    swap ? height : width, swap ? width : height);
        } catch (RuntimeException | IOException error) {
            if (EngineOptions.current.decoder != EngineOptions.SYSTEM) {
                try (SoftwareVideo clip = SoftwareVideo.open(ui, uri)) {
                    if (clip != null && clip.duration > 0)
                        return new MontageProject.Item(uri.toString(), name, true,
                                (int)((clip.duration * (long)FPS + 999) / 1000), clip.width, clip.height);
                }
            }
            throw error;
        } finally { info.release(); }
    }
}
