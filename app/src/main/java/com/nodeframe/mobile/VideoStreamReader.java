package com.nodeframe.mobile;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.*;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.function.BooleanSupplier;

/**
 * Decode compressed packets in order. Only the requested presentation timestamp crosses the GL
 * boundary. B frames, VFR and non-unit playback rates use the same validated clock as the indexed
 * reader. A miss must fail back to that reader, never substitute the preceding or following frame.
 */
final class VideoStreamReader implements AutoCloseable {
    private final MediaExtractor input = new MediaExtractor();
    private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
    private final StreamTexture target = new StreamTexture();
    private MediaCodec codec;
    private boolean ended;
    private long last = -1;

    static boolean supports(MediaFormat f) {
        // Exact frame indexing and the corresponding fallback require Android 9.
        if (Build.VERSION.SDK_INT < 28) return false;
        String mime = f.getString(MediaFormat.KEY_MIME);
        if (!"video/avc".equals(mime) && !"video/hevc".equals(mime)) return false;
        int w = field(f, MediaFormat.KEY_WIDTH, 0), h = field(f, MediaFormat.KEY_HEIGHT, 0);
        if (w <= 0 || h <= 0 || field(f, "sar-width", 1) != field(f, "sar-height", 1) || !sdr(f))
            return false;
        int profile = field(f, MediaFormat.KEY_PROFILE, 0);
        if ("video/hevc".equals(mime))
            return profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain
                    || (profile == 0 && HevcFormat.main8(f));
        return profile == 0
                || profile == MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline
                || profile == MediaCodecInfo.CodecProfileLevel.AVCProfileConstrainedBaseline
                || profile == MediaCodecInfo.CodecProfileLevel.AVCProfileMain
                || profile == MediaCodecInfo.CodecProfileLevel.AVCProfileHigh
                || profile == MediaCodecInfo.CodecProfileLevel.AVCProfileConstrainedHigh;
    }

