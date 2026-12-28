package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaMuxer;
import android.net.Uri;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.DocumentsContract;
import android.util.Log;
import android.util.Range;
import android.view.Surface;

import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.audio.BaseAudioProcessor;
import androidx.media3.common.util.GlProgram;
import androidx.media3.common.util.GlUtil;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.transformer.Composition;
import androidx.media3.transformer.EditedMediaItem;
import androidx.media3.transformer.EditedMediaItemSequence;
import androidx.media3.transformer.Effects;
import androidx.media3.transformer.ExportException;
import androidx.media3.transformer.ExportResult;
import androidx.media3.transformer.Transformer;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;

/** Records the live preview into a local MP4 through the device video encoder. */
@OptIn(markerClass = UnstableApi.class)
public final class LiveRecording {
    public interface FrameSource {
        /** Called on the main thread. Return a new, caller-owned bitmap, or null while unavailable. */
        Bitmap captureFrame(int maxWidth, int maxHeight);
    }

    public interface Listener {
        void onCompleted();
        void onError(String message);
        default void onAudioUnavailable(String reason) { }
    }

    /** A local soundtrack, timed from the playback position when recording begins. */
    public static final class AudioSource {
        public final Uri uri;
        public final long positionMs;
        public final boolean loop;
        public final float gain;
        public final float speed;

        public AudioSource(Uri uri, long positionMs, boolean loop) {
            this(uri, positionMs, loop, 1f);
        }

        public AudioSource(Uri uri, long positionMs, boolean loop, float gain) {
            this(uri, positionMs, loop, gain, 1f);
        }

        public AudioSource(Uri uri, long positionMs, boolean loop, float gain, float speed) {
            this.uri = uri;
            this.positionMs = Math.max(0L, positionMs);
            this.loop = loop;
            this.gain = Float.isFinite(gain) ? Math.max(0f, gain) : 0f;
            this.speed = Float.isFinite(speed) ? GraphDocument.clipAudioSpeed(speed) : 1f;
        }
    }

    private static final String TAG = "TouchSensorRecording";
    private static final int MAX_CAPTURE_EDGE = 1280;
    private static final long SECOND_NS = 1_000_000_000L;
    private static final long FIRST_FRAME_TIMEOUT_NS = 25 * SECOND_NS;
    private static final long EOS_TIMEOUT_NS = 15 * SECOND_NS;
    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Job active;

    public LiveRecording(Context context) {
        this.context = context.getApplicationContext();
    }

    /** Call on the main thread with the new URI returned by ACTION_CREATE_DOCUMENT. */
    public void start(Uri destination, ExportSettings settings, FrameSource source, Listener listener) {
        start(destination, settings, source, null, listener);
    }

    public void start(Uri destination, ExportSettings settings, FrameSource source,
                      AudioSource audio, Listener listener) {
        if (active != null) {
            listener.onError(tr("Wait for the current recording to finish", "Подожди завершения текущей записи"));
            return;
        }
        if (destination == null || settings == null || source == null) {
            listener.onError(tr("Check the recording settings", "Проверь настройки записи"));
            return;
        }
        if (audio != null && destination.equals(audio.uri)) {
            listener.onError(tr("Choose a new destination file for the recording", "Выбери новый файл для записи"));
            return;
        }
        Job job = new Job(destination, settings, source, settings.includeAudio ? audio : null, listener);
        active = job;
        job.capture = () -> capture(job);
        job.capture.run();
        new Thread(() -> record(job), "touchsensor-recording").start();
    }

    public void stop() {
        Job job = active;
        if (job != null && job.stopNs == 0 && !job.cancelled) {
            job.stopNs = SystemClock.elapsedRealtimeNanos();
            main.removeCallbacks(job.capture);
        }
    }

    public void cancel() {
        Job job = active;
        if (job != null) {
            job.cancelled = true;
            main.removeCallbacks(job.capture);
            recycle(job.pending.getAndSet(null));
            recycle(job.first.getAndSet(null));
            SoundMix mix = job.mix;
            if (mix != null) {
                job.mix = null;
                try {
                    mix.transformer.cancel();
                } catch (RuntimeException error) {
                    Log.w(TAG, "Could not cancel the soundtrack pass", error);
                }
                saveMixedRecording(job, mix, false);
            }
        }
    }

    public boolean isRunning() {
        return active != null && !active.cancelled;
    }

