package com.nodeframe.mobile;

import static com.nodeframe.mobile.GalleryIndex.*;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.CancellationSignal;
import android.os.OperationCanceledException;
import android.provider.MediaStore;
import android.util.Size;

import java.util.List;

final class GallerySource {
    private GallerySource() {}

    static boolean scan(
            ContentResolver resolver, int kind, List<Item> rows, CancellationSignal cancel) {
        Uri collection =
                switch (kind) {
                    case PHOTO -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
                    case VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
                    default -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
                };
        String folder =
                Build.VERSION.SDK_INT >= 29
                        ? "relative_path"
                        : kind == AUDIO ? "_data" : "bucket_display_name";
        String available =
                Build.VERSION.SDK_INT >= 30
                        ? "is_pending=0 AND is_trashed=0"
                        : Build.VERSION.SDK_INT >= 29 ? "is_pending=0" : null;
        for (int pass = 0; pass < 2; pass++) {
            int first = rows.size();
            boolean minimal = pass == 1;
            String[] columns =
                    minimal
                            ? new String[] {"_id", "_display_name", "date_added"}
                            : kind == PHOTO
                                    ? new String[] {"_id", "_display_name", "date_added", folder}
                                    : new String[] {
                                        "_id", "_display_name", "date_added", folder, "duration"
                                    };
            try (Cursor c =
                    resolver.query(
                            collection,
                            columns,
                            available,
                            null,
                            "date_added DESC, _id DESC",
                            cancel)) {
                if (c == null) continue;
                while (c.moveToNext()) {
                    cancel.throwIfCanceled();
                    long id = c.getLong(0);
                    String dir = minimal || c.isNull(3) ? "" : c.getString(3);
                    if ("_data".equals(folder)) {
                        int end = dir.lastIndexOf('/');
                        dir = end < 0 ? "" : dir.substring(0, end);
                        dir = dir.substring(dir.lastIndexOf('/') + 1);
                    }
                    if (dir.endsWith("/")) dir = dir.substring(0, dir.length() - 1);
                    String name = c.isNull(1) ? Long.toString(id) : c.getString(1);
                    long duration = kind == PHOTO || minimal ? 0 : c.getLong(4);
                    rows.add(
                            new Item(
                                    ContentUris.withAppendedId(collection, id).toString(),
                                    name,
                                    kind,
                                    dir,
                                    c.getLong(2),
                                    duration,
                                    id));
                }
                return true;
            } catch (OperationCanceledException ex) {
                throw ex;
            } catch (RuntimeException unavailable) {
                rows.subList(first, rows.size()).clear();
                if (unavailable instanceof SecurityException) break;
            }
        }
        return false;
    }

    @SuppressWarnings("deprecation")
    static Bitmap thumbnail(
            ContentResolver resolver, Item item, int size, CancellationSignal signal)
            throws java.io.IOException {
        if (item.kind() == AUDIO) return null;
        if (Build.VERSION.SDK_INT >= 29)
            return resolver.loadThumbnail(Uri.parse(item.uri()), new Size(size, size), signal);
        return item.kind() == PHOTO
                ? MediaStore.Images.Thumbnails.getThumbnail(
                        resolver, item.id(), MediaStore.Images.Thumbnails.MICRO_KIND, null)
                : MediaStore.Video.Thumbnails.getThumbnail(
                        resolver, item.id(), MediaStore.Video.Thumbnails.MICRO_KIND, null);
    }
}
