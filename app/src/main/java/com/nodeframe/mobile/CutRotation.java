package com.nodeframe.mobile;

import android.view.OrientationEventListener;
import android.view.View;

/** The sensor chooses the workspace; the document's output dimensions never follow the sensor. */
final class CutRotation extends OrientationEventListener {
    private final TimelineActivity a;
    private final Runnable settle = this::commit;
    private int pending = -1;
    private boolean enabled, manual;

    CutRotation(TimelineActivity activity, boolean enabled) {
        super(activity, android.hardware.SensorManager.SENSOR_DELAY_UI);
        a = activity;
        this.enabled = enabled;
    }

    void start() {
        if (enabled && canDetectOrientation()) enable();
    }

    void stop() {
        disable();
        pending = -1;
        a.main.removeCallbacks(settle);
    }

    boolean enabled() {
        return enabled;
    }

    void toggle() {
        enabled = !enabled;
        a.getSharedPreferences("timeline-layout", 0)
                .edit()
                .putBoolean("auto-rotate", enabled)
                .apply();
        stop();
        manual = false;
        if (enabled && a.started) start();
    }

    void manual() {
        manual = true;
        pending = -1;
        a.main.removeCallbacks(settle);
    }

    @Override
    public void onOrientationChanged(int degrees) {
        int direction = CutLayout.orientation(degrees);
        // A button override survives until the sensor agrees with the new layout
        // for a full settling interval. Ignore diagonal and flat readings.
        boolean matches = direction == (a.cut.active ? 1 : 0);
        if (!enabled || direction < 0 || matches != manual) {
            if (pending != -1) {
                pending = -1;
                a.main.removeCallbacks(settle);
            }
            return;
        }
        if (direction == pending) return;
        pending = direction;
        a.main.removeCallbacks(settle);
        a.main.postDelayed(settle, 390);
    }

    private void commit() {
        if (!enabled || pending < 0 || a.destroyed || !a.started || a.isFinishing()) return;
        if (manual) {
            manual = false;
            pending = -1;
            return;
        }
        if (!a.hasWindowFocus()
                || a.full
                || a.sidebar.getVisibility() == View.VISIBLE
                || a.strip.dragging
                || a.cut.deck.moving
                || a.cut.deck.rhythm.isPressed()) {
            a.main.postDelayed(settle, 320);
            return;
        }
        boolean portrait = pending == 1;
        pending = -1;
        if (a.cut.active != portrait) {
            boolean play = a.playing;
            a.cut.set(portrait);
            if (play && !a.playing) a.toggle();
        }
    }
}
