package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.RenderJournal.check;
import static com.nodeframe.mobile.Timeline.*;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.util.Log;

import org.json.JSONObject;

import java.io.*;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Foreground service worker for project-based exports. No activity or view is held here. */
final class DeliveryEngine implements Runnable {
    interface Listener {
        void finished(ExportService.State result, String text);
    }

    final Context app;
    final DeliveryPlan p;
    final ExportProgress progress;
    final Listener listener;
    final ExportFolder folder;
    final Uri tree;
    final Handler main = new Handler(Looper.getMainLooper());
    private RenderJournal job;
    private volatile int action;
    private volatile String detail;
    private final BooleanSupplier stop = () -> action != 0;
    private Uri publishing;

    DeliveryEngine(
            Context c,
            DeliveryPlan p,
            ExportProgress progress,
            Uri tree,
            RenderJournal journal,
            Listener cb) {
        app = c.getApplicationContext();
        this.p = p;
        this.progress = progress;
        this.tree = tree;
        job = journal;
        listener = cb;
        folder = new ExportFolder(app);
    }

    void start() {
        new Thread(this, "TouchSensor-delivery").start();
    }

    void stop(boolean keep) {
        if (action == 0) action = keep && p.checkpointed() ? 1 : 2;
    }

    String detail() {
        return detail;
    }

    int percent(ExportProgress.Snapshot frames) {
        if (frames.phase == ExportProgress.Phase.SAVING) return 99;
        return (int) Math.min(99, frames.frame * 100d / p.total);
    }

    @Override
    public void run() {
        ExportService.State state;
        String message;
        try (EngineOptions.Scope ignored = p.engine.applyToWorker()) {
            if (!tree.equals(folder.tree()))
                throw new IOException(tr("Choose an export folder", "Выбери папку экспорта"));
            if (p.mode == DeliveryPlan.Mode.PNG) sequence();
            else if (p.wide()) wideColor();
            else render();
            state = ExportService.State.COMPLETED;
            message =
                    tr("Saved to ", "Сохранено в ")
                            + folder.name()
                            + (p.outputs.size() > 1
                                    ? " · " + p.outputs.size() + " MP4"
                                    : " · " + p.file(0));
        } catch (Exception | OutOfMemoryError error) {
            if (action == 0) Log.w("TouchSensorExport", "Delivery failed", error);
            if (publishing != null) discard(publishing);
            if (job != null) {
                job.staging().delete();
                job.movie().delete();
                if (action == 2) RenderJournal.remove(job.dir);
            }
            if (action != 0) {
                state = ExportService.State.CANCELLED;
                message =
                        action == 1 && job != null
                                ? tr(
                                        "Paused · resume from Projects",
                                        "Пауза · продолжи в разделе «Проекты»")
                                : tr("Export canceled", "Экспорт отменён");
            } else {
                state = ExportService.State.FAILED;
                String reason =
                        error instanceof OutOfMemoryError
                                ? tr(
                                        "Not enough memory. Reduce the project resolution.",
                                        "Мало памяти. Уменьши разрешение проекта.")
                                : error.getMessage();
                message =
                        (reason != null && !reason.trim().isEmpty()
                                        ? reason
                                        : tr("Could not export", "Не удалось экспортировать"))
                                + (job != null
                                        ? tr(
                                                " · Job saved in Projects",
                                                " · Задание сохранено в «Проектах»")
                                        : "");
            }
        }
        ExportService.State result = state;
        String info = message;
        main.post(() -> listener.finished(result, info));
    }

    private void sequence() throws IOException {
        detail = "PNG · RGBA";
        TimelineAudio audio = DeliveryAudio.prepare(app, p, stop);
        check(stop);
        publishing = folder.create(tree, p.file(0), "application/zip");
        try (DeliveryFrames frames = new DeliveryFrames(app, p, 0, audio, stop);
                OutputStream out = out()) {
            PngSequence.write(out, p, frames::owned, progress, stop);
        }
        publishing = null;
    }

    private OutputStream out() throws IOException {
        OutputStream stream = app.getContentResolver().openOutputStream(publishing, "wt");
        if (stream == null) throw new IOException(tr("Cannot write here", "Нет доступа на запись"));
        return stream;
    }

    private void wideColor() throws Exception {
        detail = p.mode == DeliveryPlan.Mode.HDR10 ? "HEVC Main 10" : "HDR → SDR";
        File rendered = File.createTempFile("wide-", ".mp4", app.getCacheDir());
        try {
            WideColorExport.render(app, p, rendered, progress, stop);
            check(stop);
            progress.saving(p.frames);
            publish(rendered, 0);
        } finally {
            rendered.delete();
        }
    }

