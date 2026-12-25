package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.TimelineAudio.RATE;
import static com.nodeframe.mobile.TimelineAudio.STRIDE;

import android.content.Context;
import android.media.*;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.util.UnstableApi;

import org.json.JSONObject;

import java.io.*;
import java.nio.*;
import java.util.function.BooleanSupplier;

/** The mix always runs on one sample clock. A video checkpoint never restarts AAC. */
@androidx.annotation.OptIn(markerClass = UnstableApi.class)
final class DeliveryAudio {
    static final String MIME = "audio/mp4a-latm";
    private static final int AAC = 1024;

    private DeliveryAudio() {}

    static TimelineAudio prepare(Context app, DeliveryPlan p, BooleanSupplier stop)
            throws IOException {
        return prepare(app, p, stop, DeliveryInputs.Versions.UNCHECKED);
    }

    static TimelineAudio prepare(
            Context app, DeliveryPlan p, BooleanSupplier stop, DeliveryInputs.Versions versions)
            throws IOException {
        TimelineAudio audio = new TimelineAudio(app, versions);
        if (p.cut != null) {
            for (JSONObject clip : p.cut.ordered())
                if (Timeline.track(clip) < 0 && p.cut.enabled(Timeline.track(clip)))
                    audio.load(clip, stop);
        } else if (p.options.includeAudio && audible(p.sound))
            audio.load(Timeline.obj("uri", p.sound.uri), stop);
        return audio;
    }

    static boolean audible(GraphDocument.AudioRoute track) {
        return track != null && !track.muted && track.gain > 0 && track.uri != null;
    }

    static long micros(long sample) {
        return sample * 1000000L / RATE;
    }

    static long samples(DeliveryPlan p) {
        return (long) p.frames * RATE / p.project.frameRate;
    }

    interface Pcm extends Closeable {
        int read(long at, byte[] buffer) throws IOException;
    }

    static Pcm source(TimelineAudio audio, DeliveryPlan p) throws IOException {
        if (!p.options.includeAudio) return null;
        if (p.cut != null) {
            TimelineAudio.Mixer mixer = audio.new Mixer(p.cut);
            if (mixer.clips.isEmpty()) {
                mixer.close();
                return null;
            }
            return new Pcm() {
                public int read(long at, byte[] data) throws IOException {
                    return mixer.mix(at, data);
                }

                public void close() {
                    mixer.close();
                }
            };
        }
        if (!audible(p.sound)) return null;
        TimelineAudio.Sound sound = audio.get(Timeline.obj("uri", p.sound.uri));
        if (sound == null)
            throw new IOException(tr("Missing audio source", "Не найден источник звука"));
        return new Loop(sound.file, p.sound.gain, p.sound.speed);
    }

    static final class Loop implements Pcm {
        final RandomAccessFile file;
        final float gain;
        private final byte[] bytes = new byte[STRIDE * 2048];
        private final ByteBuffer in =
                ByteBuffer.allocateDirect(bytes.length).order(ByteOrder.nativeOrder());
        private ByteBuffer raw = ByteBuffer.allocate(0);
        private StereoTempo tempo;

        Loop(File input, float gain, float speed) throws IOException {
            if (input.length() < STRIDE || input.length() % STRIDE != 0)
                throw new IOException("Empty audio source");
            this.gain = gain;
            if (speed != 1) {
                tempo = new StereoTempo();
                tempo.setSpeed(speed);
                try {
                    tempo.configure(new AudioProcessor.AudioFormat(RATE, 2, C.ENCODING_PCM_16BIT));
                } catch (AudioProcessor.UnhandledAudioFormatException error) {
                    throw new IOException(error);
                }
                tempo.flush();
                if (!tempo.isActive()) tempo = null;
            }
            file = new RandomAccessFile(input, "r");
        }

        private void next() throws IOException {
            if (file.getFilePointer() >= file.length()) file.seek(0);
            int n = (int) Math.min(bytes.length, file.length() - file.getFilePointer());
            if (n < STRIDE || n % STRIDE != 0) throw new IOException("Incomplete audio source");
            file.readFully(bytes, 0, n);
            in.clear();
            in.put(bytes, 0, n);
            in.flip();
            if (tempo == null) raw = in;
            else {
                tempo.queueInput(in);
                raw = tempo.getOutput();
            }
        }

        public int read(long at, byte[] data) throws IOException {
            int j = 0;
            while (j < data.length) {
                if (!raw.hasRemaining()) {
                    next();
                    continue;
                }
                int size = Math.min(raw.remaining(), data.length - j);
                raw.get(data, j, size);
                j += size;
            }
            if (gain != 1)
                for (int i = 0; i < data.length - 1; i += 2) {
                    int v = Math.round(((data[i] & 255) | (data[i + 1] << 8)) * gain);
                    data[i] = (byte) v;
                    data[i + 1] = (byte) (v >> 8);
                }
            return data.length / STRIDE;
        }

