package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import android.content.*;
import android.os.*;
import java.util.concurrent.atomic.AtomicInteger;

/** A single lazy connection. No interpreter calls on the Android UI thread. */
final class ScriptClient implements Python.Runner, ServiceConnection {
    private final Context app;
    private final AtomicInteger sequence = new AtomicInteger();
    private volatile IBinder remote;
    private boolean bound;
    ScriptClient(Context app) { this.app = app; }

    @Override public synchronized void onServiceConnected(ComponentName name, IBinder client) {
        remote = client;
        notifyAll();
    }
    @Override public synchronized void onServiceDisconnected(ComponentName name) {
        remote = null;
        notifyAll();
    }
    @Override public synchronized void onBindingDied(ComponentName name) { reset(); }
    @Override public synchronized void onNullBinding(ComponentName name) { reset(); }
    private synchronized void reset() {
        remote = null;
        if (bound) app.unbindService(this);
        bound = false;
        notifyAll();
    }
    private synchronized IBinder connect() throws Exception {
        if (!bound) bound = app.bindService(new Intent(app, ScriptService.class), this,
                Context.BIND_AUTO_CREATE);
        long end = SystemClock.elapsedRealtime() + 5000;
        while (bound && remote == null && SystemClock.elapsedRealtime() < end)
            wait(Math.max(1, end - SystemClock.elapsedRealtime()));
        if (remote == null) { reset(); throw new IllegalStateException(
                tr("Python service unavailable", "Сервис Python недоступен")); }
        return remote;
    }

    @Override public byte[] run(byte[] source, byte[] packet, int timeout) throws Exception {
        if (Looper.myLooper() == Looper.getMainLooper())
            throw new IllegalStateException(tr("Waiting for preview", "Ожидание предпросмотра"));
        IBinder binder = connect();
        int id = sequence.updateAndGet(v -> v == Integer.MAX_VALUE ? 1 : v+1);
        Parcel in = Parcel.obtain(), out = Parcel.obtain();
        try {
            Python.Task owner = Python.executing.get();
            if (owner != null) {
                owner.stop = () -> stop(binder, id);
                owner.check();
            }
            in.writeInterfaceToken(ScriptService.TOKEN);
            in.writeInt(id);
            in.writeInt(timeout);
            in.writeByteArray(source);
            in.writeByteArray(packet);
            if (!binder.transact(ScriptService.RUN, in, out, 0)) throw new RemoteException();
            out.readException();
            return out.createByteArray();
        } catch (RemoteException e) {
            if (remote == binder) reset();
            throw new IllegalStateException(tr("Python stopped or timed out", "Python остановлен или превышено время"));
        } finally {
            Python.Task owner = Python.executing.get();
            if (owner != null) owner.stop = null;
            in.recycle();
            out.recycle();
        }
    }
    private static void stop(IBinder b, int id) {
        Parcel data = Parcel.obtain();
        try {
            data.writeInterfaceToken(ScriptService.TOKEN);
            data.writeInt(id);
            b.transact(ScriptService.STOP, data, null, IBinder.FLAG_ONEWAY);
        } catch (RemoteException ignored) {
        } finally { data.recycle(); }
    }
}
