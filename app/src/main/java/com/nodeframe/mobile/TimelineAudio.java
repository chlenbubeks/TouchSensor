package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;

import android.content.Context;
import android.media.*;
import android.net.Uri;
import android.os.Process;

import org.json.JSONObject;

import java.io.*;
import java.nio.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;

/** One interleaved stereo 44.1 kHz disk cache for preview, waveforms, spectral bindings and the exported mix. */
final class TimelineAudio {
    static final int RATE = 44100, STEP = 441, STRIDE = 4;
    private static final int BLOCK = 4096;
    private final int profile = EngineOptions.effective().decoder;
    private final Context app;
    private final ConcurrentHashMap<String, Sound> sounds = new ConcurrentHashMap<>();

    private final DeliveryInputs.Versions versions;

    TimelineAudio(Context c) {
        this(c, DeliveryInputs.Versions.UNCHECKED);
    }

    TimelineAudio(Context c, DeliveryInputs.Versions versions) {
        app = c.getApplicationContext();
        this.versions = versions;
    }

    static final class Sound {
        final File file;
        final int count;
        final float[][] levels;
        // First and last non-silent stereo sample, packed at two-sample resolution.
        final short[] edges;
        final LinkedHashMap<String,float[]> custom=new LinkedHashMap<String,float[]>(6,.75f,true){
            protected boolean removeEldestEntry(Map.Entry<String,float[]> e){return size()>4;}
        };
        synchronized float level(AudioBand band,int frame,int fps){
            float[] bins=custom.get(band.key);
            if(bins==null){
                try{bins=band.analyze(file,count);}catch(IOException ex){throw new IllegalStateException("Band analysis",ex);}
                custom.put(band.key,bins);
            }
            int a=(int)((long)frame*100/fps);
            int b=(int)Math.max(a+1,(frame+1L)*100/fps);
            float peak=0;
            for(int i=Math.max(0,a);i<Math.min(b,bins.length);i++)peak=Math.max(peak,bins[i]);
            return peak;
        }

        Sound(File src, BooleanSupplier stop) throws IOException {
            this(src,stop,true);
        }

        Sound(File src, BooleanSupplier stop,boolean analyze) throws IOException {
            file = src;
            count = (int) Math.min(Integer.MAX_VALUE, src.length() / STRIDE);
            // Export-only mixers with no visual or ducking dependency need PCM alone.
            if(!analyze){
                levels=new float[0][];
                edges=new short[0];
                return;
            }
            levels = new float[4][1 + (count - 1) / STEP];
            edges = new short[levels[0].length];
            byte[] bytes = new byte[STEP * STRIDE];
            FloatFilter filter = new FloatFilter();
            try (DataInputStream in =
                    new DataInputStream(new BufferedInputStream(new FileInputStream(src)))) {
                for (int i = 0; i < levels[0].length; i++) {
                    if (stop.getAsBoolean()) throw new InterruptedIOException();
                    int n = Math.min(STEP, count - i * STEP);
                    in.readFully(bytes, 0, n * STRIDE);
                    edges[i] = filter.process(bytes, n, levels, i);
                }
            }
        }

        // Reverse playback reverses the order of the source frames. The samples inside
        // the selected frame still belong to [frame/fps, (frame+1)/fps).
        float peak(int channel, int frame, int fps) {
            long sample = (long) frame * RATE / fps;
            if (frame < 0 || sample >= count) return 0;
            long binsPerSecond = RATE / STEP;
            int first = (int) ((frame * binsPerSecond + fps - 1) / fps);
            int limit =
                    (int)
                            Math.min(
                                    levels[0].length,
                                    ((frame + 1L) * binsPerSecond + fps - 1) / fps);
            if (first >= limit) {
                first = (int) (sample / STEP);
                limit = first + 1;
            }
            float peak = 0;
            for (int i = first; i < limit; i++) {
                float value = channel < 0 ? levels[1][i] + levels[2][i] * .45f : levels[channel][i];
                peak = Math.max(peak, value);
            }
            return peak;
        }

