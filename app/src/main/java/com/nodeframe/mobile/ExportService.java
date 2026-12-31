package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.DocumentsContract;
import android.util.Log;

import java.io.IOException;
import java.lang.ref.WeakReference;

/** Owns an explicitly requested export independently of the editor activity. */
public final class ExportService extends Service {
    public enum State { IDLE, RUNNING, COMPLETED, CANCELLED, FAILED }

    public static final class Snapshot {
        public final long jobId;
        public final int progress;
        public final State state;
        public final String message;
        public final long frame;
        public final long totalFrames;
        public final long previewFrame;
        public final Bitmap preview;
        public final ExportProgress.Phase phase;
        public final boolean suspendNodePreviews;
        public final boolean turbo;
        /** Approximate time to the end of the measurable phase, or -1 while unavailable. */
        public final long estimatedRemainingMs;

        Snapshot(long jobId, int progress, State state, String message, ExportProgress.Snapshot frames,
                 boolean suspendNodePreviews, boolean turbo, long estimatedRemainingMs) {
            this.jobId = jobId;
            this.progress = progress;
            this.state = state;
            this.message = message;
            frame = frames.frame;
            totalFrames = frames.totalFrames;
            previewFrame = frames.previewFrame;
            preview = frames.preview;
            phase = frames.phase;
            this.suspendNodePreviews = suspendNodePreviews;
            this.turbo = turbo;
            this.estimatedRemainingMs = estimatedRemainingMs;
        }
    }

    private static final String TAG = "TouchSensorExportService";
    private static final String CHANNEL_ID = "video_export";
    private static final String ACTION_START = "com.nodeframe.mobile.START_EXPORT";
    private static final String ACTION_PAUSE = "com.nodeframe.mobile.PAUSE_EXPORT";
    private static final String ACTION_CANCEL = "com.nodeframe.mobile.CANCEL_EXPORT";
    private static final String JOB_ID = "export_job";
    private static final int NOTIFICATION_ID = 1707;
    private static final long WORK_TIMEOUT_MS = 6 * 60 * 60 * 1_000L;
    private static volatile Snapshot status = new Snapshot(0, -1, State.IDLE, null,
            new ExportProgress().snapshot(), false, false, ExportTimeEstimate.UNKNOWN);
    private static long sequence;
    private static Request pending;
    private static WeakReference<ExportService> currentService = new WeakReference<>(null);

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable updateProgress = this::publishProgress;
    private Request request;
    private VideoExporter exporter;
    private DeliveryEngine delivery;
    private PowerManager.WakeLock wakeLock;
    private boolean heldWriteGrant;
    private boolean foreground;
    private boolean cancelling;

    /** Start from the visible editor with a document from the picker or the saved export directory. */
    public static long start(Context context, GraphDocument document, String nodeId, Uri destination,
                             ExportSettings options, ProjectSettings project) {
        if (isRunning()) {
            throw new IllegalStateException(tr("An export is already running", "Экспорт уже выполняется"));
        }
        String target = nodeId != null ? nodeId : document.previewId();
        GraphDocument.RenderPlan plan = document.resolve(target);
        TopProgram program = plan.program != null ? plan.program : TopProgram.compile(document, target);
        if (destination == null || options == null || project == null || !plan.available() || program == null) {
            discardDocument(context, destination);
            throw new IllegalArgumentException(tr("Choose an output node and a destination file", "Укажи ноду с результатом и файл для экспорта"));
        }
        if (program.liveInput) {
            discardDocument(context, destination);
            throw new IllegalArgumentException(program.liveExportHint());
        }
        long id = ++sequence;
        Request task = new Request(id, plan, program.freezeScreenGrabs(), document.resolveAudioRoute(), destination, options, project);
        if(!ScriptBake.activeNodes(program).isEmpty()) {
            task.graphJson=document.toJson();
            task.target=target;
        }
        return launch(context, task);
    }

    static long startTimeline(Context context, Timeline snapshot, Uri destination, ExportSettings settings) {
        if (isRunning()) throw new IllegalStateException(tr("An export is already running", "Экспорт уже выполняется"));
        if (destination == null) throw Timeline.invalid();
        for (org.json.JSONObject clip : snapshot.ordered()) {
            if (destination.toString().equals(clip.optString("uri"))) {
                throw new IllegalArgumentException(tr("Choose a new filename for export", "Выбери новое имя файла для экспорта"));
            }
        }
        Request task = new Request(++sequence, null, null, null, destination, settings, snapshot.settings());
        task.timeline = snapshot;
        return launch(context, task);
    }

