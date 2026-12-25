package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.SystemClock;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

final class ValueSignals implements AutoCloseable {
    private static final int CHANNELS = 6;
    private static final float[] ZERO = new float[CHANNELS];
    private final Context context;
    private final LiveInputs devices;
    private final Map<String, AudioFile> files = new LinkedHashMap<>(4, .75f, true);
    private final Map<String, Counter> counters = new HashMap<>();
    private final Map<String, Oscillator> oscillators = new HashMap<>();
    private final Map<String, Analysis> analyses = new HashMap<>();

    ValueSignals(Context context, LiveInputs devices) {
        this.context = context;
        this.devices = devices;
    }

    float[] evaluate(GraphDocument.Step step, float[] first, float[] second, String uri, long ms) {
        return evaluate(null, step, first, second, uri, ms);
    }

    float[] evaluate(String nodeId, GraphDocument.Step step, float[] first, float[] second, String uri, long ms) {
        return evaluate(nodeId, step, first, second, null, uri, ms);
    }

    float[] evaluate(String nodeId, GraphDocument.Step step, float[] first, float[] second, float[] third,
                     String uri, long ms) {
        return evaluate(nodeId, step, first, second, third, uri, ms, -1, 0);
    }

    float[] evaluate(String nodeId, GraphDocument.Step step, float[] first, float[] second, float[] third,
                     String uri, long ms, long projectFrame, double projectRate) {
        switch (step.type) {
            case MATH_GYRO: return PhoneMotion.INSTANCE.sample(nodeId,step);
            case MATH_PAD: return new float[]{step.value(0),step.value(1),0,0,0,0};
            case MATH_CONSTANT:
                float[] constants = new float[CHANNELS];
                for (int index = 0; index < CHANNELS; index++) constants[index] = step.value(index);
                return constants;
            case MATH_NULL:
                return first == null ? one(step.value(0)) : first;
            case MATH_OP:
                return math(step, first, second);
            case MATH_RANGE:
                return range(step, first);
            case MATH_CLAMP:
                return clamp(step, first);
            case MATH_QUANTIZE:
                return quantize(step, first);
            case MATH_LOGIC:
                return logic(step, first, second);
            case MATH_COMPARE:
                return compare(step, first, second);
            case MATH_TRIG:
                return trig(step, first);
            case MATH_MIX:
                return mix(step, first, second, third);
            case MATH_RANDOM:
                return random(step, seconds(ms, projectFrame, projectRate));
            case MATH_TIMELINE:
                return timeline(step, ms, projectFrame, projectRate);
            case MATH_BEAT:
                return Rhythm.beat(step, seconds(ms, projectFrame, projectRate));
            case MATH_SEQUENCER:
                return Rhythm.sequencer(step, first, seconds(ms, projectFrame, projectRate));
            case MATH_ANIMATION:
                double frame = AnimationCurve.position(step, first, ms, projectFrame, projectRate);
                return one(step.curve.sample(frame, Math.round(step.value(0)), Math.round(step.value(1))));
            case LFO:
            case AUDIO_LFO:
                return one(lfo(nodeId, step, first, second, ms));
            case AUDIO_IN:
                return step.value(1) < .5f || devices == null ? ZERO : gain(devices.microphone(), step.value(0));
            case AUDIO_FILE:
                if (uri == null || step.value(2) < .5f) return ZERO;
                AudioFile file = files.get(uri);
                if (file == null) {
                    try {
                        file = new AudioFile(context, Uri.parse(uri));
                        files.put(uri, file);
                        if (files.size() > 3) files.remove(files.keySet().iterator().next()).close();
                    } catch (IOException | RuntimeException unsupported) {
                        return ZERO;
                    }
                }
                return gain(file.sample((long) Math.max(0, ms * (double) GraphDocument.clipAudioSpeed(step.value(1)))),
                        step.value(0));
            case AUDIO_ANALYZE:
                return analyze(nodeId, step, first, ms);
            case AUDIO_NULL:
                return first == null ? ZERO : first;
            case AUDIO_COUNT:
                return one(count(nodeId, step, first, second, third, ms));
            case AUDIO_OUT:
                if (first == null || step.value(1) >= .5f || step.value(2) < .5f) return ZERO;
                return gain(first, Math.max(0f, Math.min(1f, step.value(0))));
            default:
                return ZERO;
        }
    }