        public void close() throws IOException {
            try {
                file.close();
            } finally {
                if (tempo != null) tempo.reset();
            }
        }
    }

    static File soundtrack(
            TimelineAudio audio, DeliveryPlan p, RenderJournal journal, BooleanSupplier stop)
            throws IOException {
        if (!p.options.includeAudio) return null;
        File ready = new File(journal.dir, "sound.m4a"),
                stamp = new File(journal.dir, "sound.json");
        if (ready.isFile() && stamp.exists()) {
            JSONObject info = null;
            try {
                info = RenderJournal.read(stamp);
            } catch (IOException broken) {
                /* Retry the continuous mix. */
            }
            if (info != null
                    && info.optLong("length") == ready.length()
                    && info.optLong("crc", -1) == RenderJournal.checksum(ready, stop)) return ready;
        }
        File staged = new File(journal.dir, "sound.part");
        try (Pcm input = source(audio, p)) {
            if (input == null) return null;
            encode(staged, input, samples(p), stop);
            RenderJournal.check(stop);
            if (staged.length() == 0 || !staged.renameTo(ready))
                throw new IOException("Cannot save audio");
            RenderJournal.write(
                    stamp,
                    Timeline.obj(
                            "length", ready.length(), "crc", RenderJournal.checksum(ready, stop)));
            return ready;
        } finally {
            staged.delete();
        }
    }

    private static void encode(File file, Pcm source, long samples, BooleanSupplier stop)
            throws IOException {
        MediaCodec codec = MediaCodec.createEncoderByType(MIME);
        MediaMuxer mux = null;
        try {
            MediaFormat format = MediaFormat.createAudioFormat(MIME, RATE, 2);
            format.setInteger(
                    MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            format.setInteger(MediaFormat.KEY_BIT_RATE, 192000);
            format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, AAC * STRIDE);
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            codec.start();
            mux =
                    new MediaMuxer(
                            file.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            byte[] pcm = new byte[AAC * STRIDE];
            int track = -1, idle = 0;
            long at = 0, written = 0;
            boolean eof = false;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            while (true) {
                RenderJournal.check(stop);
                if (++idle > 4000)
                    throw new IOException(
                            tr("Audio encoder timed out", "Нет ответа от аудиокодека"));
                if (!eof) {
                    int slot = codec.dequeueInputBuffer(3000);
                    if (slot >= 0) {
                        idle = 0;
                        if (at >= samples) {
                            eof = true;
                            codec.queueInputBuffer(
                                    slot, 0, 0, micros(at), MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        } else {
                            ByteBuffer buffer = codec.getInputBuffer(slot);
                            if (buffer == null || buffer.capacity() < pcm.length)
                                throw new IOException("AAC input size");
                            int n = (int) Math.min(samples - at, source.read(at, pcm));
                            if (n <= 0 || n > AAC) throw new IOException("Short PCM mix");
                            buffer.clear();
                            buffer.put(pcm, 0, n * STRIDE);
                            codec.queueInputBuffer(slot, 0, n * STRIDE, micros(at), 0);
                            at += n;
                        }
                    }
                }
                int index = codec.dequeueOutputBuffer(info, 4000);
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    if (track >= 0) throw new IOException("AAC configuration changed");
                    track = mux.addTrack(codec.getOutputFormat());
                    mux.start();
                } else if (index >= 0) {
                    idle = 0;
                    boolean eos = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    try {
                        // AAC encoders can prepend a negative-time priming packet. Use the actual
                        // sample clock for all following access units and trim the terminal
                        // padding.
                        if (info.size > 0
                                && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
                                && info.presentationTimeUs >= -1000
                                && written < samples) {
                            ByteBuffer out = codec.getOutputBuffer(index);
                            if (track < 0 || out == null)
                                throw new IOException("Missing AAC track");
                            info.presentationTimeUs = micros(written);
                            info.flags = MediaCodec.BUFFER_FLAG_KEY_FRAME;
                            mux.writeSampleData(track, out, info);
                            written += AAC;
                        }
                    } finally {
                        codec.releaseOutputBuffer(index, false);
                    }
                    if (eos) break;
                }
            }
            if (written < samples || track < 0)
                throw new IOException(
                        tr("The audio track was cut short", "Аудиокодек обрезал дорожку"));
            info.set(0, 0, micros(samples), MediaCodec.BUFFER_FLAG_END_OF_STREAM);
            mux.writeSampleData(track, ByteBuffer.allocateDirect(1), info);
            mux.stop();
        } finally {
            try {
                codec.stop();
            } catch (RuntimeException ignored) {
            }
            try {
                codec.release();
            } finally {
                if (mux != null) mux.release();
            }
        }
    }
}
