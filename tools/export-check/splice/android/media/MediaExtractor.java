package android.media;

import java.io.*;
import java.nio.ByteBuffer;
import java.util.*;

/** FFmpeg-extracted access units, presented through the MediaExtractor contract. */
public final class MediaExtractor {
    private final MediaFormat fmt = new MediaFormat();

    private record Packet(long time, int flags, byte[] data) {}

    private final List<Packet> packets = new ArrayList<>();
    private int at;

    public void setDataSource(String path) throws IOException {
        try (DataInputStream in =
                new DataInputStream(new BufferedInputStream(new FileInputStream(path)))) {
            fmt.info.put("mime", in.readUTF());
            fmt.setInteger("width", in.readInt());
            fmt.setInteger("height", in.readInt());
            fmt.setInteger("frame-rate", in.readInt());
            fmt.setInteger("sample-rate", 44100);
            fmt.setInteger("channel-count", 2);
            int init = in.readInt();
            for (int i = 0; i < init; i++)
                fmt.info.put("csd-" + i, ByteBuffer.wrap(in.readNBytes(in.readInt())));
            int count = in.readInt();
            for (int i = 0; i < count; i++)
                packets.add(new Packet(in.readLong(), in.readInt(), in.readNBytes(in.readInt())));
        }
    }

    public int getTrackCount() {
        return 1;
    }

    public void selectTrack(int i) {
        if (i != 0) throw new AssertionError();
    }

    public MediaFormat getTrackFormat(int i) {
        return fmt;
    }

    public long getSampleTime() {
        return at == packets.size() ? -1 : packets.get(at).time;
    }

    public long getSampleSize() {
        return packets.get(at).data.length;
    }

    public int getSampleFlags() {
        return packets.get(at).flags;
    }

    public int readSampleData(ByteBuffer out, int offset) {
        out.position(offset);
        out.put(packets.get(at).data);
        out.position(0);
        return packets.get(at).data.length;
    }

    public boolean advance() {
        at++;
        return at < packets.size();
    }

    public void release() {}
}
