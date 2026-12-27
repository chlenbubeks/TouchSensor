package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.DeliveryPlan.Mode.*;
import static com.nodeframe.mobile.RenderJournal.check;

import android.content.Context;
import android.graphics.Matrix;
import android.media.*;
import android.net.Uri;
import android.os.*;

import androidx.media3.common.*;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.container.NalUnitUtil;
import androidx.media3.effect.MatrixTransformation;
import androidx.media3.transformer.*;

import java.io.*;
import java.nio.ByteBuffer;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.BooleanSupplier;

/**
 * HDR10 and HLG stay in Media3's high precision pipeline. The bitmap renderer is never a fallback
 * here.
 */
@androidx.annotation.OptIn(markerClass = UnstableApi.class)
final class WideColorExport {
    private static final int HLG = MediaFormat.COLOR_TRANSFER_HLG,
            PQ = MediaFormat.COLOR_TRANSFER_ST2084;
    private static final int BT2020 = MediaFormat.COLOR_STANDARD_BT2020;

    private WideColorExport() {}

    static int mode(DeliveryPlan.Mode kind) {
        return switch (kind) {
            case HDR10 -> Composition.HDR_MODE_KEEP_HDR;
            case TONE_GL -> Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL;
            case TONE_CODEC -> Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_MEDIACODEC;
            default -> throw Timeline.invalid();
        };
    }

    static boolean isHdr(int primaries, int transfer) {
        return primaries == BT2020 && (transfer == HLG || transfer == PQ);
    }

    static int get(MediaFormat f, String key) {
        return f.containsKey(key) ? f.getInteger(key) : -1;
    }

    // MediaExtractor returns Annex B VPS/SPS/PPS in csd-0. Validate the coded depth,
    // including chroma, even when the platform omits or normalizes KEY_PROFILE.
    static boolean main10(ByteBuffer sequence) {
        if (sequence == null || sequence.remaining() > 1 << 20) return false;
        byte[] bytes = new byte[sequence.remaining()];
        sequence.duplicate().get(bytes);
        for (int i = 0; i + 4 < bytes.length; i++) {
            if (bytes[i] != 0
                    || bytes[i + 1] != 0
                    || bytes[i + 2] != 1
                    || ((bytes[i + 3] & 126) >> 1) != 33) continue;
            int first = i + 3, last = first + 2;
            while (last + 2 < bytes.length
                    && (bytes[last] != 0 || bytes[last + 1] != 0 || bytes[last + 2] != 1)) last++;
            if (last + 2 >= bytes.length) last = bytes.length;
            try {
                NalUnitUtil.H265SpsData sps =
                        NalUnitUtil.parseH265SpsNalUnit(bytes, first, last, null);
                return sps.bitDepthLumaMinus8 == 2
                        && sps.bitDepthChromaMinus8 == 2
                        && sps.profileTierLevel != null
                        && sps.profileTierLevel.generalProfileIdc == 2;
            } catch (RuntimeException broken) {
                return false;
            }
        }
        return false;
    }

    static boolean depth(MediaFormat f) {
        String mime = f.getString(MediaFormat.KEY_MIME);
        if (MimeTypes.VIDEO_H265.equals(mime)) return main10(f.getByteBuffer("csd-0"));
        int profile = get(f, MediaFormat.KEY_PROFILE);
        if (Build.VERSION.SDK_INT < 29) return false;
        if (MimeTypes.VIDEO_VP9.equals(mime))
            return profile == MediaCodecInfo.CodecProfileLevel.VP9Profile2
                    || profile == MediaCodecInfo.CodecProfileLevel.VP9Profile2HDR
                    || profile == MediaCodecInfo.CodecProfileLevel.VP9Profile2HDR10Plus;
        return MimeTypes.VIDEO_AV1.equals(mime)
                && (profile == MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10
                        || profile == MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10HDR10
                        || profile == MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10HDR10Plus);
    }

    static IOException wrongClock() {
        return new IOException(
                tr(
                        "Use constant frame rate HDR footage matching the project FPS and trim to"
                            + " the available frames.",
                        "Проверь, что у HDR-видео постоянный FPS как в проекте и хватает кадров на"
                            + " всю длительность."));
    }

    static IOException unsupported() {
        return new IOException(
                tr(
                        "The device cannot keep the requested HDR profile, resolution or tone map.",
                        "Устройство не сохранило выбранный HDR-профиль, разрешение или"
                            + " преобразование цвета."));
    }

