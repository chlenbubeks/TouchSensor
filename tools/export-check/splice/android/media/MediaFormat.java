package android.media;

import java.nio.ByteBuffer;
import java.util.*;

public final class MediaFormat {
    final Map<String, Object> info = new HashMap<>();

    public String getString(String k) {
        return (String) info.get(k);
    }

    public int getInteger(String k) {
        return (Integer) info.get(k);
    }

    public boolean containsKey(String k) {
        return info.containsKey(k);
    }

    public ByteBuffer getByteBuffer(String k) {
        return (ByteBuffer) info.get(k);
    }

    public void setLong(String k, long n) {
        info.put(k, n);
    }

    public void setInteger(String k, int n) {
        info.put(k, n);
    }
}
