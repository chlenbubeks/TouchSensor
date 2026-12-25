package android.media;

public final class MediaCodec {
    public static final class BufferInfo {
        public int flags, offset, size;
        public long presentationTimeUs;

        public void set(int at, int bytes, long pts, int kind) {
            offset = at;
            size = bytes;
            presentationTimeUs = pts;
            flags = kind;
        }
    }
}