    public long elapsedMs() {
        Job job = active;
        if (job == null || job.startNs == 0) {
            return 0;
        }
        long end = job.stopNs == 0 ? SystemClock.elapsedRealtimeNanos() : job.stopNs;
        return Math.max(0, (end - job.startNs) / 1_000_000L);
    }

    private void capture(Job job) {
        if (active != job || job.cancelled || job.stopNs != 0) {
            return;
        }
        long captureStarted = SystemClock.elapsedRealtimeNanos();
        try {
            Bitmap image = job.source.captureFrame(job.captureWidth, job.captureHeight);
            if (image != null) {
                Frame captured = new Frame(image, SystemClock.elapsedRealtimeNanos());
                if (job.startNs == 0) {
                    job.first.set(captured);
                    job.startNs = captured.timeNs;
                } else {
                    recycle(job.pending.getAndSet(captured));
                }
            }
        } catch (RuntimeException | OutOfMemoryError error) {
            Log.w(TAG, "Preview capture failed", error);
            job.captureFailed = true;
            job.stopNs = SystemClock.elapsedRealtimeNanos();
            return;
        }
        long interval = Math.max(SECOND_NS / 60, SECOND_NS / job.frameRate);
        long next = (job.captureDeadlineNs == 0 ? captureStarted : job.captureDeadlineNs) + interval;
        long now = SystemClock.elapsedRealtimeNanos();
        if (next < now) {
            next += (1 + (now - next) / interval) * interval;
        }
        job.captureDeadlineNs = next;
        main.postDelayed(job.capture, (next - now + 999_999L) / 1_000_000L);
    }

    private void record(Job job) {
        File staged = null;
        boolean saved = false;
        boolean deferred = false;
        String failure = null;
        try {
            CodecChoice choice = findEncoder(job.settings, job.width, job.height, job.frameRate);
            staged = File.createTempFile("touchsensor-recording-", ".mp4", context.getCacheDir());
            long durationUs;
            boolean needsSoundMix;
            try (AudioPackets audio = openAudio(job);
                 Encoder encoder = new Encoder(job.settings, job.width, job.height, job.frameRate, choice, staged, audio)) {
                long frames = encodeFrames(job, encoder);
                durationUs = frameTimeNs(frames, job.frameRate) / 1_000L;
                needsSoundMix = audio == null && wantsAudio(job);
                if (!job.cancelled) {
                    encoder.finish(() -> job.cancelled, durationUs, 0);
                }
            }
            if (!job.cancelled && needsSoundMix) {
                try {
                    SoundMix mix = prepareSoundMix(job, staged, durationUs);
                    main.post(() -> startSoundMix(job, mix));
                    deferred = true;
                    return;
                } catch (IOException | RuntimeException error) {
                    Log.w(TAG, "Could not prepare the soundtrack", error);
                    warnAudio(job);
                }
            }
            if (!job.cancelled) {
                copyToDestination(job, staged);
                saved = !job.cancelled;
            }
        } catch (IOException error) {
            Log.w(TAG, "Recording failed", error);
            failure = error.getMessage() == null ? tr("Could not save the recording", "Не удалось сохранить запись") : error.getMessage();
        } catch (RuntimeException | GlUtil.GlException | OutOfMemoryError error) {
            Log.w(TAG, "Could not encode the recording", error);
            failure = tr("Could not record video with the selected settings", "Не удалось записать видео с выбранными параметрами");
        } finally {
            if (!deferred) {
                deleteTemporary(staged);
                if (!saved) {
                    discardDestination(job.destination);
                }
                String message = failure;
                main.post(() -> finish(job, message));
            }
        }
    }

