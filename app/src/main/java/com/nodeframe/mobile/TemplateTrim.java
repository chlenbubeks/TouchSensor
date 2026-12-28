package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.StudioIcon.Kind.*;

import android.app.Activity;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.RippleDrawable;
import android.media.MediaPlayer;
import android.os.*;
import android.text.TextUtils;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;

import java.util.Locale;

/** Appears only when filling a template. Never modifies the original media. */
public final class TemplateTrim extends Activity {
    static final String TEMPLATE = "templateInput",
            FROM = "templateStartMs",
            TO = "templateEndMs",
            FPS = "projectFps",
            FRAMES = "slotFrames",
            AUDIO_ONLY = "soundOnly";
    private VideoView video;
    private MediaPlayer player;
    private TextView play, done, info, position;
    private EditText inField, outField;
    private Handles handles;
    private int fps, slot;
    private boolean ready, playing, audio, waiting, zoom;
    private long windowStart, windowEnd;
    private TextView zoomKey;
    private long start, end, duration, at;
    private TouchSensorTheme.Palette p;
    private final Handler main = new Handler(Looper.getMainLooper());

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private LinearLayout line(boolean horizontal) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(horizontal ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        if (horizontal) l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    private TextView text(String s, int sp, int color) {
        TextView v = new TextView(this);
        v.setText(s);
        v.setTextSize(sp);
        v.setTextColor(color);
        v.setGravity(Gravity.CENTER);
        v.setIncludeFontPadding(false);
        v.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return v;
    }

    private TextView button(String s, boolean strong, Runnable run) {
        TextView v = text(s, 13, strong ? p.onPrimary() : p.onSurface());
        v.setPadding(dp(10), 0, dp(10), 0);
        v.setBackground(
                new RippleDrawable(
                        ColorStateList.valueOf(p.ripple()),
                        StudioSurfaces.plate(
                                strong ? p.primary() : p.surfaceContainer(), dp(10), 0, 0),
                        null));
        v.setFocusable(true);
        v.setOnClickListener(t -> run.run());
        return v;
    }

    private EditText field(String name) {
        EditText v = new EditText(this);
        v.setSingleLine();
        v.setTextColor(p.onSurface());
        v.setTextSize(13);
        v.setTypeface(Typeface.MONOSPACE);
        v.setHint("00:00.000");
        v.setHintTextColor(p.onSurfaceVariant());
        v.setContentDescription(name);
        v.setSelectAllOnFocus(true);
        v.setGravity(Gravity.CENTER);
        v.setInputType(
                android.text.InputType.TYPE_CLASS_TEXT
                        | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        v.setImeOptions(
                EditorInfo.IME_ACTION_DONE
                        | EditorInfo.IME_FLAG_NO_EXTRACT_UI
                        | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        v.setPadding(dp(3), 0, dp(3), 0);
        v.setBackground(StudioSurfaces.plate(p.surfaceContainer(), dp(9), 0, 0));
        v.setOnEditorActionListener(
                (w, action, event) -> {
                    if (action != EditorInfo.IME_ACTION_DONE) return false;
                    if (read()) {
                        seek(v == inField ? start : Math.max(start, end - frameMs()));
                        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                                .hideSoftInputFromWindow(v.getWindowToken(), 0);
                        v.clearFocus();
                    }
                    return true;
                });
        v.setOnFocusChangeListener(
                (w, focus) -> {
                    if (focus) pause();
                });
        return v;
    }

    private void weight(LinearLayout l, View v, int h) {
        l.addView(v, new LinearLayout.LayoutParams(0, dp(h), 1));
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        p =
                TouchSensorTheme.palette(
                        getSharedPreferences("projects", 0).getBoolean(MainActivity.LIGHT, false));
        fps = Math.max(1, getIntent().getIntExtra(FPS, 30));
        slot = getIntent().getIntExtra(FRAMES, 0);
        audio = getIntent().getBooleanExtra(AUDIO_ONLY, false);
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        if (b != null) {
            start = b.getLong(FROM);
            end = b.getLong(TO);
            zoom = b.getBoolean("zoom");
        }
        LinearLayout root = line(false);
        root.setBackgroundColor(p.background());
        root.setFocusableInTouchMode(true);
        root.setPadding(dp(10), dp(4), dp(10), dp(5));
        if (Build.VERSION.SDK_INT >= 30)
            root.setOnApplyWindowInsetsListener(
                    (v, i) -> {
                        android.graphics.Insets in =
                                i.getInsets(
                                        WindowInsets.Type.systemBars()
                                                | WindowInsets.Type.displayCutout()
                                                | WindowInsets.Type.ime());
                        v.setPadding(
                                in.left + dp(10),
                                in.top + dp(3),
                                in.right + dp(10),
                                in.bottom + dp(5));
                        return i;
                    });
        LinearLayout top = line(true);
        TextView back = button("‹", false, this::finish);
        back.setTextSize(25);
        StudioSurfaces.describe(back, tr("Back to gallery", "В галерею"));
        top.addView(back, dp(40), dp(40));
        TextView title = text(tr("Select range", "Выбрать фрагмент"), 15, p.onSurface());
        title.setSingleLine();
        title.setEllipsize(TextUtils.TruncateAt.END);
        weight(top, title, 40);
        done = button(tr("Use range", "Вставить"), true, this::accept);
        top.addView(done, -2, dp(40));
        root.addView(top, -1, dp(44));
        FrameLayout screen = new FrameLayout(this);
        screen.setBackgroundColor(p.preview());
        video = new VideoView(this);
        screen.addView(video, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        if (audio) {
            TextView mark = text(tr("Audio track", "Аудиодорожка"), 14, 0xff9fecd5);
            mark.setCompoundDrawables(null, new StudioIcon(MUSIC, 0xff9fecd5, dp(36)), null, null);
            mark.setCompoundDrawablePadding(dp(7));
            mark.setBackgroundColor(p.preview());
            screen.addView(mark, -1, -1);
        }
        screen.setOnClickListener(v -> toggle());
        video.setOnClickListener(v -> toggle());
        root.addView(screen, new LinearLayout.LayoutParams(-1, 0, 1));
        info = text(tr("Reading duration…", "Определяю длительность…"), 12, p.onSurfaceVariant());
        info.setMaxLines(2);
        info.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout lens = line(true);
        lens.addView(info, new LinearLayout.LayoutParams(0, dp(38), 1));
        zoomKey =
                button(
                        tr("Zoom", "Точнее"),
                        false,
                        () -> {
                            if (!read()) return;
                            pause();
                            zoom = !zoom;
                            if (zoom) focusRange();
                            sync();
                            seek(start);
                        });
        zoomKey.setTextSize(12);
        lens.addView(zoomKey, -2, dp(35));
        root.addView(lens, -1, dp(39));
        handles = new Handles();
        root.addView(handles, -1, dp(44));
        LinearLayout row = line(true);
        play = button("▶", false, this::toggle);
        row.addView(play, dp(42), dp(40));
        row.addView(text(tr("In", "От"), 11, p.onSurfaceVariant()), dp(28), dp(40));
        inField = field(tr("In point", "Начало"));
        weight(row, inField, 40);
        row.addView(text(tr("Out", "До"), 11, p.onSurfaceVariant()), dp(30), dp(40));
        outField = field(tr("Out point", "Конец"));
        weight(row, outField, 40);
        position = text("", 12, p.onSurfaceVariant());
        position.setTypeface(Typeface.MONOSPACE);
        if (getResources().getConfiguration().screenWidthDp >= 470)
            row.addView(position, dp(104), dp(40));
        row.addView(button("↺", false, this::reset), dp(40), dp(40));
        StudioSurfaces.describe(
                row.getChildAt(row.getChildCount() - 1), tr("Reset range", "Сбросить границы"));
        root.addView(row, -1, dp(44));
        setContentView(root);
        root.requestFocus();
        enable(false);
        StudioSurfaces.describe(play, tr("Preview range", "Просмотреть фрагмент"));
    }

    private void enable(boolean on) {
        for (View v : new View[] {play, done, inField, outField, handles}) {
            v.setEnabled(on);
            v.setAlpha(on ? 1 : .45f);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        done.setText(tr("Use range", "Вставить"));
        done.setOnClickListener(v -> accept());
        video.setOnPreparedListener(
                mp -> {
                    if (isFinishing() || isDestroyed()) return;
                    duration = mp.getDuration();
                    if (duration <= 0) {
                        unavailable();
                        return;
                    }
                    player = mp;
                    ready = true;
                    enable(true);
                    mp.setOnSeekCompleteListener(
                            q -> {
                                if (q != player) return;
                                waiting = false;
                                if (playing) {
                                    video.start();
                                    main.removeCallbacks(tick);
                                    main.post(tick);
                                }
                            });
                    if (end <= start || end > duration) reset();
                    else {
                        windowStart = 0;
                        windowEnd = duration;
                        if (zoom) focusRange();
                        sync();
                        seek(start);
                    }
                });
        video.setOnCompletionListener(
                mp -> {
                    if (ready) {
                        pause();
                        seek(start);
                    }
                });
        video.setOnErrorListener(
                (mp, what, extra) -> {
                    unavailable();
                    return true;
                });
        try {
            video.setVideoURI(getIntent().getData());
        } catch (RuntimeException e) {
            unavailable();
        }
    }

    private void unavailable() {
        pause();
        ready = false;
        enable(false);
        info.setText(
                tr(
                        "No preview. You can use the original file.",
                        "Нет предпросмотра. Можно вставить весь файл."));
        done.setEnabled(true);
        done.setAlpha(1);
        done.setText(tr("Use file", "Весь файл"));
        done.setOnClickListener(v -> finishWith(false));
    }

    @Override
    protected void onPause() {
        pause();
        super.onPause();
    }

    @Override
    protected void onStop() {
        ready = false;
        waiting = false;
        player = null;
        video.stopPlayback();
        super.onStop();
    }

    @Override
    protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putLong(FROM, start);
        b.putLong(TO, end);
        b.putBoolean("zoom", zoom);
    }

    private long frameMs() {
        return Math.max(1, Math.round(1000d / fps));
    }

    private void reset() {
        if (!ready) return;
        pause();
        start = 0;
        end = slot > 0 ? Math.min(duration, Math.max(1, Math.round(slot * 1000d / fps))) : duration;
        zoom = false;
        windowStart = 0;
        windowEnd = duration;
        sync();
        seek(start);
    }

    private boolean read() {
        if (!ready) return false;
        long lo, hi;
        try {
            lo = TemplateRange.parse(inField.getText().toString());
        } catch (RuntimeException e) {
            inField.setError(tr("Use 01:04.500 or 64.5", "Введи 01:04.500 или 64,5"));
            return false;
        }
        try {
            hi = TemplateRange.parse(outField.getText().toString());
        } catch (RuntimeException e) {
            outField.setError(tr("Use 01:08 or 68", "Введи 01:08 или 68"));
            return false;
        }
        if (hi > duration || lo >= hi) {
            outField.setError(
                    tr("End must follow start, up to ", "Конец должен быть позже начала, максимум ")
                            + TemplateRange.clock(duration));
            return false;
        }
        if (lo < windowStart || hi > windowEnd) zoom = false;
        start = lo;
        end = hi;
        sync();
        return true;
    }

    private void focusRange() {
        long span = Math.max(1500, (end - start) * 2);
        windowStart = Math.max(0, start - (span - (end - start)) / 2);
        windowEnd = Math.min(duration, windowStart + span);
        windowStart = Math.max(0, windowEnd - span);
    }

    private void sync() {
        if (!zoom) {
            windowStart = 0;
            windowEnd = duration;
        }
        zoomKey.setText(zoom ? tr("Full", "Всё") : tr("Zoom", "Точнее"));
        zoomKey.setTextColor(zoom ? p.primary() : p.onSurface());
        zoomKey.setEnabled(zoom || end - start < duration);
        zoomKey.setAlpha(zoomKey.isEnabled() ? 1f : .4f);
        inField.setText(TemplateRange.clock(start));
        outField.setText(TemplateRange.clock(end));
        inField.setError(null);
        outField.setError(null);
        String label = TemplateRange.clock(end - start) + "  /  " + TemplateRange.clock(duration);
        if (slot > 0) {
            int span = new TemplateRange(start, end).frames(fps);
            label += String.format(Locale.ROOT, "  ·  %.2f×", span / (double) slot);
            if (!TemplateRange.fits(span, slot))
                label = tr("Adjust length for 0.05–16×", "Выбери длину для скорости 0,05–16×");
        }
        info.setText(label);
        handles.invalidate();
    }

    private void seek(long when) {
        if (!ready) return;
        at = Math.max(0, Math.min(duration - 1, when));
        handles.invalidate();
        position.setText(TemplateRange.clock(at));
        try {
            waiting = true;
            if (Build.VERSION.SDK_INT >= 26) player.seekTo(at, MediaPlayer.SEEK_CLOSEST);
            else video.seekTo((int) at);
        } catch (IllegalStateException e) {
            waiting = false;
        }
    }

    private void toggle() {
        if (!ready) return;
        if (playing) {
            pause();
            return;
        }
        if (!read()) return;
        playing = true;
        play.setText("Ⅱ");
        StudioSurfaces.describe(play, tr("Pause", "Пауза"));
        seek(start);
        main.removeCallbacks(tick);
        main.postDelayed(tick, 280);
    }

    private void pause() {
        playing = false;
        main.removeCallbacks(tick);
        if (ready && video.isPlaying()) video.pause();
        play.setText("▶");
        StudioSurfaces.describe(play, tr("Preview range", "Просмотреть фрагмент"));
    }

    private final Runnable tick =
            new Runnable() {
                public void run() {
                    if (!playing || !ready) return;
                    if (waiting) {
                        waiting = false;
                        video.start();
                    }
                    at = video.getCurrentPosition();
                    if (at >= end) {
                        pause();
                        seek(start);
                        return;
                    }
                    position.setText(TemplateRange.clock(at));
                    handles.invalidate();
                    main.postDelayed(this, Math.max(8, Math.min(32, end - at)));
                }
            };

    private void accept() {
        if (!read()) return;
        if (slot > 0 && !TemplateRange.fits(new TemplateRange(start, end).frames(fps), slot)) {
            info.setText(
                    tr(
                            "Use a different range to fit the slot",
                            "Измени длину отрезка под ячейку шаблона"));
            return;
        }
        finishWith(true);
    }

    private void finishWith(boolean range) {
        Intent data = new Intent().setData(getIntent().getData()).putExtra(TEMPLATE, true);
        if (range) data.putExtra(FROM, start).putExtra(TO, end);
        setResult(RESULT_OK, data);
        finish();
    }

    static TemplateRange selection(Intent i) {
        if (i == null || !i.getBooleanExtra(TEMPLATE, false) || !i.hasExtra(TO)) return null;
        return new TemplateRange(i.getLongExtra(FROM, 0), i.getLongExtra(TO, 0));
    }

    private final class Handles extends View {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        int target;
        long anchor, oldStart, oldEnd;

        Handles() {
            super(TemplateTrim.this);
            setContentDescription(tr("Drag ends or move range", "Тяни границы или весь фрагмент"));
        }

        float x(long time) {
            return dp(15)
                    + (getWidth() - dp(30))
                            * ((time - windowStart) / (float) Math.max(1, windowEnd - windowStart));
        }

        @Override
        protected void onDraw(Canvas c) {
            float a = x(start), b = x(end), y = getHeight() * .5f;
            paint.setColor(p.surfaceContainer());
            c.drawRoundRect(dp(4), y - dp(10), getWidth() - dp(4), y + dp(10), dp(6), dp(6), paint);
            if (!ready) return;
            paint.setColor(p.primaryContainer());
            c.drawRect(a, y - dp(10), b, y + dp(10), paint);
            paint.setColor(p.onSurfaceVariant());
            for (int i = 0; i <= 40; i++) {
                float xx = x(windowStart + (windowEnd - windowStart) * i / 40);
                float h = dp(i % 5 == 0 ? 6 : 3);
                c.drawRect(xx, y - h, xx + Math.max(1, dp(.8f)), y + h, paint);
            }
            for (int i = 0; i < 2; i++) {
                float edge = i == 0 ? a - dp(6) : b + dp(6);
                paint.setColor(p.primary());
                c.drawRoundRect(
                        edge - dp(6), y - dp(16), edge + dp(6), y + dp(16), dp(4), dp(4), paint);
                paint.setColor(p.onPrimary());
                c.drawRect(edge - dp(1), y - dp(6), edge + dp(1), y + dp(6), paint);
            }
            paint.setColor(p.onSurface());
            c.drawRect(x(at) - dp(1), 0, x(at) + dp(1), getHeight(), paint);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (!ready) return false;
            float px = e.getX();
            long ms =
                    Math.max(
                            windowStart,
                            Math.min(
                                    windowEnd,
                                    windowStart
                                            + Math.round(
                                                    (px - dp(15))
                                                            * (double) (windowEnd - windowStart)
                                                            / Math.max(1, getWidth() - dp(30)))));
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                pause();
                if (!read()) return false;
                anchor = ms;
                oldStart = start;
                oldEnd = end;
                float lo = x(start), hi = x(end);
                target = px <= (lo + hi) / 2 && px <= lo + dp(11) ? 0 : px >= hi - dp(11) ? 1 : 2;
            } else if (e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                start = oldStart;
                end = oldEnd;
                sync();
                seek(start);
                return true;
            }
            long unit = Math.min(duration, frameMs());
            if (target == 0) start = Math.max(0, Math.min(ms, end - unit));
            else if (target == 1) end = Math.min(duration, Math.max(ms, start + unit));
            else {
                long diff =
                        Math.max(windowStart - oldStart, Math.min(windowEnd - oldEnd, ms - anchor));
                start = oldStart + diff;
                end = oldEnd + diff;
            }
            sync();
            seek(target == 1 ? Math.max(start, end - unit) : start);
            if (e.getActionMasked() == MotionEvent.ACTION_UP) performClick();
            return true;
        }

        @Override
        public boolean performClick() {
            super.performClick();
            return true;
        }
    }
}