    static int selectTrack(MediaExtractor reader) throws IOException {
        int selected = -1;
        for (int i = 0; i < reader.getTrackCount(); i++) {
            String mime = reader.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
            if (mime != null && mime.startsWith("video/")) {
                if (selected >= 0) throw unsupported();
                selected = i;
            }
        }
        if (selected < 0) throw unsupported();
        reader.selectTrack(selected);
        return selected;
    }

    /**
     * Check presentation order independently of decode order. Avoid trusting an average FPS tag.
     */
    static final class Frames {
        final int first, count, rate;
        final BitSet seen = new BitSet();
        long start = -1, until = -1;

        Frames(int first, int count, int rate) {
            this.first = first;
            this.count = count;
            this.rate = rate;
        }

        void sample(long us) throws IOException {
            if (us < 0 || us > (Long.MAX_VALUE - 500000L) / rate) throw wrongClock();
            long frame = (us * rate + 500000L) / 1000000L - first;
            if (frame < 0 || frame > count) return;
            if (frame == count) {
                until = us;
                return;
            }
            if (Math.abs(us - 1000000L * (frame + first) / rate) > 1000 || seen.get((int) frame))
                throw wrongClock();
            if (frame == 0) start = us;
            seen.set((int) frame);
        }

        void complete() throws IOException {
            if (seen.cardinality() != count) throw wrongClock();
        }
    }

    static final class Input {
        int transfer;
        final EditedMediaItemSequence.Builder sequence = new EditedMediaItemSequence.Builder();

        void add(Context context, WideSource src, DeliveryPlan p, BooleanSupplier stop)
                throws IOException {
            MediaExtractor reader = new MediaExtractor();
            try {
                reader.setDataSource(context, Uri.parse(src.uri), null);
                MediaFormat f = reader.getTrackFormat(selectTrack(reader));
                int transfer = get(f, MediaFormat.KEY_COLOR_TRANSFER);
                if (!isHdr(get(f, MediaFormat.KEY_COLOR_STANDARD), transfer) || !depth(f))
                    throw new IOException(
                            tr(
                                    "Select BT.2020 footage with PQ or HLG and 10-bit video.",
                                    "Выбери 10-битное видео BT.2020 с PQ или HLG."));
                if (this.transfer != 0 && transfer != this.transfer)
                    throw new IOException(
                            tr(
                                    "Use one HDR transfer across cuts, either HLG or PQ.",
                                    "Для всех фрагментов выбери один тип HDR, HLG или PQ."));
                this.transfer = transfer;
                Frames clock = new Frames(src.first, src.count, p.project.frameRate);
                if (src.first > 0)
                    reader.seekTo(p.pts(src.first), MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
                do {
                    check(stop);
                    long us = reader.getSampleTime();
                    if (us < 0) break;
                    if ((reader.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_ENCRYPTED) != 0)
                        throw unsupported();
                    clock.sample(us);
                    if (us > p.pts((long) src.first + src.count) + 2000000L) break;
                } while (reader.advance());
                clock.complete();
                MediaItem.ClippingConfiguration.Builder clip =
                        new MediaItem.ClippingConfiguration.Builder()
                                .setStartPositionUs(clock.start);
                if (clock.until >= 0) clip.setEndPositionUs(clock.until);
                MediaItem item =
                        new MediaItem.Builder()
                                .setUri(src.uri)
                                .setClippingConfiguration(clip.build())
                                .build();
                List<Effect> effects =
                        TopGlEffects.buildSteps(
                                src.steps,
                                p.project.width,
                                p.project.height,
                                src.clip != null && src.clip.optBoolean("fit"),
                                Timeline.f(src.clip,"cropX",.5f),Timeline.f(src.clip,"cropY",.5f));
                sequence.addItem(
                        new EditedMediaItem.Builder(item)
                                .setRemoveAudio(true)
                                .setEffects(new Effects(Collections.emptyList(), effects))
                                .build());
            } finally {
                reader.release();
            }
        }
    }

