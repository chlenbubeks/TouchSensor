package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import android.content.Context;
import android.graphics.Matrix;
import android.media.MediaCodecInfo;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.util.Log;

import androidx.annotation.OptIn;
import androidx.media3.common.Effect;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.Size;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.FrameDropEffect;
import androidx.media3.effect.MatrixTransformation;
import androidx.media3.transformer.Codec;
import androidx.media3.transformer.Composition;
import androidx.media3.transformer.DefaultEncoderFactory;
import androidx.media3.transformer.EditedMediaItem;
import androidx.media3.transformer.Effects;
import androidx.media3.transformer.EncoderSelector;
import androidx.media3.transformer.EncoderUtil;
import androidx.media3.transformer.ExportException;
import androidx.media3.transformer.ExportResult;
import androidx.media3.transformer.ProgressHolder;
import androidx.media3.transformer.Transformer;
import androidx.media3.transformer.VideoEncoderSettings;

import com.google.common.collect.ImmutableList;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Renders a snapshot of the preview graph and writes the finished MP4 into a new document. */
@OptIn(markerClass = UnstableApi.class)
public final class VideoExporter {
    public interface Listener {
        void onCompleted();
        void onError(String message);
    }

    private static final String TAG = "TouchSensorExport";
    private final Context context;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ProgressHolder progress = new ProgressHolder();
    private Job active;

    public VideoExporter(Context context) {
        this.context = context.getApplicationContext();
    }

    /** Call from the main thread. The destination must come from ACTION_CREATE_DOCUMENT. */
    public void start(GraphDocument.RenderPlan plan, Uri destination, Listener listener) {
        start(plan, destination, ExportSettings.DEFAULT, listener);
    }

    /** Call from the main thread. The destination must come from ACTION_CREATE_DOCUMENT. */
    public void start(GraphDocument.RenderPlan plan, Uri destination, ExportSettings settings,
                      Listener listener) {
        start(plan, plan == null || plan.program == null ? null : plan.program.freezeScreenGrabs(), destination, settings, null, null,
                new ExportProgress(0L, settings != null && settings.turbo), null, listener);
    }

    void startProject(GraphDocument.RenderPlan plan, TopProgram program, Uri destination,
                      ExportSettings options, ProjectSettings project, GraphDocument.AudioRoute audio,
                      ExportProgress exportProgress, Timeline timeline, Listener listener) {
        ExportSettings settings = new ExportSettings(project.width, project.height, project.frameRate,
                options.codec, options.bitrateBitsPerSecond, options.includeAudio, options.stillDurationMs,
                options.optimized, options.suspendNodePreviews, options.turbo,options.copySource);
        start(plan, program, destination, settings, project, audio, exportProgress, timeline, listener);
    }

    private void start(GraphDocument.RenderPlan plan, TopProgram program, Uri destination,
                       ExportSettings settings, ProjectSettings project, GraphDocument.AudioRoute audio,
                       ExportProgress exportProgress, Timeline timeline, Listener listener) {
        if (active != null) {
            listener.onError(tr("Wait for the current export to finish", "Подожди завершения текущего экспорта"));
            return;
        }
        if ((timeline == null && (plan == null || (plan.uri == null && program == null))) || destination == null) {
            listener.onError(tr("Choose an output node in the preview first", "Сначала укажи ноду с результатом на предпросмотре"));
            return;
        }
        Uri source = plan == null || plan.uri == null ? null : Uri.parse(plan.uri);
        if (destination.equals(source)) {
            listener.onError(tr("Choose a new filename for export", "Выбери новое имя файла для экспорта"));
            return;
        }
        if (settings == null) {
            discardDestination(destination, () -> listener.onError(tr("Check the export settings", "Проверьте настройки экспорта")));
            return;
        }

        Codec.EncoderFactory encoderFactory;
        try {
            boolean still = project != null || (program == null ? plan.sourceType == GraphDocument.Type.IMAGE
                    : program.firstVideo == null);
            encoderFactory = createEncoderFactory(settings, still);
        } catch (IllegalArgumentException ex) {
            discardDestination(destination, () -> listener.onError(ex.getMessage()));
            return;
        } catch (RuntimeException ex) {
            Log.w(TAG, "Could not query the device encoders", ex);
            discardDestination(destination,
                    () -> listener.onError(tr("Could not check support for codec ", "Не удалось проверить поддержку кодека ") + settings.codec.label));
            return;
        }

        File temporary;
        try {
            temporary = File.createTempFile("nodeframe-export-", ".mp4", context.getCacheDir());
        } catch (IOException ex) {
            discardDestination(destination,
                    () -> listener.onError(tr("Could not prepare a temporary export file", "Не удалось подготовить временный файл для экспорта")));
            return;
        }
        Job job = new Job(temporary, destination, listener, project == null ? 0 : project.durationFrames(),
                exportProgress);
        active = job;
        if (program != null || timeline != null) {
            job.advanced = new AdvancedExport(context, program, settings, project, audio, exportProgress, timeline);
            job.advanced.considerSurface(plan);
            job.advanced.prepare(
                    () -> mainHandler.post(() -> {
                        if (active == job) {
                            startTransformer(job, plan, source, settings, encoderFactory);
                        }
                    }),
                    message -> mainHandler.post(() -> fail(job, message)));
        } else {
            startTransformer(job, plan, source, settings, encoderFactory);
        }
    }

