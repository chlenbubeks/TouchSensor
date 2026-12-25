package com.nodeframe.mobile;

import android.content.Context;
import android.hardware.*;
import android.view.*;

import java.util.*;

/** Device orientation relative to a user-defined pose, with axes remapped to landscape. */
final class PhoneMotion implements SensorEventListener {
    static final PhoneMotion INSTANCE = new PhoneMotion();
    static volatile long revision;
    private SensorManager manager;
    private Sensor sensor;
    private final float[] rotation = {1, 0, 0, 0, 1, 0, 0, 0, 1};
    private float[] reference, last;
    private int screen;
    private long stamp;
    private static final float[] ZERO = new float[6];
    private volatile float[] output = ZERO;

    private static final class Filter {
        long time;
        float[] current;
    }

    private final Map<String, Filter> filters = new HashMap<>();

    synchronized void watch(Context context, boolean active) {
        if (!active) {
            if (manager != null) manager.unregisterListener(this);
            sensor = null;
            manager = null;
            reference = null;
            last = null;
            stamp = 0;
            output = ZERO;
            filters.clear();
            revision++;
            Arrays.fill(rotation, 0);
            rotation[0] = rotation[4] = rotation[8] = 1;
            return;
        }
        int now =
                ((WindowManager) context.getSystemService(Context.WINDOW_SERVICE))
                        .getDefaultDisplay()
                        .getRotation();
        if (manager != null && screen == now) return;
        watch(context, false);
        screen = now;
        manager =
                (SensorManager)
                        context.getApplicationContext().getSystemService(Context.SENSOR_SERVICE);
        if (manager == null) return;
        for (int type :
                new int[] {
                    Sensor.TYPE_GAME_ROTATION_VECTOR,
                    Sensor.TYPE_ROTATION_VECTOR,
                    Sensor.TYPE_GYROSCOPE
                }) {
            Sensor next = manager.getDefaultSensor(type);
            if (next != null
                    && manager.registerListener(this, next, SensorManager.SENSOR_DELAY_GAME)) {
                sensor = next;
                break;
            }
        }
    }

    synchronized boolean zero() {
        if (last == null) return false;
        reference = last.clone();
        output = ZERO;
        filters.clear();
        revision++;
        return true;
    }

    synchronized boolean available() {
        return sensor != null;
    }

    @Override
    public void onAccuracyChanged(Sensor s, int value) {}

    @Override
    public synchronized void onSensorChanged(SensorEvent event) {
        if (sensor == null || event.sensor != sensor || event.timestamp <= stamp) return;
        for (int i = 0; i < Math.min(4, event.values.length); i++)
            if (!Float.isFinite(event.values[i])) return;
        float dt = stamp == 0 ? 0 : (event.timestamp - stamp) * 1e-9f;
        if (sensor.getType() == Sensor.TYPE_GYROSCOPE) {
            if (dt > 0 && dt < .2) {
                double x = event.values[0],
                        y = event.values[1],
                        z = event.values[2],
                        mag = Math.sqrt(x * x + y * y + z * z);
                if (mag > 1e-7) {
                    double scale = Math.sin(mag * dt * .5) / mag;
                    float[] delta = new float[9];
                    SensorManager.getRotationMatrixFromVector(
                            delta,
                            new float[] {
                                (float) (scale * x),
                                (float) (scale * y),
                                (float) (scale * z),
                                (float) Math.cos(mag * dt * .5)
                            });
                    float[] q = rotation.clone();
                    for (int i = 0; i < 3; i++)
                        for (int j = 0; j < 3; j++)
                            rotation[i * 3 + j] =
                                    q[i * 3] * delta[j]
                                            + q[i * 3 + 1] * delta[j + 3]
                                            + q[i * 3 + 2] * delta[j + 6];
                }
            }
        } else SensorManager.getRotationMatrixFromVector(rotation, event.values);
        float[] adjusted = new float[9];
        int x = SensorManager.AXIS_X, y = SensorManager.AXIS_Y;
        if (screen == Surface.ROTATION_90) {
            x = SensorManager.AXIS_Y;
            y = SensorManager.AXIS_MINUS_X;
        }
        if (screen == Surface.ROTATION_180) {
            x = SensorManager.AXIS_MINUS_X;
            y = SensorManager.AXIS_MINUS_Y;
        }
        if (screen == Surface.ROTATION_270) {
            x = SensorManager.AXIS_MINUS_Y;
            y = SensorManager.AXIS_X;
        }
        if (!SensorManager.remapCoordinateSystem(rotation, x, y, adjusted)) return;
        acceptPose(adjusted, event.timestamp);
    }

    synchronized void acceptPose(float[] adjusted, long nanos) {
        if (nanos <= stamp) return;
        for (float m : adjusted) if (!Float.isFinite(m)) return;
        float dt = stamp == 0 ? 0 : (nanos - stamp) * 1e-9f;
        if (reference == null) reference = adjusted.clone();
        float[] relative = angles(reference, adjusted);
        if (last != null && dt > 0 && dt < .2) {
            float[] velocity = angles(last, adjusted);
            for (int i = 0; i < 3; i++) relative[i + 3] = velocity[i] / dt;
        }
        stamp = nanos;
        last = adjusted.clone();
        output = relative;
        revision++;
    }

    static float[] angles(float[] origin, float[] pose) {
        float[] m = new float[9];
        for (int i = 0; i < 3; i++)
            for (int j = 0; j < 3; j++)
                m[3 * i + j] =
                        origin[i] * pose[j]
                                + origin[3 + i] * pose[j + 3]
                                + origin[6 + i] * pose[j + 6];
        return new float[] {
            (float) Math.toDegrees(Math.atan2(m[7], m[8])),
            (float) Math.toDegrees(Math.atan2(-m[6], Math.hypot(m[7], m[8]))),
            (float) Math.toDegrees(Math.atan2(m[3], m[0])),
            0,
            0,
            0
        };
    }

    synchronized float[] sample(String id, GraphDocument.Step step) {
        float[] v = new float[6];
        if (step.value(0) < .5f) {
            for (int i = 0; i < 3; i++) v[i] = step.value(3 + i);
        } else {
            float[] raw = output;
            Filter f = filters.computeIfAbsent(id, k -> new Filter());
            if (f.current == null || stamp < f.time || step.value(2) <= 0) f.current = raw.clone();
            else if (f.time != stamp) {
                float k = AudioBand.coefficient(step.value(2), (stamp - f.time) * 1e-6);
                for (int j = 0; j < 6; j++) {
                    float d = raw[j] - f.current[j];
                    if (j < 3) d = (d + 540) % 360 - 180;
                    f.current[j] += d * k;
                    if (j < 3) f.current[j] = (f.current[j] + 540) % 360 - 180;
                }
            }
            f.time = stamp;
            v = f.current.clone();
        }
        for (int i = 0; i < 6; i++) v[i] *= step.value(1);
        return v;
    }

    // Keep the pose that was last displayed. A faster raw sensor event may already
    // be available here. Gain is still applied exactly once in fixed mode.
    synchronized boolean freeze(GraphDocument.Node node) {
        if (last == null || node.value(0) < .5f || node.binding(0) != null) return false;
        for (int i = 0; i < 3; i++) if (node.binding(3 + i) != null) return false;
        Filter filter = filters.get(node.id);
        float[] pose = filter == null || filter.current == null ? output : filter.current;
        for (int i = 0; i < 3; i++) node.setValue(3 + i, pose[i]);
        node.setValue(0, 0);
        filters.remove(node.id);
        return true;
    }
}