    private long encodeFrames(Job job, Encoder encoder) throws IOException, GlUtil.GlException {
        long deadline = SystemClock.elapsedRealtimeNanos() + FIRST_FRAME_TIMEOUT_NS;
        Frame first;
        while ((first = job.first.getAndSet(null)) == null && !job.cancelled) {
            if (job.stopNs != 0 || SystemClock.elapsedRealtimeNanos() >= deadline) {
                throw new IOException(tr("The preview has no frame to record", "На предпросмотре нет кадра для записи"));
            }
            LockSupport.parkNanos(4_000_000L);
        }
        if (first == null) {
            return 0;
        }
        long start = first.timeNs;
        encoder.picture(first);
        long index = 0;
        while (!job.cancelled) {
            if (job.captureFailed) {
                throw new IOException(tr("Could not get a preview frame", "Не удалось получить кадр предпросмотра"));
            }
            long timestamp = frameTimeNs(index, job.frameRate);
            long due = start + timestamp;
            long stop = job.stopNs;
            if (stop != 0 && due >= stop && index >= 2) {
                return index;
            }
            long delay = due - SystemClock.elapsedRealtimeNanos();
            if (delay > 0 && stop == 0) {
                encoder.drain(0);
                LockSupport.parkNanos(Math.min(delay, 4_000_000L));
                continue;
            }
            Frame next = job.pending.get();
            if (next != null && next.timeNs <= due && job.pending.compareAndSet(next, null)) {
                encoder.picture(next);
            }
            // The codec always sees the same cadence, including when UI capture misses a tick.
            encoder.drain(0);
            encoder.draw(timestamp);
            index++;
        }
        return index;
    }

    static long frameTimeNs(long frameIndex, int frameRate) {
        return frameIndex / frameRate * SECOND_NS + frameIndex % frameRate * SECOND_NS / frameRate;
    }

    private void finish(Job job, String error) {
        if (active != job) {
            return;
        }
        active = null;
        main.removeCallbacks(job.capture);
        recycle(job.pending.getAndSet(null));
        recycle(job.first.getAndSet(null));
        if (!job.cancelled) {
            if (error == null) {
                job.listener.onCompleted();
            } else {
                job.listener.onError(error);
            }
        }
    }

    private static void recycle(Frame frame) {
        if (frame != null) {
            frame.bitmap.recycle();
        }
    }

