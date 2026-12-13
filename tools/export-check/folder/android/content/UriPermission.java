package android.content;
import android.net.Uri;

public record UriPermission(Uri uri, int flags) {
    public Uri getUri() { return uri; }
    public boolean isReadPermission() { return (flags & 1) != 0; }
    public boolean isWritePermission() { return (flags & 2) != 0; }
}