    static long deliver(Context context,DeliveryPlan plan,Uri tree,RenderJournal resume) {
        if(isRunning())throw new IllegalStateException(tr("An export is already running","Экспорт уже выполняется"));
        if(tree==null||!DocumentsContract.isTreeUri(tree))throw new IllegalArgumentException(tr("Select an export folder","Выбери папку экспорта"));
        Request task=new Request(++sequence,plan.route,plan.program,plan.sound,tree,plan.options,plan.project);
        task.timeline=plan.cut;
        task.delivery=plan;
        task.resume=resume;
        task.progress=new ExportProgress(plan.total,plan.options.turbo);
        return launch(context,task);
    }
    static boolean canPause(){
        ExportService service=currentService.get();
        Request active=pending!=null?pending:service==null?null:service.request;
        return active!=null&&active.preparing==null&&active.delivery!=null&&active.delivery.checkpointed();
    }
    static void pause(Context context){
        if(isRunning()&&canPause())context.startService(cancelIntent(context,status.jobId).setAction(ACTION_PAUSE));
    }

    private static long launch(Context context, Request task) {
        if(RenderTrace.recording()) RenderTrace.event("export.start "+
                (task.delivery!=null?task.delivery.mode.name():task.timeline!=null?"timeline":"graph")+
                " codec="+task.options.codec.name()+" turbo="+task.options.turbo+
                " optimized="+task.options.useOptimizedProcessing()+" resume="+(task.resume!=null));
        long id = task.id;
        Uri destination = task.destination;
        pending = task;
        status = task.snapshot(-1, State.RUNNING, null);
        Intent intent = new Intent(context, ExportService.class).setAction(ACTION_START)
                .putExtra(JOB_ID, id).setData(destination).addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                context.startForegroundService(intent);
            } else {
                context.startService(intent);
            }
        } catch (RuntimeException error) {
            RenderTrace.error("export.service",error);
            Log.w(TAG, "Could not start the foreground service", error);
            pending = null;
            String message = tr("Android did not allow the background export to start", "Android не разрешил запустить экспорт в фоне");
            status = task.snapshot(-1, State.FAILED, message);
            if(task.delivery==null)discardDocument(context, destination);
            throw new IllegalStateException(message, error);
        }
        return id;
    }

    public static Snapshot snapshot() {
        return status;
    }

    public static boolean isRunning() {
        return status.state == State.RUNNING;
    }

    public static int getProgress() {
        return status.progress;
    }

    static void refreshLanguage() {
        ExportService service = currentService.get();
        if (service != null && service.foreground) service.publishNotification();
    }

    public static void cancel(Context context) {
        Snapshot job = status;
        if (job.state == State.RUNNING) {
            context.startService(cancelIntent(context, job.jobId));
        }
    }

    private static Intent cancelIntent(Context context, long id) {
        return new Intent(context, ExportService.class).setAction(ACTION_CANCEL).putExtra(JOB_ID, id);
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }

    @Override public void onCreate() {
        super.onCreate();
        currentService = new WeakReference<>(this);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {
            if (request == null) stopSelf(startId);
            return START_NOT_STICKY;
        }
        long id = intent.getLongExtra(JOB_ID, 0L);
        if (ACTION_CANCEL.equals(intent.getAction())||ACTION_PAUSE.equals(intent.getAction())) {
            if (request != null && request.id == id) cancelCurrent(ACTION_PAUSE.equals(intent.getAction()));
            else if (request == null && pending == null) stopSelf(startId);
            return START_NOT_STICKY;
        }
        if (request != null) return START_NOT_STICKY;
        if (!ACTION_START.equals(intent.getAction()) || pending == null || pending.id != id) {
            stopSelf(startId);
            return START_NOT_STICKY;
        }

        request = pending;
        pending = null;
        // A service instance may be reused immediately after the previous stopSelf().
        cancelling = false;
        try {
            promote();
            keepWriteGrant(request.destination);
            acquireWakeLock();
            Request task = request;
            if (task.graphJson!=null || ScriptBake.hasScripts(task.timeline)
                    || (task.delivery!=null && !ScriptBake.activeNodes(task.program).isEmpty())) {
                preparePython(task);
            } else encode(task);
        } catch (RuntimeException error) {
            Log.w(TAG, "Foreground export could not start", error);
            if (exporter != null) exporter.cancel();
            if(request.delivery==null)discardDocument(this, request.destination);
            finish(State.FAILED, tr("Could not start the background export", "Не удалось запустить экспорт в фоне"));
        }
        return START_NOT_STICKY;
    }

    private void encode(Request task) {
            if(task.delivery!=null){
                delivery=new DeliveryEngine(this,task.delivery,task.progress,task.destination,task.resume,(state,message)->{
                    if(request==task)finish(state,message);
                });
                delivery.start();
                publishProgress();
                return;
            }
            exporter = new VideoExporter(this);
            exporter.startProject(task.plan, task.program, task.destination, task.options, task.project,
                    task.audio, task.progress, task.timeline, new VideoExporter.Listener() {
                @Override public void onCompleted() {
                    if (request == task) finish(State.COMPLETED, tr("Video saved", "Видео сохранено"));
                }

                @Override public void onError(String message) {
                    if (request == task) finish(State.FAILED, message);
                }
            });
            publishProgress();
    }

    private void preparePython(Request task) {
        Python.Task work=task.preparing=new Python.Task();
        status=task.snapshot(-1,State.RUNNING,tr("Preparing Python…","Просчёт Python…"));
        publishNotification();
        new Thread(()->{
            try {
                ScriptBake bake=new ScriptBake(this,task.project,work,(name,done,total)->main.post(()->{
                    if(request!=task || work.cancelled || task.preparing!=work)return;
                    status=task.snapshot((int)(100L*done/total),State.RUNNING,"Python · "+name+" · "+done+"/"+total);
                    publishNotification();
                }));
                DeliveryPlan old=task.delivery;
                String source;
                if(task.timeline!=null) {
                    Timeline frozen=new Timeline(task.timeline.data.toString());
                    bake.timeline(frozen);
                    task.timeline=frozen;
                    source=frozen.data.toString();
                } else {
                    GraphDocument frozen=GraphDocument.fromJson(old==null?task.graphJson:old.source);
                    String target=old==null?task.target:old.target;
                    bake.graph(frozen,target);
                    source=frozen.toJson();
                    task.plan=frozen.resolve(target);
                    task.program=TopProgram.compile(frozen,target).withStillsOf(task.program);
                    task.audio=frozen.resolveAudioRoute();
                }
                DeliveryPlan prepared=old==null?null:new DeliveryPlan(old.mode,old.title,old.project,
                        old.options,old.outputs,source,old.target,old.started);
                work.check();
                main.post(()->{
                    if(request!=task||work.cancelled)return;
                    task.preparing=null;
                    task.delivery=prepared;
                    status=task.snapshot(-1,State.RUNNING,null);
                    try { encode(task); } catch (RuntimeException ex) { failPython(task,ex); }
                });
            } catch(Exception | OutOfMemoryError ex) {
                main.post(()->{ if(request==task && !work.cancelled)failPython(task,ex); });
            }
        },"Python-export").start();
    }

    private void failPython(Request task,Throwable ex) {
        if (task.delivery==null)discardDocument(this,task.destination);
        String detail=ex.getMessage()==null?ex.toString():ex.getMessage();
        finish(State.FAILED,"Python · "+detail.substring(0,Math.min(600,detail.length())));
    }

    private void promote() {
        Notification update = notification(status);
        if (Build.VERSION.SDK_INT >= 35) {
            startForeground(NOTIFICATION_ID, update, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING);
        } else if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, update, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(NOTIFICATION_ID, update);
        }
        foreground = true;
    }

    private void acquireWakeLock() {
        PowerManager power = getSystemService(PowerManager.class);
        if (power != null) {
            wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TouchSensor:VideoExport");
            wakeLock.setReferenceCounted(false);
            wakeLock.acquire(WORK_TIMEOUT_MS);
        }
    }

    private void keepWriteGrant(Uri uri) {
        // Child documents inherit the user's saved directory grant. Never release that grant here.
        if (DocumentsContract.isTreeUri(uri)) return;
        try {
            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            heldWriteGrant = true;
        } catch (RuntimeException ignored) {
            // The active service still holds the permission delivered with its start intent.
        }
    }

    private void cancelCurrent(boolean keep) {
        if (!cancelling) {
            cancelling = true;
            main.removeCallbacks(updateProgress);
            status = request.snapshot(status.progress, State.RUNNING, null);
            if(request.preparing!=null) {
                request.preparing.cancel();
                if(request.delivery==null)discardDocument(this,request.destination);
                finish(State.CANCELLED,tr("Export canceled","Экспорт отменён"));
            } else if(delivery!=null)delivery.stop(keep);
            else if (exporter == null) finish(State.CANCELLED, tr("Export canceled", "Экспорт отменён"));
            else exporter.cancel(() -> finish(State.CANCELLED, tr("Export canceled", "Экспорт отменён")));
            if (request != null) publishNotification();
        }
    }

    private void publishProgress() {
        if (request == null || cancelling || (exporter == null&&delivery==null)) return;
        ExportProgress.Snapshot frames = request.progress.snapshot();
        String detail=delivery==null?exporter.detail():delivery.detail();
        int progress = delivery==null?exporter.getProgress(frames):delivery.percent(frames);
        long remaining = request.estimatedTime(frames, SystemClock.elapsedRealtime());
        if (status.progress != progress || status.frame != frames.frame || status.totalFrames != frames.totalFrames
                || status.phase != frames.phase || status.previewFrame != frames.previewFrame
                || status.estimatedRemainingMs != remaining || !java.util.Objects.equals(detail,status.message)) {
            status = new Snapshot(request.id, progress, State.RUNNING, detail, frames,
                    request.options.suspendNodePreviews, request.options.turbo, remaining);
            publishNotification();
        }
        main.postDelayed(updateProgress, 500L);
    }

    private void publishNotification() {
        NotificationManager notifications = getSystemService(NotificationManager.class);
        if (notifications != null) notifications.notify(NOTIFICATION_ID, notification(status));
    }

    private Notification notification(Snapshot snapshot) {
        NotificationManager notifications = getSystemService(NotificationManager.class);
        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= 26) {
            notifications.createNotificationChannel(new NotificationChannel(
                    CHANNEL_ID, tr("Video export", "Экспорт видео"), NotificationManager.IMPORTANCE_LOW));
            builder = new Notification.Builder(this, CHANNEL_ID);
        } else {
            builder = new Notification.Builder(this).setPriority(Notification.PRIORITY_LOW);
        }
        Intent editor = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent open = PendingIntent.getActivity(this, 0, editor,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        String title = snapshot.turbo ? tr("TouchSensor · Turbo export", "TouchSensor · Турбоэкспорт")
                : tr("TouchSensor · Video export", "TouchSensor · Экспорт видео");
        builder.setSmallIcon(android.R.drawable.stat_sys_upload).setContentIntent(open)
                .setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE).setContentTitle(title);
        if (snapshot.state == State.RUNNING) {
            PendingIntent cancel = PendingIntent.getService(this, (int) snapshot.jobId, cancelIntent(this, snapshot.jobId),
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            String text = frameStatus(snapshot);
            if(snapshot.message!=null)text=snapshot.message+" · "+text;
            if(canPause()){
                PendingIntent pause=PendingIntent.getService(this,(int)snapshot.jobId,cancelIntent(this,snapshot.jobId).setAction(ACTION_PAUSE),
                        PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
                builder.addAction(new Notification.Action.Builder(null,tr("Pause","Пауза"),pause).build());
            }
            String eta = estimateLabel(snapshot);
            if (eta != null) text = eta + " · " + text;
            return builder.setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                    .setProgress(100, Math.max(0, snapshot.progress), snapshot.progress < 0).setOngoing(true)
                    .addAction(new Notification.Action.Builder(null, tr("Cancel", "Отменить"), cancel).build()).build();
        }
        return builder.setContentText(snapshot.message).setAutoCancel(true).build();
    }

    private static String frameStatus(Snapshot snapshot) {
        if (snapshot.phase == ExportProgress.Phase.SAVING) return tr("Saving…", "Сохранение…");
        if (snapshot.frame > 0) {
            String frames = tr("Frame ", "Кадр ") + snapshot.frame;
            if (snapshot.totalFrames > 0) frames += " / " + snapshot.totalFrames;
            return snapshot.progress < 0 ? frames : frames + " · " + snapshot.progress + "%";
        }
        if (snapshot.phase == ExportProgress.Phase.PREPARING) return tr("Preparing…", "Подготовка…");
        return snapshot.progress < 0 ? tr("Encoding…", "Кодирование…") : tr("Encoding · ", "Кодирование · ") + snapshot.progress + "%";
    }

    static String estimateLabel(Snapshot snapshot) {
        if (snapshot.state != State.RUNNING || snapshot.estimatedRemainingMs < 0) return null;
        long seconds = Math.max(1, (snapshot.estimatedRemainingMs + 999) / 1_000);
        long step = seconds >= 600 ? 60 : seconds >= 120 ? 10 : seconds >= 30 ? 5 : 1;
        seconds = (seconds + step - 1) / step * step;
        long hours = seconds / 3_600;
        long minutes = seconds / 60 % 60;
        String duration;
        if (hours > 0) {
            duration = hours + tr(" h", " ч");
            if (minutes > 0) duration += " " + minutes + tr(" min", " мин");
        } else if (minutes > 0) {
            duration = minutes + tr(" min", " мин");
            if (seconds % 60 != 0) duration += " " + seconds % 60 + tr(" sec", " сек");
        } else {
            duration = seconds + tr(" sec", " сек");
        }
        return String.format(AppLanguage.locale(), tr("About %s left", "Осталось ≈ %s"), duration);
    }

    private void finish(State state, String message) {
        if(RenderTrace.recording())RenderTrace.event("export.finish "+state.name());
        Request task = request;
        if (task == null) return;
        status = task.snapshot(state == State.COMPLETED ? 100 : status.progress, state, message);
        request = null;
        exporter = null;
        delivery = null;
        main.removeCallbacks(updateProgress);
        releaseResources(task);
        if (foreground) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            foreground = false;
        }
        if (state == State.COMPLETED || state == State.FAILED) {
            getSystemService(NotificationManager.class).notify(NOTIFICATION_ID,
                    notification(status));
        }
        stopSelf();
    }

    private void releaseResources(Request task) {
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        wakeLock = null;
        if (heldWriteGrant) {
            heldWriteGrant = false;
            try {
                getContentResolver().releasePersistableUriPermission(task.destination,
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (RuntimeException ignored) { }
        }
    }

    @Override public void onTimeout(int startId, int type) {
        if(delivery!=null)delivery.stop(true);
        if (exporter != null) exporter.cancel();
        finish(State.FAILED, tr("Android stopped the export because it ran too long in the background", "Android остановил слишком долгий фоновый экспорт"));
    }

    @Override public void onDestroy() {
        if (currentService.get() == this) currentService.clear();
        main.removeCallbacks(updateProgress);
        if (request != null) {
            if(request.preparing!=null)request.preparing.cancel();
            if(delivery!=null)delivery.stop(true);
            if (exporter != null) exporter.cancel();
            status = request.snapshot(status.progress, State.FAILED, tr("Export interrupted", "Экспорт прерван"));
            releaseResources(request);
            request = null;
        }
        super.onDestroy();
    }

    static void discardDocument(Context context, Uri uri) {
        if (uri == null) return;
        Context app = context.getApplicationContext();
        new Thread(() -> {
            try {
                if (DocumentsContract.isDocumentUri(app, uri)) {
                    DocumentsContract.deleteDocument(app.getContentResolver(), uri);
                }
            } catch (IOException | RuntimeException ignored) { }
        }, "touchsensor-export-discard").start();
    }

    private static final class Request {
        final long id;
        Timeline timeline;
        GraphDocument.RenderPlan plan;
        TopProgram program;
        GraphDocument.AudioRoute audio;
        Python.Task preparing;
        String graphJson, target;
        final Uri destination;
        final ExportSettings options;
        final ProjectSettings project;
        ExportProgress progress;
        DeliveryPlan delivery;
        RenderJournal resume;
        final ExportTimeEstimate renderEstimate = new ExportTimeEstimate();
        final ExportTimeEstimate saveEstimate = new ExportTimeEstimate();

        Request(long id, GraphDocument.RenderPlan plan, TopProgram program, GraphDocument.AudioRoute audio,
                Uri destination, ExportSettings options, ProjectSettings project) {
            this.id = id;
            this.plan = plan;
            this.program = program;
            this.audio = audio;
            this.destination = destination;
            this.options = options;
            this.project = project;
            progress = new ExportProgress(project.durationFrames(), options.turbo);
        }

        Snapshot snapshot(int percent, State state, String message) {
            return new Snapshot(id, percent, state, message, progress.snapshot(), options.suspendNodePreviews,
                    options.turbo, ExportTimeEstimate.UNKNOWN);
        }

        long estimatedTime(ExportProgress.Snapshot frames, long now) {
            return switch (frames.phase) {
                case RENDERING, ENCODING -> renderEstimate.remaining(now, frames.frame, frames.totalFrames);
                case SAVING -> saveEstimate.remaining(now, frames.copiedBytes, frames.totalBytes);
                default -> ExportTimeEstimate.UNKNOWN;
            };
        }
    }
}