    static void verify(
            File file, DeliveryPlan p, int transfer, boolean expectAudio, BooleanSupplier stop)
            throws IOException {
        MediaExtractor r = new MediaExtractor();
        try {
            r.setDataSource(file.getAbsolutePath());
            MediaFormat f = r.getTrackFormat(selectTrack(r));
            if (!p.options.codec.mimeType.equals(f.getString(MediaFormat.KEY_MIME))
                    || get(f, MediaFormat.KEY_WIDTH) != p.project.width
                    || get(f, MediaFormat.KEY_HEIGHT) != p.project.height
                    || get(f, MediaFormat.KEY_ROTATION) > 0) throw unsupported();
            int space = get(f, MediaFormat.KEY_COLOR_STANDARD),
                    out = get(f, MediaFormat.KEY_COLOR_TRANSFER);
            if (p.mode == HDR10) {
                if (!isHdr(space, out) || out != transfer || !main10(f.getByteBuffer("csd-0")))
                    throw unsupported();
            } else if (out == HLG
                    || out == PQ
                    || space == BT2020
                    || f.containsKey(MediaFormat.KEY_HDR_STATIC_INFO)) throw unsupported();
            boolean hasAudio = false;
            for (int i = 0; i < r.getTrackCount(); i++)
                if (DeliveryAudio.MIME.equals(r.getTrackFormat(i).getString(MediaFormat.KEY_MIME)))
                    hasAudio = true;
            if (expectAudio != hasAudio)
                throw new IOException(
                        tr(
                                "The audio track changed during export",
                                "При экспорте изменился состав аудиодорожек"));
            Frames clock = new Frames(0, p.frames, p.project.frameRate);
            do {
                check(stop);
                clock.sample(r.getSampleTime());
                if (clock.until >= 0) throw wrongClock();
            } while (r.advance());
            clock.complete();
        } finally {
            r.release();
        }
    }

    static void render(
            Context ctx,
            DeliveryPlan plan,
            File result,
            ExportProgress progress,
            BooleanSupplier stop)
            throws Exception {
        int minimumApi =
                switch (plan.mode) {
                    case HDR10 -> 33;
                    case TONE_CODEC -> 31;
                    case TONE_GL -> 29;
                    default -> throw unsupported();
                };
        if (Build.VERSION.SDK_INT < minimumApi) throw unsupported();
        List<WideSource> items = WideSource.clips(ctx, plan);
        Input video = new Input();
        for (WideSource source : items) video.add(ctx, source, plan, stop);
        ProjectSettings project = plan.project;
        if (plan.mode == HDR10) {
            ColorInfo info =
                    new ColorInfo.Builder()
                            .setColorSpace(C.COLOR_SPACE_BT2020)
                            .setColorRange(C.COLOR_RANGE_LIMITED)
                            .setColorTransfer(
                                    video.transfer == PQ
                                            ? C.COLOR_TRANSFER_ST2084
                                            : C.COLOR_TRANSFER_HLG)
                            .setLumaBitdepth(10)
                            .setChromaBitdepth(10)
                            .build();
            boolean supported = false;
            for (MediaCodecInfo codec :
                    EncoderUtil.getSupportedEncodersForHdrEditing(MimeTypes.VIDEO_H265, info)) {
                MediaCodecInfo.VideoCapabilities caps =
                        codec.getCapabilitiesForType(MimeTypes.VIDEO_H265).getVideoCapabilities();
                if (caps != null
                        && caps.areSizeAndRateSupported(
                                project.width, project.height, project.frameRate)
                        && (plan.options.bitrateBitsPerSecond == 0
                                || caps.getBitrateRange()
                                        .contains(plan.options.bitrateBitsPerSecond)))
                    supported = true;
            }
            if (!supported) throw unsupported();
        }
        File wave = null;
        try {
            EditedMediaItemSequence sound = null;
            List<Effect> effects = new ArrayList<>();
            if (plan.cut != null) {
                TimelineAudio audio = DeliveryAudio.prepare(ctx, plan, stop);
                if (plan.options.includeAudio) {
                    wave = audio.wave(plan.cut, stop);
                    if (wave != null)
                        sound =
                                new EditedMediaItemSequence.Builder(
                                                new EditedMediaItem.Builder(
                                                                MediaItem.fromUri(
                                                                        Uri.fromFile(wave)))
                                                        .setRemoveVideo(true)
                                                        .build())
                                        .build();
                }
                effects.addAll(new WideSource.Motion(plan, audio, items).effects());
            } else if (plan.options.includeAudio && DeliveryAudio.audible(plan.sound)) {
                MediaMetadataRetriever metadata = new MediaMetadataRetriever();
                try {
                    metadata.setDataSource(ctx, Uri.parse(plan.sound.uri));
                    long ms =
                            Long.parseLong(
                                    metadata.extractMetadata(
                                            MediaMetadataRetriever.METADATA_KEY_DURATION));
                    if (ms <= 0) throw new IOException("No audio duration");
                    sound =
                            AdvancedExport.audioSequence(
                                    new AdvancedExport.AudioTrack(
                                            plan.sound.uri, ms, plan.sound.gain, plan.sound.speed),
                                    project.timelineMicros());
                } finally {
                    metadata.release();
                }
            }
            Matrix identity = new Matrix();
            effects.add(
                    (MatrixTransformation)
                            us -> {
                                if (us >= 0)
                                    progress.rendering(
                                            Math.min(
                                                    plan.frames,
                                                    1
                                                            + (us * project.frameRate + 500000)
                                                                    / 1000000L),
                                            plan.frames);
                                return identity;
                            });
            EditedMediaItemSequence videoTrack = video.sequence.build();
            Composition.Builder builder =
                    sound == null
                            ? new Composition.Builder(videoTrack)
                            : new Composition.Builder(videoTrack, sound);
            Composition comp =
                    builder.setHdrMode(mode(plan.mode))
                            .setEffects(new Effects(Collections.emptyList(), effects))
                            .build();
            transcode(ctx, plan, comp, result, stop);
            progress.phase(ExportProgress.Phase.ENCODING);
            verify(result, plan, video.transfer, sound != null, stop);
        } finally {
            if (wave != null) wave.delete();
        }
    }