    private static String resultError(Job job, ExportSettings settings, ExportResult result) {
        if (result.videoFrameCount == 0 || job.file.length() == 0)
            return tr("The source file has no frames to export", "В исходном файле нет кадров для экспорта");
        if (job.expectedFrames > 0 && result.videoFrameCount != job.expectedFrames)
            return tr("The encoder did not save the project's expected frame count",
                    "Кодировщик не сохранил заданное число кадров проекта");
        if (!settings.codec.mimeType.equals(result.videoMimeType))
            return tr("The device could not save the video as ", "Устройство не смогло сохранить видео в ") + settings.codec.label;
        if (settings.hasCustomSize() && (result.width != settings.width || result.height != settings.height))
            return tr("The encoder did not keep the selected resolution", "Кодировщик не сохранил выбранное разрешение");
        return null;
    }

    private boolean retrySurface(Job job, GraphDocument.RenderPlan plan, Uri source,
                                 ExportSettings settings, Codec.EncoderFactory factory) {
        if (active != job || job.advanced == null || !job.advanced.retryWithBitmaps()) return false;
        Log.w(TAG, "Direct export rejected, retrying the complete graph");
        job.transformer = null;
        deleteTemporary(job.file);
        mainHandler.post(() -> {
            if (active == job) startTransformer(job, plan, source, settings, factory);
        });
        return true;
    }