        List<Integer> beats(JSONObject clip, int fps) throws IOException {
            return BeatAnalysis.analyze(this,clip,fps,CutBeats.Band.FULL,50,180,
                    BeatAnalysis.Mode.PULSE,()->false,n->{}).frames();
        }

        List<Integer> beats(
                JSONObject clip, int fps, CutBeats.Band band, int sensitivity, int spacingMs) {
            return CutOnsets.detect(this, clip, fps, band, sensitivity, spacingMs);
        }
    }

    static final class FloatFilter {
        private final float[] bass = new float[2], mid = new float[2];

        short process(byte[] bytes, int n, float[][] levels, int index) {
            // Analyse channels independently. Opposite phase stereo must not
            // disappear from the waveform or the audio-reactive controls.
            float peak = 0, lo = 0, md = 0, hi = 0;
            int first = -1, last = -1;
            for (int k = 0; k < n * STRIDE; k += 2) {
                int ch = (k / 2) & 1;
                float s = ((bytes[k] & 255) | (bytes[k + 1] << 8)) / 32768f;
                bass[ch] += .025f * (s - bass[ch]);
                mid[ch] += .305f * (s - mid[ch]);
                float amplitude = Math.abs(s);
                peak = Math.max(peak, amplitude);
                if (amplitude >= .003f) {
                    if (first < 0) first = k / STRIDE;
                    last = k / STRIDE;
                }
                lo += bass[ch] * bass[ch];
                md += (mid[ch] - bass[ch]) * (mid[ch] - bass[ch]);
                hi += (s - mid[ch]) * (s - mid[ch]);
            }
            levels[0][index] = peak;
            levels[1][index] = (float) Math.sqrt(lo / (n * 2));
            levels[2][index] = (float) Math.sqrt(md / (n * 2));
            levels[3][index] = (float) Math.sqrt(hi / (n * 2));
            return first < 0 ? 0 : (short) ((first / 2) | (((n - 1 - last) / 2) << 8));
        }
    }

    File cacheFile(String uri) {
        // Never misread the old mono cache as stereo, or reuse samples
        // produced by a different decoder after changing settings.
        String key = "stereo1:" + profile + ":" + versions.key(uri);
        return new File(app.getCacheDir(), UUID.nameUUIDFromBytes(
                key.getBytes(java.nio.charset.StandardCharsets.UTF_8)) + ".tl2pcm");
    }

    Sound get(JSONObject c) {
        return sounds.get(c.optString("uri"));
    }

    void load(JSONObject c, BooleanSupplier stop) throws IOException {
        load(c,stop,true);
    }

    void load(JSONObject c, BooleanSupplier stop,boolean analyze) throws IOException {
        String uri = c.optString("uri");
        Sound cached = sounds.get(uri);
        if (cached!=null && (!analyze || cached.levels.length>0) && cached.file.isFile() && cached.file.length()==(long)cached.count*STRIDE) return;
        if (!"content".equals(Uri.parse(uri).getScheme()))
            throw new IOException("Select audio with the file picker");
        File file = cacheFile(uri);
        long loading=RenderTrace.tick();
        String source="disk";
        if (!file.isFile() || file.length() < STRIDE || file.length() % STRIDE != 0) {
            File tmp = File.createTempFile("mix-", ".part", app.getCacheDir());
            try {
                boolean decoded = false;
                if (profile != EngineOptions.SYSTEM) {
                    if (stop.getAsBoolean()) throw new InterruptedIOException();
                    try (SoftwareAudio audio = SoftwareAudio.open(app, Uri.parse(uri))) {
                        if (audio != null) decoded = audio.decode(tmp, stop);
                        if(decoded)source="ffmpeg";
                    }
                }
                if (!decoded) {
                    if (profile == EngineOptions.SOFTWARE) throw new IOException(AppLanguage.tr(
                            "FFmpeg cannot decode this audio", "FFmpeg не удалось прочитать аудиодорожку"));
                    decode(app, Uri.parse(uri), tmp, stop);
                    source="android";
                }
                if (stop.getAsBoolean()) throw new InterruptedIOException();
                if (tmp.length() < STRIDE || tmp.length() % STRIDE != 0
                        || (!tmp.renameTo(file) && (!file.isFile() || file.length() < STRIDE || file.length() % STRIDE != 0)))
                    throw new IOException("Empty audio");
            } finally {
                if (tmp.exists()) tmp.delete();
            }
        }
        sounds.put(uri, new Sound(file,stop,analyze));
        if(loading!=0)RenderTrace.event("audio.load "+source+" analyze="+analyze+
                " ms="+RenderTrace.ms(System.nanoTime()-loading));
    }

