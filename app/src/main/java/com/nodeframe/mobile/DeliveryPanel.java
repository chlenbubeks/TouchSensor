package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.DeliveryPlan.Mode.*;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.Build;
import android.view.*;
import android.widget.*;

import java.io.*;
import java.util.*;
import java.util.function.LongConsumer;

/** Shared Nodes and Timeline export UI. Framing changes the output, never the scene. */
final class DeliveryPanel {
    static final int FOLDER = 313;
    private final Activity a;
    private final ExportFolder folder;
    private final LongConsumer started;
    private final SharedPreferences prefs;
    private final int surface, card, accent, ink, muted, selected;
    private final boolean light;
    private Dialog dialog;
    private LinearLayout content;
    private TextView go, destination;
    private SplitView view;
    private Bitmap preview;
    private DeliveryPreview reader;
    private String framingKey;
    private boolean unavailable;
    private ProjectSettings project;
    private DeliveryPlan.Crop original;
    private ExportSettings options;
    private String scene, target, title;
    private final DeliveryPlan.Crop[] crops = new DeliveryPlan.Crop[3];
    private final boolean[] included = {true, true, true};
    private int picked, shortEdge = 1080;
    private int frame;
    private boolean busy, history;
    private volatile boolean detached;
    private final TextView[] modes = new TextView[4];
    private final TextView[] aspect = new TextView[3];
    private final SeekBar[] sliders = new SeekBar[3];
    private final TextView[] readout = new TextView[3];
    private boolean adjusting;
    private DeliveryPlan.Mode current = RECOVERABLE;
    private RenderJournal pending;
    private final ArrayList<RenderJournal> saved = new ArrayList<>();
    private String stagedForDelete;

    static String label() {
        return tr("More export options", "Другие варианты экспорта");
    }

    static String hint() {
        return tr(
                "Resume · 3 formats · PNG alpha · HDR",
                "Продолжение · 3 формата · PNG с альфой · HDR");
    }

    DeliveryPanel(Activity a, boolean light, LongConsumer started) {
        this.a = a;
        this.light = light;
        this.started = started;
        TouchSensorTheme.Palette palette=TouchSensorTheme.palette(light);
        surface=palette.surface();
        card=palette.surfaceContainer();
        accent=palette.primary();
        ink=palette.onSurface();
        muted=palette.onSurfaceVariant();
        selected=palette.primaryContainer();
        prefs = a.getSharedPreferences("delivery-16", Context.MODE_PRIVATE);
        folder = new ExportFolder(a);
    }

    private int dp(float n) {
        return Math.round(n * a.getResources().getDisplayMetrics().density);
    }

