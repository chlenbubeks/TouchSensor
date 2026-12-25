package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import android.media.*;
import android.os.Build;

import java.io.*;
import java.nio.ByteBuffer;
import java.util.function.BooleanSupplier;

/**
 * Assemble independently decodable pieces. MP4 sample durations come from the project, never from
 * sums of rounded clip lengths.
 */
final class DeliveryMux {
    private static final String[] KEYS = {
        MediaFormat.KEY_COLOR_STANDARD,
        MediaFormat.KEY_COLOR_RANGE,
        MediaFormat.KEY_COLOR_TRANSFER,
        MediaFormat.KEY_ROTATION
    };

    static boolean compatible(MediaFormat a, MediaFormat b) {
        if (!a.getString(MediaFormat.KEY_MIME).equals(b.getString(MediaFormat.KEY_MIME)))
            return false;
        for (String key : KEYS)
            if (a.containsKey(key) != b.containsKey(key)
                    || a.containsKey(key) && a.getInteger(key) != b.getInteger(key)) return false;
        for (int i = 0; i < 3; i++) {
            String key = "csd-" + i;
            if (!java.util.Objects.equals(a.getByteBuffer(key), b.getByteBuffer(key))) return false;
        }
        return true;
    }

    static IOException bad() {
        return new IOException(
                tr(
                        "An encoded part has missing, shifted or incompatible frames.",
                        "В готовой части пропущены или смещены кадры либо изменился формат"
                            + " кодека."));
    }

    static final class Clock {
        final int rate, count;
        int seen;
        long last = -1;

        Clock(int rate, int count) {
            this.rate = rate;
            this.count = count;
        }

        boolean accept(long us, boolean key) {
            // MP4 timescales vary between vendors. Tolerate sub-millisecond rounding only.
            if (seen >= count
                    || us <= last
                    || (!key && seen == 0)
                    || Math.abs(us - 1000000L * seen / rate) > 1000) return false;
            last = us;
            seen++;
            return true;
        }

        boolean complete() {
            return seen == count;
        }
    }

    private static final class Track implements Closeable {
        final MediaExtractor reader = new MediaExtractor();
        final MediaFormat format;
        final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();

        Track(File file, String mime) throws IOException {
            try {
                reader.setDataSource(file.getAbsolutePath());
                if (reader.getTrackCount() != 1) throw bad();
                format = reader.getTrackFormat(0);
                if (!mime.equals(format.getString(MediaFormat.KEY_MIME))) throw bad();
                reader.selectTrack(0);
            } catch (IOException | RuntimeException error) {
                reader.release();
                throw error;
            }
        }

        void video(ExportSettings settings) throws IOException {
            if (format.getInteger(MediaFormat.KEY_WIDTH) != settings.width
                    || format.getInteger(MediaFormat.KEY_HEIGHT) != settings.height
                    || format.getByteBuffer("csd-0") == null) throw bad();
        }

