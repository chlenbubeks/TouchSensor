package com.nodeframe.mobile;

import android.content.Context;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import java.io.IOException;
import java.util.BitSet;
import java.util.function.BooleanSupplier;

/** Prove that one unedited video has the same presentation clock as the project.
 * Never infer this from average FPS. An extra, missing or duplicate sample rejects
 * the entire route, including clips with an edit list or irregular leading PTS. */
final class SurfaceExport {
    private SurfaceExport() {}
    private static final int MAX_SAMPLES = 216_000;

    static boolean supports(GraphDocument.RenderPlan plan) {
        if (plan == null || plan.program != null || plan.sourceType != GraphDocument.Type.VIDEO
                || plan.uri == null || !plan.uri.startsWith("content://")) return false;
        for (GraphDocument.Step step : plan.steps()) {
            switch (step.type) {
                case LEVEL:
                    if (step.safeValue(3) != 1 || step.safeValue(2) <= 0) return false;
                    break;
                case INVERT:
                    if (TopEffects.choice(step,4,1,0) != 0) return false;
                    break;
                case BLUR:
                    if (TopEffects.choice(step,3,3,0) == 3 || TopEffects.parameter(step,1,-1) > 1280) return false;
                    break;
                case PIXELATE:
                    if (TopEffects.parameter(step,1,-1) > 2560) return false;
                    break;
                default: return false;
            }
        }
        return true;
    }

    static final class Clock {
        private final int rate, frames;
        private final BitSet seen = new BitSet();
        Clock(int rate, int frames) { this.rate = rate; this.frames = frames; }
        boolean accept(long us) {
            if (us < 0 || rate < 1 || rate > 240 || us > (long)frames * 1_000_000L / rate + 1) return false;
            long index = (us * rate + 500_000L) / 1_000_000L;
            if (index >= frames || Math.abs(us - index * 1_000_000L / rate) > 1
                    || seen.get((int)index)) return false;
            seen.set((int)index);
            return true;
        }
        boolean complete() { return seen.cardinality() == frames; }
    }
    private static int field(MediaFormat fmt, String key, int absent) {
        return fmt.containsKey(key) ? fmt.getInteger(key) : absent;
    }
    private static boolean sameSdrFrame(MediaFormat fmt, ProjectSettings project, String targetCodec) {
        String codec = fmt.getString(MediaFormat.KEY_MIME);
        return ("video/avc".equals(codec) || "video/hevc".equals(codec))
                && field(fmt, MediaFormat.KEY_WIDTH, 0) == project.width
                && field(fmt, MediaFormat.KEY_HEIGHT, 0) == project.height
                && field(fmt, MediaFormat.KEY_ROTATION, 0) == 0
                && field(fmt, "sar-width", 1) == field(fmt, "sar-height", 1)
                && field(fmt, "crop-left", 0) == 0 && field(fmt, "crop-top", 0) == 0
                && field(fmt, "crop-right", project.width - 1) == project.width - 1
                && field(fmt, "crop-bottom", project.height - 1) == project.height - 1
                && (targetCodec!=null ? targetCodec.equals(codec) && VideoStreamReader.supports(fmt)
                    : field(fmt, MediaFormat.KEY_COLOR_STANDARD, 0) == MediaFormat.COLOR_STANDARD_BT709
                && field(fmt, MediaFormat.KEY_COLOR_TRANSFER, 0) == MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
                && !fmt.containsKey(MediaFormat.KEY_HDR_STATIC_INFO)
                && fmt.containsKey(MediaFormat.KEY_DURATION)
                && fmt.getLong(MediaFormat.KEY_DURATION) > 0
                && Math.abs(fmt.getLong(MediaFormat.KEY_DURATION) - project.timelineMicros()) <= (targetCodec==null ? 2 : 1000);
    }

    static boolean matches(Context context, GraphDocument.RenderPlan plan, ProjectSettings project,
                           BooleanSupplier cancelled) {
        return supports(plan) && inspect(context,plan.uri,null,project,cancelled);
    }

    static boolean copyable(Context context,String uri,ExportSettings settings,ProjectSettings project,
                            BooleanSupplier cancelled){
        return uri!=null && settings.copySource && settings.useOptimizedProcessing()
                && inspect(context,uri,settings.codec.mimeType,project,cancelled);
    }

    private static boolean inspect(Context context,String uri,String target,ProjectSettings project,
                                   BooleanSupplier cancelled) {
        if (project == null || project.durationFrames() > MAX_SAMPLES
                || project.frameRate > 240 || cancelled.getAsBoolean()) return false;
        MediaExtractor extractor = null;
        try {
            extractor = new MediaExtractor();
            extractor.setDataSource(context, Uri.parse(uri), null);
            int track = -1;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat format = extractor.getTrackFormat(i);
                String mime = format.getString(MediaFormat.KEY_MIME);
                if (mime == null || !mime.startsWith("video/")) continue;
                if (track >= 0 || !sameSdrFrame(format, project,target)) return false;
                track = i;
            }
            if (track < 0) return false;
            extractor.selectTrack(track);
            if(target!=null && (extractor.getSampleTime()!=0 ||
                    (extractor.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC)==0))return false;
            Clock clock = new Clock(project.frameRate, (int)project.durationFrames());
            long start = System.nanoTime();
            do {
                if (cancelled.getAsBoolean() || System.nanoTime() - start > 2_000_000_000L
                        || (extractor.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_ENCRYPTED) != 0
                        || !clock.accept(extractor.getSampleTime())) return false;
            } while (extractor.advance());
            return clock.complete();
        } catch (IOException | RuntimeException unsupported) {
            return false;
        } finally {
            if (extractor != null) try { extractor.release(); } catch (RuntimeException ignored) {}
        }
    }
}