    private double lfo(String nodeId, GraphDocument.Step step, float[] octave, float[] resetInput, long ms) {
        double frequency = step.value(1) * Math.pow(2d, Math.max(-24d, Math.min(24d, sample(octave, 0, 0))));
        double phase = fraction(ms / 1000d * frequency);
        boolean resetHigh = sample(resetInput, 0, 0) > 0;
        int condition = Math.round(step.value(6));
        boolean hold = step.value(7) >= .5f || holdsReset(resetInput, resetHigh, condition);
        if (nodeId != null) {
            Oscillator state = oscillators.computeIfAbsent(nodeId, ignored -> new Oscillator());
            boolean continuing = state.time != Long.MIN_VALUE && ms >= state.time;
            if (hold || (continuing && state.held)
                    || resetCrossing(resetInput, resetHigh, continuing && state.resetHigh, condition)) {
                phase = 0;
            } else if (continuing) {
                phase = fraction(state.phase + (ms - (double) state.time) / 1000d * state.frequency);
            }
            state.phase = phase;
            state.frequency = frequency;
            state.time = ms;
            state.resetHigh = resetHigh;
            state.held = hold;
        }
        if (hold) return 0;
        double period = fraction(phase + step.value(4));
        double peak = .5d + Math.max(-.999d, Math.min(.999d, step.value(5))) * .5d;
        double wave;
        switch (Math.round(step.value(0))) {
            case 1: wave = period < peak ? 2 * period / peak - 1 : 1 - 2 * (period - peak) / (1 - peak); break;
            case 2: wave = period * 2 - 1; break;
            case 3: wave = period < peak ? 1 : -1; break;
            case 4: wave = period; break;
            case 5:
                double distance = period - peak;
                wave = Math.exp(-18d * distance * distance);
                break;
            default: wave = Math.sin(period * Math.PI * 2);
        }
        return step.value(3) + step.value(2) * wave;
    }

    private double count(String nodeId, GraphDocument.Step step, float[] input, float[] resetInput,
                         float[] incrementInput, long ms) {
        double initial = step.value(1);
        if (nodeId == null) {
            return initial;
        }
        Counter state = counters.computeIfAbsent(nodeId, ignored -> new Counter());
        boolean hasSignal = input != null;
        boolean continued = state.time != Long.MIN_VALUE && ms >= state.time;
        double threshold = step.value(0);
        boolean split = step.value(8) >= .5f;
        double current = sample(input, 0, 0);
        boolean high = hasSignal && (split ? continued && state.high
                ? current >= Math.min(threshold, step.value(9)) : current > threshold : current >= threshold);
        boolean resetHigh = sample(resetInput, 0, 0) > 0;
        int condition = Math.round(step.value(11));
        boolean reset = step.value(7) >= .5f || holdsReset(resetInput, resetHigh, condition)
                || resetCrossing(resetInput, resetHigh, continued && state.resetHigh, condition);
        if (reset || !continued) {
            state.value = initial;
            state.lastCountTime = Long.MIN_VALUE;
        } else if (ms == state.time) {
            return representableCount(state.value);
        } else if (state.hasSignal && hasSignal && state.high != high) {
            int edge = Math.round(step.value(3));
            double delay = Math.max(0d, step.value(10)) * 1000d;
            boolean ready = state.lastCountTime == Long.MIN_VALUE || ms - (double) state.lastCountTime >= delay;
            if (ready && (edge == 2 || (high ? edge != 1 : edge == 1))) {
                state.value = limitCount(state.value + sample(incrementInput, 0, step.value(2)), step);
                state.lastCountTime = ms;
            }
        }
        state.time = ms;
        state.hasSignal = hasSignal;
        state.high = high;
        state.resetHigh = resetHigh;
        return representableCount(state.value);
    }