    private void startTransformer(Job job, GraphDocument.RenderPlan plan, Uri source,
                                  ExportSettings settings, Codec.EncoderFactory encoderFactory) {
        try {
            Transformer.Builder builder = new Transformer.Builder(context)
                    .setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .setVideoMimeType(settings.codec.mimeType)
                    .setPortraitEncodingEnabled(settings.hasCustomSize() && settings.width < settings.height)
                    .setUsePlatformDiagnostics(false)
                    .addListener(new Transformer.Listener() {
                        @Override
                        public void onCompleted(Composition composition, ExportResult result) {
                            if (active != job) {
                                return;
                            }
                            String problem = resultError(job, settings, result);
                            if (problem != null) {
                                if (!retrySurface(job, plan, source, settings, encoderFactory)) fail(job, problem);
                                return;
                            }
                            if(RenderTrace.recording()) RenderTrace.event("export.muxed frames="+result.videoFrameCount+
                                    " encoder="+result.videoEncoderName+" elapsedMs="+(System.nanoTime()-job.startedNs)/1000000+
                                    (job.advanced==null?"":job.advanced.renderStats()));
                            Log.i(TAG, "frames=" + result.videoFrameCount + " encoder=" + result.videoEncoderName
                                    + " untilMuxedMs=" + (System.nanoTime() - job.startedNs) / 1_000_000
                                    + (job.advanced == null ? "" : job.advanced.renderStats()));
                            job.transformer = null;
                            job.exportProgress.saving(result.videoFrameCount);
                            closeAdvanced(job);
                            copyToDestination(job);
                        }

                        @Override
                        public void onError(Composition composition, ExportResult result,
                                            ExportException exception) {
                            RenderTrace.error("export.encoder",exception);
                            Log.w(TAG, "Encoding failed", exception);
                            if (!retrySurface(job, plan, source, settings, encoderFactory))
                                fail(job, exportError(settings, exception));
                        }
                    });
            if(job.advanced==null || !job.advanced.copyingVideo()) builder.setEncoderFactory(encoderFactory);
            if (job.advanced != null) {
                if (job.advanced.usesSurface()) {
                    var processors=new androidx.media3.effect.DefaultVideoFrameProcessor.Factory.Builder()
                            .setSdrWorkingColorSpace(androidx.media3.effect.DefaultVideoFrameProcessor.WORKING_COLOR_SPACE_ORIGINAL)
                            .build();
                    if(job.advanced.windowInput()){
                        // Android normally has a MediaCodec producer setting buffer geometry.
                        // Here EGL is the producer. Size the SurfaceTexture before connecting it.
                        builder.setVideoFrameProcessorFactory((ctx,debug,color,auto,executor,listener)->{
                            var processor=processors.create(ctx,debug,color,auto,executor,listener);
                            try{
                                processor.setInputDefaultBufferSize(settings.width,settings.height);
                                return processor;
                            }catch(RuntimeException failure){
                                processor.release();
                                throw failure;
                            }
                        });
                    }else builder.setVideoFrameProcessorFactory(processors);
                }
                builder.setAssetLoaderFactory(job.advanced.assetLoaderFactory());
                job.transformer = builder.build();
                job.transformer.start(job.advanced.composition(), job.file.getAbsolutePath());
            } else {
                job.exportProgress.phase(ExportProgress.Phase.ENCODING);
                job.transformer = builder.build();
                job.transformer.start(editedSource(plan, source, settings), job.file.getAbsolutePath());
            }
        } catch (RuntimeException ex) {
            Log.w(TAG, "Could not start encoding", ex);
            if (job.advanced != null && job.advanced.usesSurface() && job.transformer != null) {
                try { job.transformer.cancel(); } catch (RuntimeException ignored) {}
            }
            if (retrySurface(job, plan, source, settings, encoderFactory)) return;
            fail(job, tr("Could not start the video export", "Не удалось начать экспорт видео"));
        }
    }

    private Codec.EncoderFactory createEncoderFactory(ExportSettings settings, boolean still) {
        String mimeType = settings.codec.mimeType;
        DefaultEncoderFactory.Builder factory = new DefaultEncoderFactory.Builder(context);
        ImmutableList<MediaCodecInfo> all = EncoderUtil.getSupportedEncoders(mimeType);
        if (all.isEmpty()) {
            throw new IllegalArgumentException(tr("This device has no encoder for ", "На этом устройстве нет кодировщика ") + settings.codec.label);
        }
        boolean exact = settings.hasCustomSize() || settings.bitrateBitsPerSecond != 0;
        if (exact) {
            int frameRate = still ? stillFrameRate(settings) : 0;
            ImmutableList<MediaCodecInfo> compatible = compatibleEncoders(
                    EncoderSelector.DEFAULT.selectEncoderInfos(mimeType), settings, frameRate);
            if (compatible.isEmpty()) {
                compatible = compatibleEncoders(all, settings, frameRate);
            }
            if (compatible.isEmpty()) {
                throw new IllegalArgumentException(settings.codec.label
                        + tr(" does not support the selected resolution, frame rate, or bitrate", " не поддерживает выбранные разрешение, FPS или битрейт"));
            }
            ImmutableList<MediaCodecInfo> selected = compatible;
            factory.setVideoEncoderSelector(request -> mimeType.equals(request)
                    ? selected : ImmutableList.of());
            factory.setEnableFallback(false);
        }
        if (settings.bitrateBitsPerSecond != 0) {
            factory.setRequestedVideoEncoderSettings(new VideoEncoderSettings.Builder()
                    .setBitrate(settings.bitrateBitsPerSecond).build());
        }
        DefaultEncoderFactory encoder = factory.build();
        if (still || settings.frameRate == 0) {
            return encoder;
        }
        return new Codec.EncoderFactory() {
            @Override
            public Codec createForAudioEncoding(Format format) throws ExportException {
                return encoder.createForAudioEncoding(format);
            }

            @Override
            public Codec createForVideoEncoding(Format format) throws ExportException {
                float rate = format.frameRate > 0f
                        ? Math.min(format.frameRate, settings.frameRate) : settings.frameRate;
                return encoder.createForVideoEncoding(format.buildUpon().setFrameRate(rate).build());
            }

            @Override
            public boolean videoNeedsEncoding() {
                return encoder.videoNeedsEncoding();
            }
        };
    }

