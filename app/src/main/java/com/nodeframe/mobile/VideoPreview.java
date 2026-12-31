package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.AudioAttributes;
import android.media.ExifInterface;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.Effect;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.GlEffect;
import androidx.media3.exoplayer.ExoPlayer;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;

/** Live output for the selected node. */
@OptIn(markerClass = UnstableApi.class)
public final class VideoPreview extends LinearLayout implements TextureView.SurfaceTextureListener {
    private static final String TAG = "TouchSensorPreview";
    private static final int STAGE = Color.rgb(6, 9, 13);
    private static final int VIEWPORT_RADIUS = 12;
    private static final int IMAGE_MAX_EDGE = 1280;
    private static final int IMAGE_OUTPUT_WIDTH = 960;
    private static final long EFFECT_START_TIMEOUT = 20_000;
    private static final long EFFECT_STALL_TIMEOUT = 5_000;
    private static final long SECOND_NS = 1_000_000_000L;
    private static final int VIDEO_SYNC_TOLERANCE_MS = 240;
    private static final int VIDEO_SYNC_INTERVAL_MS = 700;

    private final FrameLayout viewport;
    private final TextureView texture;
    private final TextureView effectsTexture;
    private final ImageView image;
    private final LinearLayout status;
    private final TextView statusTitle;
    private final TextView statusDetail;
    private final LinearLayout transport;
    private final PlayButton playButton;
    private final TextView timestamp;
    private final AudioOutput routedAudio;
    private final Runnable progressTick = this::updateProgress;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable effectsTimeout = this::onEffectsTimeout;
    private final Runnable fallbackTick = this::requestVideoFrame;
    private final Consumer<ScreenFrames.Snapshot> screenObserver = this::screenFrameChanged;
    private final Runnable cameraObserver = this::cameraFrameChanged;
    private long visibleScreenGeneration;
    private long bitmapScreenGeneration = -1;
    private boolean sourceRefreshPending;
    private final Runnable timelineLoop = this::onTimelineLoop;
    private final ExecutorService imageWorker = Executors.newSingleThreadExecutor(task -> new Thread(() -> {
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
        task.run();
    }, "nodeframe-output-image"));

    private GraphDocument.RenderPlan renderPlan;
    private int renderMode;
    private GraphDocument.Type sourceType;
    private Uri source;
    private Uri audioRouteUri;
    private float audioRouteGain = 1f;
    private float audioRouteSpeed = 1f;
    private Future<?> imageTask;
    private Bitmap imageBitmap;
    private Bitmap rawImage;
    private int rawImageDecodeEdge;
    private int renderedImageWidth = -1;
    private boolean bakedImage;
    private int requestGeneration;
    private Surface surface;
    private MediaPlayer player;
    private boolean nativeFrameSeen;
    private ExoPlayer effectsPlayer;
    private boolean effectFrameSeen;
    private long effectTextureTimestamp;
    private long effectFrameTime;
    private long effectFramePosition;
    private FrameReader frameReader;
    private TopProgram.Session programSession;
    private IndexedExportVideo programMovies;
    private boolean frameFallback;
    private long fallbackClock;
    private boolean hostStarted;
    private boolean active = true;
    private boolean prepared;
    private boolean released;
    private boolean failed;
    private boolean playRequested = true;
    private boolean playbackStarted;
    private boolean seeking;
    private int duration;
    private int positionBeforeOpen;
    private int videoWidth;
    private int videoHeight;
    private int frameRate;
    private int renderWidth;
    private int projectWidth = 16;
    private int projectHeight = 9;
    private int timelineFps;
    private long timelineFrames;
    private long timelineLengthNs;
    private long timelineAnchorNs;
    private long timelineStartedNs;
    private long lastVideoSyncMs;