    private LinearLayout layout(boolean row) {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(row ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        if (row) l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    private GradientDrawable bg(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    private static LinearLayout.LayoutParams size(int w, int h, float weight) {
        return new LinearLayout.LayoutParams(w, h, weight);
    }

    private void cell(LinearLayout row, View v, float weight, int height) {
        LinearLayout.LayoutParams s = size(0, height, weight);
        if (row.getChildCount() > 0) s.leftMargin = dp(5);
        row.addView(v, s);
    }

    private void line(LinearLayout parent, View v, int height) {
        LinearLayout.LayoutParams s = size(-1, height, 0);
        if (parent.getChildCount() > 0) s.topMargin = dp(4);
        parent.addView(v, s);
    }

    private TextView text(String title, int color, int sp, boolean strong) {
        TextView t = new TextView(a);
        t.setText(title);
        t.setTextColor(color);
        t.setTextSize(sp);
        t.setIncludeFontPadding(false);
        if (strong) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }

    private TextView button(String title, Runnable task) {
        TextView t = text(title, ink, 13, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(6), dp(4), dp(6), dp(4));
        t.setMinHeight(dp(38));
        t.setClickable(true);
        t.setFocusable(true);
        t.setOnClickListener(
                v -> {
                    if (!busy) task.run();
                });
        style(t, false);
        return t;
    }

    private void style(TextView t, boolean on) {
        t.setTextColor(on ? accent : ink);
        t.setSelected(on);
        t.setBackground(
                new RippleDrawable(
                        ColorStateList.valueOf(light ? 0x202d5c9f : 0x24ffffff),
                        bg(on ? selected : card, 10),
                        null));
    }

    private void note(String s) {
        TextView t = text(s, muted, 12, false);
        t.setLineSpacing(dp(2), 1);
        line(content, t, -2);
    }

    private TextView choice(String s, boolean on, Runnable fn) {
        TextView t = button(s, fn);
        style(t, on);
        line(content, t, -2);
        return t;
    }

    private void message(String s) {
        Toast.makeText(a, s == null ? tr("Cannot export", "Ошибка экспорта") : s, Toast.LENGTH_LONG)
                .show();
    }

    private boolean showing() {
        return !detached
                && !a.isDestroyed()
                && !a.isFinishing()
                && dialog != null
                && dialog.isShowing();
    }

    void close() {
        detached = true;
        if (dialog != null && dialog.isShowing()) dialog.dismiss();
        releasePreview();
    }

    void open(
            String projectId,
            String name,
            ProjectSettings ps,
            ExportSettings options,
            String snapshot,
            String id,
            int at,
            Bitmap monitor) {
        if (ps.width > DeliveryPlan.MAX_SIDE || ps.height > DeliveryPlan.MAX_SIDE) {
            message(
                    tr(
                            "Use a project size up to 8192 px per side for these modes.",
                            "Для этих режимов задай размер проекта до 8192 пикселей по каждой"
                                    + " стороне."));
            return;
        }
        title = name;
        project = ps;
        original = new DeliveryPlan.Crop(ps.width, ps.height);
        this.options = options;
        scene = snapshot;
        target = id;
        frame = at;
        preview = monitor;
        framingKey = projectId + "." + ps.width + "x" + ps.height + ".";
        frame = Math.max(0, Math.min(frame, (int) ps.durationFrames() - 1));
        shortEdge = prefs.getInt("edge", 1080);
        if (shortEdge != 720 && shortEdge != 1080 && shortEdge != 1440 && shortEdge != 2160)
            shortEdge = 1080;
        for (int i = 0; i < 3; i++) {
            crops[i] =
                    crop(
                            i,
                            prefs.getFloat(framingKey + "x" + i, .5f),
                            prefs.getFloat(framingKey + "y" + i, .5f),
                            prefs.getFloat(framingKey + "z" + i, 1));
        }
        build();
        TimelineAudio audio = a instanceof TimelineActivity t ? t.sound : null;
        reader =
                new DeliveryPreview(
                        a,
                        audio,
                        ps,
                        scene,
                        target,
                        (renderedFrame, picture) ->
                                a.runOnUiThread(
                                        () -> {
                                            if (!showing() || history || frame != renderedFrame) {
                                                if (picture != null) picture.recycle();
                                                return;
                                            }
                                            preview = picture;
                                            unavailable = picture == null;
                                            view.invalidate();
                                        }));
        reader.seek(frame);
    }

    private void releasePreview() {
        if (reader != null) {
            reader.close();
            reader = null;
        }
        preview = null;
    }

    void history() {
        releasePreview();
        history = true;
        build();
        loadJobs();
    }

    private String frameText() {
        return String.format(AppLanguage.locale(), "%d / %d", frame + 1, project.durationFrames());
    }

    private void scrubControl(LinearLayout left) {
        int last = (int) project.durationFrames() - 1;
        if (last <= 0) return;
        LinearLayout row = layout(true);
        TextView position = text(frameText(), ink, 11, false);
        position.setSingleLine(true);
        SeekBar scrub = new SeekBar(a);
        int range = Math.min(1000000, last);
        scrub.setMax(range);
        scrub.setProgress((int) Math.round(frame * (double) range / last));
        scrub.setThumbTintList(ColorStateList.valueOf(accent));
        scrub.setProgressTintList(ColorStateList.valueOf(accent));
        scrub.setContentDescription(tr("Preview frame", "Кадр предпросмотра"));
        scrub.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {
                    public void onStartTrackingTouch(SeekBar s) {}

                    public void onStopTrackingTouch(SeekBar s) {}

                    public void onProgressChanged(SeekBar s, int progress, boolean user) {
                        if (!user || reader == null) return;
                        frame = (int) Math.round(progress * (double) last / range);
                        position.setText(frameText());
                        unavailable = false;
                        reader.seek(frame);
                    }
                });
        row.addView(position, -2, dp(36));
        cell(row, scrub, 1, dp(36));
        line(left, row, -2);
    }

    private void build() {
        dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout root = layout(false);
        boolean portrait=a.getResources().getConfiguration().screenWidthDp<530
                &&a.getResources().getConfiguration().screenHeightDp>430;
        root.setPadding(dp(9), dp(6), dp(9), dp(9));
        root.setBackground(bg(surface, 17));
        LinearLayout top = layout(true);
        if (!history) {
            String[] headers = {tr("Resume", "Частями"), tr("Formats", "Форматы"), "PNG", "HDR"};
            for (int i = 0; i < 4; i++) {
                int k = i;
                modes[i] =
                        button(
                                headers[i],
                                () -> {
                                    current =
                                            new DeliveryPlan.Mode[] {
                                                        RECOVERABLE, FORMATS, PNG, HDR10
                                                    }
                                                    [k];
                                    refresh();
                                });
                if (portrait) {
                    modes[i].setTextSize(11);
                    modes[i].setPadding(0,0,0,0);
                }
                cell(top, modes[i], i < 2 ? 1.22f : .78f, dp(39));
            }
        } else cell(top, text(tr("Paused exports", "Прерванные экспорты"), ink, 18, true), 1, -2);
        TextView close = button("×", this::close);
        close.setTextSize(21);
        close.setContentDescription(tr("Close", "Закрыть"));
        LinearLayout.LayoutParams cross = size(dp(40), dp(39), 0);
        cross.leftMargin = dp(8);
        top.addView(close, cross);
        root.addView(top, -1, -2);
        LinearLayout body = layout(!portrait);
        LinearLayout.LayoutParams bs = size(-1, 0, 1);
        bs.topMargin = bs.bottomMargin = dp(6);
        root.addView(body, bs);
        if (!history) {
            LinearLayout left = layout(false);
            left.setPadding(0, 0, dp(portrait?0:6), 0);
            if(portrait)body.addView(left,size(-1,0,1.12f));
            else cell(body, left, .97f, -1);
            view = new SplitView();
            view.setBackground(bg(0xff06090d, 14));
            view.setClipToOutline(true);
            left.addView(view, size(-1, 0, 1));
            scrubControl(left);
            LinearLayout variants = layout(true);
            variants.setTag("variants");
            String[] names = {"9:16", "1:1", "16:9"};
            for (int i = 0; i < 3; i++) {
                int k = i;
                aspect[i] =
                        button(
                                names[i],
                                () -> {
                                    picked = k;
                                    refresh();
                                });
                cell(variants, aspect[i], 1, dp(38));
            }
            line(left, variants, -2);
        }
        ScrollView scroll = new ScrollView(a);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(5));
        content = layout(false);
        content.setPadding(dp(4), dp(3), dp(4), dp(6));
        scroll.addView(content, -1, -2);
        if(portrait)body.addView(scroll,size(-1,0,1));
        else cell(body, scroll, 1, -1);
        LinearLayout foot = layout(true);
        destination = button("", this::pick);
        destination.setTextSize(12);
        destination.setMaxLines(2);
        destination.setEllipsize(android.text.TextUtils.TruncateAt.END);
        cell(foot, destination, 1, dp(44));
        go = button("", this::begin);
        go.setTextColor(TouchSensorTheme.palette(light).onPrimary());
        go.setBackground(
                new RippleDrawable(ColorStateList.valueOf(0x33ffffff), bg(accent, 11), null));
        if (history) go.setVisibility(View.GONE);
        cell(foot, go, 1, dp(44));
        root.addView(foot, -1, -2);
        dialog.setContentView(root);
        Window w = dialog.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setDimAmount(.44f);
        dialog.setOnDismissListener(
                d -> {
                    detached = true;
                    releasePreview();
                });
        dialog.show();
        View decor = a.getWindow().getDecorView();
        int width = decor.getWidth(), height = decor.getHeight();
        if (width <= 0 || height <= 0) {
            width = a.getResources().getDisplayMetrics().widthPixels;
            height = a.getResources().getDisplayMetrics().heightPixels;
        }
        w.setLayout(
                Math.min(dp(history ? 610 : 840), Math.round(width * .94f)),
                Math.min(dp(portrait?790:480), Math.round(height * .94f)));
        w.getDecorView().setSystemUiVisibility(decor.getSystemUiVisibility());
        if (a.getSharedPreferences("projects", Context.MODE_PRIVATE).getBoolean("motion", true)) {
            root.setAlpha(0);
            root.setTranslationY(dp(8));
            root.animate().alpha(1).translationY(0).setDuration(180).start();
        }
        folderLabel();
        if (!history) refresh();
    }

    private void folderLabel() {
        destination.setText(
                folder.tree() == null
                        ? tr("Choose & remember folder", "Выбрать и запомнить папку")
                        : tr("Folder · ", "Папка · ") + folder.name() + "  ↗");
    }

    private void refresh() {
        go.setEnabled(true);
        go.setAlpha(1);
        for (int i = 0; i < 4; i++) style(modes[i], i == Math.min(3, current.ordinal()));
        ((View) aspect[0].getParent()).setVisibility(current == FORMATS ? View.VISIBLE : View.GONE);
        content.removeAllViews();
        int w = project.width, h = project.height;
        String size =
                w
                        + "×"
                        + h
                        + "  ·  "
                        + project.frameRate
                        + " FPS  ·  "
                        + project.durationFrames()
                        + tr(" frames", " кадр.");
        if (current == FORMATS) framing();
        else if (current == PNG) {
            line(content, text("RGBA  ·  PNG  ·  ZIP", ink, 17, true), -2);
            note(size);
            note(
                    tr(
                            "Transparent frames with straight alpha. One ZIP with numbered PNGs and"
                                    + " sequence.json. Audio is excluded.",
                            "Кадры с прямым альфа-каналом. Один ZIP с нумерованными PNG и"
                                    + " sequence.json. Без звука."));
            note(
                    tr(
                            "Hide opaque background layers before exporting.",
                            "Перед экспортом скрой непрозрачный фон."));
            go.setText(tr("Save PNG sequence", "Сохранить серию PNG"));
        } else if (current == RECOVERABLE) {
            line(content, text(tr("Resumable MP4", "MP4 с продолжением"), ink, 17, true), -2);
            note(size + "  ·  " + options.codec.label);
            note(
                    tr(
                            "Pause in the notification or editor. Resume a saved render in"
                                    + " Projects, even after restarting the phone.",
                            "Пауза доступна в уведомлении и редакторе. Продолжить можно в"
                                    + " «Проектах» даже после перезапуска телефона."));
            note(
                    tr(
                            "Keep source files in place. Allow space for the video parts and the"
                                    + " finished file.",
                            "Оставь исходники на месте. Понадобится место под части видео и"
                                    + " итоговый файл."));
            choice(
                    tr("Paused exports", "Прерванные экспорты"),
                    false,
                    () -> {
                        dialog.setOnDismissListener(null);
                        dialog.dismiss();
                        history();
                    });
            go.setText(tr("Start render", "Начать рендер"));
        } else {
            note(size);
            choice(
                    tr("Keep HDR · HEVC Main 10", "Сохранить HDR · HEVC Main 10"),
                    current == HDR10,
                    () -> {
                        current = HDR10;
                        refresh();
                    });
            choice(
                    "HDR → SDR · OpenGL",
                    current == TONE_GL,
                    () -> {
                        current = TONE_GL;
                        refresh();
                    });
            choice(
                    "HDR → SDR · MediaCodec",
                    current == TONE_CODEC,
                    () -> {
                        current = TONE_CODEC;
                        refresh();
                    });
            note(
                    tr(
                            "10-bit BT.2020 input · PQ or HLG. Use constant FPS matching the"
                                    + " project. Straight cuts or a compatible TOP chain. No silent"
                                    + " fallback.",
                            "Вход 10 бит BT.2020 · PQ или HLG. Постоянный FPS как у проекта. Прямая"
                                    + " склейка или совместимая цепочка TOP. Режим сохраняется"
                                    + " строго."));
            note(
                    tr(
                            "Android 13+ for HDR, 10+ for OpenGL and 12+ for MediaCodec. Device"
                                    + " support required.",
                            "HDR от Android 13, OpenGL от 10, MediaCodec от 12. Нужна поддержка"
                                    + " устройства."));
            go.setText(
                    current == HDR10
                            ? tr("Export HDR", "Экспорт HDR")
                            : tr("Convert to SDR", "Сохранить в SDR"));
        }
        if (current != PNG)
            note(
                    options.includeAudio
                            ? tr("Audio · project mix", "Звук · микс проекта")
                            : tr("Audio off", "Звук выключен"));
        ((ScrollView) content.getParent()).scrollTo(0, 0);
        view.invalidate();
    }

    private DeliveryPlan.Crop crop(int i, float x, float y, float scale) {
        int longEdge = shortEdge * 16 / 9;
        return new DeliveryPlan.Crop(
                i == 2 ? longEdge : shortEdge, i == 0 ? longEdge : shortEdge, x, y, scale);
    }

    private void framing() {
        for (int i = 0; i < 3; i++) {
            String aspectTitle =
                    String.format(
                            Locale.ROOT,
                            "%s%s",
                            included[i] ? "✓  " : "",
                            i == 0 ? "9:16" : i == 1 ? "1:1" : "16:9");
            aspect[i].setText(aspectTitle);
            style(aspect[i], i == picked);
        }
        int n = 0;
        for (boolean b : included) if (b) n++;
        go.setText(String.format(AppLanguage.locale(), tr("Export %d MP4", "Экспорт · %d MP4"), n));
        go.setEnabled(n > 0);
        go.setAlpha(n > 0 ? 1f : .5f);
        boolean yes = included[picked];
        choice(
                (yes ? "✓  " : "＋  ")
                        + crops[picked].dimensions()
                        + "  ·  "
                        + tr("In queue", "В очереди"),
                yes,
                () -> {
                    included[picked] = !yes;
                    refresh();
                });
        LinearLayout sizes = layout(true);
        for (int edge : new int[] {720, 1080, 1440, 2160}) {
            TextView option =
                    button(
                            edge + "",
                            () -> {
                                shortEdge = edge;
                                for (int i = 0; i < 3; i++)
                                    crops[i] = crop(i, crops[i].x, crops[i].y, crops[i].zoom);
                                refresh();
                            });
            style(option, edge == shortEdge);
            option.setTextSize(12);
            cell(sizes, option, 1, dp(38));
        }
        line(content, sizes, -2);
        for (int i = 0; i < 3; i++) {
            int k = i;
            LinearLayout l = layout(true);
            readout[i] = text("", ink, 12, true);
            l.addView(readout[i], dp(82), dp(36));
            SeekBar s = sliders[i] = new SeekBar(a);
            s.setMax(i == 0 ? 700 : 1000);
            s.setThumbTintList(ColorStateList.valueOf(accent));
            s.setProgressTintList(ColorStateList.valueOf(accent));
            s.setContentDescription(i == 0 ? tr("Zoom", "Зум") : i == 1 ? "X" : "Y");
            s.setOnSeekBarChangeListener(
                    new SeekBar.OnSeekBarChangeListener() {
                        public void onStartTrackingTouch(SeekBar b) {}

                        public void onStopTrackingTouch(SeekBar b) {}

                        public void onProgressChanged(SeekBar b, int v, boolean user) {
                            if (!user || adjusting) return;
                            DeliveryPlan.Crop c = crops[picked];
                            crops[picked] =
                                    crop(
                                            picked,
                                            k == 1 ? v / 1000f : c.x,
                                            k == 2 ? v / 1000f : c.y,
                                            k == 0 ? 1 + v / 100f : c.zoom);
                            sync();
                        }
                    });
            cell(l, s, 1, dp(40));
            line(content, l, -2);
        }
        sync();
        choice(
                tr("Center & reset", "По центру · сброс"),
                false,
                () -> {
                    crops[picked] = crop(picked, .5f, .5f, 1);
                    sync();
                });
        note(
                tr(
                        "Drag to reframe and pinch to zoom. Scrub to check another frame. Framing"
                                + " is saved separately per project and aspect ratio. Size sets the"
                                + " short side.",
                        "Двигай кадр и меняй масштаб двумя пальцами. Проверь другие кадры на шкале."
                            + " У каждого проекта и формата своя область. Размер задаёт короткую"
                            + " сторону."));
    }

    private void sync() {
        adjusting = true;
        DeliveryPlan.Crop c = crops[picked];
        readout[0].setText(String.format(Locale.ROOT, "× %.2f", c.zoom));
        readout[1].setText(String.format(Locale.ROOT, "X   %d%%", Math.round(100 * c.x)));
        readout[2].setText(String.format(Locale.ROOT, "Y   %d%%", Math.round(100 * c.y)));
        sliders[0].setProgress(Math.round(100 * (c.zoom - 1)));
        sliders[1].setProgress(Math.round(1000 * c.x));
        sliders[2].setProgress(Math.round(1000 * c.y));
        adjusting = false;
        view.invalidate();
    }

    private class SplitView extends View {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        float dx, dy, lastX, lastY, frameW, frameH;
        boolean pan;
        final ScaleGestureDetector pinch;

        SplitView() {
            super(a);
            setContentDescription(
                    tr(
                            "Crop preview. Drag to move and pinch to zoom.",
                            "Кадрирование. Перетащи кадр, масштаб двумя пальцами."));
            pinch =
                    new ScaleGestureDetector(
                            a,
                            new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                                @Override
                                public boolean onScale(ScaleGestureDetector d) {
                                    if (frameW <= 0 || frameH <= 0) return false;
                                    float x = .5f + (d.getFocusX() - getWidth() * .5f) / frameW;
                                    float y = .5f + (d.getFocusY() - getHeight() * .5f) / frameH;
                                    crops[picked] =
                                            crops[picked].scaleAt(
                                                    project.width,
                                                    project.height,
                                                    d.getScaleFactor(),
                                                    x,
                                                    y);
                                    sync();
                                    return true;
                                }
                            });
            pinch.setQuickScaleEnabled(false);
        }

        @Override
        protected void onDraw(Canvas cv) {
            DeliveryPlan.Crop c = current == FORMATS ? crops[picked] : original;
            float scale =
                    Math.min(
                            (getWidth() - dp(12)) / (float) c.width,
                            (getHeight() - dp(12)) / (float) c.height);
            if (scale <= 0) return;
            float w = frameW = c.width * scale, h = frameH = c.height * scale;
            cv.save();
            cv.translate((getWidth() - w) / 2, (getHeight() - h) / 2);
            cv.clipRect(0, 0, w, h);
            if (current == PNG) {
                int n = dp(9);
                for (int y = 0; y < h; y += n)
                    for (int x = 0; x < w; x += n) {
                        paint.setColor(((x / n + y / n) & 1) == 0 ? 0xff525766 : 0xff343846);
                        cv.drawRect(x, y, x + n, y + n, paint);
                    }
            } else cv.drawColor(Color.BLACK);
            RectF rect = c.drawIn(project.width, project.height, w, h);
            dx = rect.width() - w;
            dy = rect.height() - h;
            if (preview != null && !preview.isRecycled()) cv.drawBitmap(preview, null, rect, paint);
            else {
                paint.setColor(0xffe2e9f4);
                paint.setTextSize(dp(12));
                paint.setTextAlign(Paint.Align.CENTER);
                cv.drawText(
                        unavailable ? tr("No preview", "Нет кадра") : c.dimensions(),
                        w * .5f,
                        h * .5f,
                        paint);
            }
            if (current == FORMATS) {
                paint.setStrokeWidth(dp(1));
                paint.setColor(0x65ffffff);
                for (int i = 1; i < 3; i++) {
                    cv.drawLine(i * w / 3, 0, i * w / 3, h, paint);
                    cv.drawLine(0, i * h / 3, w, i * h / 3, paint);
                }
            }
            cv.restore();
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (current != FORMATS) return false;
            pinch.onTouchEvent(e);
            if (e.getPointerCount() > 1 || pinch.isInProgress()) {
                pan = false;
                return true;
            }
            float x = e.getX(), y = e.getY();
            if (pan && e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                DeliveryPlan.Crop c = crops[picked];
                crops[picked] =
                        crop(
                                picked,
                                dx > 1 ? Timeline.clamp(c.x - (x - lastX) / dx) : c.x,
                                dy > 1 ? Timeline.clamp(c.y - (y - lastY) / dy) : c.y,
                                c.zoom);
                sync();
            } else if (e.getActionMasked() == MotionEvent.ACTION_UP) performClick();
            pan =
                    e.getActionMasked() == MotionEvent.ACTION_DOWN
                            || e.getActionMasked() == MotionEvent.ACTION_MOVE;
            lastX = x;
            lastY = y;
            return true;
        }

        @Override
        public boolean performClick() {
            super.performClick();
            return true;
        }
    }