    private void render() throws IOException {
        detail = tr("Checking sources", "Проверяю исходники");
        if (job == null) job = RenderJournal.begin(RenderJournal.root(app), p, null);
        else {
            if (job.output() < job.count()
                    && job.ready() == (job.output() + 1L) * p.frames
                    && copiedPreviously()) {
                job.published(p);
                if (job.output() == job.count()) {
                    RenderJournal.remove(job.dir);
                    return;
                }
            }
        }
        DeliveryInputs.Versions versions = DeliveryInputs.Versions.UNCHECKED;
        if (job.output() != job.count()) {
            JSONObject scanned = fingerprints();
            job.checkInputs(scanned);
            versions = new DeliveryInputs.Versions(scanned);
        }
        detail = tr("Checking completed parts", "Проверяю готовые части");
        int from = job.recover(p, stop);
        if (job.output() == job.count()) {
            RenderJournal.remove(job.dir);
            return;
        }
        if (job.ready() > 0) progress.rendering(job.ready(), p.total);
        detail = tr("Preparing sound", "Подготовка звука");
        TimelineAudio audio = DeliveryAudio.prepare(app, p, stop, versions);
        File track = DeliveryAudio.soundtrack(audio, p, job, stop);
        for (int slot = job.output(); slot < job.count(); slot++) {
            String prefix =
                    (slot + 1) + "/" + job.count() + " · " + p.outputs.get(slot).dimensions();
            check(stop);
            if (from < p.frames) {
                try (DeliveryFrames scene =
                                new DeliveryFrames(app, p, slot, audio, stop, versions);
                        DeliveryVideo video = new DeliveryVideo(p, job, progress, stop)) {
                    final int warmTo = from;
                    scene.warm(
                            from,
                            i ->
                                    detail =
                                            tr("Restoring effects ", "Восстановление эффектов ")
                                                    + i
                                                    + "/"
                                                    + warmTo);
                    detail = prefix;
                    for (int first = from; first < p.frames; first = p.end(first))
                        video.encode(scene, first);
                }
            }
            check(stop);
            detail = prefix + tr(" · Joining", " · Сборка");
            if (slot == job.count() - 1) progress.phase(ExportProgress.Phase.ENCODING);
            DeliveryMux.assemble(job, p, track, stop);
            detail = prefix + tr(" · Checking sync", " · Проверка синхронизации");
            DeliveryMux.verify(job.movie(), p, slot, track != null, stop);
            detail = prefix + tr(" · Saving", " · Запись");
            if (slot == job.count() - 1) progress.saving(p.total);
            publish(job.movie(), slot);
            job.movie().delete();
            from = 0;
        }
        RenderJournal.remove(job.dir);
    }

    private void discard(Uri file) {
        try {
            DocumentsContract.deleteDocument(app.getContentResolver(), file);
        } catch (IOException | RuntimeException ignored) {
        }
    }

    private boolean copiedPreviously() throws IOException {
        if (!tree.toString().equals(job.folder()) || job.pending().isEmpty()) return false;
        try {
            Uri previous = Uri.parse(job.pending());
            if (!previous.toString().startsWith(tree.toString() + "/document/")
                    || DocumentsContract.getTreeDocumentId(tree)
                            .equals(DocumentsContract.getDocumentId(previous))) return false;
            try (InputStream in = app.getContentResolver().openInputStream(previous)) {
                return job.copied(in, stop);
            }
        } catch (IOException | RuntimeException unavailable) {
            check(stop);
            return false;
        }
    }

    private void publish(File src, int slot) throws IOException {
        check(stop);
        if (src.length() == 0) throw new IOException("Empty export");
        long size = src.length(), count = 0;
        long crc = job == null ? 0 : RenderJournal.checksum(src, stop);
        check(stop);
        publishing = folder.create(tree, p.file(slot));
        if (job != null) job.publishing(tree.toString(), publishing.toString(), size, crc);
        try (InputStream in = new FileInputStream(src);
                OutputStream output = out()) {
            byte[] bytes = new byte[256 * 1024];
            for (int n; (n = in.read(bytes)) >= 0; ) {
                check(stop);
                output.write(bytes, 0, n);
                count += n;
                progress.copying(count, size);
            }
            if (count != size) throw new IOException("Short export file");
        }
        publishing = null;
        if (job != null) job.published(p);
    }

    private JSONObject fingerprints() throws IOException {
        return DeliveryInputs.scan(
                p,
                (id, cube) ->
                        cube
                                ? new FileInputStream(new File(app.getFilesDir(), id + ".cube"))
                                : app.getContentResolver().openInputStream(Uri.parse(id)),
                (i, n, bytes) ->
                        detail =
                                tr("Checking sources ", "Проверка исходников ")
                                        + i
                                        + "/"
                                        + n
                                        + " · "
                                        + (bytes >> 20)
                                        + " MiB",
                stop);
    }
}
