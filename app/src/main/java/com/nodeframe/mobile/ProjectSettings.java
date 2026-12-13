package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import org.json.JSONException;
import org.json.JSONObject;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.Objects;

/** Project dimensions and timing independent of the display unit used to edit duration. */
public final class ProjectSettings {
    public enum DurationUnit { FRAMES, SECONDS }

    public static final int MAX_DURATION_FRAMES = Integer.MAX_VALUE;
    public static final ProjectSettings DEFAULT = new ProjectSettings(1280, 720, 30, DurationUnit.FRAMES, "150");

    public final int width;
    public final int height;
    public final int frameRate;
    public final DurationUnit durationUnit;
    private final long frames;
    private final BigDecimal authoredSeconds;

    public ProjectSettings(int width, int height, int frameRate, DurationUnit durationUnit, String duration) {
        this(width, height, frameRate, durationUnit, durationUnit, parseDuration(duration));
    }

    private ProjectSettings(int width, int height, int frameRate, DurationUnit display,
                            DurationUnit authoredUnit, BigDecimal duration) {
        validateResolution(width, height);
        if (frameRate < 1) {
            throw new IllegalArgumentException(tr("Enter a positive whole number for FPS",
                    "Укажите положительное целое значение FPS"));
        }
        if (duration.signum() <= 0) {
            throw new IllegalArgumentException(tr("Duration must be greater than zero",
                    "Длительность должна быть больше нуля"));
        }
        this.width = width;
        this.height = height;
        this.frameRate = frameRate;
        this.durationUnit = Objects.requireNonNull(display);
        authoredSeconds = authoredUnit == DurationUnit.SECONDS ? duration.stripTrailingZeros() : null;
        frames = frameCount(duration, frameRate, authoredUnit);
    }

    private static void validateResolution(int width, int height) {
        if (width < 2 || height < 2 || width % 2 != 0 || height % 2 != 0) {
            throw new IllegalArgumentException(tr("Width and height must be positive even numbers",
                    "Ширина и высота должны быть положительными чётными числами"));
        }
    }

    private ProjectSettings(ProjectSettings existing, int width, int height, DurationUnit durationUnit) {
        validateResolution(width, height);
        this.width = width;
        this.height = height;
        this.frameRate = existing.frameRate;
        this.durationUnit = Objects.requireNonNull(durationUnit);
        this.frames = existing.frames;
        this.authoredSeconds = existing.authoredSeconds;
    }

    int[] previewSize(int longestEdge) {
        double scale = Math.min(1d, longestEdge / (double) Math.max(width, height));
        return new int[]{Math.max(1, (int) Math.round(width * scale)),
                Math.max(1, (int) Math.round(height * scale))};
    }

    public long durationFrames() {
        return frames;
    }

    public long durationMicros() {
        if (authoredSeconds == null) {
            return timelineMicros();
        }
        BigDecimal microseconds = authoredSeconds.scaleByPowerOfTen(6);
        return microseconds.compareTo(BigDecimal.ONE) <= 0
                ? 1L : microseconds.setScale(0, RoundingMode.CEILING).longValueExact();
    }

    long timelineMicros() {
        return (frames * 1_000_000L + frameRate - 1L) / frameRate;
    }

    public String durationText() {
        if (durationUnit == DurationUnit.FRAMES) return Long.toString(frames);
        BigDecimal seconds = authoredSeconds == null
                // Round down so a seconds field reopened as text still rounds up to the same frame count.
                ? BigDecimal.valueOf(frames).divide(BigDecimal.valueOf(frameRate), 12, RoundingMode.DOWN)
                : authoredSeconds;
        return decimalText(seconds);
    }

    public ProjectSettings withDurationUnit(DurationUnit unit) {
        return unit == durationUnit ? this : new ProjectSettings(this, width, height, unit);
    }

    ProjectSettings withResolution(int width, int height) {
        return this.width == width && this.height == height
                ? this : new ProjectSettings(this, width, height, durationUnit);
    }

    JSONObject toJson() throws JSONException {
        JSONObject saved = new JSONObject();
        saved.put("width", width);
        saved.put("height", height);
        saved.put("fps", frameRate);
        saved.put("durationUnit", durationUnit.name());
        saved.put("durationFrames", frames);
        if (authoredSeconds != null) saved.put("durationSeconds", decimalText(authoredSeconds));
        return saved;
    }

    static ProjectSettings fromJson(JSONObject saved) {
        if (saved == null) return DEFAULT;
        try {
            int width = readInteger(saved, "width", DEFAULT.width);
            int height = readInteger(saved, "height", DEFAULT.height);
            int fps = readInteger(saved, "fps", DEFAULT.frameRate);
            DurationUnit unit = DurationUnit.valueOf(saved.optString("durationUnit", DEFAULT.durationUnit.name())
                    .toUpperCase(Locale.ROOT));
            DurationUnit authoredUnit = saved.has("durationSeconds") ? DurationUnit.SECONDS : DurationUnit.FRAMES;
            String value = authoredUnit == DurationUnit.SECONDS ? saved.optString("durationSeconds", "")
                    : saved.optString("durationFrames", Long.toString(DEFAULT.frames));
            return new ProjectSettings(width, height, fps, unit, authoredUnit, parseDuration(value));
        } catch (IllegalArgumentException | ArithmeticException invalid) {
            throw new IllegalArgumentException(tr("Check the project resolution, FPS, and duration",
                    "Проверьте разрешение, FPS и длительность проекта"), invalid);
        }
    }

    private static int readInteger(JSONObject saved, String key, int fallback) {
        return saved.has(key) ? new BigDecimal(saved.optString(key, "")).intValueExact() : fallback;
    }

    private static BigDecimal parseDuration(String duration) {
        try {
            return new BigDecimal(duration == null ? "" : duration.trim().replace(',', '.'));
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException(tr("Enter a number for the project duration",
                    "Укажите длительность проекта числом"), invalid);
        }
    }

    private static long frameCount(BigDecimal duration, int fps, DurationUnit unit) {
        BigDecimal count = unit == DurationUnit.SECONDS ? duration.multiply(BigDecimal.valueOf(fps)) : duration;
        if (count.compareTo(BigDecimal.valueOf(MAX_DURATION_FRAMES)) > 0) {
            throw new IllegalArgumentException(tr("Too many frames for the project timeline",
                    "Слишком много кадров для шкалы проекта"));
        }
        if (unit == DurationUnit.SECONDS && count.compareTo(BigDecimal.ONE) <= 0) return 1L;
        try {
            return count.setScale(0, unit == DurationUnit.SECONDS ? RoundingMode.CEILING : RoundingMode.UNNECESSARY)
                    .longValueExact();
        } catch (ArithmeticException invalid) {
            throw new IllegalArgumentException(tr("Enter a whole number of frames", "Укажите целое число кадров"),
                    invalid);
        }
    }

    private static String decimalText(BigDecimal seconds) {
        BigDecimal normalized = seconds.stripTrailingZeros();
        return normalized.scale() > 12 ? normalized.toString() : normalized.toPlainString();
    }

    @Override public boolean equals(Object other) {
        if (!(other instanceof ProjectSettings)) return false;
        ProjectSettings settings = (ProjectSettings) other;
        return width == settings.width && height == settings.height && frameRate == settings.frameRate
                && durationUnit == settings.durationUnit && frames == settings.frames
                && Objects.equals(authoredSeconds, settings.authoredSeconds);
    }

    @Override public int hashCode() {
        return Objects.hash(width, height, frameRate, durationUnit, frames, authoredSeconds);
    }
}
