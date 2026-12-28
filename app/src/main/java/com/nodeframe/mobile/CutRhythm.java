package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineUI.*;

import android.graphics.*;
import android.view.*;

import org.json.JSONObject;

/** Enlarged audio track, aligned to the timeline cursor. All edits are committed on release. */
final class CutRhythm extends View {
    private final TimelineActivity a;
    private final CutWorkspace owner;
    private final float d;
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path diamond = new Path();
    private final ScaleGestureDetector pinch;
    private String selectedId = "";
    private JSONObject held, downClip;
    private float downX, downZoom;
    private int downFrame, candidate;
    private boolean moved, cancelled, sourceClick;
    private JSONObject pinned;
    private Timeline pinProject;

    CutRhythm(CutWorkspace workspace) {
        super(workspace.a);
        owner = workspace;
        a = workspace.a;
        d = getResources().getDisplayMetrics().density;
        setFocusable(true);
        pen.setTypeface(MEDIUM);
        setContentDescription(
                tr(
                        "Beat waveform. Tap to mark, drag to move, hold to edit.",
                        "Волна битов. Коснись для метки, перетащи для сдвига, удерживай для"
                                + " настройки."));
        setOnClickListener(
                v -> {
                    if (sourceClick) {
                        owner.panels.musicPicker();
                        return;
                    }
                    if (held != null) {
                        a.seek(held.optInt("at"));
                        tick();
                        return;
                    }
                    int at = candidate < 0 ? a.frame : candidate;
                    if (at < 0 || at >= a.project.duration()) return;
                    if (downClip != null && !active(downClip, at)) {
                        a.message(tr("Tap inside the audio clip", "Коснись волны внутри клипа"));
                        return;
                    }
                    a.seek(at);
                    owner.tap(this, at);
                });
        candidate = -1;
        pinch =
                new ScaleGestureDetector(
                        a,
                        new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                            @Override
                            public boolean onScale(ScaleGestureDetector det) {
                                a.strip.zoom =
                                        Math.max(
                                                .06f * d / a.project.fps,
                                                Math.min(
                                                        60 * d,
                                                        a.strip.zoom * det.getScaleFactor()));
                                a.strip.follow();
                                invalidate();
                                return true;
                            }
                        });
    }

    /** Prefer a selected music track even when a picture is reselected for Beat FX. */
    void select(JSONObject c) {
        selectedId = c == null ? "" : c.optString("id");
        pinProject = a.project;
        pinned = c;
        invalidate();
    }

    JSONObject selected() {
        if (selectedId.isEmpty()) return null;
        if (pinProject != a.project || pinned == null || a.project.index(pinned) < 0) {
            pinProject = a.project;
            pinned = a.project.byId(selectedId);
            if (pinned == null) selectedId = "";
        }
        return pinned != null && track(pinned) < 0 ? pinned : null;
    }

    JSONObject music(int at) {
        JSONObject c = selected();
        if (c != null && active(c, at)) return c;
        JSONObject auto = CutBeats.sourceAt(a.project, a.clip(), at);
        return auto != null && track(auto) < 0 ? auto : null;
    }

    JSONObject visibleClip() {
        JSONObject c = music(a.frame);
        if (c != null) return c;
        c = selected();
        if (c != null) return c;
        for (int i = 0; i < a.project.clips.length(); i++) {
            c = a.project.clips.optJSONObject(i);
            if (track(c) < 0) return c;
        }
        return null;
    }

    private void tick() {
        if (motion(a)) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
    }

    private void label(Canvas cv, String text, float x, float y, float sp, int color, float width) {
        if (width <= 1) return;
        pen.setTextSize(sp * d);
        pen.setColor(color);
        int n = pen.breakText(text, true, width, null);
        if (n > 0) cv.drawText(text, 0, n, x, y, pen);
    }

    @Override
    protected void onDraw(Canvas cv) {
        float w = getWidth(), h = getHeight(), g = a.strip.gutter, mid = (h + 13 * d) * .5f;
        JSONObject c = visibleClip();
        TimelineAudio.Sound sound = c == null ? null : a.sound.get(c);
        pen.setColor(0xff171c27);
        cv.drawRoundRect(6 * d, 2 * d, w - 6 * d, h - 2 * d, 12 * d, 12 * d, pen);
        pen.setColor(0xff363046);
        cv.drawRoundRect(8 * d, 4 * d, g - 3 * d, h - 4 * d, 10 * d, 10 * d, pen);
        label(cv, c == null ? "+♪" : "A" + (-track(c)), 15 * d, h / 2 + 3 * d, 12, LILAC, 32 * d);
        cv.save();
        cv.clipRect(g, 2 * d, w - 8 * d, h - 2 * d);
        float zoom = a.strip.zoom;
        int center = a.frame;
        float axis = g + (w - g) * .5f;
        float startX = c == null ? g : axis + (start(c) - center) * zoom;
        float endX = c == null ? w : axis + (end(c) - center) * zoom;
        float left = Math.max(g, startX), right = Math.min(w - 8 * d, endX);
        if (right > left) {
            pen.setColor(0xff242737);
            cv.drawRect(left, 17 * d, right, h - 4 * d, pen);
        }
        if (sound != null) {
            a.strip.peaks.bind(sound, c, a.project.fps, a.revision, a.playing);
            int span = Math.min(96, Math.max(1, (int) Math.ceil(2.5 * d / zoom)));
            float range = Math.max(2 * d, (h - 24 * d) * .5f);
            for (float x = left + d; x < right; x += 2.6f * d) {
                int first = Math.max(start(c), center + (int) Math.floor((x - axis) / zoom));
                int limit = Math.min(end(c), first + span);
                float peak = 0;
                for (int f = first; f < limit; f += Math.max(1, span / 12))
                    peak = Math.max(peak, a.strip.peaks.at(f));
                float amp = Math.max(d, range * (float) Math.sqrt(Math.min(1, peak)));
                pen.setColor(x < axis ? 0xffab9bff : 0xff756e9d);
                cv.drawRoundRect(x - d * .83f, mid - amp, x + d * .83f, mid + amp, d, d, pen);
            }
        }
        int count = 0;
        for (int i = 0; i < a.project.markers.length(); i++) {
            JSONObject m = a.project.markers.optJSONObject(i);
            if (!m.optBoolean("beat") || c != null && m.has("source") && !CutBeats.matches(m, c))
                continue;
            count++;
            int at = m == held && moved ? candidate : m.optInt("at");
            float x = axis + (at - center) * zoom;
            if (x < g - 5 * d || x > w) continue;
            boolean selected = m == held || at == center;
            float radius = (selected ? 5.4f : 3.6f) * d;
            pen.setColor(
                    selected
                            ? 0xffffffff
                            : m.optInt("color", m.optBoolean("cutTap") ? ORANGE : TEAL));
            cv.drawRect(x - .65f * d, 20 * d, x + .65f * d, h - 3 * d, pen);
            diamond.rewind();
            diamond.moveTo(x, 20 * d - radius);
            diamond.lineTo(x + radius, 20 * d);
            diamond.lineTo(x, 20 * d + radius);
            diamond.lineTo(x - radius, 20 * d);
            diamond.close();
            cv.drawPath(diamond, pen);
        }
        pen.setColor(0xffffffff);
        cv.drawRect(axis - .7f * d, 16 * d, axis + .7f * d, h - 3 * d, pen);
        String caption =
                c == null
                        ? tr("Add music or tap to mark", "Добавь музыку или поставь бит")
                        : sound == null
                                ? tr("Decoding audio…", "Загрузка звука…")
                                : c.optString("name");
        if (held != null && moved) caption = a.project.time(candidate);
        label(cv, caption, g + 5 * d, 13 * d, 10, 0xffeeeeff, w - g - 88 * d);
        label(cv, count + "  " + tr("beats", "бит."), w - 73 * d, 13 * d, 10, TEAL, 68 * d);
        cv.restore();
    }

    private final Runnable edit = () -> editHeld();

    private void editHeld() {
        if (cancelled || moved || held == null) return;
        JSONObject marker = held;
        cancelled = true;
        reset();
        a.seek(marker.optInt("at"));
        tick();
        a.marker(marker);
    }

    private int frameAt(float x) {
        return Math.max(
                0,
                Math.min(
                        a.project.duration() - 1,
                        downFrame
                                + Math.round(
                                        (x - (a.strip.gutter + getWidth()) * .5f) / downZoom)));
    }

    private void reset() {
        setPressed(false);
        removeCallbacks(edit);
        held = null;
        downClip = null;
        sourceClick = false;
        candidate = -1;
        moved = false;
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        reset();
        super.onDetachedFromWindow();
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        pinch.onTouchEvent(e);
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            reset();
            setPressed(true);
            a.pause();
            cancelled = false;
            downFrame = a.frame;
            downZoom = a.strip.zoom;
            downX = e.getX();
            downClip = visibleClip();
            sourceClick = downX < a.strip.gutter;
            candidate = frameAt(downX);
            if (!sourceClick) {
                int radius = Math.max(0, (int) Math.floor(10 * d / downZoom));
                held = CutBeats.nearest(a.project, downClip, candidate, radius);
                if (held == null && downClip != null) {
                    JSONObject global = CutBeats.nearest(a.project, null, candidate, radius);
                    if (global != null && !global.has("source")) held = global;
                }
                if (held != null
                        && Math.abs(
                                        (getWidth() + a.strip.gutter) * .5f
                                                + (held.optInt("at") - downFrame) * downZoom
                                                - downX)
                                > 12 * d) held = null;
                if (held != null) postDelayed(edit, ViewConfiguration.getLongPressTimeout());
            }
            return true;
        }
        if (e.getPointerCount() > 1 || action == MotionEvent.ACTION_CANCEL) {
            cancelled = true;
            reset();
            return true;
        }
        if (cancelled) return true;
        if (action == MotionEvent.ACTION_MOVE) {
            if (!moved && Math.abs(e.getX() - downX) < 5 * d) return true;
            moved = true;
            removeCallbacks(edit);
            if (held == null) {
                if (!sourceClick)
                    a.seek(
                            CutLayout.drag(
                                    downFrame, e.getX() - downX, downZoom, a.project.duration()));
            } else {
                int at = held.optInt("at") + Math.round((e.getX() - downX) / downZoom);
                candidate = Math.max(0, Math.min(a.project.duration() - 1, at));
                if (downClip != null && held.has("source"))
                    candidate = Math.max(start(downClip), Math.min(end(downClip) - 1, candidate));
                invalidate();
            }
        } else if (action == MotionEvent.ACTION_UP) {
            removeCallbacks(edit);
            if (!moved) performClick();
            else if (held != null) {
                if (CutBeats.move(a.project, held, candidate)) {
                    a.changed();
                    a.seek(candidate);
                    tick();
                } else if (held.optInt("at") != candidate)
                    a.message(tr("This beat position is taken", "На этом кадре уже есть бит"));
            }
            reset();
        }
        return true;
    }
}
