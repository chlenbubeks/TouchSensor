package android.media;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;

/** Test double. Buffers packets in presentation order and simulates a dropped output on request. */
public final class MediaCodec {
    public String getName() {return "host.decoder";}
    public static int starts, stops, uploads, releases, outputs, seeks;
    public static MediaFormat output;
    public static long missing = -1;

    public static class BufferInfo {
        public int size, flags;
        public long presentationTimeUs;
    }

    private final ArrayDeque<Long> packets = new ArrayDeque<>();
    private boolean format = true;

    public static MediaCodec createDecoderByType(String mime) {
        return new MediaCodec();
    }

    public void configure(
            MediaFormat format, android.view.Surface out, MediaCrypto crypto, int flags) {}

    public void start() {
        starts++;
    }

    public void stop() {
        stops++;
    }

    public void release() {
        releases++;
    }

    public void flush() {
        packets.clear();
        seeks++;
    }

    public int dequeueInputBuffer(long timeout) {
        return packets.size() < 8 ? 0 : -1;
    }

    public ByteBuffer getInputBuffer(int index) {
        return ByteBuffer.allocate(4);
    }

    public void queueInputBuffer(int index, int off, int size, long pts, int flags) {
        if (pts != missing || flags != 0) packets.add(flags == 0 ? pts : -1L);
    }

    public int dequeueOutputBuffer(BufferInfo info, long timeout) {
        if (format) {
            format = false;
            return -2;
        }
        if (packets.isEmpty()) return -1;
        long pts = packets.remove();
        info.presentationTimeUs = pts;
        info.flags = pts < 0 ? 4 : 0;
        info.size = pts < 0 ? 0 : 4;
        outputs++;
        return 0;
    }

    public MediaFormat getOutputFormat() {
        return output == null ? new MediaFormat() : output;
    }

    public void releaseOutputBuffer(int index, boolean render) {
        if (render) uploads++;
    }
}
