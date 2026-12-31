package com.nodeframe.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import java.util.LinkedHashMap;
import java.util.IdentityHashMap;
import java.util.concurrent.atomic.AtomicLong;

/** Native paths are opt-out. A worker takes a snapshot when it opens. */
final class EngineOptions {
    static final int AUTO = 0, PRECISION = 1, COMPATIBLE = 2;
    static final int SYSTEM = 1, SOFTWARE = 2;
    static final int[] CACHE_MB = {0, 16, 32, 64, 128};
    // Pure host tests never load Android libraries.
    static volatile EngineOptions current = new EngineOptions(COMPATIBLE, SYSTEM, 0, false);
    // A resumed job can outlive a settings change. Keep its pixel and decoder
    // policy local to the worker. Other previews and the cache budget stay live.
    private static final ThreadLocal<EngineOptions> jobPolicy = new ThreadLocal<>();

    static EngineOptions effective() {
        EngineOptions frozen = jobPolicy.get();
        return frozen == null ? current : frozen;
    }

    interface Scope extends AutoCloseable {
        @Override void close();
    }

    Scope applyToWorker() {
        EngineOptions previous = jobPolicy.get();
        jobPolicy.set(this);
        return () -> {
            if (previous == null) jobPolicy.remove();
            else jobPolicy.set(previous);
        };
    }

    final int mode, decoder, cache;
    final boolean surfaces;
    static volatile boolean directVideo;
    static boolean direct() {
        EngineOptions p=effective();
        return directVideo && p.mode==AUTO && p.decoder!=SOFTWARE && android.os.Build.VERSION.SDK_INT>=28;
    }
    static volatile String gpu = "";
    static final AtomicLong gradeFrames = new AtomicLong();
    static final AtomicLong directFrames = new AtomicLong(), gpuPasses = new AtomicLong(), nativePasses = new AtomicLong(),
            softwareFrames = new AtomicLong(), cacheHits = new AtomicLong();

    EngineOptions(int mode, int decoder, int cache, boolean surfaces) {
        this.surfaces = surfaces;
        this.mode = Math.max(0, Math.min(COMPATIBLE, mode));
        this.decoder = Math.max(0, Math.min(SOFTWARE, decoder));
        this.cache = Math.max(0, Math.min(CACHE_MB.length - 1, cache));
    }

    static void load(Context context) {
        SharedPreferences prefs = context.getSharedPreferences("projects", Context.MODE_PRIVATE);
        EngineOptions next = new EngineOptions(prefs.getInt("pipeline", AUTO),
                prefs.getInt("decoder", AUTO), prefs.getInt("framesMB", 3), prefs.getBoolean("directSurfaces", false));
        directVideo=prefs.getBoolean("videoSurfaces",true);
        current = next;
        if(RenderTrace.recording()) RenderTrace.event("settings.apply "+DebugTools.engine());
        Frames.setCapacity(Math.min((long) CACHE_MB[next.cache] << 20, Runtime.getRuntime().maxMemory() / 6));
    }

    // The process shares one bounded LRU. Identity tokens separate open readers,
    // timelines, node sessions and exports, even if a provider reuses a URI.
    static final class Frames {
        private record Key(Object owner, String source, long us, int w, int h) {}
        private static final LinkedHashMap<Key, Bitmap> lru = new LinkedHashMap<>(32, .75f, true);
        // Upsampling and freeze frames may share the same decoded allocation
        // across several requested timestamps. Charge it only once.
        private static final class Allocation {
            final int size;
            int references;
            Allocation(Bitmap frame) { size = frame.getAllocationByteCount(); }
        }
        private static final IdentityHashMap<Bitmap,Allocation> owned = new IdentityHashMap<>();
        private static long limit, used;
        private final Object token = new Object();

        static synchronized long bytes() { return used; }
        static synchronized long budget() { return limit; }
        static synchronized void setCapacity(long bytes) { limit = Math.max(0, bytes); clearAll(); }
        static synchronized void clearAll() { lru.clear(); owned.clear(); used = 0; }
        private static void drop(Bitmap frame) {
            Allocation item = owned.get(frame);
            if (--item.references == 0) {
                used -= item.size;
                owned.remove(frame);
            }
        }
        Bitmap get(String source, long us, int w, int h) {
            synchronized (Frames.class) {
                if (limit == 0) return null;
                Key key = new Key(token, source, us, w, h);
                Bitmap frame = lru.get(key);
                if (frame == null) return null;
                if (frame.isRecycled()) {
                    drop(lru.remove(key));
                    return null;
                }
                cacheHits.incrementAndGet();
                return frame;
            }
        }
        void put(String source, long us, int w, int h, Bitmap frame) {
            synchronized (Frames.class) {
                if (limit <= 0 || frame == null || frame.isRecycled()) return;
                if (frame.getAllocationByteCount() > limit) return;
                Key key = new Key(token, source, us, w, h);
                Bitmap previous = lru.put(key, frame);
                if (previous == frame) return;
                if (previous != null) drop(previous);
                Allocation item = owned.computeIfAbsent(frame, Allocation::new);
                if (item.references++ == 0) used += item.size;
                while (used > limit || lru.size() > 256)
                    drop(lru.remove(lru.keySet().iterator().next()));
            }
        }
        void clear() {
            synchronized (Frames.class) {
                var it = lru.entrySet().iterator();
                while (it.hasNext()) {
                    var entry = it.next();
                    if (entry.getKey().owner != token) continue;
                    drop(entry.getValue());
                    it.remove();
                }
            }
        }
    }
}