    private static double limitCount(double value, GraphDocument.Step step) {
        int mode = Math.round(step.value(4));
        if (mode != 1 && mode != 2) {
            return value;
        }
        double lower = Math.min(step.value(5), step.value(6));
        double upper = Math.max(step.value(5), step.value(6));
        if (mode == 2) {
            if (value < lower) return upper;
            if (value > upper) return lower;
            return value;
        }
        return Math.max(lower, Math.min(upper, value));
    }

    private static double representableCount(double value) {
        return Math.max(-Float.MAX_VALUE, Math.min(Float.MAX_VALUE, value));
    }

    private static final class Counter {
        double value;
        long time = Long.MIN_VALUE;
        long lastCountTime = Long.MIN_VALUE;
        boolean hasSignal;
        boolean high;
        boolean resetHigh;
    }

    private static final class Oscillator {
        double phase;
        double frequency;
        long time = Long.MIN_VALUE;
        boolean resetHigh;
        boolean held;
    }

    private static final class Analysis {
        float[] values;
        long time;
    }

    private static boolean holdsReset(float[] input, boolean high, int condition) {
        return input != null && (condition == 1 && high || condition == 3 && !high);
    }

    private static boolean resetCrossing(float[] input, boolean high, boolean previousHigh, int condition) {
        return input != null && (condition == 0 && high && !previousHigh
                || condition == 2 && !high && previousHigh);
    }

    private static double fraction(double value) {
        return value - Math.floor(value);
    }

    private static float[] math(GraphDocument.Step step, float[] first, float[] second) {
        int combine = Math.round(step.value(0));
        int preOperation = Math.round(step.value(6));
        int postOperation = Math.round(step.value(7));
        int integer = Math.round(step.value(8));
        float[] channels = new float[CHANNELS];
        for (int index = 0; index < channels.length; index++) {
            double a = unary(preOperation, sample(first, index, index == 0 ? step.value(1) : 0));
            double b = unary(preOperation, sample(second, index, index == 0 ? step.value(2) : 0));
            double combined = unary(postOperation, math(combine, a, b));
            double output = (combined + step.value(3)) * step.value(4) + step.value(5);
            switch (integer) {
                case 1: output = Math.floor(output); break;
                case 2: output = Math.ceil(output); break;
                case 3: output = Math.floor(output + .5d); break;
                default: break;
            }
            channels[index] = finite(output);
        }
        return channels;
    }

    private static double unary(int operation, double value) {
        switch (operation) {
            case 1: return -value;
            case 2: return Math.abs(value);
            case 3: return Math.sqrt(value);
            case 4: return value * value;
            case 5: return value == 0 ? 0 : 1d / value;
            default: return value;
        }
    }

    private static float[] range(GraphDocument.Step step, float[] input) {
        double from = step.value(0), to = step.value(1);
        int outside = Math.round(step.value(4));
        float[] channels = new float[CHANNELS];
        for (int index = 0; index < channels.length; index++) {
            double value = sample(input, index, index == 0 ? step.value(5) : 0);
            double amount = to == from ? 0 : (value - from) / (to - from);
            if (amount < 0d || amount > 1d) {
                switch (outside) {
                    case 2: amount = fraction(amount); break;
                    case 3: amount = 1d - Math.abs(fraction(amount * .5d) * 2d - 1d); break;
                    default:
                        if (outside >= 1) amount = Math.max(0d, Math.min(1d, amount));
                        break;
                }
            }
            channels[index] = finite(step.value(2) + (step.value(3) - (double) step.value(2)) * amount);
        }
        return channels;
    }

    private static float[] clamp(GraphDocument.Step step, float[] input) {
        float low = Math.min(step.value(0), step.value(1));
        float high = Math.max(step.value(0), step.value(1));
        float[] channels = new float[CHANNELS];
        for (int index = 0; index < channels.length; index++) {
            float value = sample(input, index, index == 0 ? step.value(2) : 0f);
            channels[index] = Math.max(low, Math.min(high, value));
        }
        return channels;
    }

