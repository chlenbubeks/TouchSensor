package com.nodeframe.mobile;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Only the directory granted by the system picker. No storage paths or broad permissions. */
final class ExportFolder {
    static final int ACCESS = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
    private static final String TREE = "mp4_tree", NAME = "mp4_folder_name", OWNED = "mp4_folder_owned";
    private final SharedPreferences prefs;
    private final ContentResolver resolver;

    ExportFolder(Context context) {
        Context app = context.getApplicationContext();
        prefs = app.getSharedPreferences("export_destination", Context.MODE_PRIVATE);
        resolver = app.getContentResolver();
    }

    Uri tree() {
        String uri = prefs.getString(TREE, null);
        return uri == null ? null : Uri.parse(uri);
    }

    String name() { return prefs.getString(NAME, ""); }

    private int persisted(Uri uri) {
        for (UriPermission grant : resolver.getPersistedUriPermissions()) {
            if (uri.equals(grant.getUri())) {
                return (grant.isReadPermission() ? Intent.FLAG_GRANT_READ_URI_PERMISSION : 0)
                        | (grant.isWritePermission() ? Intent.FLAG_GRANT_WRITE_URI_PERMISSION : 0);
            }
        }
        return 0;
    }

    private static Uri directory(Uri tree) {
        return DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
    }

    /** Run away from the UI thread. A failed or cancelled selection preserves the old grant. */
    synchronized void remember(Uri selected, int flags) throws IOException {
        if (selected == null || !ContentResolver.SCHEME_CONTENT.equals(selected.getScheme())
                || !DocumentsContract.isTreeUri(selected) || (flags & ACCESS) != ACCESS) {
            throw new IOException("A writable directory is required");
        }
        Uri old = tree();
        int owned = prefs.getInt(OWNED, 0);
        int before = persisted(selected);
        int acquired = ACCESS & ~before;
        resolver.takePersistableUriPermission(selected, ACCESS);
        try {
            if ((persisted(selected) & ACCESS) != ACCESS) throw new IOException("Directory permission did not persist");
            String[] projection = {Document.COLUMN_DISPLAY_NAME, Document.COLUMN_FLAGS};
            String label;
            try (Cursor cursor = resolver.query(directory(selected), projection, null, null, null)) {
                if (cursor == null || !cursor.moveToFirst()) throw new IOException("Folder not found");
                int f = cursor.getColumnIndex(Document.COLUMN_FLAGS);
                if (f >= 0 && !cursor.isNull(f) && (cursor.getInt(f) & Document.FLAG_DIR_SUPPORTS_CREATE) == 0) {
                    throw new IOException("Read-only directory");
                }
                int name = cursor.getColumnIndex(Document.COLUMN_DISPLAY_NAME);
                label = name < 0 ? null : cursor.getString(name);
            }
            if (label == null || label.trim().isEmpty()) label = DocumentsContract.getTreeDocumentId(selected);
            prefs.edit().putString(TREE, selected.toString()).putString(NAME, label)
                    .putInt(OWNED, acquired | (selected.equals(old) ? owned : 0)).apply();
        } catch (RuntimeException | IOException error) {
            release(selected, acquired);
            throw error;
        }
        if (!selected.equals(old)) release(old, owned);
    }

    private void release(Uri uri, int flags) {
        if (uri == null || flags == 0) return;
        try { resolver.releasePersistableUriPermission(uri, flags); }
        catch (RuntimeException ignored) { /* The provider may already have revoked access. */ }
    }

    synchronized void clear(Uri expected) {
        if (expected == null || !expected.equals(tree())) return;
        int owned = prefs.getInt(OWNED, 0);
        prefs.edit().remove(TREE).remove(NAME).remove(OWNED).apply();
        release(expected, owned);
    }

    /** ACTION_CREATE_DOCUMENT handles one-off saves. Never open an existing file for auto-save. */
    synchronized Uri create(Uri selected, String filename) throws IOException {
        return create(selected,filename,"video/mp4");
    }
    synchronized Uri create(Uri selected,String filename,String mime) throws IOException {
        if (selected == null || !selected.equals(tree())) throw new IOException("Directory changed");
        if ((persisted(selected) & ACCESS) != ACCESS) {
            clear(selected);
            throw new IOException("Permission expired");
        }
        Uri parent = directory(selected);
        Uri child = DocumentsContract.createDocument(resolver, parent, mime, filename);
        if (child == null || parent.equals(child) || selected.equals(child)
                || !ContentResolver.SCHEME_CONTENT.equals(child.getScheme())
                || !selected.getAuthority().equals(child.getAuthority())) throw new IOException("Cannot create MP4");
        return child;
    }

    static String filename(String node, boolean recording, long now) {
        String title = node == null ? "" : node.replaceAll("[^\\p{L}\\p{N} _-]+", "_").trim();
        if (title.isEmpty() || title.matches("[_ -]+")) title = "TouchSensor";
        if (title.codePointCount(0, title.length()) > 44) title = title.substring(0, title.offsetByCodePoints(0, 44));
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(new Date(now));
        return title + (recording ? "-rec-" : "-") + stamp + ".mp4";
    }
}
