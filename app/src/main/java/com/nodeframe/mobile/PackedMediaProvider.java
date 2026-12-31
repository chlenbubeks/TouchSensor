package com.nodeframe.mobile;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.*;
import java.util.List;

/**
 * Read-only access for this app's own decoders. Only generated UUIDs and numeric IDs reach disk.
 */
public final class PackedMediaProvider extends ContentProvider {
    @Override
    public boolean onCreate() {
        return true;
    }

    private File media(Uri uri) {
        File sample = BenchMedia.file(getContext(), uri);
        if (sample != null) return sample;
        List<String> parts = uri.getPathSegments();
        if (!PortableProject.AUTHORITY.equals(uri.getAuthority())
                || parts.size() != 3
                || !PortableProject.uuid(parts.get(0))
                || !parts.get(1).matches("[0-9]{1,4}"))
            throw new IllegalArgumentException("Invalid media identifier");
        return new File(
                new File(new File(getContext().getFilesDir(), "packs"), parts.get(0)),
                parts.get(1));
    }

    @Override
    public String getType(Uri uri) {
        media(uri);
        return PortableProject.mime(uri.getQueryParameter("mime"));
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("Read-only");
        File file = media(uri);
        if (!file.isFile()) throw new FileNotFoundException();
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(
            Uri uri, String[] projection, String selection, String[] args, String order) {
        File file = media(uri);
        String[] keys =
                projection == null
                        ? new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}
                        : projection;
        MatrixCursor cursor = new MatrixCursor(keys);
        if (file.isFile()) {
            MatrixCursor.RowBuilder values = cursor.newRow();
            for (String key : keys)
                values.add(
                        OpenableColumns.DISPLAY_NAME.equals(key)
                                ? uri.getLastPathSegment()
                                : OpenableColumns.SIZE.equals(key)
                                        ? file.length()
                                        : "mime_type".equals(key) ? getType(uri) : null);
        }
        return cursor;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int delete(Uri uri, String where, String[] args) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int update(Uri uri, ContentValues values, String where, String[] args) {
        throw new UnsupportedOperationException();
    }
}