    private static float[] quantize(GraphDocument.Step step, float[] input) {
        double spacing = Math.abs((double) step.value(0));
        if (spacing == 0) return input == null ? one(step.value(3)) : input;
        double origin = step.value(1) % spacing;
        int mode = Math.round(step.value(2));
        float[] channels = new float[CHANNELS];
        for (int index = 0; index < channels.length; index++) {
            double value = sample(input, index, index == 0 ? step.value(3) : 0f);
            double offset = (value % spacing - origin) % spacing;
            if (offset < 0d) offset += spacing;
            double delta = switch (mode) {
                case 1 -> -offset;
                case 2 -> offset == 0d ? 0d : spacing - offset;
                default -> offset < spacing * .5d ? -offset : spacing - offset;
            };
            channels[index] = boundedSignal(value + delta);
        }
        return channels;
    }

    private static float[] logic(GraphDocument.Step step, float[] first, float[] second) {
        int operation = Math.round(step.value(0));
        double threshold = Math.max(0d, step.value(1));
        float[] channels = new float[CHANNELS];
        for (int index = 0; index < channels.length; index++) {
            boolean a = Math.abs(sample(first, index, index == 0 ? step.value(2) : 0f)) > threshold;
            boolean b = Math.abs(sample(second, index, index == 0 ? step.value(3) : 0f)) > threshold;
            boolean output = switch (operation) {
                case 1 -> a || b;
                case 2 -> a ^ b;
                case 3 -> !(a && b);
                case 4 -> !(a || b);
                case 5 -> !a;
                default -> a && b;
            };
            channels[index] = output ? 1f : 0f;
        }
        return channels;
    }

    private static float[] compare(GraphDocument.Step step, float[] first, float[] second) {
        int comparison = Math.round(step.value(0));
        double tolerance = Math.abs((double) step.value(1));
        float[] channels = new float[CHANNELS];
        for (int index = 0; index < channels.length; index++) {
            double a = sample(first, index, index == 0 ? step.value(2) : 0f);
            double b = sample(second, index, index == 0 ? step.value(3) : 0f);
            double difference = a - b;
            boolean output = switch (comparison) {
                case 1 -> Math.abs(difference) > tolerance;
                case 2 -> difference < -tolerance;
                case 3 -> difference <= tolerance;
                case 4 -> difference > tolerance;
                case 5 -> difference >= -tolerance;
                default -> Math.abs(difference) <= tolerance;
            };
            channels[index] = output ? 1f : 0f;
        }
        return channels;
    }

    private static float[] trig(GraphDocument.Step step, float[] input) {
        int operation = Math.round(step.value(0));
        boolean degrees = step.value(1) >= .5f;
        boolean inverse = operation >= 3 && operation <= 5;
        float[] channels = new float[CHANNELS];
        for (int index = 0; index < channels.length; index++) {
            double value = sample(input, index, index == 0 ? step.value(2) : 0f);
            if (!inverse && degrees) value = Math.toRadians(Math.IEEEremainder(value, 360d));
            double output = switch (operation) {
                case 1 -> Math.cos(value);
                case 2 -> Math.tan(value);
                case 3 -> Math.asin(Math.max(-1d, Math.min(1d, value)));
                case 4 -> Math.acos(Math.max(-1d, Math.min(1d, value)));
                case 5 -> Math.atan(value);
                default -> Math.sin(value);
            };
            channels[index] = finite(inverse && degrees ? Math.toDegrees(output) : output);
        }
        return channels;
    }

    private static float[] mix(GraphDocument.Step step, float[] first, float[] second, float[] control) {
        double amount = sample(control, 0, step.value(2));
        if (step.value(3) >= .5f) amount = Math.max(0d, Math.min(1d, amount));
        float[] channels = new float[CHANNELS];
        for (int index = 0; index < channels.length; index++) {
            double a = sample(first, index, index == 0 ? step.value(0) : 0f);
            double b = sample(second, index, index == 0 ? step.value(1) : 0f);
            channels[index] = a == b ? (float) a : boundedSignal((1d - amount) * a + amount * b);
        }
        return channels;
    }