    static boolean sdr(MediaFormat f) {
        int transfer = field(f, MediaFormat.KEY_COLOR_TRANSFER, 0);
        int standard = field(f, MediaFormat.KEY_COLOR_STANDARD, 0);
        return (transfer == 0 || transfer == MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
                && (standard == 0
                        || standard == MediaFormat.COLOR_STANDARD_BT709
                        || standard == MediaFormat.COLOR_STANDARD_BT601_NTSC
                        || standard == MediaFormat.COLOR_STANDARD_BT601_PAL)
                && !f.containsKey(MediaFormat.KEY_HDR_STATIC_INFO)
                && !f.containsKey("hdr10-plus-info")
                && field(f, "bit-depth", 8) == 8;
    }

    // Only called after supports() vetted the compressed input. Some surface decoders
    // publish unset depth and empty HDR keys with every output format, even for SDR.
    // Static metadata is a 25-byte HDMI type-1 descriptor. A zeroed descriptor carries
    // no mastering information. Keep all other payloads and malformed formats off SDR.
    private static String hdrField(MediaFormat format, String key, boolean allowZeroDescriptor) {
        if (!format.containsKey(key)) return "absent";
        try {
            ByteBuffer bytes = format.getByteBuffer(key);
            if (bytes == null || !bytes.hasRemaining()) return "empty";
            if (allowZeroDescriptor && bytes.remaining() == 25) {
                for (int i = bytes.position(); i < bytes.limit(); i++)
                    if (bytes.get(i) != 0) return "present";
                return "zero";
            }
            return "present";
        } catch (RuntimeException malformed) {
            return "invalid";
        }
    }

    private static boolean hasMetadata(String field) {
        return field.equals("present") || field.equals("invalid");
    }

    static final class UnsupportedOutput extends IOException {
        final String reason;
        UnsupportedOutput(String reason) {
            super("Unsupported output color: " + reason);
            this.reason=reason;
        }
    }

    static void checkOutput(MediaFormat f) throws IOException {
        int transfer, standard, depth, color;
        try {
            transfer = field(f, MediaFormat.KEY_COLOR_TRANSFER, 0);
            standard = field(f, MediaFormat.KEY_COLOR_STANDARD, 0);
            depth = field(f, "bit-depth", 0);
            color = field(f, MediaFormat.KEY_COLOR_FORMAT, 0);
        } catch (RuntimeException malformed) {
            RenderTrace.event("decoder.output reject=invalidFields");
            throw new UnsupportedOutput("invalidFields");
        }
        String hdr = hdrField(f, MediaFormat.KEY_HDR_STATIC_INFO, true);
        String plus = hdrField(f, "hdr10-plus-info", false);
        String reason;
        if (transfer != 0 && transfer != MediaFormat.COLOR_TRANSFER_SDR_VIDEO) reason = "transfer";
        else if (standard != 0 && standard != MediaFormat.COLOR_STANDARD_BT709
                && standard != MediaFormat.COLOR_STANDARD_BT601_NTSC
                && standard != MediaFormat.COLOR_STANDARD_BT601_PAL) reason = "standard";
        else if (depth != 0 && depth != 8) reason = "depth";
        else if (color == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUVP010) reason = "p010";
        else if (hasMetadata(hdr)) reason = "staticHDR";
        else if (hasMetadata(plus)) reason = "dynamicHDR";
        else reason = null;
        if (RenderTrace.recording())
            RenderTrace.event("decoder.output " + (reason == null ? "ok" : "reject=" + reason)
                    + " transfer=" + transfer + " standard=" + standard + " depth=" + depth
                    + " color=" + color + " hdr=" + hdr + " hdr10plus=" + plus);
        if (reason != null) throw new UnsupportedOutput(reason);
    }

    private static int field(MediaFormat f, String key, int def) {
        return f.containsKey(key) ? f.getInteger(key) : def;
    }

    void open(Context context, Uri uri, int w, int h, int rotation) throws IOException {
        input.setDataSource(context, uri, null);
        for (int i = 0; i < input.getTrackCount(); i++) {
            MediaFormat f = input.getTrackFormat(i);
            if (!supports(f)) continue;
            input.selectTrack(i);
            f.setInteger(MediaFormat.KEY_ROTATION, 0);
            codec = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME));
            if (Build.VERSION.SDK_INT >= 29 && !codec.getCodecInfo().isHardwareAccelerated())
                throw new IOException("No hardware decoder");
            codec.configure(f, target.start(w, h, rotation), null, 0);
            codec.start();
            if(RenderTrace.recording()) RenderTrace.event("stream.open "+codec.getName()+" "+w+"x"+h);
            return;
        }
        throw new IOException("Unsupported video track");
    }

    Bitmap read(long pts, int w, int h, BooleanSupplier cancelled) throws IOException {
        long readStart=RenderTrace.tick();
        if (last < 0 || pts <= last || pts - last > 1_000_000L) {
            if (last >= 0) codec.flush();
            if (last >= 0 || pts != 0) input.seekTo(pts, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            ended = false;
        }
        long deadline = SystemClock.elapsedRealtime() + 1200;
        while (!cancelled.getAsBoolean() && SystemClock.elapsedRealtime() < deadline) {
            feed();
            int index = codec.dequeueOutputBuffer(info, 2000);
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                checkOutput(codec.getOutputFormat());
                continue;
            }
            if (index < 0) continue;
            boolean picture =
                    info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0;
            boolean selected = picture && info.presentationTimeUs == pts;
            codec.releaseOutputBuffer(index, selected);
            if (selected) {
                last = pts;
                RenderTrace.span("decodeWait",readStart);
                long copy=RenderTrace.tick();
                try { return target.read(pts,w,h,cancelled); }
                finally { RenderTrace.span("textureReadback",copy); }
            }
            if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                    || (picture && info.presentationTimeUs > pts)) break;
        }
        throw new IOException("Decoder missed the requested video sample");
    }

    private void feed() throws IOException {
        for (int i = 0; i < 4 && !ended; i++) {
            int slot = codec.dequeueInputBuffer(0);
            if (slot < 0) return;
            ByteBuffer packet = codec.getInputBuffer(slot);
            if (packet == null) throw new IOException("No decoder input buffer");
            packet.clear();
            int size = input.readSampleData(packet, 0);
            if (size < 0) {
                codec.queueInputBuffer(slot, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                ended = true;
            } else {
                codec.queueInputBuffer(slot, 0, size, input.getSampleTime(), 0);
                input.advance();
            }
        }
    }

    @Override
    public void close() {
        if (codec != null) {
            try {
                codec.stop();
            } catch (RuntimeException ignored) {
            }
            try {
                codec.release();
            } catch (RuntimeException ignored) {
            }
        }
        try {
            input.release();
        } catch (RuntimeException ignored) {
        }
        try {
            target.close();
        } catch (RuntimeException ignored) {
        }
    }
}