    private static void transcode(
            Context app, DeliveryPlan p, Composition comp, File file, BooleanSupplier stop)
            throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Exception> failure = new AtomicReference<>();
        HandlerThread thread = new HandlerThread("TouchSensor-HDR");
        thread.start();
        Handler h = new Handler(thread.getLooper());
        Transformer[] active = new Transformer[1];
        try {
            h.post(
                    () -> {
                        try {
                            check(stop);
                            VideoEncoderSettings.Builder video = new VideoEncoderSettings.Builder();
                            if (p.options.bitrateBitsPerSecond > 0)
                                video.setBitrate(p.options.bitrateBitsPerSecond);
                            DefaultEncoderFactory factory =
                                    new DefaultEncoderFactory.Builder(app)
                                            .setEnableFallback(false)
                                            .setRequestedVideoEncoderSettings(video.build())
                                            .build();
                            active[0] =
                                    new Transformer.Builder(app)
                                            .setLooper(h.getLooper())
                                            .setEncoderFactory(factory)
                                            .setAudioMimeType(MimeTypes.AUDIO_AAC)
                                            .setVideoMimeType(p.options.codec.mimeType)
                                            .setPortraitEncodingEnabled(
                                                    p.project.width < p.project.height)
                                            .setUsePlatformDiagnostics(false)
                                            .addListener(
                                                    new Transformer.Listener() {
                                                        @Override
                                                        public void onCompleted(
                                                                Composition c,
                                                                ExportResult result) {
                                                            if (result.videoFrameCount != p.frames)
                                                                failure.compareAndSet(
                                                                        null, wrongClock());
                                                            active[0] = null;
                                                            done.countDown();
                                                        }

                                                        @Override
                                                        public void onError(
                                                                Composition c,
                                                                ExportResult r,
                                                                ExportException e) {
                                                            failure.set(
                                                                    new IOException(
                                                                            unsupported()
                                                                                            .getMessage()
                                                                                    + " · "
                                                                                    + e
                                                                                            .getErrorCodeName(),
                                                                            e));
                                                            active[0] = null;
                                                            done.countDown();
                                                        }

                                                        @Override
                                                        public void onFallbackApplied(
                                                                Composition c,
                                                                TransformationRequest wanted,
                                                                TransformationRequest fallback) {
                                                            if (fallback.hdrMode != wanted.hdrMode
                                                                    || !Objects.equals(
                                                                            fallback.videoMimeType,
                                                                            wanted.videoMimeType)) {
                                                                failure.set(unsupported());
                                                                done.countDown();
                                                            }
                                                        }
                                                    })
                                            .build();
                            active[0].start(comp, file.getAbsolutePath());
                        } catch (Exception error) {
                            failure.set(error);
                            done.countDown();
                        }
                    });
            while (!done.await(200, TimeUnit.MILLISECONDS)) {
                check(stop);
                if (!thread.isAlive()) throw unsupported();
            }
            if (failure.get() != null) throw failure.get();
        } finally {
            h.post(
                    () -> {
                        try {
                            if (active[0] != null) active[0].cancel();
                        } finally {
                            thread.quitSafely();
                        }
                    });
            thread.join(10000);
            if (thread.isAlive()) thread.quitSafely();
        }
    }
}