    private static float[] random(GraphDocument.Step step, double seconds) {
        double rate = Math.max(0d, Math.min(1_000d, step.value(1)));
        long bucket = (long) Math.floor(Math.nextUp(seconds * rate));
        long seed = Float.floatToIntBits(step.value(0) + 0f);
        // SplitMix64 finalizer maps each seed and time bucket directly to a sample.
        long bits = (bucket + 1) * 0x9e3779b97f4a7c15L + seed * 0xd1b54a32d192ed03L;
        bits = (bits ^ (bits >>> 30)) * 0xbf58476d1ce4e5b9L;
        bits = (bits ^ (bits >>> 27)) * 0x94d049bb133111ebL;
        double amount = ((bits ^ (bits >>> 31)) >>> 11) * 0x1.0p-53;
        double low = Math.min(step.value(2), step.value(3));
        double high = Math.max(step.value(2), step.value(3));
        return one(low + (high - low) * amount);
    }

    private static double seconds(long ms, long projectFrame, double projectRate) {
        return projectFrame >= 0 && projectRate > 0 ? projectFrame / projectRate : Math.max(0L, ms) / 1_000d;
    }

    private static float[] timeline(GraphDocument.Step step, long ms, long projectFrame, double projectRate) {
        double seconds = seconds(ms, projectFrame, projectRate);
        double referenceRate = step.value(0);
        double frame = referenceRate <= 0 && projectFrame >= 0 && projectRate > 0 ? projectFrame
                : Math.floor(Math.nextUp(seconds * (referenceRate > 0 ? referenceRate : 30d)));
        return new float[]{finite(seconds), finite(frame), finite(fraction(seconds)), finite(seconds * 1_000d), 0, 0};
    }

    private float[] analyze(String nodeId, GraphDocument.Step step, float[] input, long ms) {
        float[] found = gain(input == null ? ZERO : input, step.value(1));
        int channel = 1 + Math.max(0, Math.min(4, Math.round(step.value(0))));
        float seconds = step.value(2);
        if (nodeId != null && seconds > 0f) {
            Analysis state = analyses.computeIfAbsent(nodeId, ignored -> new Analysis());
            if (state.values != null && ms >= state.time) {
                double factor = -Math.expm1(-(ms - (double) state.time) / (seconds * 1000d));
                for (int index = 1; index < found.length; index++) {
                    found[index] = finite(state.values[index] + (found[index] - (double) state.values[index]) * factor);
                }
            }
            state.values = found;
            state.time = ms;
        } else if (nodeId != null) {
            analyses.remove(nodeId);
        }
        found[0] = found[channel];
        return found;
    }

    private static double math(int operation, double a, double b) {
        switch (operation) {
            case 1: return a - b;
            case 2: return a * b;
            case 3: return b == 0 ? 0 : a / b;
            case 4: return Math.min(a, b);
            case 5: return Math.max(a, b);
            case 6: return Math.pow(a, b);
            case 7: return b == 0 ? 0 : a % b;
            case 8: return (a + b) * .5;
            case 9: return Math.hypot(a, b);
            default: return a + b;
        }
    }

    private static float[] one(double value) {
        return new float[]{finite(value), 0, 0, 0, 0, 0};
    }

    private static float[] gain(float[] values, float gain) {
        float[] result = new float[CHANNELS];
        for (int i = 0; i < result.length; i++) result[i] = finite(sample(values, i, 0) * (double) gain);
        return result;
    }

    private static float sample(float[] values, int index, float fallback) {
        return values == null || index >= values.length ? fallback : values[index];
    }

    private static float finite(double value) {
        float rounded = (float) value;
        return Float.isFinite(rounded) ? rounded : 0;
    }

