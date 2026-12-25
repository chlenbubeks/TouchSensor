package android.media;

import androidx.media3.common.Format;
import androidx.media3.muxer.*;

import java.io.*;
import java.nio.ByteBuffer;
import java.util.*;

/** JVM adapter to AndroidX Media3's real MP4 writer. The app uses the platform muxer. */
public final class MediaMuxer {
    private final Mp4Muxer mux;
    private boolean closed;
    private int sound = -1;
    private long consumed;

    public MediaMuxer(String path, int mp4) throws IOException {
        mux =
                new Mp4Muxer.Builder(new FileOutputStream(path))
                        .setSampleCopyingEnabled(true)
                        .build();
    }

    public int addTrack(MediaFormat f) {
        String type = f.getString("mime");
        Format.Builder b = new Format.Builder().setSampleMimeType(type);
        if (type.startsWith("video/"))
            b.setWidth(f.getInteger("width"))
                    .setHeight(f.getInteger("height"))
                    .setFrameRate(f.getInteger("frame-rate"));
        else
            b.setSampleRate(f.getInteger("sample-rate"))
                    .setChannelCount(f.getInteger("channel-count"));
        List<byte[]> csd = new ArrayList<>();
        for (int i = 0; f.containsKey("csd-" + i); i++)
            csd.add(f.getByteBuffer("csd-" + i).array());
        b.setInitializationData(csd);
        try {
            int track = mux.addTrack(b.build());
            if (type.startsWith("audio/")) sound = track;
            return track;
        } catch (MuxerException e) {
            throw new IllegalStateException(e);
        }
    }

    public void start() {}

    public void writeSampleData(int t, ByteBuffer data, MediaCodec.BufferInfo info) {
        try {
            ByteBuffer view = data.duplicate();
            view.position(info.offset);
            view.limit(info.offset + info.size);
            if (t == sound) {
                // Assert the untouched Android clock. Media3 1.6.1's Java writer uses
                // a fixed 48000-Hz audio track timescale, even for 44100-Hz sources.
                // Convert absolute positions once at this adapter boundary, before
                // the Java writer rounds each duration to a whole MP4 tick.
                if (info.size != 0) {
                    if (info.presentationTimeUs != consumed * 1000000L / 44100)
                        throw new AssertionError("AAC clock");
                    consumed += 1024;
                }
                long ticks = Math.round(info.presentationTimeUs * 0.048);
                long us = Math.round(ticks * 1000000. / 48000);
                if (Math.abs(us - info.presentationTimeUs) > 11)
                    throw new AssertionError("more than half a tick");
                MediaCodec.BufferInfo scaled = new MediaCodec.BufferInfo();
                scaled.set(info.offset, info.size, us, info.flags);
                info = scaled;
            }
            mux.writeSampleData(t, view, info);
        } catch (MuxerException e) {
            throw new IllegalStateException(e);
        }
    }

    public void stop() {
        release();
    }

    public void release() {
        if (!closed)
            try {
                closed = true;
                mux.close();
            } catch (MuxerException e) {
                throw new IllegalStateException(e);
            }
    }
}