    private static ImmutableList<MediaCodecInfo> compatibleEncoders(
            List<MediaCodecInfo> candidates, ExportSettings settings, int frameRate) {
        ImmutableList.Builder<MediaCodecInfo> supported = ImmutableList.builder();
        for (MediaCodecInfo info : candidates) {
            MediaCodecInfo.VideoCapabilities capabilities = info
                    .getCapabilitiesForType(settings.codec.mimeType).getVideoCapabilities();
            if (capabilities == null) {
                continue;
            }
            if (settings.hasCustomSize() && !capabilities.isSizeSupported(settings.width, settings.height)) {
                continue;
            }
            if (settings.hasCustomSize() && frameRate != 0
                    && !capabilities.areSizeAndRateSupported(settings.width, settings.height, frameRate)) {
                continue;
            }
            if (settings.bitrateBitsPerSecond != 0
                    && !capabilities.getBitrateRange().contains(settings.bitrateBitsPerSecond)) {
                continue;
            }
            supported.add(info);
        }
        return supported.build();
    }

    private static String exportError(ExportSettings settings, ExportException exception) {
        if (exception.getCause() instanceof OutOfMemoryError) {
            return tr("There was not enough memory to export. Lower the resolution", "Для экспорта не хватило памяти. Уменьши разрешение");
        }
        switch (exception.errorCode) {
            case ExportException.ERROR_CODE_ENCODER_INIT_FAILED:
            case ExportException.ERROR_CODE_ENCODING_FAILED:
            case ExportException.ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED:
                return tr("Could not encode the video as ", "Не удалось закодировать видео в ") + settings.codec.label
                        + tr(" with the selected settings", " с выбранными параметрами");
            default:
                return tr("Could not process the file for export", "Не удалось обработать файл для экспорта");
        }
    }

    public boolean isRunning() {
        return active != null;
    }

    String detail(){
        return active==null || active.advanced==null || active.transformer==null ? null : active.advanced.detail();
    }

    public int getProgress() {
        if (active == null) {
            return -1;
        }
        return getProgress(active.exportProgress.snapshot());
    }

    int getProgress(ExportProgress.Snapshot frames) {
        if (active == null) return -1;
        if (frames.phase == ExportProgress.Phase.SAVING) return 99;
        if (frames.frame > 0 && frames.totalFrames > 0) {
            return (int) Math.min(99, frames.frame * 100d / frames.totalFrames);
        }
        if (active.advanced != null && (!active.advanced.copyingVideo() || active.transformer==null)) {
            return active.advanced.getProgress();
        }
        if (active.transformer == null) {
            return 99;
        }
        return active.transformer.getProgress(progress) == Transformer.PROGRESS_STATE_AVAILABLE
                ? Math.min(99, progress.progress) : -1;
    }

    public void cancel() {
        cancel(null);
    }

    void cancel(Runnable completion) {
        Job job = active;
        if (job == null) {
            if (completion != null) completion.run();
            return;
        }
        active = null;
        job.cancelled = true;
        job.exportProgress.stop();
        job.cancelCompletion = completion;
        boolean encoding = job.transformer != null || job.advanced != null;
        closeAdvanced(job);
        if (job.transformer != null) {
            try {
                job.transformer.cancel();
            } catch (RuntimeException ex) {
                Log.w(TAG, "Could not cancel encoding", ex);
            }
        }
        if (encoding) {
            deleteTemporary(job.file);
            discardDestination(job.destination, completion);
        }
    }