    public VideoPreview(Context context) {
        super(context);
        setOrientation(VERTICAL);

        AspectStage stage = new AspectStage(context);
        addView(stage, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
        viewport = stage.viewport;

        texture = new TextureView(context);
        texture.setOpaque(false);
        texture.setSurfaceTextureListener(this);
        texture.setVisibility(INVISIBLE);
        viewport.addView(texture, new FrameLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        effectsTexture = new TextureView(context);
        effectsTexture.setOpaque(false);
        effectsTexture.setVisibility(INVISIBLE);
        viewport.addView(effectsTexture, new FrameLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        image = new ImageView(context);
        image.setScaleType(ImageView.ScaleType.MATRIX);
        image.setBackgroundColor(STAGE);
        image.setVisibility(GONE);
        image.addOnLayoutChangeListener((view, left, top, right, bottom,
                oldLeft, oldTop, oldRight, oldBottom) -> applyTransform());
        viewport.addView(image, new FrameLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        status = new LinearLayout(context);
        status.setOrientation(VERTICAL);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(8), dp(3), dp(8), dp(3));
        viewport.addView(status, new FrameLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        statusTitle = label(11);
        statusTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        status.addView(statusTitle);
        statusDetail = label(10);
        statusDetail.setMaxLines(4);
        LayoutParams detailParams = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        detailParams.topMargin = dp(3);
        status.addView(statusDetail, detailParams);

        transport = new LinearLayout(context);
        transport.setGravity(Gravity.CENTER_VERTICAL);
        transport.setPadding(dp(2), dp(3), dp(8), dp(3));
        addView(transport, new LayoutParams(LayoutParams.MATCH_PARENT, dp(44)));

        playButton = new PlayButton(context);
        playButton.setOnClickListener(view -> togglePlayback());
        transport.addView(playButton, new LayoutParams(dp(46), LayoutParams.MATCH_PARENT));
        transport.addView(new View(context), new LayoutParams(0, 1, 1));

        timestamp = label(10);
        timestamp.setTypeface(Typeface.MONOSPACE);
        timestamp.setSingleLine(true);
        transport.addView(timestamp, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));

        routedAudio = new AudioOutput(context, this::audioStateChanged);

        setAppearance(false);
        transport.setVisibility(GONE);
        showStatus(tr("No image", "Нет изображения"), "", false);
        refreshTransport();
    }

    public void setAppearance(boolean light) {
        TouchSensorTheme.Palette palette = TouchSensorTheme.palette(light);
        setBackgroundColor(palette.surface());
        status.setBackgroundColor(palette.surfaceContainer());
        statusTitle.setTextColor(palette.onSurface());
        statusDetail.setTextColor(palette.onSurfaceVariant());
        timestamp.setTextColor(palette.onSurfaceVariant());
        playButton.accent = palette.onPrimaryContainer();
        playButton.muted = palette.onSurfaceVariant();
        playButton.setBackground(new RippleDrawable(
                ColorStateList.valueOf(palette.ripple()),
                rounded(palette.primaryContainer(), 19), rounded(Color.WHITE, 19)));
        playButton.invalidate();
        GradientDrawable border = rounded(Color.TRANSPARENT, VIEWPORT_RADIUS);
        border.setStroke(dp(1), palette.outline());
        viewport.setForeground(border);
    }

    public void setActive(boolean visible) {
        if (active == visible || released) {
            return;
        }
        active = visible;
        if (active) {
            openIfReady();
        } else {
            closePlayer(true);
            cancelImageLoad();
            releaseFrameReader();
        }
        updateProgress();
    }

    void suspendForTurboExport() {
        setActive(false);
        if (hasProgram()) releaseProgramSession();
        clearImage();
        rawImage = null;
    }

    /** Auto, smoother sampling, higher detail, or forced frame-based video. */
    public void setRenderMode(int mode) {
        int selected = Math.max(0, Math.min(3, mode));
        if (renderMode == selected || released) return;
        boolean changesBackend = !hasProgram() && sourceType == GraphDocument.Type.VIDEO && !frameFallback
                && (renderMode == 3) != (selected == 3);
        if (changesBackend) {
            closePlayer(true);
            cancelImageLoad();
            releaseFrameReader();
        }
        renderMode = selected;
        applyDisplayFrameRate();
        if (changesBackend) {
            failed = false;
            clearImage();
            showVideoLayer();
            showLoading();
            openIfReady();
            refreshTransport();
        } else if (rasterPlayback() || sourceType == GraphDocument.Type.IMAGE && hasEffects()) {
            cancelImageLoad();
            failed = false;
            openIfReady();
        }
    }

    public void setFrameRate(int fps) {
        int selected = Math.max(0, Math.min(120, fps));
        if (released || frameRate == selected) {
            return;
        }
        boolean previouslyGpu = gpuVideoRequested();
        frameRate = selected;
        applyDisplayFrameRate();
        applyPreviewSettings(previouslyGpu, false);
    }

    /** Negative choices are project divisors. Positive widths retain the legacy pixel presets. */
    public void setRenderWidth(int width) {
        int selected = width <= 0 ? -PreviewProfile.divisor(-width)
                : (Math.max(160, Math.min(1920, width)) + 8) / 16 * 16;
        if (released || renderWidth == selected) {
            return;
        }
        boolean previouslyGpu = gpuVideoRequested();
        renderWidth = selected;
        applyPreviewSettings(previouslyGpu, true);
    }

    private void applyPreviewSettings(boolean previouslyGpu, boolean resolutionChanged) {
        if (!hasProgram() && sourceType == GraphDocument.Type.VIDEO && renderMode != 3
                && gpuVideoRequested() != previouslyGpu && (!frameFallback || !gpuVideoRequested())) {
            restartVideoBackend();
        } else if (effectsPlayer != null) {
            updateVideoEffects();
        } else if (resolutionChanged && (rasterPlayback() || sourceType == GraphDocument.Type.IMAGE)) {
            cancelImageLoad();
            failed = false;
            openIfReady();
        } else if (rasterPlayback() && playRequested && imageTask == null) {
            requestVideoFrame();
        }
    }

    private void applyDisplayFrameRate() {
        if (Build.VERSION.SDK_INT >= 35) {
            viewport.setRequestedFrameRate(frameRate);
            texture.setRequestedFrameRate(frameRate);
            effectsTexture.setRequestedFrameRate(frameRate);
        }
    }

    public void setProjectCanvas(int width, int height) {
        int newWidth = width > 0 && height > 0 ? width : 16;
        int newHeight = width > 0 && height > 0 ? height : 9;
        if (released || projectWidth == newWidth && projectHeight == newHeight) {
            return;
        }
        boolean previouslyGpu = gpuVideoRequested();
        projectWidth = newWidth;
        projectHeight = newHeight;
        renderedImageWidth = Integer.MIN_VALUE;
        viewport.requestLayout();
        applyPreviewSettings(previouslyGpu, true);
    }

    private int[] renderSize(int preferredWidth) {
        if (preferredWidth < 0)
            return PreviewProfile.output(projectWidth, projectHeight, -preferredWidth);
        double aspect = projectWidth / (double) projectHeight;
        int width = Math.max(1, Math.min(preferredWidth, (int) Math.min(1920, 1920 * aspect)));
        int height = Math.max(1, Math.min(1920, (int) Math.round(width / aspect)));
        return new int[]{width, height};
    }

    /** Sets the looping project clock independently of the current media clip. */
    public void setTimeline(int fps, long durationFrames) {
        int rate = fps > 0 && durationFrames > 0 ? fps : 0;
        long frames = rate == 0 ? 0 : Math.min(durationFrames, Integer.MAX_VALUE);
        if (released || timelineFps == rate && timelineFrames == frames) {
            return;
        }
        long previous = hasTimeline() ? timelinePositionNs() : currentPosition() * 1_000_000L;
        freezeTimeline();
        timelineFps = rate;
        timelineFrames = frames;
        if (hasTimeline()) {
            timelineLengthNs = frameTimeNs(frames);
            timelineAnchorNs = Math.min(previous, timelineLengthNs - 1);
            resumeTimeline();
            alignProjectPosition(true);
        }
        showVideoLayer();
        updateProgress();
    }

    public void seekToFrame(long frame) {
        if (released || !hasTimeline()) {
            return;
        }
        freezeTimeline();
        long target = Math.max(0, Math.min(timelineFrames - 1, frame));
        timelineAnchorNs = frameTimeNs(target);
        resumeTimeline();
        alignProjectPosition(true);
        refreshTransport();
    }

    public long currentTimelineFrame() {
        if (!hasTimeline()) {
            return 0;
        }
        return timelineFrameAt(timelinePositionNs());
    }

    private long timelineFrameAt(long position) {
        return position / SECOND_NS * timelineFps + position % SECOND_NS * timelineFps / SECOND_NS;
    }

    public boolean isTimelinePlaying() {
        return playRequested;
    }

    private boolean hasTimeline() {
        return timelineFps > 0;
    }

    private long frameTimeNs(long frame) {
        return frame / timelineFps * SECOND_NS + (frame % timelineFps * SECOND_NS + timelineFps - 1) / timelineFps;
    }

    private long timelinePositionNs() {
        long elapsed = timelineStartedNs == 0 ? 0 : SystemClock.elapsedRealtimeNanos() - timelineStartedNs;
        return (timelineAnchorNs + elapsed) % timelineLengthNs;
    }

    private long timelinePositionMs() {
        return timelinePositionNs() / 1_000_000L;
    }

    private void freezeTimeline() {
        if (hasTimeline()) {
            timelineAnchorNs = timelinePositionNs();
        }
        timelineStartedNs = 0;
        main.removeCallbacks(timelineLoop);
    }

    private void resumeTimeline() {
        if (hasTimeline() && hostStarted && playRequested && timelineStartedNs == 0) {
            timelineStartedNs = SystemClock.elapsedRealtimeNanos();
            scheduleTimelineLoop();
        }
    }

    private void scheduleTimelineLoop() {
        long remaining = timelineLengthNs - timelinePositionNs();
        main.postDelayed(timelineLoop, Math.max(1, (remaining + 999_999) / 1_000_000));
    }

    private void onTimelineLoop() {
        if (timelineStartedNs != 0 && hasTimeline()) {
            timelineAnchorNs = timelinePositionNs();
            timelineStartedNs = SystemClock.elapsedRealtimeNanos();
            alignProjectPosition(false);
            refreshTransport();
            scheduleTimelineLoop();
        }
    }

    private void alignProjectPosition(boolean exact) {
        long target = timelinePositionMs();
        routedAudio.seekToTimeline(target, exact);
        if (!hostStarted || !active) {
            return;
        }
        if (rasterPlayback()) {
            if (exact) {
                cancelImageLoad();
                imageWorker.execute(() -> {
                    if (programSession != null) {
                        programSession.resetHistory();
                    }
                    if (frameReader != null) {
                        frameReader.blobTrackers.clear();
                    }
                });
                requestVideoFrame();
            }
        } else {
            synchronizeVideo(target, true, exact ? 1 : Math.max(1, 1_000 / timelineFps));
        }
    }

    public void setAudioOutput(Uri uri, float gain, boolean muted) {
        setAudioOutput(uri, gain, muted, 1f);
    }

    public void setAudioOutput(Uri uri, float gain, boolean muted, float speed) {
        if (released) {
            return;
        }
        audioRouteUri = uri;
        audioRouteGain = muted ? 0f : Float.isFinite(gain) ? Math.max(0f, Math.min(1f, gain)) : 1f;
        audioRouteSpeed = GraphDocument.clipAudioSpeed(speed);
        showVideoLayer();
        refreshTransport();
    }

    public void setRenderPlan(GraphDocument.RenderPlan plan) {
        if(RenderTrace.recording() && plan!=null) RenderTrace.event("graph.output "+
                (plan.program!=null?TraceLabels.graph(plan.program):TraceLabels.batch("steps",plan.steps())));
        if (released || Objects.equals(renderPlan, plan)) {
            return;
        }
        boolean previouslyGpu = gpuVideoRequested();
        TopProgram oldProgram = hasProgram() ? renderPlan.program : null;
        renderPlan = plan;
        TopProgram newProgram = hasProgram() ? plan.program : null;
        Uri uri = plan != null && plan.uri != null ? Uri.parse(plan.uri) : null;
        GraphDocument.Type type = plan != null && plan.available() ? plan.sourceType : null;
        boolean programTargetChanged = oldProgram == null ? newProgram != null
                : newProgram == null || !oldProgram.root.id.equals(newProgram.root.id);
        if (programTargetChanged || !Objects.equals(source, uri) || sourceType != type) {
            closePlayer(false);
            cancelImageLoad();
            releaseFrameReader();
            if (oldProgram != null) {
                releaseProgramSession();
            }
            source = uri;
            sourceType = type;
            positionBeforeOpen = 0;
            videoWidth = 0;
            videoHeight = 0;
            failed = false;
            if (!hasTimeline()) {
                playRequested = true;
            }
            frameFallback = false;
            rawImage = null;
            clearImage();
            showVideoLayer();
            if (plan == null || !plan.available()) {
                showStatus(tr("No image", "Нет изображения"), "", false);
            } else {
                showLoading();
                openIfReady();
            }
            refreshTransport();
        } else if (newProgram != null) {
            failed = false;
            if (oldProgram != null && oldProgram.screenInput && !newProgram.screenInput) clearImage();
            if (!newProgram.animated && fallbackClock != 0) {
                positionBeforeOpen = fallbackPosition();
                fallbackClock = 0;
            }
            cancelImageLoad();
            showVideoLayer();
            openIfReady();
        } else if (sourceType == GraphDocument.Type.IMAGE) {
            if (rawImage != null) {
                failed = false;
            }
            cancelImageLoad();
            openIfReady();
        } else if (sourceType == GraphDocument.Type.VIDEO && !sampledVideo()
                && previouslyGpu != gpuVideoRequested()) {
            restartVideoBackend();
        } else if (effectsPlayer != null) {
            updateVideoEffects();
        } else if (sampledVideo()) {
            failed = false;
            cancelImageLoad();
            openIfReady();
        }
        applyTransform();
    }

    private boolean hasEffects() {
        return renderPlan != null && renderPlan.hasEffects();
    }

    private boolean gpuVideoRequested() {
        return hasEffects() || frameRate > 0 || renderWidth != 0;
    }

    private void restartVideoBackend() {
        closePlayer(true);
        cancelImageLoad();
        releaseFrameReader();
        frameFallback = false;
        failed = false;
        clearImage();
        showVideoLayer();
        showLoading();
        openIfReady();
        refreshTransport();
    }

    private boolean hasProgram() {
        return renderPlan != null && renderPlan.program != null;
    }

    private boolean rasterPlayback() {
        return sampledVideo() || hasProgram();
    }

    private boolean sampledVideo() {
        return frameFallback || (renderMode == 3 || EngineOptions.current.decoder == EngineOptions.SOFTWARE) && !hasProgram() && sourceType == GraphDocument.Type.VIDEO;
    }

    private void showVideoLayer() {
        boolean video = !hasProgram() && sourceType == GraphDocument.Type.VIDEO;
        texture.setVisibility(video && !sampledVideo() && !gpuVideoRequested() ? VISIBLE : INVISIBLE);
        effectsTexture.setVisibility(video && !sampledVideo() && gpuVideoRequested() ? VISIBLE : INVISIBLE);
        transport.setVisibility(video || hasProgram() && renderPlan.program.animated || audioRouteUri != null || hasTimeline()
                ? VISIBLE : GONE);
    }

    private void clearImage() {
        bakedImage = false;
        imageBitmap = null;
        bitmapScreenGeneration = -1;
        renderedImageWidth = -1;
        image.setImageDrawable(null);
        image.setVisibility(GONE);
    }

    public void onHostStart() {
        if (!released) {
            hostStarted = true;
            visibleScreenGeneration = ScreenFrames.snapshot().generation;
            ScreenFrames.subscribe(screenObserver);
            LiveInputs.shared(getContext()).addCameraObserver(cameraObserver);
            resumeTimeline();
            openIfReady();
            updateProgress();
        }
    }

    public void onHostStop() {
        freezeTimeline();
        hostStarted = false;
        ScreenFrames.unsubscribe(screenObserver);
        LiveInputs.shared(getContext()).removeCameraObserver(cameraObserver);
        if (hasProgram() && renderPlan.program.screenInput) clearImage();
        closePlayer(true);
        cancelImageLoad();
        releaseFrameReader();
        if (hasProgram()) {
            releaseProgramSession();
        }
        refreshTransport();
    }

    public void release() {
        if (!released) {
            freezeTimeline();
            released = true;
            ScreenFrames.unsubscribe(screenObserver);
            LiveInputs.shared(getContext()).removeCameraObserver(cameraObserver);
            closePlayer(false);
            routedAudio.close();
            cancelImageLoad();
            releaseFrameReader();
            if (hasProgram()) {
                releaseProgramSession();
            }
            imageWorker.shutdown();
            releaseSurface();
        }
    }

    void refreshExternalSources() {
        if (!hasProgram() || !(renderPlan.program.screenGrab || renderPlan.program.networkInput)) return;
        failed = false;
        refreshLiveSource();
    }

    public void retryIfFailed() {
        if (failed) {
            failed = false;
            openIfReady();
        }
    }

    private void openIfReady() {
        if (released || !hostStarted || !active || failed || renderPlan == null || !renderPlan.available()) {
            return;
        }
        if (rasterPlayback()) {
            requestVideoFrame();
        } else if (sourceType == GraphDocument.Type.IMAGE) {
            openImage();
        } else if (sourceType == GraphDocument.Type.VIDEO) {
            if (gpuVideoRequested()) {
                if (effectsPlayer == null) {
                    openEffectsVideo();
                }
            } else if (player == null && surface != null) {
                openVideo();
            }
        }
    }

    private void openImage() {
        if (imageTask != null || imageBitmap != null && !hasEffects() && !bakedImage
                && renderedImageWidth == renderWidth) {
            return;
        }
        if (imageBitmap == null) {
            showLoading();
        }
        Uri target = source;
        int generation = requestGeneration;
        Context app = getContext().getApplicationContext();
        GraphDocument.RenderPlan plan = renderPlan;
        int chosenWidth = renderWidth;
        int[] output = renderSize(chosenWidth == 0 ? IMAGE_OUTPUT_WIDTH : chosenWidth);
        int stillEdge = chosenWidth < 0 ? Math.max(output[0], output[1]) : chosenWidth;
        int decodeEdge = Math.max(IMAGE_MAX_EDGE, stillEdge);
        Bitmap previousRaw = rawImageDecodeEdge >= decodeEdge ? rawImage : null;
        int loadedEdge = previousRaw == null ? decodeEdge : rawImageDecodeEdge;
        imageTask = imageWorker.submit(() -> {
            Bitmap decoded = previousRaw;
            RenderTrace.Frame trace=RenderTrace.begin("graphStill",0,output[0],output[1],0);
            Bitmap result = null;
            boolean outOfMemory = false;
            try {
                if (decoded == null) {
                    decoded = decodeLocalImage(app, target, decodeEdge);
                }
                if (decoded != null) {
                    result = plan.hasEffects()
                            ? TopEffects.render(decoded, plan, output[0], output[1])
                            : downsampleStill(decoded, stillEdge);
                }
            } catch (IOException | RuntimeException ignored) {
                // The panel reports errors on the main thread.
                RenderTrace.error("graph.image",ignored);
            } catch (OutOfMemoryError error) {
                outOfMemory = true;
            }
            RenderTrace.end(trace,result==null?"error":"bitmap");
            Bitmap raw = decoded;
            Bitmap shown = result;
            boolean memoryError = outOfMemory;
            main.post(() -> {
                if (released || requestGeneration != generation) {
                    return;
                }
                imageTask = null;
                rawImage = raw;
                rawImageDecodeEdge = loadedEdge;
                renderedImageWidth = chosenWidth;
                if (memoryError) {
                    showProgramMemoryError();
                } else if (shown == null) {
                    fail(raw == null ? tr("Choose a PNG or JPG image", "Выберите PNG или JPG")
                            : tr("Could not apply the effects", "Не удалось применить эффекты"));
                } else {
                    showBitmap(shown, plan.hasEffects());
                }
            });
        });
    }

    private static Bitmap downsampleStill(Bitmap bitmap, int width) {
        int longest = Math.max(bitmap.getWidth(), bitmap.getHeight());
        if (width == 0 || width >= longest) {
            return bitmap;
        }
        float scale = width / (float) longest;
        return Bitmap.createScaledBitmap(bitmap, Math.max(1, Math.round(bitmap.getWidth() * scale)),
                Math.max(1, Math.round(bitmap.getHeight() * scale)), true);
    }

    private void showBitmap(Bitmap bitmap, boolean baked) {
        bakedImage = baked;
        imageBitmap = bitmap;
        if (bitmap.getDensity() != Bitmap.DENSITY_NONE) bitmap.setDensity(Bitmap.DENSITY_NONE);
        image.setImageBitmap(bitmap);
        image.setVisibility(VISIBLE);
        status.setVisibility(GONE);
        applyTransform();
    }

    private void cancelImageLoad() {
        requestGeneration++;
        if (imageTask != null) {
            imageTask.cancel(true);
            imageTask = null;
        }
    }

    private void screenFrameChanged(ScreenFrames.Snapshot snapshot) {
        boolean generationChanged = visibleScreenGeneration != snapshot.generation;
        visibleScreenGeneration = snapshot.generation;
        if (!hostStarted || !hasProgram() || !renderPlan.program.screenInput) return;
        if (generationChanged) {
            cancelImageLoad();
            clearImage();
            failed = false;
            showLoading();
            requestVideoFrame();
        } else if (!playRequested && snapshot.bitmap != null) {
            refreshLiveSource();
        }
    }

    private void cameraFrameChanged() {
        if (hostStarted && !playRequested && hasProgram() && renderPlan.program.cameraInput) {
            refreshLiveSource();
        }
    }

    private void refreshLiveSource() {
        sourceRefreshPending = true;
        if (imageTask == null) requestVideoFrame();
    }

    static Bitmap decodeLocalImage(Context context, Uri uri, int edge) throws IOException {
        return decodeImage(context, uri, Math.max(1, edge), 0, 0, false);
    }

    static Bitmap decodeCoverImage(Context context, Uri uri, int w, int h, boolean splitAlpha) throws IOException {
        return decodeImage(context, uri, Math.max(32, Math.max(w, h)), w, h, splitAlpha);
    }

    private static Bitmap decodeImage(Context context, Uri uri, int edge, int w, int h, boolean splitAlpha) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (InputStream stream = context.getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(stream, null, options);
        }
        int longest = Math.max(options.outWidth, options.outHeight);
        if (longest <= 0) {
            return null;
        }
        boolean jpeg = "image/jpeg".equals(options.outMimeType);
        int orientation = jpeg ? photoOrientation(context, uri) : ExifInterface.ORIENTATION_NORMAL;
        if (w > 0 && h > 0) {
            boolean turn = orientation >= ExifInterface.ORIENTATION_TRANSPOSE
                    && orientation <= ExifInterface.ORIENTATION_ROTATE_270;
            int sw = turn ? options.outHeight : options.outWidth;
            int sh = turn ? options.outWidth : options.outHeight;
            edge = Math.max(edge, DecodeSize.cover(sw, sh, w, h, splitAlpha));
        }
        options.inJustDecodeBounds = false;
        options.inScaled = false;
        options.inSampleSize = 1;
        while (longest / options.inSampleSize > edge * 2) {
            options.inSampleSize *= 2;
        }
        Bitmap bitmap;
        try (InputStream stream = context.getContentResolver().openInputStream(uri)) {
            bitmap = BitmapFactory.decodeStream(stream, null, options);
        }
        bitmap = limitBitmap(bitmap, edge);
        if (bitmap != null && jpeg) {
            bitmap = orientPhoto(orientation, bitmap);
        }
        if (bitmap != null) {
            bitmap.setDensity(Bitmap.DENSITY_NONE);
        }
        return bitmap;
    }

    static int photoOrientation(Context context, Uri uri) {
        try (InputStream stream = context.getContentResolver().openInputStream(uri)) {
            if (stream == null) return ExifInterface.ORIENTATION_NORMAL;
            return new ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
        } catch (IOException | RuntimeException error) {
            return ExifInterface.ORIENTATION_NORMAL;
        }
    }

    private static Bitmap orientPhoto(int orientation, Bitmap bitmap) {
        Matrix matrix = new Matrix();
        switch (orientation) {
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL: matrix.setScale(-1, 1); break;
            case ExifInterface.ORIENTATION_ROTATE_180: matrix.setRotate(180); break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL: matrix.setScale(1, -1); break;
            case ExifInterface.ORIENTATION_TRANSPOSE: matrix.setRotate(90); matrix.postScale(-1, 1); break;
            case ExifInterface.ORIENTATION_ROTATE_90: matrix.setRotate(90); break;
            case ExifInterface.ORIENTATION_TRANSVERSE: matrix.setRotate(-90); matrix.postScale(-1, 1); break;
            case ExifInterface.ORIENTATION_ROTATE_270: matrix.setRotate(-90); break;
            default: return bitmap;
        }
        Bitmap result = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
        if (result != bitmap) {
            bitmap.recycle();
        }
        return result;
    }

    static Bitmap limitBitmap(Bitmap bitmap, int edge) {
        if (bitmap == null || Math.max(bitmap.getWidth(), bitmap.getHeight()) <= edge) {
            return bitmap;
        }
        float factor = (float) edge / Math.max(bitmap.getWidth(), bitmap.getHeight());
        Bitmap scaled = Bitmap.createScaledBitmap(bitmap,
                Math.max(1, Math.round(bitmap.getWidth() * factor)),
                Math.max(1, Math.round(bitmap.getHeight() * factor)), true);
        if (scaled != bitmap) {
            bitmap.recycle();
        }
        return scaled;
    }

    private void openEffectsVideo() {
        showLoading();
        try {
            ExoPlayer media = new ExoPlayer.Builder(getContext()).build();
            effectsPlayer = media;
            media.setVideoFrameMetadataListener(new androidx.media3.exoplayer.video.VideoFrameMetadataListener() {
                private long last;
                @Override public void onVideoFrameAboutToBeRendered(long pts,long release,
                        androidx.media3.common.Format format,android.media.MediaFormat mediaFormat) {
                    if(!RenderTrace.recording()){last=0;return;}
                    RenderTrace.metric("graph.media3.releaseInterval",last,-1);
                    last=RenderTrace.tick();
                }
            });
            media.addListener(new Player.Listener() {
                @Override
                public void onPlaybackStateChanged(int state) {
                    if (media != effectsPlayer) {
                        return;
                    }
                    if (state == Player.STATE_READY) {
                        boolean first = !prepared;
                        prepared = true;
                        duration = timeMillis(media.getDuration());
                        if (first && hasTimeline()) {
                            synchronizeVideo(timelinePositionMs(), true, Math.max(1, 1_000 / timelineFps));
                        }
                        updateProgress();
                    } else {
                        effectFrameTime = 0;
                        if (state == Player.STATE_ENDED && playRequested) {
                            media.seekTo(hasTimeline() ? clipPosition(timelinePositionMs()) : 0);
                        }
                    }
                }

                @Override
                public void onRenderedFirstFrame() {
                    if (media == effectsPlayer) {
                        main.removeCallbacks(effectsTimeout);
                        effectFrameSeen = true;
                        effectFrameTime = 0;
                        status.setVisibility(GONE);
                    }
                }

                @Override
                public void onPlayerError(PlaybackException error) {
                    RenderTrace.error("graph.media3",error);
                    if (media == effectsPlayer) {
                        Log.w(TAG, "Live effects unavailable", error);
                        beginFrameFallback();
                    }
                }
            });
            media.setTrackSelectionParameters(media.getTrackSelectionParameters().buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build());
            media.setVolume(0f);
            media.setRepeatMode(Player.REPEAT_MODE_OFF);
            media.setVideoEffects(gpuEffects());
            // ExoPlayer owns this TextureView so it can signal output-size changes automatically.
            media.setVideoTextureView(effectsTexture);
            media.setMediaItem(MediaItem.fromUri(source), hasTimeline() ? 0 : positionBeforeOpen);
            media.setPlayWhenReady(playRequested);
            main.postDelayed(effectsTimeout, EFFECT_START_TIMEOUT);
            media.prepare();
        } catch (RuntimeException error) {
            Log.w(TAG, "Could not initialize live effects", error);
            beginFrameFallback();
        }
    }

    private void updateVideoEffects() {
        try {
            effectsPlayer.setVideoEffects(gpuEffects());
            if (!playRequested) {
                effectsPlayer.seekTo(effectsPlayer.getCurrentPosition());
            }
        } catch (RuntimeException error) {
            Log.w(TAG, "Could not update live effects", error);
            beginFrameFallback();
        }
    }

    private List<Effect> gpuEffects() {
        boolean useAuto = renderWidth == 0 && (long) projectWidth * 9 == (long) projectHeight * 16;
        int[] dimensions = useAuto ? null : renderSize(renderWidth == 0 ? projectWidth : renderWidth);
        List<Effect> graphEffects = dimensions == null ? TopGlEffects.buildPreview(renderPlan, 0, 0)
                : TopGlEffects.buildPreview(renderPlan, dimensions[0], dimensions[1]);
        if (frameRate == 0) {
            return graphEffects;
        }
        int limit = frameRate;
        List<Effect> effects = new ArrayList<>(graphEffects.size() + 1);
        effects.add((GlEffect) (context, useHdr) -> new PreviewFrameGate(limit));
        effects.addAll(graphEffects);
        return effects;
    }

    private void onEffectsTimeout() {
        if (effectsPlayer != null) {
            Log.w(TAG, "Live preview first frame timed out (state=" + effectsPlayer.getPlaybackState()
                    + ", surface=" + effectsTexture.isAvailable() + ")");
            beginFrameFallback();
        }
    }

    private void beginFrameFallback() {
        if (released || !active || !hostStarted || rasterPlayback() || (EngineOptions.current.decoder == EngineOptions.SYSTEM && !gpuVideoRequested())) {
            return;
        }
        int videoDuration = duration;
        closePlayer(true);
        if (videoDuration > 0) {
            positionBeforeOpen %= videoDuration;
        }
        frameFallback = true;
        showVideoLayer();
        showLoading();
        openIfReady();
    }

    private void requestVideoFrame() {
        main.removeCallbacks(fallbackTick);
        if (released || !active || !hostStarted || !rasterPlayback() || imageTask != null || failed) {
            return;
        }
        sourceRefreshPending = false;
        Uri target = source;
        GraphDocument.RenderPlan plan = renderPlan;
        TopProgram program = plan.program;
        long captureGeneration = program != null && program.screenInput ? ScreenFrames.snapshot().generation : -1;
        Context app = getContext().getApplicationContext();
        int generation = requestGeneration;
        boolean projectTimed = hasTimeline();
        long positionNs = projectTimed ? timelinePositionNs() : 0;
        long requested = projectTimed ? positionNs / 1_000_000L : fallbackPosition();
        long projectFrame = projectTimed ? timelineFrameAt(positionNs) : -1;
        int projectRate = timelineFps;
        int quality = renderMode;
        int chosenWidth = renderWidth;
        int automaticWidth = quality == 1 ? 320 : program != null && !program.animated
                ? IMAGE_OUTPUT_WIDTH : quality == 2 ? 720 : 480;
        int[] output = renderSize(chosenWidth == 0 ? automaticWidth : chosenWidth);
        long startedNs = SystemClock.elapsedRealtimeNanos();
        boolean streaming = playRequested && EngineOptions.current.mode != EngineOptions.COMPATIBLE;
        long queuedAt=RenderTrace.tick();
        imageTask = imageWorker.submit(() -> {
            Bitmap frame = null;
            RenderTrace.Frame trace=RenderTrace.begin("graphOut",projectFrame,output[0],output[1],projectRate);
            if(trace!=null)trace.queued(queuedAt);
            int total = 0;
            Exception failure = null;
            boolean outOfMemory = false;
            try {
                if (program != null) {
                    if (programSession == null) {
                        if (EngineOptions.effective().mode!=EngineOptions.COMPATIBLE
                                && EngineOptions.effective().decoder!=EngineOptions.SOFTWARE) {
                            programMovies = new IndexedExportVideo(app,()->Thread.currentThread().isInterrupted());
                        }
                        programSession = TopProgram.Session.monitor(app,programMovies);
                    }
                    if (programMovies!=null) programMovies.streaming(streaming);
                    total = programSession.duration(program);
                    long time = !projectTimed && total > 0 ? requested % total : requested;
                    programSession.scriptCanvas(projectWidth,projectHeight);
                    frame = programSession.render(program, output[0], output[1], time, projectFrame, projectRate);
                } else {
                    if (frameReader == null) {
                        frameReader = new FrameReader(app, target);
                    }
                    total = frameReader.duration;
                    long sourceAt=RenderTrace.tick();
                    Bitmap raw = frameReader.read(requested, Math.max(output[0], output[1]), streaming);
                    RenderTrace.span("source",sourceAt);
                    if (raw != null) {
                        frame = TopEffects.renderVideoFrame(raw, plan, output[0], output[1], frameReader.blobTrackers,
                                requested * 1_000L);
                        if (frame != raw && frameReader.index == null) {
                            raw.recycle();
                        }
                    }
                }
            } catch (IOException | RuntimeException error) {
                failure = error;
                if (program == null) {
                    Log.w(TAG, "Could not render video frame", error);
                }
            } catch (OutOfMemoryError error) {
                outOfMemory = true;
            }
            RenderTrace.end(trace,frame==null?"error":"bitmap");
            if(failure!=null)RenderTrace.error("graph.preview",failure);
            Bitmap shown = frame;
            int movieDuration = total;
            Exception error = failure;
            boolean memoryError = outOfMemory;
            main.post(() -> acceptVideoFrame(generation, shown, movieDuration, error, memoryError, startedNs,
                    captureGeneration));
        });
    }

    private void acceptVideoFrame(int generation, Bitmap shown, int movieDuration, Exception error,
                                  boolean memoryError, long startedNs, long captureGeneration) {
        if (released || requestGeneration != generation) {
            return;
        }
        imageTask = null;
        if (memoryError) {
            showProgramMemoryError();
            return;
        }
        if (captureGeneration >= 0 && ScreenFrames.snapshot().generation != captureGeneration) {
            requestVideoFrame();
            return;
        }
        TopProgram program = hasProgram() ? renderPlan.program : null;
        if (shown == null && program != null) {
            showProgramError(error);
            return;
        }
        if (shown == null && imageBitmap == null) {
            fail(tr("Could not read the rendered frames", "Не удалось прочитать кадры с эффектами"));
            return;
        }
        if (shown != null) {
            duration = movieDuration;
            prepared = true;
            bitmapScreenGeneration = captureGeneration;
            if (!hasTimeline() && (program == null || program.animated) && playRequested && fallbackClock == 0) {
                fallbackClock = SystemClock.elapsedRealtime();
            }
            showBitmap(shown, true);
            refreshTransport();
        }
        if (!playRequested && sourceRefreshPending) {
            requestVideoFrame();
            return;
        }
        boolean externalInput = program != null && program.networkInput && TopHttpSources.hasActiveInputs();
        if (active && hostStarted && (externalInput || playRequested && (program == null || program.animated))) {
            long intervalNs = frameRate == 0 ? 0 : 1_000_000_000L / frameRate;
            if (externalInput && !playRequested) intervalNs = Math.max(intervalNs, 83_333_333L);
            long remaining = startedNs + intervalNs - SystemClock.elapsedRealtimeNanos();
            main.postDelayed(fallbackTick, Math.max(0, (remaining + 999_999) / 1_000_000));
        }
    }

    private void showProgramMemoryError() {
        failed = true;
        clearImage();
        rawImage = null;
        releaseFrameReader();
        if (hasProgram()) releaseProgramSession();
        showStatus(tr("Preview ran out of memory", "Не хватило памяти для предпросмотра"),
                tr("Lower the preview render width in Preview settings.",
                        "Уменьшите ширину рендера в настройках предпросмотра."), true);
        refreshTransport();
    }

    private void showProgramError(Exception error) {
        failed = true;
        closePlayer(true);
        if (error instanceof TopShader.ShaderException) {
            String message = error.getMessage() == null ? "" : error.getMessage().trim();
            String detail = message.length() > 220 ? message.substring(0, 220) + "…" : message;
            showStatus(tr("GLSL error", "Ошибка GLSL"), detail, true);
        } else {
            showStatus(tr("Could not render the node", "Не удалось отрисовать ноду"),
                    tr("Check the inputs and parameters", "Проверьте входы и параметры"), true);
        }
        refreshTransport();
    }

    private int fallbackPosition() {
        if (hasTimeline()) {
            return timeMillis(timelinePositionMs());
        }
        long elapsed = fallbackClock == 0 ? 0 : SystemClock.elapsedRealtime() - fallbackClock;
        long time = positionBeforeOpen + elapsed;
        return timeMillis(duration > 0 ? time % duration : time);
    }

    private static int timeMillis(long time) {
        return (int) Math.min(Integer.MAX_VALUE, Math.max(0, time));
    }

    private void releaseFrameReader() {
        imageWorker.execute(() -> {
            if (programMovies != null) programMovies.streaming(false);
            if (frameReader != null) {
                frameReader.close();
                frameReader = null;
            }
        });
    }

    private void releaseProgramSession() {
        imageWorker.execute(() -> {
            if (programMovies != null) {
                programMovies.close();
                programMovies = null;
            }
            if (programSession != null) {
                TopProgram.Session previous = programSession;
                programSession = null;
                previous.close();
            }
        });
    }

    private static final class FrameReader {
        private final Map<Integer, TopEffects.BlobTracker> blobTrackers = new HashMap<>();
        private final MovieSource reader;
        private final int duration;
        private final IndexedExportVideo index;
        private final String source;

        FrameReader(Context context, Uri uri) {
            reader = new MovieSource(context, uri, EngineOptions.current.decoder);
            duration = reader.duration;
            source = uri.toString();
            index = EngineOptions.current.mode != EngineOptions.COMPATIBLE && EngineOptions.current.decoder != EngineOptions.SOFTWARE
                    ? new IndexedExportVideo(context, () -> Thread.currentThread().isInterrupted()) : null;
        }
        Bitmap read(long millis, int edge, boolean streaming) {
            if (index!=null) {
                index.streaming(streaming);
                index.beginPicture();
                long ms = duration > 0 ? Math.floorMod(millis, (long)duration) : Math.max(0,millis);
                Bitmap frame = index.frame(source,ms,edge,edge);
                if (frame!=null) return frame;
            }
            return reader.read(millis,edge,edge);
        }
        void close() {
            if (index!=null) index.close();
            reader.close();
        }
    }

    private void openVideo() {
        showLoading();
        MediaPlayer media = new MediaPlayer();
        player = media;
        media.setOnPreparedListener(this::onPrepared);
        media.setOnVideoSizeChangedListener((current, width, height) -> {
            if (current == player && width > 0 && height > 0) {
                videoWidth = width;
                videoHeight = height;
                applyTransform();
            }
        });
        media.setOnInfoListener((current, what, extra) -> {
            if (current == player && what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                nativeFrameSeen = true;
            }
            return false;
        });
        media.setOnSeekCompleteListener(current -> {
            if (current == player) {
                seeking = false;
                startIfReady();
                refreshTransport();
            }
        });
        media.setOnErrorListener((current, what, extra) -> {
            if (current == player) {
                if (EngineOptions.current.decoder == EngineOptions.AUTO) beginFrameFallback();
                else fail(tr("Check the file format and codec", "Проверьте формат и кодек файла"));
            }
            return true;
        });
        try {
            media.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build());
            media.setDataSource(getContext(), source);
            media.setSurface(surface);
            media.prepareAsync();
        } catch (SecurityException error) {
            fail(tr("Select the video file again", "Выберите видеофайл заново"));
        } catch (IOException | RuntimeException error) {
            if (EngineOptions.current.decoder == EngineOptions.AUTO) beginFrameFallback();
                else fail(tr("Check the file format and codec", "Проверьте формат и кодек файла"));
        }
    }

    private void onPrepared(MediaPlayer media) {
        if (media != player) {
            return;
        }
        if (media.getVideoWidth() > 0 && media.getVideoHeight() > 0) {
            videoWidth = media.getVideoWidth();
            videoHeight = media.getVideoHeight();
        } else if (!hasVideoTrack(media)) {
            fail(tr("The file contains no video track", "В файле нет видеодорожки"));
            return;
        }

        prepared = true;
        duration = Math.max(0, media.getDuration());
        media.setVolume(0f, 0f);
        media.setLooping(true);
        applyTransform();
        status.setVisibility(GONE);
        int target = hasTimeline() ? clipPosition(timelinePositionMs()) : positionBeforeOpen;
        if (target > 0 || !playRequested) {
            seekNativeVideo(target);
        } else {
            startIfReady();
        }
        updateProgress();
    }

    private int clipPosition(long projectTimeMs) {
        return duration > 0 ? (int) (projectTimeMs % duration) : timeMillis(projectTimeMs);
    }

    private void synchronizeVideo(long projectTimeMs, boolean immediate, int toleranceMs) {
        if (!prepared || duration <= 0 || effectsPlayer == null && player == null || !immediate && seeking) {
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (!immediate && now - lastVideoSyncMs < VIDEO_SYNC_INTERVAL_MS) {
            return;
        }
        int target = clipPosition(projectTimeMs);
        int current = effectsPlayer != null ? timeMillis(effectsPlayer.getCurrentPosition())
                : seeking ? positionBeforeOpen : player.getCurrentPosition();
        int difference = Math.abs(clipPosition(current) - target);
        int drift = Math.min(difference, duration - difference);
        if (drift > toleranceMs) {
            lastVideoSyncMs = now;
            if (effectsPlayer != null) {
                effectsPlayer.seekTo(target);
            } else {
                seekNativeVideo(target);
            }
        }
    }

    private void seekNativeVideo(int target) {
        positionBeforeOpen = target;
        seeking = true;
        if (Build.VERSION.SDK_INT >= 26) {
            player.seekTo(target, MediaPlayer.SEEK_CLOSEST);
        } else {
            player.seekTo(target);
        }
    }

    private boolean hasVideoTrack(MediaPlayer media) {
        for (MediaPlayer.TrackInfo track : media.getTrackInfo()) {
            if (track.getTrackType() == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_VIDEO) {
                return true;
            }
        }
        return videoWidth > 0 && videoHeight > 0;
    }

    private void togglePlayback() {
        setTimelinePlaying(!playRequested);
    }

    public void setTimelinePlaying(boolean playing) {
        traceLastTexture=0;
        RenderTrace.event(playing?"graph.play":"graph.pause");
        if (released || playRequested == playing) {
            return;
        }
        freezeTimeline();
        playRequested = playing;
        resumeTimeline();
        if (effectsPlayer != null) {
            effectFrameTime = 0;
            if (playRequested && effectsPlayer.getPlaybackState() == Player.STATE_ENDED) {
                effectsPlayer.seekTo(hasTimeline() ? clipPosition(timelinePositionMs()) : 0);
            }
            effectsPlayer.setPlayWhenReady(playRequested);
        } else if (rasterPlayback()) {
            if (!playRequested) {
                imageWorker.execute(() -> {
                    if (programMovies != null) programMovies.streaming(false);
                    if (frameReader != null && frameReader.index != null) {
                        frameReader.index.streaming(false);
                    }
                });
            }
            if (hasTimeline()) {
                cancelImageLoad();
                requestVideoFrame();
            } else if (playRequested) {
                fallbackClock = SystemClock.elapsedRealtime();
                requestVideoFrame();
            } else {
                positionBeforeOpen = fallbackPosition();
                fallbackClock = 0;
                main.removeCallbacks(fallbackTick);
            }
        } else if (!playRequested && playbackStarted) {
            player.pause();
            playbackStarted = false;
        }
        if (hasTimeline() && !rasterPlayback()) {
            alignProjectPosition(!playing);
        }
        startIfReady();
        updateProgress();
    }

    private void startIfReady() {
        if (player != null && prepared && hostStarted && active && playRequested && !seeking && !playbackStarted) {
            player.start();
            playbackStarted = true;
        }
    }

    private void closePlayer(boolean keepPosition) {
        removeCallbacks(progressTick);
        main.removeCallbacks(effectsTimeout);
        main.removeCallbacks(fallbackTick);
        effectFrameSeen = false;
        effectFrameTime = 0;
        nativeFrameSeen = false;
        lastVideoSyncMs = 0;
        if (effectsPlayer != null) {
            if (keepPosition) {
                positionBeforeOpen = timeMillis(effectsPlayer.getCurrentPosition());
            }
            ExoPlayer previous = effectsPlayer;
            effectsPlayer = null;
            previous.release();
        }
        if (rasterPlayback() && keepPosition) {
            positionBeforeOpen = fallbackPosition();
        }
        fallbackClock = 0;
        if (player != null) {
            if (keepPosition && prepared && !seeking) {
                positionBeforeOpen = Math.max(0, player.getCurrentPosition());
            }
            MediaPlayer previous = player;
            player = null;
            previous.release();
        }
        prepared = false;
        playbackStarted = false;
        duration = 0;
        seeking = false;
    }

    private void fail(String detail) {
        failed = true;
        closePlayer(false);
        releaseFrameReader();
        positionBeforeOpen = 0;
        showStatus(tr("Could not open the file", "Не удалось открыть файл"), detail, true);
        refreshTransport();
    }

    private void showLoading() {
        String title = hasProgram() ? tr("Preparing the frame…", "Готовим кадр…")
                : tr("Opening the file…", "Открываем файл…");
        showStatus(title, "", false);
    }

    private void showStatus(String title, String detail, boolean retry) {
        statusTitle.setText(title);
        statusDetail.setText(detail);
        statusDetail.setVisibility(detail.isEmpty() ? GONE : VISIBLE);
        status.setOnClickListener(retry ? view -> retryIfFailed() : null);
        status.setClickable(retry);
        status.setVisibility(VISIBLE);
    }

    private void updateProgress() {
        removeCallbacks(progressTick);
        if (isLivePlaybackStalled()) {
            beginFrameFallback();
            return;
        }
        if (hasTimeline() && active && playRequested && !rasterPlayback()) {
            synchronizeVideo(timelinePositionMs(), false, VIDEO_SYNC_TOLERANCE_MS);
        }
        refreshTransport();
        if (hostStarted && (active && prepared && !rasterPlayback()
                || routedAudio.isReady() && !timedVisualPlayback()
                || hasTimeline() && playRequested && (active || audioRouteUri != null))) {
            postDelayed(progressTick, 300);
        }
    }

    private boolean isLivePlaybackStalled() {
        if (effectsPlayer == null || !effectFrameSeen || !playRequested
                || effectsPlayer.getPlaybackState() != Player.STATE_READY) {
            effectFrameTime = 0;
            return false;
        }

        long position = effectsPlayer.getCurrentPosition();
        if (duration > 0 && position > duration + 750L) {
            Log.w(TAG, "Live preview exceeded the clip duration");
            return true;
        }

        SurfaceTexture output = effectsTexture.getSurfaceTexture();
        if (output == null) {
            effectFrameTime = 0;
            return false;
        }
        long timestamp = output.getTimestamp();
        long now = SystemClock.elapsedRealtime();
        if (effectFrameTime == 0 || timestamp != effectTextureTimestamp || position < effectFramePosition) {
            effectTextureTimestamp = timestamp;
            effectFrameTime = now;
            effectFramePosition = position;
        } else if (now - effectFrameTime >= EFFECT_STALL_TIMEOUT && position - effectFramePosition >= 1_000) {
            Log.w(TAG, "Live preview stopped delivering frames");
            return true;
        }
        return false;
    }

    private void refreshTransport() {
        syncAudio();
        boolean routedOnly = !timedVisualPlayback() && routedAudio.isReady();
        boolean canPlay = prepared || routedOnly || hasTimeline();
        playButton.setEnabled(canPlay);
        playButton.setPaused(!canPlay || !playRequested);
        String prefix = sampledVideo() || hasProgram() && renderPlan.program.firstVideo != null
                ? tr("Frame by frame · ", "По кадрам · ") : "";
        if (hasTimeline()) {
            timestamp.setText(prefix + formatTime(timelinePositionMs()) + " / "
                    + formatTime(timelineLengthNs / 1_000_000L));
        } else if (duration > 0 && prepared) {
            timestamp.setText(prefix + formatTime(currentPosition()) + " / " + formatTime(duration));
        } else if (prepared && hasProgram() && renderPlan.program.animated) {
            timestamp.setText(prefix + formatTime(fallbackPosition()));
        } else if (routedOnly && routedAudio.duration() > 0) {
            timestamp.setText(formatTime(routedAudio.position()) + " / " + formatTime(routedAudio.duration()));
        } else {
            timestamp.setText(prefix + "–:––");
        }
    }

    private boolean timedVisualPlayback() {
        return active && (sourceType == GraphDocument.Type.VIDEO || hasProgram() && renderPlan.program.animated);
    }

    private void syncAudio() {
        boolean foreground = hostStarted && !released;
        boolean linked = timedVisualPlayback();
        boolean playing = playRequested && (hasTimeline() || !linked || prepared);
        long position = hasTimeline() ? timelinePositionMs() : linked ? currentPosition() : -1;
        routedAudio.update(audioRouteUri, audioRouteGain, audioRouteSpeed, foreground, playing, position);
    }

    private void audioStateChanged() {
        if (!released && hostStarted) {
            updateProgress();
        }
    }

    public int currentPosition() {
        if (hasTimeline()) {
            return timeMillis(timelinePositionMs());
        }
        if (effectsPlayer != null) {
            return timeMillis(effectsPlayer.getCurrentPosition());
        }
        if (rasterPlayback()) {
            return fallbackPosition();
        }
        if (player != null && prepared && !seeking) {
            return player.getCurrentPosition();
        }
        return !timedVisualPlayback() && routedAudio.isReady() ? routedAudio.position() : positionBeforeOpen;
    }

    public Uri playingAudioUri() {
        return !released && playRequested && audioRouteGain > 0f ? audioRouteUri : null;
    }

    public int playingAudioPosition() {
        return !routedAudio.isReady() && (hasTimeline() || timedVisualPlayback())
                ? timeMillis((long) ((hasTimeline() ? timelinePositionMs() : currentPosition()) * (double) audioRouteSpeed))
                : routedAudio.position();
    }

    public float playingAudioGain() {
        return audioRouteGain;
    }

    /** Copies the scene at the requested dimensions. The caller owns the returned bitmap. */
    public Bitmap captureFrame(int width, int height) {
        if (released || !hostStarted || width <= 0 || height <= 0 || status.getVisibility() == VISIBLE) {
            return null;
        }
        if (bitmapScreenGeneration >= 0 && bitmapScreenGeneration != ScreenFrames.snapshot().generation) {
            return null;
        }
        int stageWidth = viewport.getWidth();
        int stageHeight = viewport.getHeight();
        if (stageWidth <= 0 || stageHeight <= 0) {
            return null;
        }
        float scale = VideoExporter.GraphFrame.stageFit(width, height, stageWidth, stageHeight);
        float left = (width - stageWidth * scale) / 2f;
        float top = (height - stageHeight * scale) / 2f;
        Bitmap sourceFrame = imageBitmap != null && !bakedImage && rawImage != null ? rawImage : imageBitmap;
        boolean copy = false;
        boolean bakedStage = bakedImage;
        Matrix matrix = new Matrix();
        if (sourceFrame != null) {
            if (bakedStage) {
                matrix.setRectToRect(new RectF(0, 0, sourceFrame.getWidth(), sourceFrame.getHeight()),
                        new RectF(0, 0, stageWidth, stageHeight), Matrix.ScaleToFit.CENTER);
            } else {
                fitSourceForCapture(matrix, sourceFrame, sourceFrame.getWidth(), sourceFrame.getHeight(), width, height);
            }
        } else {
            TextureView surfaceView = effectsPlayer != null && effectFrameSeen ? effectsTexture
                    : player != null && nativeFrameSeen ? texture : null;
            if (surfaceView == null || !surfaceView.isAvailable()) {
                return null;
            }
            Matrix surfaceTransform = surfaceView.getTransform(new Matrix());
            float readScale = Math.min(scale, Math.max(width, height) / (float) Math.max(stageWidth, stageHeight));
            sourceFrame = copySurface(surfaceView, surfaceTransform, Math.max(1, Math.round(stageWidth * readScale)),
                    Math.max(1, Math.round(stageHeight * readScale)));
            if (sourceFrame == null) {
                return null;
            }
            copy = true;
            bakedStage = surfaceView == effectsTexture || videoWidth <= 0 || videoHeight <= 0;
            if (bakedStage) {
                matrix.setScale(stageWidth / (float) sourceFrame.getWidth(), stageHeight / (float) sourceFrame.getHeight());
                matrix.postConcat(surfaceTransform);
            } else {
                fitSourceForCapture(matrix, sourceFrame, videoWidth, videoHeight, width, height);
            }
        }
        try {
            Bitmap snapshot = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(snapshot);
            canvas.drawColor(STAGE);
            if (bakedStage) {
                canvas.clipRect(left, top, left + stageWidth * scale, top + stageHeight * scale);
                matrix.postScale(scale, scale);
                matrix.postTranslate(left, top);
            }
            canvas.drawBitmap(sourceFrame, matrix, new Paint(Paint.FILTER_BITMAP_FLAG));
            return snapshot;
        } finally {
            if (copy) {
                sourceFrame.recycle();
            }
        }
    }

    private void fitSourceForCapture(Matrix matrix, Bitmap bitmap, int sourceWidth, int sourceHeight,
                                     int width, int height) {
        boolean projectAspect = (long) width * projectHeight == (long) height * projectWidth;
        float fit = projectAspect ? Math.min(width / (float) sourceWidth, height / (float) sourceHeight)
                : VideoExporter.GraphFrame.stageFit(width, height, sourceWidth, sourceHeight);
        float fittedWidth = sourceWidth * fit;
        float fittedHeight = sourceHeight * fit;
        matrix.setScale(fittedWidth / bitmap.getWidth(), fittedHeight / bitmap.getHeight());
        matrix.postTranslate((width - fittedWidth) / 2f, (height - fittedHeight) / 2f);
        appendTransform(matrix, width, height);
    }

    private Bitmap copySurface(TextureView view, Matrix surfaceTransform, int width, int height) {
        boolean transformed = !surfaceTransform.isIdentity();
        if (transformed) {
            view.setTransform(new Matrix());
        }
        try {
            return view.getBitmap(width, height);
        } catch (IllegalStateException error) {
            return null;
        } finally {
            if (transformed) {
                view.setTransform(surfaceTransform);
            }
        }
    }

    private String formatTime(long millis) {
        long seconds = Math.max(0, millis) / 1000;
        long hours = seconds / 3600;
        if (hours > 0) {
            return String.format(AppLanguage.locale(), "%d:%02d:%02d", hours, seconds / 60 % 60, seconds % 60);
        }
        return String.format(AppLanguage.locale(), "%d:%02d", seconds / 60, seconds % 60);
    }

    private void applyTransform() {
        if (imageBitmap != null
                && image.getWidth() > 0 && image.getHeight() > 0) {
            int width = image.getWidth();
            int height = image.getHeight();
            Matrix matrix = new Matrix();
            matrix.setRectToRect(new RectF(0, 0, imageBitmap.getWidth(), imageBitmap.getHeight()),
                    new RectF(0, 0, width, height), Matrix.ScaleToFit.CENTER);
            if (!bakedImage) {
                appendTransform(matrix, width, height);
            }
            image.setImageMatrix(matrix);
        } else if (sourceType == GraphDocument.Type.VIDEO && !gpuVideoRequested()
                && texture.getWidth() > 0 && texture.getHeight() > 0) {
            int width = texture.getWidth();
            int height = texture.getHeight();
            Matrix matrix = new Matrix();
            if (videoWidth > 0 && videoHeight > 0) {
                float fit = Math.min((float) width / videoWidth, (float) height / videoHeight);
                float displayedWidth = videoWidth * fit;
                float displayedHeight = videoHeight * fit;
                matrix.setScale(displayedWidth / width, displayedHeight / height);
                matrix.postTranslate((width - displayedWidth) / 2f, (height - displayedHeight) / 2f);
            }
            appendTransform(matrix, width, height);
            texture.setTransform(matrix);
        }
    }

    private void appendTransform(Matrix matrix, int width, int height) {
        if (renderPlan != null) {
            matrix.postConcat(renderPlan.matrix(width, height));
        }
    }

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture available, int width, int height) {
        if (!released) {
            surface = new Surface(available);
            applyTransform();
            openIfReady();
        }
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture resized, int width, int height) {
        applyTransform();
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture destroyed) {
        if (player != null) {
            closePlayer(true);
            refreshTransport();
        }
        releaseSurface();
        return true;
    }

    private long traceLastTexture;
    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture updated) {
        if (player != null && prepared && updated.getTimestamp() != 0) {
            if(RenderTrace.recording() && playRequested){
                RenderTrace.metric("graph.player.textureInterval",traceLastTexture,-1);
                traceLastTexture=RenderTrace.tick();
            } else traceLastTexture=0;
            nativeFrameSeen = true;
        }
    }

