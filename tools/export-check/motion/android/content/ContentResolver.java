package android.content;

import android.net.Uri;

import java.io.*;

/** Only allow the document explicitly selected by the archive test. */
public class ContentResolver {
    private final String uri;
    private final byte[] bytes;

    public ContentResolver(String uri, byte[] bytes) {
        this.uri = uri;
        this.bytes = bytes;
    }

    public InputStream openInputStream(Uri picked) throws FileNotFoundException {
        if (!picked.toString().equals(uri)) throw new FileNotFoundException(picked.toString());
        return new ByteArrayInputStream(bytes);
    }
}