    private static float boundedSignal(double value) {
        return (float) Math.max(-Float.MAX_VALUE, Math.min(Float.MAX_VALUE, value));
    }

    static float channel(float[] values, GraphDocument.Type type, String channel) {
        int index = type.channelIndex(channel);
        return index < 0 ? Float.NaN : sample(values, index, Float.NaN);
    }

    static Bitmap draw(float[] values, boolean audio, int width, int height) {
        Bitmap bitmap = TopProgram.blank(width, height);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(0xff161920);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(0xff9df3cf);
        paint.setTextSize(height * .28f);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(String.format(AppLanguage.locale(), "%.4g", values[0]), width * .5f, height * .48f, paint);
        paint.setTextSize(height * .10f);
        canvas.drawText("chan1", width * .5f, height * .65f, paint);
        if (audio) {
            float bar = width * .11f;
            for (int index = 1; index < values.length; index++) {
                float left = width * .18f + (index - 1) * width * .135f;
                float y = height * (.92f - Math.min(1, Math.abs(values[index])) * .22f);
                canvas.drawRect(left, Math.max(height * .68f, y), left + bar, height * .92f, paint);
            }
        }
        return bitmap;
    }

    void reset() {
        counters.clear();
        oscillators.clear();
        analyses.clear();
    }

    @Override public void close() {
        reset();
        for (AudioFile file : files.values()) file.close();
        files.clear();
    }

    float[] band(GraphDocument.Step band,GraphDocument.Step source,String uri,long ms){
        if(source.type==GraphDocument.Type.AUDIO_IN&&devices!=null&&source.value(1)>=.5f){
            return one(devices.bandValue(band)*source.value(0));
        }
        if(source.type!=GraphDocument.Type.AUDIO_FILE||source.value(2)<.5f||uri==null)return ZERO;
        try{
            AudioFile file=files.get(uri);
            if(file==null){
                file=new AudioFile(context,Uri.parse(uri));
                files.put(uri,file);
                if(files.size()>3)files.remove(files.keySet().iterator().next()).close();
            }
            long seek=(long)Math.max(0,ms*(double)GraphDocument.clipAudioSpeed(source.value(1))*1000);
            return one(file.frequency(band,seek)*source.value(0));
        }catch(IOException|RuntimeException unavailable){return ZERO;}
    }
    private static final class AudioFile implements AutoCloseable {
        private final MediaExtractor input = new MediaExtractor();
        private final MediaCodec decoder;
        private final long duration;
        private final Map<Long, float[]> windows = new LinkedHashMap<>(32, .75f, true);

        AudioFile(Context context, Uri uri) throws IOException {
            MediaCodec created = null;
            try {
                input.setDataSource(context, uri, null);
                MediaFormat audio = null;
                String mime = null;
                for (int index = 0; index < input.getTrackCount(); index++) {
                    MediaFormat track = input.getTrackFormat(index);
                    String type = track.getString(MediaFormat.KEY_MIME);
                    if (type != null && type.startsWith("audio/")) {
                        input.selectTrack(index);
                        audio = track;
                        mime = type;
                        break;
                    }
                }
                if (audio == null) throw new IOException(tr("No audio track found", "Аудиодорожка не найдена"));
                duration = audio.containsKey(MediaFormat.KEY_DURATION) ? audio.getLong(MediaFormat.KEY_DURATION) : 0;
                created = MediaCodec.createDecoderByType(mime);
                created.configure(audio, null, null, 0);
                created.start();
                decoder = created;
            } catch (IOException | RuntimeException failure) {
                if (created != null) created.release();
                input.release();
                throw failure;
            }
        }

        float[] sample(long timeMs) {
            long time = timeMs >= Long.MAX_VALUE / 1000 ? Long.MAX_VALUE : timeMs * 1000;
            long seek = duration > 0 ? time % duration : time;
            long channel = seek / 80_000;
            float[] cached = windows.get(channel);
            if (cached != null) return cached;
            float[] result;
            try { result = read(channel * 80_000); }
            catch (RuntimeException unavailable) { result = ZERO; }
            windows.put(channel, result);
            if (windows.size() > 160) windows.remove(windows.keySet().iterator().next());
            return result;
        }