    private void releaseSurface() {
        if (surface != null) {
            surface.release();
            surface = null;
        }
    }

    private int dp(float size) {
        return Math.round(size * getResources().getDisplayMetrics().density);
    }

    private TextView label(float size) {
        TextView view = new TextView(getContext());
        view.setTextSize(size);
        view.setGravity(Gravity.CENTER);
        return view;
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    private final class AspectStage extends FrameLayout {
        private final FrameLayout viewport;

        AspectStage(Context context) {
            super(context);
            viewport = new FrameLayout(context);
            viewport.setBackground(rounded(STAGE, VIEWPORT_RADIUS));
            viewport.setClipToOutline(true);
            addView(viewport, new FrameLayout.LayoutParams(
                    LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER));
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            super.onMeasure(widthSpec, heightSpec);
            int width = getMeasuredWidth();
            int height = (int) Math.min(getMeasuredHeight(), Math.round(width * (double) projectHeight / projectWidth));
            width = (int) Math.min(width, Math.round(height * (double) projectWidth / projectHeight));
            viewport.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
        }
    }

    private final class PlayButton extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path triangle = new Path();
        private boolean paused;
        int accent;
        int muted;

        PlayButton(Context context) {
            super(context);
            setFocusable(true);
            setContentDescription(tr("Pause", "Пауза"));
        }

        void setPaused(boolean paused) {
            if (this.paused == paused) {
                return;
            }
            this.paused = paused;
            setContentDescription(paused ? tr("Play", "Воспроизвести") : tr("Pause", "Пауза"));
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float x = getWidth() / 2f;
            float y = getHeight() / 2f;
            paint.setColor(isEnabled() ? accent : muted);
            if (paused) {
                triangle.reset();
                triangle.moveTo(x - dp(4), y - dp(6));
                triangle.lineTo(x + dp(6), y);
                triangle.lineTo(x - dp(4), y + dp(6));
                triangle.close();
                canvas.drawPath(triangle, paint);
            } else {
                canvas.drawRoundRect(x - dp(4), y - dp(6), x - dp(1), y + dp(6), dp(1), dp(1), paint);
                canvas.drawRoundRect(x + dp(1), y - dp(6), x + dp(4), y + dp(6), dp(1), dp(1), paint);
            }
        }
    }
}
