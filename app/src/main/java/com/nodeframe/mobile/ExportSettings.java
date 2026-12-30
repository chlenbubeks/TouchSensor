package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import androidx.media3.common.MimeTypes;

public final class ExportSettings {
    public enum Codec {
        H264("H.264", MimeTypes.VIDEO_H264),
        H265("H.265", MimeTypes.VIDEO_H265);

        public final String label;
        final String mimeType;

        Codec(String label, String mimeType) {
            this.label = label;
            this.mimeType = mimeType;
        }
    }

    public static final long DEFAULT_STILL_DURATION_MS = 5_000L;
    public static final int DEFAULT_STILL_FRAME_RATE = 30;
    public static final ExportSettings DEFAULT = new ExportSettings(
            0, 0, 0, Codec.H264, 0, true, DEFAULT_STILL_DURATION_MS);

    public final int width;
    public final int height;
    public final int frameRate;
    public final Codec codec;
    public final int bitrateBitsPerSecond;
    public final boolean includeAudio;
    public final long stillDurationMs;
    public final boolean optimized;
    public final boolean suspendNodePreviews;
    public final boolean turbo, copySource;

    public ExportSettings(int width, int height, int frameRate, Codec codec,
                          int bitrateBitsPerSecond, boolean includeAudio, long stillDurationMs) {
        this(width, height, frameRate, codec, bitrateBitsPerSecond, includeAudio, stillDurationMs, true, true);
    }

    public ExportSettings(int width, int height, int frameRate, Codec codec, int bitrateBitsPerSecond,
                          boolean includeAudio, long stillDurationMs, boolean optimized, boolean suspendNodePreviews) {
        this(width, height, frameRate, codec, bitrateBitsPerSecond, includeAudio, stillDurationMs,
                optimized, suspendNodePreviews, false);
    }

    public ExportSettings(int width, int height, int frameRate, Codec codec, int bitrateBitsPerSecond,
                          boolean includeAudio, long stillDurationMs, boolean optimized, boolean suspendNodePreviews,
                          boolean turbo) {
        this(width,height,frameRate,codec,bitrateBitsPerSecond,includeAudio,stillDurationMs,optimized,
                suspendNodePreviews,turbo,bitrateBitsPerSecond==0);
    }

    ExportSettings(int width,int height,int frameRate,Codec codec,int bitrateBitsPerSecond,
            boolean includeAudio,long stillDurationMs,boolean optimized,boolean suspendNodePreviews,
            boolean turbo,boolean copySource) {
        this.copySource=copySource;
        if ((width != 0 || height != 0)
                && (width < 2 || height < 2 || width % 2 != 0 || height % 2 != 0)) {
            throw new IllegalArgumentException(tr("Width and height must be positive even numbers", "Ширина и высота должны быть положительными чётными числами"));
        }
        if (frameRate < 0 || bitrateBitsPerSecond < 0 || codec == null) {
            throw new IllegalArgumentException(tr("Check the frame rate, bitrate, and codec settings", "Проверьте настройки FPS, битрейта и кодека"));
        }
        if (stillDurationMs < 1 || stillDurationMs > Long.MAX_VALUE / 1_000L) {
            throw new IllegalArgumentException(tr("Enter a positive image duration", "Укажите положительную длительность изображения"));
        }
        this.width = width;
        this.height = height;
        this.frameRate = frameRate;
        this.codec = codec;
        this.bitrateBitsPerSecond = bitrateBitsPerSecond;
        this.includeAudio = includeAudio;
        this.stillDurationMs = stillDurationMs;
        this.optimized = optimized;
        this.suspendNodePreviews = suspendNodePreviews;
        this.turbo = turbo;
    }

    public boolean hasCustomSize() {
        return width != 0;
    }

    public boolean useOptimizedProcessing() {
        return optimized || turbo;
    }
}