        private BandWindow pcm;
        private long chunk=-1;
        float frequency(GraphDocument.Step spec,long time){
            long seek=duration>0?time%duration:time;
            long from=seek/500000*500000;
            if(pcm==null||chunk!=from){
                BandWindow prior=pcm;
                pcm=null;
                long requested=prior!=null && chunk+500000==from ? from : Math.max(0,from-750000);
                read(requested,from+500000);
                if(pcm!=null && requested==from)pcm.continueFrom(prior);
                chunk=from;
            }
            return pcm==null?0:pcm.value(spec,seek);
        }
        private float[] read(long requested){return read(requested,-1);}
        private float[] read(long requested,long until) {
            input.seekTo(requested, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            decoder.flush();
            boolean queuedEnd = false;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            long deadline = SystemClock.elapsedRealtime() + (until>0?1800:450);
            while (SystemClock.elapsedRealtime() < deadline) {
                if (!queuedEnd) {
                    int next = decoder.dequeueInputBuffer(3000);
                    if (next >= 0) {
                        ByteBuffer data = decoder.getInputBuffer(next);
                        int length = data == null ? -1 : input.readSampleData(data, 0);
                        queuedEnd = length < 0;
                        decoder.queueInputBuffer(next, 0, Math.max(0, length), Math.max(0, input.getSampleTime()),
                                queuedEnd ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                        if (!queuedEnd) input.advance();
                    }
                }
                int next = decoder.dequeueOutputBuffer(info, 5000);
                if (next < 0) continue;
                try {
                    if (info.size > 0) {
                        ByteBuffer decoded = decoder.getOutputBuffer(next);
                        if (decoded == null || info.offset < 0 || info.size > decoded.capacity() - info.offset) return ZERO;
                        ByteBuffer output = decoded.duplicate().order(ByteOrder.nativeOrder());
                        output.clear();
                        output.limit(info.offset + info.size);
                        output.position(info.offset);
                        MediaFormat format = decoder.getOutputFormat(next);
                        int channels = Math.max(1, format.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
                        int rate = Math.max(1, format.getInteger(MediaFormat.KEY_SAMPLE_RATE));
                        int encoding=format.containsKey(MediaFormat.KEY_PCM_ENCODING)
                                ?format.getInteger(MediaFormat.KEY_PCM_ENCODING):AudioFormat.ENCODING_PCM_16BIT;
                        int width=StereoPcm.byteWidth(encoding);
                        if(width==0||channels>32||rate<4000||rate>384000)return ZERO;
                        int size=output.remaining()/(channels*width);
                        long base=Math.round((info.presentationTimeUs-requested)*(double)rate/1e6);
                        int skip=(int)Math.min(size,Math.max(0,-base));
                        output.position(output.position()+skip*channels*width);
                        if(until>0){
                            if(info.presentationTimeUs>=until)return ZERO;
                            if(pcm==null)pcm=new BandWindow(rate,requested,Math.max(1,(int)Math.round((until-requested)*rate/1e6)));
                            if(pcm.rate!=rate)return ZERO;
                            float[] pair=new float[2];
                            for(int i=skip;i<size;i++){
                                if(i+base>=pcm.frames)return ZERO;
                                StereoPcm.readPair(output,encoding,channels,pair);
                                int offset=2*(int)(i+base);
                                pcm.stereo[offset]=pair[0]/32768f;
                                pcm.stereo[offset+1]=pair[1]/32768f;
                            }
                            if(base+size>=pcm.frames||(info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0)return ZERO;
                            continue;
                        }
                        if(size>skip)return BandWindow.meter(output,channels,encoding,rate,Math.min(4096,size-skip));
                    }
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                } finally {
                    decoder.releaseOutputBuffer(next, false);
                }
            }
            return ZERO;
        }

        @Override public void close() {
            try { decoder.release(); } finally { input.release(); }
        }
    }
}