    private EditedMediaItem editedSource(GraphDocument.RenderPlan plan, Uri source,
                                         ExportSettings settings) {
        MediaItem.Builder item = new MediaItem.Builder().setUri(source);
        boolean still = plan.sourceType == GraphDocument.Type.IMAGE;
        if (still) {
            item.setImageDurationMs(settings.stillDurationMs).setMimeType(imageMimeType(plan.label));
        }
        int stageWidth = settings.width;
        int stageHeight = settings.height;
        List<Effect> videoEffects = new ArrayList<>();
        if (plan.hasEffects()) {
            videoEffects.addAll(TopGlEffects.build(plan, stageWidth, stageHeight));
        } else {
            videoEffects.add(new GraphFrame(plan, stageWidth, stageHeight));
        }
        if (!still && settings.frameRate > 0) {
            videoEffects.add(FrameDropEffect.createDefaultFrameDropEffect(settings.frameRate));
        }
        EditedMediaItem.Builder edited = new EditedMediaItem.Builder(item.build())
                .setRemoveAudio(!settings.includeAudio)
                .setEffects(new Effects(Collections.emptyList(), videoEffects));
        if (still) {
            edited.setDurationUs(settings.stillDurationMs * 1_000L).setFrameRate(stillFrameRate(settings));
        }
        return edited.build();
    }

    private static int stillFrameRate(ExportSettings settings) {
        return settings.frameRate == 0 ? ExportSettings.DEFAULT_STILL_FRAME_RATE : settings.frameRate;
    }

    private static String imageMimeType(String filename) {
        String name = filename == null ? "" : filename.toLowerCase(Locale.ROOT);
        if (name.endsWith(".png")) {
            return MimeTypes.IMAGE_PNG;
        }
        if (name.endsWith(".webp")) {
            return MimeTypes.IMAGE_WEBP;
        }
        return MimeTypes.IMAGE_JPEG;
    }

    private void copyToDestination(Job job) {
        new Thread(() -> {
            String failure = null;
            try {
                if (!job.cancelled) {
                    copyFile(job);
                }
            } catch (IOException | RuntimeException ex) {
                Log.w(TAG, "Could not write exported video", ex);
                failure = tr("Could not save the MP4 to the selected folder", "Не удалось сохранить MP4 в выбранную папку");
            } finally {
                deleteTemporary(job.file);
            }
            String message = failure;
            mainHandler.post(() -> finishCopy(job, message));
        }, "nodeframe-export-copy").start();
    }

    private void copyFile(Job job) throws IOException {
        long start = System.nanoTime();
        long totalBytes = job.file.length();
        try (FileInputStream input = new FileInputStream(job.file);
             OutputStream output = context.getContentResolver()
                     .openOutputStream(job.destination, "wt")) {
            if (output == null) {
                throw new IOException("Destination is unavailable");
            }
            byte[] buffer = new byte[256 * 1024];
            long copiedBytes = 0, nextNotice = 0;
            int read;
            while (!job.cancelled && (read = input.read(buffer)) != -1) {
                output.write(buffer, 0, read);
                copiedBytes += read;
                if(copiedBytes>=nextNotice || copiedBytes==totalBytes){
                    job.exportProgress.copying(copiedBytes,totalBytes);
                    nextNotice=copiedBytes+(1L<<20);
                }
            }
        }
        if(RenderTrace.recording())RenderTrace.event("export.write bytes="+totalBytes+
                " ms="+(System.nanoTime()-start)/1000000+" cancelled="+job.cancelled);
        if (!job.cancelled) Log.i(TAG, "savedBytes=" + totalBytes
                + " saveMs=" + (System.nanoTime() - start) / 1_000_000);
    }

    private void finishCopy(Job job, String failure) {
        if (active != job) {
            discardDestination(job.destination, job.cancelCompletion);
            return;
        }
        active = null;
        if (failure == null) {
            job.exportProgress.phase(ExportProgress.Phase.COMPLETE);
            job.listener.onCompleted();
        } else {
            discardDestination(job.destination, () -> job.listener.onError(failure));
        }
    }

    private void fail(Job job, String message) {
        if (active != job) {
            return;
        }
        active = null;
        job.exportProgress.stop();
        closeAdvanced(job);
        deleteTemporary(job.file);
        discardDestination(job.destination, () -> job.listener.onError(message));
    }