    private void loadJobs() {
        content.removeAllViews();
        note(tr("Checking parts…", "Проверяю части…"));
        new Thread(
                        () -> {
                            ArrayList<RenderJournal> result = new ArrayList<>();
                            for (File dir : RenderJournal.jobs(RenderJournal.root(a))) {
                                try {
                                    result.add(RenderJournal.open(dir));
                                } catch (IOException ignored) {
                                }
                            }
                            a.runOnUiThread(
                                    () -> {
                                        if (!showing()) return;
                                        saved.clear();
                                        saved.addAll(result);
                                        listJobs();
                                    });
                        },
                        "render-history")
                .start();
    }

    private void listJobs() {
        content.removeAllViews();
        note(
                saved.isEmpty()
                        ? tr(
                                "Nothing to resume. Start a resumable export from either editor.",
                                "Нет прерванных заданий. Запусти экспорт частями в любом"
                                        + " редакторе.")
                        : tr(
                                "Resume the saved version. Completed videos stay in their original"
                                        + " folder.",
                                "Продолжится сохранённая версия проекта. Готовые ролики останутся в"
                                        + " своей папке."));
        for (RenderJournal j : saved) {
            String id = j.dir.getName();
            String time =
                    java.text.DateFormat.getDateTimeInstance(
                                    java.text.DateFormat.SHORT,
                                    java.text.DateFormat.SHORT,
                                    AppLanguage.locale())
                            .format(new Date(j.started()));
            TextView title = text(j.title() + "  ·  " + time, ink, 14, true);
            title.setPadding(0, dp(8), 0, 0);
            line(content, title, -2);
            note(
                    j.ready()
                            + " / "
                            + j.frames()
                            + tr(" frames   ·   files ", " кадр.   ·   файлов ")
                            + j.output()
                            + "/"
                            + j.count());
            if (j.checkingInputs())
                note(
                        tr(
                                "Source check interrupted. It will start again before encoding.",
                                "Проверка исходников прервалась. Она начнётся заново перед"
                                    + " рендером."));
            LinearLayout actions = layout(true);
            boolean confirm = id.equals(stagedForDelete);
            TextView resume =
                    button(
                            confirm ? tr("Keep", "Оставить") : tr("Resume", "Продолжить"),
                            () -> {
                                if (confirm) {
                                    stagedForDelete = null;
                                    listJobs();
                                } else {
                                    pending = j;
                                    begin();
                                }
                            });
            style(resume, true);
            cell(actions, resume, 1, -2);
            TextView remove =
                    button(
                            confirm
                                    ? tr("Delete saved parts", "Удалить части")
                                    : tr("Discard…", "Удалить…"),
                            () -> {
                                if (!confirm) {
                                    stagedForDelete = id;
                                    listJobs();
                                    return;
                                }
                                if (ExportService.isRunning()) {
                                    message(tr("An export is running", "Идёт экспорт"));
                                    return;
                                }
                                stagedForDelete = null;
                                busy = true;
                                new Thread(
                                                () -> {
                                                    RenderJournal.remove(j.dir);
                                                    a.runOnUiThread(
                                                            () -> {
                                                                if (showing()) {
                                                                    busy = false;
                                                                    saved.remove(j);
                                                                    listJobs();
                                                                }
                                                            });
                                                },
                                                "remove-checkpoint")
                                        .start();
                            });
            remove.setTextColor(light ? 0xffaa2c33 : 0xffffb4ae);
            cell(actions, remove, 1, -2);
            line(content, actions, -2);
        }
    }

