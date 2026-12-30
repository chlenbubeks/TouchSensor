package com.nodeframe.mobile;

import android.app.Service;
import android.content.Intent;
import android.os.*;
import java.io.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Isolated-UID interpreter. Binder carries UTF-8 scripts and value packets, never a Context. */
public final class ScriptService extends Service {
    static final String TOKEN = "com.nodeframe.mobile.Python.1";
    static final int RUN = IBinder.FIRST_CALL_TRANSACTION, STOP = RUN + 1;
    private final AtomicInteger running = new AtomicInteger();
    private final Handler clock = new Handler(Looper.getMainLooper());
    private final Object lock = new Object();
    private byte[] api, finish;

    static byte[] read(InputStream stream, int max) throws IOException {
        try (InputStream input = stream; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] block = new byte[8192];
            int n;
            while ((n = input.read(block)) >= 0) {
                if (out.size() + n > max) throw new IOException("Script too large");
                out.write(block, 0, n);
            }
            return out.toByteArray();
        }
    }

    static boolean isolated() {
        return Build.VERSION.SDK_INT >= 28 ? android.os.Process.isIsolated()
                : android.os.Process.myUid() % 100000 >= 99000;
    }

    private void stopJob(int id) {
        if (id > 0 && running.compareAndSet(id, -1) && isolated())
            android.os.Process.killProcess(android.os.Process.myPid());
    }

    private final Binder gate = new Binder() {
        @Override protected boolean onTransact(int code, Parcel in, Parcel out, int flags)
                throws RemoteException {
            if (code != RUN && code != STOP) return super.onTransact(code, in, out, flags);
            in.enforceInterface(TOKEN);
            int id = in.readInt();
            if (code == STOP) { stopJob(id); return true; }
            int limit = Math.min(2500, Math.max(30, in.readInt()));
            byte[] source = in.createByteArray(), packet = in.createByteArray();
            if (id <= 0 || source == null || source.length > Python.MAX_CODE ||
                    packet == null || packet.length > Python.MAX_PACKET || !isolated())
                throw new IllegalArgumentException("Invalid Python request");
            synchronized (lock) {
                Runnable watchdog = () -> stopJob(id);
                running.set(id);
                clock.postDelayed(watchdog, limit + 750);
                try {
                    byte[] value = PyNative.execute(api, source, packet, finish, limit);
                    out.writeNoException();
                    out.writeByteArray(value);
                } finally {
                    running.compareAndSet(id, 0);
                    clock.removeCallbacks(watchdog);
                }
            }
            return true;
        }
    };

    @Override public IBinder onBind(Intent intent) {
        if (!isolated()) return null;
        try {
            api = read(getAssets().open("python/touchsensor.py"), 65536);
            finish = read(getAssets().open("python/result.py"), 65536);
        } catch (IOException e) { return null; }
        return gate;
    }
}