        boolean key() {
            return (reader.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0;
        }

        void copy(MediaMuxer mux, int track, Buffer cache, long time) throws IOException {
            ByteBuffer b = cache.ensure(reader);
            int n = reader.readSampleData(b, 0);
            if (n <= 0
                    || n > b.capacity()
                    || (reader.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_ENCRYPTED) != 0)
                throw bad();
            b.position(0);
            b.limit(n);
            info.set(0, n, time, key() ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
            mux.writeSampleData(track, b, info);
            reader.advance();
        }

        @Override
        public void close() {
            reader.release();
        }
    }

    private static final class Buffer {
        ByteBuffer data;

        ByteBuffer ensure(MediaExtractor reader) throws IOException {
            long size = Build.VERSION.SDK_INT >= 28 ? reader.getSampleSize() : 8 << 20;
            if (size <= 0 || size > (64 << 20)) throw bad();
            if (data == null || data.capacity() < size)
                data = ByteBuffer.allocateDirect(Math.max(1 << 20, (int) size));
            data.clear();
            return data;
        }
    }

    static void validate(File ready, ExportSettings s, int count, BooleanSupplier stop)
            throws IOException {
        try (Track t = new Track(ready, s.codec.mimeType)) {
            t.video(s);
            Clock clock = new Clock(s.frameRate, count);
            while (t.reader.getSampleTime() >= 0) {
                RenderJournal.check(stop);
                if (!clock.accept(t.reader.getSampleTime(), t.key())) throw bad();
                if (!t.reader.advance()) break;
            }
            if (!clock.complete()) throw bad();
        }
    }

    /**
     * Reopen the actual platform MP4. Reject a missing sample or cumulative muxer drift before
     * publishing.
     */
    static void verify(File movie, DeliveryPlan p, int index, boolean audio, BooleanSupplier stop)
            throws IOException {
        MediaExtractor reader = new MediaExtractor();
        try {
            reader.setDataSource(movie.getAbsolutePath());
            ExportSettings out = p.output(index);
            int video = -1, sound = -1;
            for (int i = 0; i < reader.getTrackCount(); i++) {
                MediaFormat f = reader.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (out.codec.mimeType.equals(mime)
                        && video < 0
                        && f.getInteger(MediaFormat.KEY_WIDTH) == out.width
                        && f.getInteger(MediaFormat.KEY_HEIGHT) == out.height) video = i;
                else if (DeliveryAudio.MIME.equals(mime)
                        && sound < 0
                        && f.getInteger(MediaFormat.KEY_SAMPLE_RATE) == TimelineAudio.RATE
                        && f.getInteger(MediaFormat.KEY_CHANNEL_COUNT) == 2) sound = i;
                else throw bad();
                reader.selectTrack(i);
            }
            if (video < 0 || audio != (sound >= 0)) throw bad();
            Clock frames = new Clock(p.project.frameRate, p.frames);
            long samples = 0;
            do {
                RenderJournal.check(stop);
                int track = reader.getSampleTrackIndex();
                long us = reader.getSampleTime();
                if (track == video) {
                    if (!frames.accept(
                            us, (reader.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0))
                        throw bad();
                } else if (track == sound && track >= 0) {
                    if (samples >= DeliveryAudio.samples(p)
                            || Math.abs(us - DeliveryAudio.micros(samples)) > 1000)
                        throw new IOException(
                                tr(
                                        "The MP4 writer changed audio timing. The parts are safe.",
                                        "При сборке MP4 сместился звук. Части видео сохранены."));
                    samples += 1024;
                } else throw bad();
            } while (reader.advance());
            if (!frames.complete() || audio && samples < DeliveryAudio.samples(p)) throw bad();
        } finally {
            reader.release();
        }
    }

    static void assemble(
            RenderJournal job, DeliveryPlan plan, File soundtrack, BooleanSupplier stop)
            throws IOException {
        ExportSettings settings = plan.output(job.output());
        File file = job.movie();
        MediaMuxer mux =
                new MediaMuxer(file.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        boolean complete = false;
        try (Track sound = soundtrack == null ? null : new Track(soundtrack, DeliveryAudio.MIME)) {
            MediaFormat first;
            try (Track video = new Track(job.part(0), settings.codec.mimeType)) {
                video.video(settings);
                first = video.format;
            }
            if (sound != null
                    && (sound.format.getInteger(MediaFormat.KEY_SAMPLE_RATE) != TimelineAudio.RATE
                            || sound.format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) != 2))
                throw bad();
            first.setInteger(MediaFormat.KEY_FRAME_RATE, settings.frameRate);
            first.setLong(MediaFormat.KEY_DURATION, plan.project.timelineMicros());
            int v = mux.addTrack(first), a = sound == null ? -1 : mux.addTrack(sound.format);
            mux.start();
            Buffer data = new Buffer();
            long sample = 0;
            for (int start = 0; start < plan.frames; start = plan.end(start)) {
                try (Track video = new Track(job.part(start), settings.codec.mimeType)) {
                    video.video(settings);
                    if (!compatible(first, video.format)) throw bad();
                    Clock clock = new Clock(settings.frameRate, plan.end(start) - start);
                    while (video.reader.getSampleTime() >= 0) {
                        RenderJournal.check(stop);
                        int index = start + clock.seen;
                        if (!clock.accept(video.reader.getSampleTime(), video.key())) throw bad();
                        video.copy(mux, v, data, plan.pts(index));
                        while (sound != null
                                && sample < DeliveryAudio.samples(plan)
                                && DeliveryAudio.micros(sample) < plan.pts(index + 1L)) {
                            if (sound.reader.getSampleTime() < 0) throw bad();
                            sound.copy(mux, a, data, DeliveryAudio.micros(sample));
                            sample += 1024;
                        }
                    }
                    if (!clock.complete()) throw bad();
                }
            }
            MediaCodec.BufferInfo end = new MediaCodec.BufferInfo();
            end.set(0, 0, plan.project.timelineMicros(), MediaCodec.BUFFER_FLAG_END_OF_STREAM);
            mux.writeSampleData(v, data.data, end);
            if (sound != null) {
                if (sample < DeliveryAudio.samples(plan)) throw bad();
                end.presentationTimeUs = DeliveryAudio.micros(DeliveryAudio.samples(plan));
                mux.writeSampleData(a, data.data, end);
            }
            mux.stop();
            complete = true;
        } finally {
            try {
                mux.release();
            } finally {
                if (!complete) file.delete();
            }
        }
    }
}