    private boolean startWhenPicked;

    private void pick() {
        if (ExportService.isRunning()) {
            message(tr("An export is running", "Идёт экспорт"));
            return;
        }
        try {
            a.startActivityForResult(
                    new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                            .addFlags(
                                    ExportFolder.ACCESS
                                            | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                                            | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION),
                    FOLDER);
        } catch (RuntimeException error) {
            startWhenPicked = false;
            message(error.getMessage());
        }
    }

    void picked(Uri tree, int flags) {
        boolean resume = startWhenPicked;
        startWhenPicked = false;
        if (tree == null || !showing()) return;
        busy = true;
        new Thread(
                        () -> {
                            String error = null;
                            try {
                                folder.remember(tree, flags);
                            } catch (IOException | RuntimeException failed) {
                                error =
                                        tr(
                                                "Choose a writable folder",
                                                "Выбери доступную для записи папку");
                            }
                            String problem = error;
                            a.runOnUiThread(
                                    () -> {
                                        if (!showing()) return;
                                        busy = false;
                                        folderLabel();
                                        if (problem != null) message(problem);
                                        else if (resume) begin();
                                    });
                        },
                        "save-export-folder")
                .start();
    }

    private void begin() {
        if (ExportService.isRunning()) {
            message(tr("An export is running", "Идёт экспорт"));
            return;
        }
        Uri tree = folder.tree();
        if (tree == null) {
            startWhenPicked = true;
            pick();
            return;
        }
        ArrayList<DeliveryPlan.Crop> variants = new ArrayList<>();
        if (current == FORMATS) {
            SharedPreferences.Editor edit = prefs.edit().putInt("edge", shortEdge);
            for (int i = 0; i < 3; i++) {
                DeliveryPlan.Crop c = crops[i];
                if (included[i]) variants.add(c);
                edit.putFloat(framingKey + "x" + i, c.x)
                        .putFloat(framingKey + "y" + i, c.y)
                        .putFloat(framingKey + "z" + i, c.zoom);
            }
            if (variants.isEmpty()) return;
            edit.apply();
        }
        busy = true;
        new Thread(
                        () -> {
                            try {
                                DeliveryPlan p =
                                        history
                                                ? DeliveryPlan.read(pending.snapshot())
                                                : new DeliveryPlan(
                                                        current,
                                                        title,
                                                        project,
                                                        options,
                                                        variants,
                                                        scene,
                                                        target,
                                                        System.currentTimeMillis());
                                if (p.wide()) WideSource.clips(a.getApplicationContext(), p);
                                a.runOnUiThread(
                                        () -> {
                                            if (!showing()) return;
                                            busy = false;
                                            try {
                                                long id =
                                                        ExportService.deliver(a, p, tree, pending);
                                                close();
                                                started.accept(id);
                                                if (Build.VERSION.SDK_INT >= 33
                                                        && a.checkSelfPermission(
                                                                        android.Manifest.permission
                                                                                .POST_NOTIFICATIONS)
                                                                != android.content.pm.PackageManager
                                                                        .PERMISSION_GRANTED
                                                        && !prefs.getBoolean("asked", false)) {
                                                    prefs.edit().putBoolean("asked", true).apply();
                                                    a.requestPermissions(
                                                            new String[] {
                                                                android.Manifest.permission
                                                                        .POST_NOTIFICATIONS
                                                            },
                                                            315);
                                                }
                                            } catch (RuntimeException error) {
                                                message(error.getMessage());
                                            }
                                        });
                            } catch (Exception | OutOfMemoryError error) {
                                a.runOnUiThread(
                                        () -> {
                                            if (showing()) {
                                                busy = false;
                                                message(error.getMessage());
                                            }
                                        });
                            }
                        },
                        "snapshot-export")
                .start();
    }
}
