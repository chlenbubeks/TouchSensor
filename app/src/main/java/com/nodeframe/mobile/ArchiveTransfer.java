package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.view.*;
import android.widget.*;

import java.io.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Streaming copy on an IO thread. The original project and picked files remain unchanged. */
final class ArchiveTransfer implements PortableProject.Progress, PortableProject.Source {
    static final int PACK = 311, UNPACK = 312;

    static String title() {
        return tr("Pack with media…", "Архив с медиа…");
    }

    static void choose(Activity a, String name) {
        a.startActivityForResult(
                new Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("application/zip")
                        .putExtra(
                                Intent.EXTRA_TITLE,
                                PortableProject.safe(name, 0) + ".touchsensor.zip"),
                PACK);
    }

    static void open(Activity a) {
        a.startActivityForResult(
                new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("*/*"),
                UNPACK);
    }

    final Activity a;
    final Context app;
    final Uri uri;
    final String id;
    final boolean timeline, importing;
    final AtomicBoolean cancel = new AtomicBoolean();
    final Dialog dialog;
    final TextView status;
    private long updated;
    private final Consumer<String> done;
    private final String asset;

    static void example(Activity a, String asset, Consumer<String> ready) {
        new ArchiveTransfer(a, null, null, false, ready, asset + ".touchsensor.zip");
    }

    ArchiveTransfer(Activity a, Uri uri, String id, boolean timeline, Consumer<String> done) {
        this(a, uri, id, timeline, done, null);
    }

    private ArchiveTransfer(
            Activity a, Uri uri, String id, boolean timeline, Consumer<String> done, String asset) {
        this.asset = asset;
        this.a = a;
        this.app = a.getApplicationContext();
        this.uri = uri;
        this.id = id;
        this.timeline = timeline;
        this.importing = id == null;
        this.done = done;
        dialog = new Dialog(a, android.R.style.Theme_Material_Dialog_NoActionBar);
        dialog.setCancelable(true);
        dialog.setCanceledOnTouchOutside(false);
        dialog.setOnCancelListener(x -> cancel.set(true));
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int d = Math.max(1, Math.round(a.getResources().getDisplayMetrics().density));
        box.setPadding(20 * d, 19 * d, 20 * d, 13 * d);
        GradientDrawable panel = new GradientDrawable();
        panel.setColor(0xff191d26);
        panel.setCornerRadius(24 * d);
        box.setBackground(panel);
        TextView title = new TextView(a);
        title.setTextSize(18);
        title.setTextColor(0xfff3f6fb);
        title.setText(
                importing
                        ? tr("Opening archive", "Открываю архив")
                        : tr("Packing project", "Собираю проект"));
        box.addView(title, -1, 34 * d);
        ProgressBar progress = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        box.addView(progress, -1, 14 * d);
        status = new TextView(a);
        status.setTextColor(0xffa9c9f5);
        status.setGravity(Gravity.CENTER_VERTICAL);
        status.setText(tr("Checking files…", "Проверяю файлы…"));
        box.addView(status, -1, 38 * d);
        TextView close = new TextView(a);
        close.setText(tr("Cancel", "Отмена"));
        close.setGravity(Gravity.CENTER);
        close.setTextColor(0xffcbdfff);
        close.setOnClickListener(v -> dialog.cancel());
        GradientDrawable button = new GradientDrawable();
        button.setCornerRadius(18 * d);
        button.setColor(0xff29364b);
        close.setBackground(button);
        box.addView(close, -1, 42 * d);
        dialog.setContentView(box);
        Window win = dialog.getWindow();
        win.setBackgroundDrawable(new ColorDrawable(0));
        win.setDimAmount(.45f);
        dialog.show();
        win.setLayout(
                Math.min(360 * d, a.getResources().getDisplayMetrics().widthPixels - 20 * d), -2);
        new Thread(this::work, "TouchSensor-archive").start();
    }

    @Override
    public void report(int asset, int count, long bytes) throws IOException {
        if (cancel.get() || a.isDestroyed()) throw new InterruptedIOException();
        long now = SystemClock.elapsedRealtime();
        if (now - updated < 100 && asset < count) return;
        updated = now;
        String msg =
                String.format(
                        Locale.ROOT,
                        "%d / %d   ·   %.1f MB",
                        Math.min(asset + 1, count),
                        count,
                        bytes / 1048576.);
        a.runOnUiThread(() -> status.setText(msg));
    }

    @Override
    public String name(String ref) {
        try (Cursor c =
                app.getContentResolver()
                        .query(
                                Uri.parse(ref),
                                new String[] {OpenableColumns.DISPLAY_NAME},
                                null,
                                null,
                                null)) {
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (RuntimeException ignored) {
        }
        return "";
    }

    @Override
    public String mime(String ref) {
        try {
            return app.getContentResolver().getType(Uri.parse(ref));
        } catch (RuntimeException ex) {
            return "";
        }
    }

    @Override
    public InputStream open(String path, boolean lut) throws IOException {
        return lut
                ? new FileInputStream(new File(app.getFilesDir(), path + ".cube"))
                : app.getContentResolver().openInputStream(Uri.parse(path));
    }

    private String install() throws IOException {
        PortableProject.Saved value = null;
        boolean stored = false;
        try {
            try (InputStream stream =
                    asset == null
                            ? app.getContentResolver().openInputStream(uri)
                            : app.getAssets().open(asset)) {
                if (stream == null) throw PortableProject.invalidPack();
                value = PortableProject.read(stream, app.getFilesDir(), this);
            }
            if (cancel.get() || a.isDestroyed()) throw new InterruptedIOException();
            String newTimeline = null;
            if (value.timeline()) {
                newTimeline = TimelineStore.uid();
                new TimelineStore(app).save(newTimeline, value.project());
            } else new ProjectStore(app).importProject(value.project());
            stored = true;
            return newTimeline;
        } finally {
            if (!stored && value != null) value.rollback();
        }
    }

    private void work() {
        String restored = null;
        try {
            if (importing) restored = install();
            else {
                String text =
                        timeline
                                ? new TimelineStore(app).load(id).data.toString()
                                : new ProjectStore(app).exportProject(id);
                try (OutputStream stream = app.getContentResolver().openOutputStream(uri, "wt")) {
                    if (stream == null) throw PortableProject.invalidPack();
                    PortableProject.write(stream, text, this, this);
                }
            }
            String result = restored;
            a.runOnUiThread(
                    () -> {
                        if (a.isDestroyed()) return;
                        dialog.dismiss();
                        Toast.makeText(
                                        a,
                                        importing
                                                ? tr("Project imported", "Проект импортирован")
                                                : tr(
                                                        "Project archive saved",
                                                        "Архив проекта сохранён"),
                                        Toast.LENGTH_SHORT)
                                .show();
                        if (done != null) done.accept(result);
                    });
        } catch (Exception | OutOfMemoryError ex) {
            a.runOnUiThread(
                    () -> {
                        if (a.isDestroyed()) return;
                        dialog.dismiss();
                        if (!cancel.get())
                            Toast.makeText(
                                            a,
                                            ex.getMessage() != null
                                                    ? ex.getMessage()
                                                    : tr(
                                                            "Archive transfer failed",
                                                            "Не удалось обработать архив"),
                                            Toast.LENGTH_LONG)
                                    .show();
                    });
        }
    }
}