    private static CodecChoice findEncoder(ExportSettings settings, int width, int height, int frameRate) throws IOException {
        String mime = settings.codec.mimeType;
        boolean available = false;
        for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
            if (!info.isEncoder()) {
                continue;
            }
            MediaCodecInfo.CodecCapabilities capabilities;
            try {
                capabilities = info.getCapabilitiesForType(mime);
            } catch (IllegalArgumentException ignored) {
                continue;
            }
            available = true;
            MediaCodecInfo.VideoCapabilities video = capabilities.getVideoCapabilities();
            if (video == null || !acceptsSurface(capabilities)
                    || !video.areSizeAndRateSupported(width, height, frameRate)) {
                continue;
            }
            Range<Integer> bitrates = video.getBitrateRange();
            int bitrate = settings.bitrateBitsPerSecond;
            if (bitrate > 0 && !bitrates.contains(bitrate)) {
                continue;
            }
            if (bitrate == 0) {
                int estimate = (int) Math.min(Integer.MAX_VALUE,
                        Math.max(100_000d, width * (double) height * frameRate * .12));
                bitrate = bitrates.clamp(estimate);
            }
            return new CodecChoice(info.getName(), bitrate);
        }
        throw new IOException(available
                ? settings.codec.label + tr(" does not support the selected resolution, frame rate, or bitrate", " не поддерживает выбранные разрешение, FPS или битрейт")
                : tr("This device has no encoder for ", "На этом устройстве нет кодировщика ") + settings.codec.label);
    }

    private static boolean acceptsSurface(MediaCodecInfo.CodecCapabilities capabilities) {
        for (int format : capabilities.colorFormats) {
            if (format == MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface) {
                return true;
            }
        }
        return false;
    }

    private AudioPackets openAudio(Job job) {
        if (!wantsAudio(job) || job.audio.gain != 1f || job.audio.speed != 1f) {
            return null;
        }
        try {
            return new AudioPackets(context, job.audio);
        } catch (IOException | RuntimeException error) {
            Log.i(TAG, "The soundtrack needs conversion to AAC");
            return null;
        }
    }

    private static boolean wantsAudio(Job job) {
        return job.audio != null && job.audio.uri != null && job.audio.gain > 0f;
    }

    private SoundMix prepareSoundMix(Job job, File staged, long durationUs) throws IOException {
        AudioSource source = job.audio;
        long sourceLengthMs = Math.max(1L, (long) Math.ceil(durationUs * (double) source.speed / 1_000d));
        long startMs = source.positionMs;
        long sourceDurationMs = audioDurationMs(source.uri);
        if (sourceDurationMs > 0) {
            if (source.loop) {
                startMs %= sourceDurationMs;
            } else if (startMs >= sourceDurationMs) {
                throw new IOException("Soundtrack has ended");
            }
        }
        long endMs = startMs + Math.min(sourceLengthMs, Long.MAX_VALUE - startMs);
        if (sourceDurationMs > 0) {
            endMs = Math.min(endMs, sourceDurationMs);
        }
        EditedMediaItemSequence.Builder audio = new EditedMediaItemSequence.Builder(
                audioClip(source, startMs, endMs));
        if (source.loop && sourceDurationMs > 0 && endMs - startMs < sourceLengthMs) {
            if (startMs > 0) {
                audio.addItem(audioClip(source, 0, startMs));
            }
            audio.setIsLooping(true);
        }
        EditedMediaItem video = new EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(staged)))
                .setDurationUs(durationUs).setRemoveAudio(true).build();
        Composition.Builder composition = new Composition.Builder(
                new EditedMediaItemSequence.Builder(video).build(), audio.build()).setTransmuxVideo(true);
        if (source.gain != 1f) {
            composition.setEffects(new Effects(Collections.singletonList(new GainProcessor(source.gain)),
                    Collections.emptyList()));
        }
        Composition tracks = composition.build();
        File mixed = File.createTempFile("touchsensor-soundtrack-", ".mp4", context.getCacheDir());
        return new SoundMix(staged, mixed, tracks);
    }

    private long audioDurationMs(Uri uri) throws IOException {
        MediaMetadataRetriever metadata = new MediaMetadataRetriever();
        try {
            metadata.setDataSource(context, uri);
            String value = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            return value == null ? 0L : Long.parseLong(value);
        } finally {
            metadata.release();
        }
    }

    private static EditedMediaItem audioClip(AudioSource source, long startMs, long endMs) {
        MediaItem item = new MediaItem.Builder().setUri(source.uri)
                .setClippingConfiguration(new MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(startMs).setEndPositionMs(endMs).build()).build();
        EditedMediaItem.Builder clip = new EditedMediaItem.Builder(item).setRemoveVideo(true);
        if (source.speed != 1f) {
            StereoTempo speed = new StereoTempo();
            speed.setSpeed(source.speed);
            clip.setEffects(new Effects(Collections.singletonList(speed), Collections.emptyList()));
        }
        return clip.build();
    }

    private void startSoundMix(Job job, SoundMix mix) {
        if (job.cancelled || active != job) {
            saveMixedRecording(job, mix, false);
            return;
        }
        job.mix = mix;
        try {
            mix.transformer = new Transformer.Builder(context).setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .setUsePlatformDiagnostics(false).addListener(new Transformer.Listener() {
                        @Override public void onCompleted(Composition composition, ExportResult result) {
                            boolean valid = MimeTypes.AUDIO_AAC.equals(result.audioMimeType)
                                    && job.settings.codec.mimeType.equals(result.videoMimeType)
                                    && result.width == job.width && result.height == job.height
                                    && mix.output.length() > 0;
                            completeSoundMix(job, mix, valid);
                        }

                        @Override public void onError(Composition composition, ExportResult result,
                                                      ExportException error) {
                            Log.w(TAG, "Could not encode the soundtrack", error);
                            completeSoundMix(job, mix, false);
                        }
                    }).build();
            mix.transformer.start(mix.composition, mix.output.getAbsolutePath());
        } catch (RuntimeException error) {
            Log.w(TAG, "Could not start the soundtrack pass", error);
            completeSoundMix(job, mix, false);
        }
    }

    private void completeSoundMix(Job job, SoundMix mix, boolean converted) {
        if (job.mix != mix) {
            return;
        }
        job.mix = null;
        if (!converted) {
            warnAudio(job);
        }
        saveMixedRecording(job, mix, converted);
    }

    private void saveMixedRecording(Job job, SoundMix mix, boolean converted) {
        new Thread(() -> {
            String error = null;
            boolean saved = false;
            try {
                if (!job.cancelled) {
                    copyToDestination(job, converted ? mix.output : mix.original);
                    saved = !job.cancelled;
                }
            } catch (IOException | RuntimeException failure) {
                Log.w(TAG, "Could not save the recording", failure);
                error = tr("Could not save the MP4 to the selected folder", "Не удалось сохранить MP4 в выбранную папку");
            } finally {
                deleteTemporary(mix.original);
                deleteTemporary(mix.output);
                if (!saved) {
                    discardDestination(job.destination);
                }
                String message = error;
                main.post(() -> finish(job, message));
            }
        }, "touchsensor-recording-save").start();
    }

    private void warnAudio(Job job) {
        main.post(() -> {
            if (active == job && !job.cancelled) {
                job.listener.onAudioUnavailable(tr("Could not add the audio track. The video will be saved without sound", "Не удалось добавить звуковую дорожку. Видео сохранится без звука"));
            }
        });
    }

    private void copyToDestination(Job job, File staged) throws IOException {
        try (FileInputStream source = new FileInputStream(staged);
             OutputStream output = context.getContentResolver().openOutputStream(job.destination, "wt")) {
            if (output == null) {
                throw new IOException(tr("Could not save the MP4 to the selected folder", "Не удалось сохранить MP4 в выбранную папку"));
            }
            byte[] bytes = new byte[65_536];
            int count;
            while (!job.cancelled && (count = source.read(bytes)) != -1) {
                output.write(bytes, 0, count);
            }
        } catch (IOException error) {
            throw new IOException(tr("Could not save the MP4 to the selected folder", "Не удалось сохранить MP4 в выбранную папку"), error);
        }
    }

    private void discardDestination(Uri destination) {
        try {
            if (DocumentsContract.isDocumentUri(context, destination)) {
                DocumentsContract.deleteDocument(context.getContentResolver(), destination);
            }
        } catch (IOException | RuntimeException error) {
            Log.w(TAG, "Could not remove the unfinished recording", error);
        }
    }

    private static void deleteTemporary(File file) {
        if (file != null && file.exists() && !file.delete()) {
            Log.w(TAG, "Could not remove a temporary recording file");
        }
    }

    private static final class SoundMix {
        private final File original;
        private final File output;
        private final Composition composition;
        private Transformer transformer;

        SoundMix(File original, File output, Composition composition) {
            this.original = original;
            this.output = output;
            this.composition = composition;
        }
    }

    private static final class GainProcessor extends BaseAudioProcessor {
        private final float gain;

        GainProcessor(float gain) {
            this.gain = gain;
        }

        @Override protected AudioFormat onConfigure(AudioFormat format) throws UnhandledAudioFormatException {
            if (format.encoding != C.ENCODING_PCM_16BIT) {
                throw new UnhandledAudioFormatException(format);
            }
            return format;
        }

        @Override public void queueInput(ByteBuffer input) {
            ByteBuffer output = replaceOutputBuffer(input.remaining());
            input.order(ByteOrder.nativeOrder());
            while (input.remaining() >= 2) {
                int sample = Math.round(input.getShort() * gain);
                output.putShort((short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, sample)));
            }
            input.position(input.limit());
            output.flip();
        }
    }

    private static final class Frame {
        private final Bitmap bitmap;
        private final long timeNs;

        Frame(Bitmap bitmap, long timeNs) {
            this.bitmap = bitmap;
            this.timeNs = timeNs;
        }
    }

    private static final class Job {
        private final Uri destination;
        private final ExportSettings settings;
        private final FrameSource source;
        private final AudioSource audio;
        private final Listener listener;
        private final int width;
        private final int height;
        private final int frameRate;
        private final int captureWidth;
        private final int captureHeight;
        private final AtomicReference<Frame> first = new AtomicReference<>();
        private final AtomicReference<Frame> pending = new AtomicReference<>();
        private volatile long startNs;
        private volatile long stopNs;
        private volatile boolean cancelled;
        private volatile boolean captureFailed;
        private long captureDeadlineNs;
        private Runnable capture;
        private SoundMix mix;

        Job(Uri destination, ExportSettings settings, FrameSource source,
            AudioSource audio, Listener listener) {
            this.destination = destination;
            this.settings = settings;
            this.source = source;
            this.audio = audio;
            this.listener = listener;
            width = settings.hasCustomSize() ? settings.width : 1280;
            height = settings.hasCustomSize() ? settings.height : 720;
            frameRate = settings.frameRate == 0 ? 30 : settings.frameRate;
            double scale = Math.min(1d, MAX_CAPTURE_EDGE / (double) Math.max(width, height));
            captureWidth = Math.max(1, (int) Math.round(width * scale));
            captureHeight = Math.max(1, (int) Math.round(height * scale));
        }
    }

    private static final class CodecChoice {
        private final String name;
        private final int bitrate;

        CodecChoice(String name, int bitrate) {
            this.name = name;
            this.bitrate = bitrate;
        }
    }

    static Encoder segment(ExportSettings settings, File staged) throws IOException, GlUtil.GlException {
        CodecChoice choice = findEncoder(settings, settings.width, settings.height, settings.frameRate);
        return new Encoder(settings, settings.width, settings.height, settings.frameRate, choice, staged, null);
    }

    static final class Encoder implements AutoCloseable {
        private final MediaCodec.BufferInfo bufferInfo = new MediaCodec.BufferInfo();
        private final AudioPackets audio;
        private MediaCodec codec;
        private Surface surface;
        private MediaMuxer muxer;
        private EglWindow window;
        private int videoTrack;
        private int audioTrack = -1;
        private boolean muxerStarted;
        private boolean ended;
        private long samples;

        private Encoder(ExportSettings settings, int width, int height, int frameRate, CodecChoice choice, File staged, AudioPackets audio) throws IOException, GlUtil.GlException {
            this.audio = audio;
            try {
                MediaFormat format = MediaFormat.createVideoFormat(settings.codec.mimeType, width, height);
                format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
                format.setInteger(MediaFormat.KEY_BIT_RATE, choice.bitrate);
                format.setInteger(MediaFormat.KEY_FRAME_RATE, frameRate);
                format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
                if (Build.VERSION.SDK_INT >= 29) {
                    format.setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0);
                }
                codec = MediaCodec.createByCodecName(choice.name);
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
                surface = codec.createInputSurface();
                codec.start();
                muxer = new MediaMuxer(staged.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
                window = new EglWindow(surface, width, height);
            } catch (IOException | RuntimeException | GlUtil.GlException error) {
                close();
                throw error;
            }
        }

        void encode(Bitmap picture, long ns) throws GlUtil.GlException, IOException {
            drain(0);
            window.upload(picture);
            draw(ns);
            drain(0);
        }

        void repeat(long ns) throws GlUtil.GlException, IOException {
            draw(ns);
            drain(0);
        }

        void picture(Frame frame) throws GlUtil.GlException {
            try {
                window.upload(frame.bitmap);
            } finally {
                recycle(frame);
            }
        }

        void draw(long timestampNs) throws IOException, GlUtil.GlException {
            window.draw(timestampNs);
        }

        void drain(long timeoutUs) throws IOException {
            while (!ended) {
                int index = codec.dequeueOutputBuffer(bufferInfo, timeoutUs);
                timeoutUs = 0;
                if (index == MediaCodec.INFO_TRY_AGAIN_LATER) {
                    return;
                }
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    if (muxerStarted) {
                        throw new IOException(tr("The encoder changed formats during recording", "Кодировщик изменил формат посреди записи"));
                    }
                    videoTrack = muxer.addTrack(codec.getOutputFormat());
                    if (audio != null) {
                        audioTrack = muxer.addTrack(audio.format);
                    }
                    muxer.start();
                    muxerStarted = true;
                } else if (index >= 0) {
                    try {
                        ByteBuffer data = codec.getOutputBuffer(index);
                        if (data != null && bufferInfo.size > 0
                                && (bufferInfo.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            data.position(bufferInfo.offset);
                            data.limit(bufferInfo.offset + bufferInfo.size);
                            muxer.writeSampleData(videoTrack, data, bufferInfo);
                            samples++;
                            if (audioTrack >= 0) {
                                audio.writeBefore(muxer, audioTrack, bufferInfo.presentationTimeUs);
                            }
                        }
                        ended = (bufferInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    } finally {
                        codec.releaseOutputBuffer(index, false);
                    }
                }
            }
        }

        void finish(java.util.function.BooleanSupplier stop, long durationUs, int expectedFrames) throws IOException {
            codec.signalEndOfInputStream();
            long deadline = SystemClock.elapsedRealtimeNanos() + EOS_TIMEOUT_NS;
            while (!ended && !stop.getAsBoolean() && SystemClock.elapsedRealtimeNanos() < deadline) {
                drain(12_000);
            }
            if (stop.getAsBoolean()) {
                return;
            }
            if (!ended || samples == 0 || !muxerStarted) {
                throw new IOException(tr("The encoder did not finish recording", "Кодировщик не завершил запись"));
            }
            if (expectedFrames > 0) {
                if (samples != expectedFrames) throw new IOException(tr("Missing frame in a render segment",
                        "Пропущен кадр в части экспорта"));
                // Explicit duration also makes a one-frame last segment playable.
                bufferInfo.set(0, 0, durationUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                muxer.writeSampleData(videoTrack, ByteBuffer.allocateDirect(1), bufferInfo);
            }
            if (audioTrack >= 0) {
                audio.writeBefore(muxer, audioTrack, durationUs);
            }
            muxer.stop();
            muxerStarted = false;
        }

        @Override public void close() {
            if (window != null) {
                window.close();
            }
            if (surface != null) {
                surface.release();
            }
            if (codec != null) {
                try {
                    codec.stop();
                } catch (RuntimeException ignored) { }
                codec.release();
            }
            if (muxer != null) {
                if (muxerStarted) {
                    try {
                        muxer.stop();
                    } catch (RuntimeException ignored) { }
                }
                muxer.release();
            }
        }
    }

    private static final class EglWindow implements AutoCloseable {
        private static final int EGL_RECORDABLE_ANDROID = 0x3142;
        private static final float[] QUAD = {-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f};
        private static final String VERTEX =
                "attribute vec2 aPosition; uniform vec2 uCrop; varying mediump vec2 vUv;"
                        + "void main(){gl_Position=vec4(aPosition,0.0,1.0);"
                        + "vUv=vec2(aPosition.x,-aPosition.y)*0.5*uCrop+0.5;}";
        private static final String FRAGMENT =
                "precision mediump float; uniform sampler2D uPicture; varying mediump vec2 vUv;"
                        + "void main(){gl_FragColor=vec4(texture2D(uPicture,vUv).rgb,1.0);}";
        private final int width;
        private final int height;
        private EGLDisplay display = EGL14.EGL_NO_DISPLAY;
        private EGLContext context = EGL14.EGL_NO_CONTEXT;
        private EGLSurface surface = EGL14.EGL_NO_SURFACE;
        private GlProgram program;
        private int texture;

        EglWindow(Surface output, int width, int height) throws IOException, GlUtil.GlException {
            this.width = width;
            this.height = height;
            try {
                display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
                int[] version = new int[2];
                check(display != EGL14.EGL_NO_DISPLAY && EGL14.eglInitialize(display, version, 0, version, 1));
                int[] attributes = {
                        EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
                        EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                        EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                        EGL_RECORDABLE_ANDROID, 1, EGL14.EGL_NONE
                };
                EGLConfig[] configs = new EGLConfig[1];
                int[] count = new int[1];
                check(EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0) && count[0] > 0);
                context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT,
                        new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
                check(context != EGL14.EGL_NO_CONTEXT);
                surface = EGL14.eglCreateWindowSurface(display, configs[0], output, new int[]{EGL14.EGL_NONE}, 0);
                check(surface != EGL14.EGL_NO_SURFACE && EGL14.eglMakeCurrent(display, surface, surface, context));
                program = new GlProgram(VERTEX, FRAGMENT);
                program.setBufferAttribute("aPosition", QUAD, 2);
                int[] names = new int[1];
                GLES20.glGenTextures(1, names, 0);
                texture = names[0];
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
                GlUtil.checkGlError();
            } catch (IOException | RuntimeException | GlUtil.GlException error) {
                close();
                throw error;
            }
        }

        private int textureWidth, textureHeight;

        void upload(Bitmap bitmap) throws GlUtil.GlException {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture);
            boolean rgba = bitmap.getConfig() == Bitmap.Config.ARGB_8888;
            if (rgba && textureWidth == bitmap.getWidth() && textureHeight == bitmap.getHeight()) {
                // Streaming an unchanged texture layout does not require reallocating GL storage.
                GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, bitmap);
            } else {
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0);
                textureWidth = rgba ? bitmap.getWidth() : 0;
                textureHeight = rgba ? bitmap.getHeight() : 0;
            }
            float scale = Math.max(width / (float) bitmap.getWidth(), height / (float) bitmap.getHeight());
            program.setFloatsUniform("uCrop", new float[]{
                    width / (bitmap.getWidth() * scale), height / (bitmap.getHeight() * scale)});
            GlUtil.checkGlError();
        }

        void draw(long timestampNs) throws IOException, GlUtil.GlException {
            GLES20.glViewport(0, 0, width, height);
            program.use();
            program.setSamplerTexIdUniform("uPicture", texture, 0);
            program.bindAttributesAndUniforms();
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
            GlUtil.checkGlError();
            check(EGLExt.eglPresentationTimeANDROID(display, surface, timestampNs)
                    && EGL14.eglSwapBuffers(display, surface));
        }

        @Override public void close() {
            if (display == EGL14.EGL_NO_DISPLAY) {
                return;
            }
            if (program != null) {
                try {
                    program.delete();
                } catch (GlUtil.GlException ignored) { }
            }
            if (texture != 0) {
                GLES20.glDeleteTextures(1, new int[]{texture}, 0);
            }
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
            if (surface != EGL14.EGL_NO_SURFACE) {
                EGL14.eglDestroySurface(display, surface);
            }
            if (context != EGL14.EGL_NO_CONTEXT) {
                EGL14.eglDestroyContext(display, context);
            }
            EGL14.eglReleaseThread();
            EGL14.eglTerminate(display);
        }

        private static void check(boolean succeeded) throws IOException {
            if (!succeeded) {
                throw new IOException(tr("Could not send a frame to the encoder", "Не удалось передать кадр кодировщику"));
            }
        }
    }

    private static final class AudioPackets implements AutoCloseable {
        private final MediaExtractor extractor = new MediaExtractor();
        private final MediaCodec.BufferInfo bufferInfo = new MediaCodec.BufferInfo();
        private final ByteBuffer buffer = ByteBuffer.allocateDirect(128 * 1024);
        private final MediaFormat format;
        private final boolean loop;
        private final long durationUs;
        private final long packetDurationUs;
        private long shiftUs;
        private long lastSourceUs;

        AudioPackets(Context context, AudioSource source) throws IOException {
            loop = source.loop;
            try {
                extractor.setDataSource(context, source.uri, null);
                MediaFormat track = null;
                for (int index = 0; index < extractor.getTrackCount(); index++) {
                    MediaFormat candidate = extractor.getTrackFormat(index);
                    if ("audio/mp4a-latm".equals(candidate.getString(MediaFormat.KEY_MIME))) {
                        extractor.selectTrack(index);
                        track = candidate;
                        break;
                    }
                }
                if (track == null) {
                    throw new IOException("AAC soundtrack unavailable");
                }
                format = track;
                durationUs = track.containsKey(MediaFormat.KEY_DURATION) ? track.getLong(MediaFormat.KEY_DURATION) : 0L;
                packetDurationUs = 1_024_000_000L / Math.max(1, track.getInteger(MediaFormat.KEY_SAMPLE_RATE));
                long startUs = Math.min(Long.MAX_VALUE / 1_000L, source.positionMs) * 1_000L;
                if (loop && durationUs > 0) {
                    startUs %= durationUs;
                }
                shiftUs = -startUs;
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
                while (extractor.getSampleTime() >= 0 && extractor.getSampleTime() < startUs) {
                    extractor.advance();
                }
                if (extractor.getSampleTime() < 0) {
                    throw new IOException("AAC soundtrack ended before recording");
                }
            } catch (IOException | RuntimeException error) {
                extractor.release();
                throw error;
            }
        }

        void writeBefore(MediaMuxer muxer, int track, long horizonUs) throws IOException {
            while (true) {
                long sourceTime = extractor.getSampleTime();
                if (sourceTime < 0) {
                    if (!loop || shiftUs + Math.max(durationUs, lastSourceUs + packetDurationUs) >= horizonUs) {
                        return;
                    }
                    shiftUs += Math.max(durationUs, lastSourceUs + packetDurationUs);
                    extractor.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
                    sourceTime = extractor.getSampleTime();
                    if (sourceTime < 0) {
                        return;
                    }
                }
                long pts = sourceTime + shiftUs;
                if (pts >= horizonUs) {
                    return;
                }
                buffer.clear();
                int bytes = extractor.readSampleData(buffer, 0);
                if (bytes < 0) {
                    throw new IOException(tr("Could not read the audio track", "Не удалось прочитать звуковую дорожку"));
                }
                bufferInfo.set(0, bytes, pts, MediaCodec.BUFFER_FLAG_KEY_FRAME);
                muxer.writeSampleData(track, buffer, bufferInfo);
                lastSourceUs = sourceTime;
                extractor.advance();
            }
        }

        @Override public void close() {
            extractor.release();
        }
    }
}