    private static void closeAdvanced(Job job) {
        if (job.advanced != null) {
            job.advanced.close();
            job.advanced = null;
        }
    }

    private static void deleteTemporary(File file) {
        if (file.exists() && !file.delete()) {
            Log.w(TAG, "Could not delete temporary export");
        }
    }

    private void discardDestination(Uri destination, Runnable completion) {
        new Thread(() -> {
            try {
                if (DocumentsContract.isDocumentUri(context, destination)) {
                    DocumentsContract.deleteDocument(context.getContentResolver(), destination);
                }
            } catch (IOException | RuntimeException ex) {
                Log.w(TAG, "Could not discard incomplete export", ex);
            } finally {
                if (completion != null) mainHandler.post(completion);
            }
        }, "nodeframe-export-discard").start();
    }

    private static final class Job {
        private final long startedNs = System.nanoTime();
        private final File file;
        private final Uri destination;
        private final Listener listener;
        private final long expectedFrames;
        private final ExportProgress exportProgress;
        private volatile boolean cancelled;
        private Runnable cancelCompletion;
        private Transformer transformer;
        private AdvancedExport advanced;

        private Job(File file, Uri destination, Listener listener, long expectedFrames, ExportProgress exportProgress) {
            this.file = file;
            this.destination = destination;
            this.listener = listener;
            this.expectedFrames = expectedFrames;
            this.exportProgress = exportProgress;
        }
    }

    static final class GraphFrame implements MatrixTransformation {
        private static final float ASPECT = 16f / 9f;
        private final GraphDocument.RenderPlan plan;
        private final int requestedWidth;
        private final int requestedHeight;
        private Matrix matrix;

        private GraphFrame(GraphDocument.RenderPlan plan, int requestedWidth, int requestedHeight) {
            this.plan = plan;
            this.requestedWidth = requestedWidth;
            this.requestedHeight = requestedHeight;
        }

        @Override
        public Size configure(int inputWidth, int inputHeight) {
            Size output = renderSize(inputWidth, inputHeight);
            int width = output.getWidth();
            int height = output.getHeight();
            float fit = coverScale(width, height, inputWidth, inputHeight);

            // Convert GL coordinates to preview pixels, apply the graph, then return to GL.
            Matrix graphMatrix = new Matrix();
            graphMatrix.setScale(inputWidth * fit / 2f, -inputHeight * fit / 2f);
            graphMatrix.postTranslate(width / 2f, height / 2f);
            graphMatrix.postConcat(plan.matrix(width, height));
            graphMatrix.postScale(2f / width, -2f / height);
            graphMatrix.postTranslate(-1f, 1f);
            matrix = graphMatrix;
            return output;
        }

        static float coverScale(int width, int height, int sourceWidth, int sourceHeight) {
            return Math.max(width / (float) sourceWidth, height / (float) sourceHeight);
        }

        static float stageFit(int width, int height, int sourceWidth, int sourceHeight) {
            float x = width / (float) sourceWidth;
            float y = height / (float) sourceHeight;
            return (long) width * 9 != (long) height * 16 ? Math.max(x, y) : Math.min(x, y);
        }

        @Override
        public Matrix getMatrix(long presentationTimeUs) {
            return matrix;
        }

        @Override
        public boolean isNoOp(int inputWidth, int inputHeight) {
            Size size = renderSize(inputWidth, inputHeight);
            return size.getWidth() == inputWidth && size.getHeight() == inputHeight
                    && plan.matrix(inputWidth, inputHeight).isIdentity();
        }

        private Size renderSize(int inputWidth, int inputHeight) {
            return requestedWidth == 0 ? outputSize(inputWidth, inputHeight)
                    : new Size(requestedWidth, requestedHeight);
        }

        static Size outputSize(int inputWidth, int inputHeight) {
            float stageHeight = Math.max(inputHeight, inputWidth / ASPECT);
            int units = Math.max(8, Math.min(60, (int) Math.ceil(stageHeight / 18f)));
            return new Size(units * 32, units * 18);
        }
    }
}