    private static void decode(Context ctx, Uri source, File file, BooleanSupplier stop)
            throws IOException {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec decoder = null;
        try (OutputStream out = new BufferedOutputStream(new FileOutputStream(file), 65536)) {
            ex.setDataSource(ctx, source, null);
            MediaFormat fmt = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat m = ex.getTrackFormat(i);
                if (m.getString(MediaFormat.KEY_MIME).startsWith("audio/")) {
                    fmt = m;
                    ex.selectTrack(i);
                    break;
                }
            }
            if (fmt == null)
                throw new IOException(AppLanguage.tr("No audio track", "Нет звуковой дорожки"));
            decoder = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
            decoder.configure(fmt, null, null, 0);
            decoder.start();
            boolean finished = false;
            int encoding = AudioFormat.ENCODING_PCM_16BIT;
            StereoPcm pcm = new StereoPcm(out);
            int rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE),
                    channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT);

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            int idle = 0;
            while (true) {
                if (stop.getAsBoolean()) throw new InterruptedIOException();
                if (++idle > 4000) throw new IOException("Audio decoder stalled");
                if (!finished) {
                    int index = decoder.dequeueInputBuffer(3000);
                    if (index >= 0) {
                        ByteBuffer b = decoder.getInputBuffer(index);
                        b.clear();
                        int n = ex.readSampleData(b, 0);
                        finished = n < 0;
                        decoder.queueInputBuffer(
                                index,
                                0,
                                Math.max(0, n),
                                Math.max(0, ex.getSampleTime()),
                                finished ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                        if (!finished) ex.advance();
                    }
                }
                int idx = decoder.dequeueOutputBuffer(info, 4000);
                if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat m = decoder.getOutputFormat();
                    channels = m.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    rate = m.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    encoding = m.containsKey(MediaFormat.KEY_PCM_ENCODING)
                            ? m.getInteger(MediaFormat.KEY_PCM_ENCODING) : AudioFormat.ENCODING_PCM_16BIT;
                } else if (idx >= 0) {
                    idle = 0;
                    if (rate <= 0 || channels <= 0) throw new IOException("Audio format");
                    if (info.size > 0) {
                        ByteBuffer buf =
                                decoder.getOutputBuffer(idx).order(ByteOrder.LITTLE_ENDIAN);
                        buf.position(info.offset);
                        buf.limit(info.offset + info.size);
                        pcm.accept(buf, rate, channels, encoding);
                    }
                    decoder.releaseOutputBuffer(idx, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                }
            }
            pcm.finish();
        } finally {
            if (decoder != null) decoder.release();
            ex.release();
        }
    }

    int loadedSources() { return sounds.size(); }

    float[] bands(Timeline project, int at) {
        return bands(project, at, null);
    }

    float[] bands(Timeline project, int at, List<JSONObject> activeSounds) {
        JSONObject frequencies=project.data.optJSONObject("frequencyBands");
        JSONObject root=project.data.optJSONObject("mixer");
        float[] levels = new float[frequencies==null?3:7];
        int count = activeSounds == null ? project.clips.length() : activeSounds.size();
        for (int i = 0; i < count; i++) {
            JSONObject c = activeSounds == null ? project.clips.optJSONObject(i) : activeSounds.get(i);
            if (activeSounds == null && (track(c) >= 0 || !active(c, at) || !project.enabled(track(c)))) continue;
            Sound a = get(c);
            if (a == null || a.levels.length==0) continue;
            int point = source(c, at);
            float gain=f(c,"gain",1)*MixBus.gain(root,MixBus.group(root,c));
            if(gain<=0)continue;
            if(frequencies!=null)for(int j=3;j<=6;j++){
                JSONObject def=frequencies.optJSONObject(""+j);
                if(def!=null)levels[j]=clamp(levels[j]+a.level(new AudioBand(def),point,project.fps)*3*gain);
            }
            for (int j = 0; j < 3; j++)
                levels[j] =
                        clamp(levels[j] + a.peak(j + 1, point, project.fps) * 3 * gain);
        }
        return levels;
    }

    final class Mixer implements Closeable {
        final Timeline project;
        final List<JSONObject> clips;
        final Map<Sound, RandomAccessFile> readers = new HashMap<>();
        final long samples;
        final MixBus.Duck duck;
        final Map<Sound,MixBus.Page> pages=new HashMap<>();
        final byte[] part = new byte[BLOCK * STRIDE];
        final float[] buffer = new float[BLOCK * 2];

        Mixer(Timeline t) {
            project = t;
            clips = t.ordered();
            clips.removeIf(c -> track(c) >= 0 || !t.enabled(track(c)));
            samples = pos(t.duration());
            duck=new MixBus.Duck(TimelineAudio.this,t,clips);
        }

        long pos(int frame) {
            return (long) frame * RATE / project.fps;
        }

        int mix(long p, byte[] output) throws IOException {
            int count = (int) Math.max(0, Math.min(Math.min(BLOCK, output.length / STRIDE), samples - p));
            Arrays.fill(buffer, 0);
            for (JSONObject c : clips) {
                long from = pos(start(c)), until = pos(end(c));
                if (p >= until || p + count <= from) continue;
                Sound s = get(c);
                if (s == null) continue;
                RandomAccessFile r = readers.get(s);
                if (r == null) {
                    r = new RandomAccessFile(s.file, "r");
                    readers.put(s, r);
                }
                int d = (int) Math.max(0, from - p), num = (int) Math.min(count - d, until - p - d);
                boolean rev = c.optBoolean("reverse");
                int group=MixBus.group(duck.root,c);
                float gain=f(c,"gain",1)*MixBus.gain(duck.root,group);
                if(gain==0)continue;
                float pan=f(MixBus.bus(duck.root,group),"pan",0);
                float left=gain*clamp(1-pan),right=gain*clamp(1+pan);
                Retime map=Retime.of(c);
                if(map!=null){
                    MixBus.Page page=pages.get(s);
                    if(page==null){page=new MixBus.Page(r,s.count);pages.put(s,page);}
                    int off=c.optInt("timeOffset");
                    double fp=project.fps/(double)RATE;
                    long anchor=pos(start(c)-off);
                    double prev=map.boundary(off,rev,(p+d-anchor)*fp-off)/fp;
                    for(int i=0;i<num;i++){
                        long cursor=p+d+i;
                        double next=map.boundary(off,rev,(cursor+1-anchor)*fp-off)/fp;
                        float m=group==MixBus.MUSIC?duck.at(cursor):1;
                        page.read(prev-(rev?1:0),next-prev,buffer,(d+i)*2,left*m,right*m);
                        prev=next;
                    }
                    continue;
                }
                long offset = pos(c.optInt("in")) + (rev ? until - (p + d + num) : p + d - from);
                if (offset >= s.count || offset < 0 || num < 1) continue;
                int n = (int) Math.min(num, s.count - offset);
                r.seek(offset*STRIDE);
                if(clips.size()==1 && !rev && n==count && d==0 && left==1 && right==1
                        && (group!=MixBus.MUSIC || duck.voices.isEmpty())){
                    // Byte-for-byte stereo for unity gain. Keep partial, padded, reversed and
                    // mixed blocks in the floating-point pipeline.
                    r.readFully(output,0,count*STRIDE);
                    return count;
                }
                r.readFully(part, 0, n * STRIDE);

                for (int i = 0; i < n; i++) {
                    int target = (d + (rev ? num - i - 1 : i)) * 2, k = i * STRIDE;
                    float m=group==MixBus.MUSIC?duck.at(p+target/2):1;
                    buffer[target] += left*m * ((part[k] & 255) | (part[k + 1] << 8));
                    buffer[target + 1] += right*m * ((part[k + 2] & 255) | (part[k + 3] << 8));
                }
            }
            for (int i = 0; i < count * 2; i++) {
                int v = Math.round(Math.max(-32768, Math.min(32767, buffer[i])));
                output[2 * i] = (byte) v;
                output[2 * i + 1] = (byte) (v >> 8);
            }
            return count;
        }

        public void close() {
            for (RandomAccessFile r : readers.values())
                try {
                    r.close();
                } catch (IOException ignored) {
                }
        }
    }

    File wave(Timeline t, BooleanSupplier closed) throws IOException {
        try (Mixer mix = new Mixer(t)) {
            if (mix.clips.isEmpty()) return null;
            if (mix.samples > 0xffffffc0L / STRIDE) throw new IOException("WAV too long");
            File file = File.createTempFile("timeline-", ".wav", app.getCacheDir());
            int size = (int) (mix.samples * STRIDE);
            ByteBuffer h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
            h.putInt(0x46464952).putInt(36 + size).putInt(0x45564157).putInt(0x20746d66).putInt(16);
            h.putShort((short) 1)
                    .putShort((short) 2)
                    .putInt(RATE)
                    .putInt(RATE * STRIDE)
                    .putShort((short) STRIDE)
                    .putShort((short) 16)
                    .putInt(0x61746164)
                    .putInt(size);
            try (OutputStream out = new BufferedOutputStream(new FileOutputStream(file))) {
                out.write(h.array());
                byte[] bytes = new byte[BLOCK * STRIDE];
                for (long p = 0; p < mix.samples; ) {
                    if (closed.getAsBoolean()) throw new InterruptedIOException();
                    int n = mix.mix(p, bytes);
                    out.write(bytes, 0, STRIDE * n);
                    p += n;
                }
            } catch (IOException | RuntimeException e) {
                file.delete();
                throw e;
            }
            return file;
        }
    }

    boolean play(Timeline t, int at, CutLoop loop, BooleanSupplier stop, BeatClock clock) {
        try (Mixer mix = new Mixer(t)) {
            if (mix.clips.isEmpty()) return false;
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
            int mask = AudioFormat.CHANNEL_OUT_STEREO, enc = AudioFormat.ENCODING_PCM_16BIT;
            AudioTrack player =
                    new AudioTrack.Builder()
                            .setAudioAttributes(
                                    new AudioAttributes.Builder()
                                            .setUsage(AudioAttributes.USAGE_MEDIA)
                                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                            .build())
                            .setAudioFormat(
                                    new AudioFormat.Builder()
                                            .setSampleRate(RATE)
                                            .setChannelMask(mask)
                                            .setEncoding(enc)
                                            .build())
                            .setBufferSizeInBytes(
                                    Math.max(12288, AudioTrack.getMinBufferSize(RATE, mask, enc)))
                            .build();
            try {
                player.play();
                if(RenderTrace.recording())RenderTrace.event("audio.play #"+at+" tracks="+mix.clips.size());
                clock.attach(player);
                byte[] bytes = new byte[BLOCK * STRIDE];
                long end = loop == null ? mix.samples : mix.pos(loop.end());
                for (long p = mix.pos(at); p < end && !stop.getAsBoolean(); ) {
                    int n = (int) Math.min(end - p, mix.mix(p, bytes));
                    if (n <= 0) break;
                    int off = 0;
                    while (off < n * STRIDE && !stop.getAsBoolean()) {
                        int k = player.write(bytes, off, n * STRIDE - off);
                        if (k <= 0) return false;
                        off += k;
                    }
                    p += n;
                    if (loop != null && p >= end) p = mix.pos(loop.first());
                }
                while (!stop.getAsBoolean()
                        && player.getPlaybackHeadPosition() < end - mix.pos(at))
                    Thread.sleep(10);
                return !stop.getAsBoolean();
            } finally {
                clock.attach(null);
                player.release();
            }
        } catch (Exception e) {
            android.util.Log.w("Timeline", "Audio preview interrupted", e);
            return false;
        }
    }
}
