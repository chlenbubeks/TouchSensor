package android.content;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract.Document;
import java.util.*;

public class ContentResolver {
    public final Map<Uri, Integer> grants = new HashMap<>();
    public boolean writable = true, persistable = true;
    public int closed;
    public List<UriPermission> getPersistedUriPermissions() {
        return grants.entrySet().stream().map(g -> new UriPermission(g.getKey(), g.getValue())).toList();
    }
    public void takePersistableUriPermission(Uri uri, int flags) {
        if (persistable) grants.merge(uri, flags, (a, b) -> a | b);
    }
    public void releasePersistableUriPermission(Uri uri, int flags) {
        int kept = grants.getOrDefault(uri, 0) & ~flags;
        if (kept == 0) grants.remove(uri);
        else grants.put(uri, kept);
    }
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
        if (!uri.toString().contains("/document/")) throw new AssertionError("Missing document path");
        return new Cursor() {
            public boolean moveToFirst() { return true; }
            public int getColumnIndex(String column) { return Arrays.asList(projection).indexOf(column); }
            public boolean isNull(int index) { return false; }
            public int getInt(int index) { return writable ? Document.FLAG_DIR_SUPPORTS_CREATE : 0; }
            public String getString(int index) { return "My exports"; }
            public void close() { closed++; }
        };
    }
}
