package com.nodeframe.mobile;

import androidx.annotation.OptIn;
import androidx.media3.common.GlObjectsProvider;
import androidx.media3.common.GlTextureInfo;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.PassthroughShaderProgram;

/** Limits presentation using source timestamps while forwarding kept textures without a copy. */
@OptIn(markerClass = UnstableApi.class)
final class PreviewFrameGate extends PassthroughShaderProgram {
    private static final long MICROS_PER_SECOND = 1_000_000;

    private final int frameRate;
    private long originUs;
    private long previousUs;
    private long outputSlot = -1;

    PreviewFrameGate(int frameRate) {
        this.frameRate = frameRate;
    }

    @Override
    public void queueInputFrame(GlObjectsProvider objects, GlTextureInfo texture, long presentationUs) {
        if (outputSlot < 0 || presentationUs < previousUs) {
            originUs = presentationUs;
            outputSlot = -1;
        }
        previousUs = presentationUs;
        long elapsedUs = presentationUs - originUs;
        long seconds = elapsedUs / MICROS_PER_SECOND;
        // Demuxed timestamps often round a frame boundary down by a microsecond.
        long fractionalUs = elapsedUs % MICROS_PER_SECOND + 1;
        long slot = seconds * frameRate + fractionalUs * frameRate / MICROS_PER_SECOND;
        if (slot > outputSlot) {
            outputSlot = slot;
            super.queueInputFrame(objects, texture, presentationUs);
        } else {
            getInputListener().onInputFrameProcessed(texture);
            getInputListener().onReadyToAcceptInputFrame();
        }
    }

    @Override
    public void flush() {
        outputSlot = -1;
        super.flush();
    }

    @Override
    public void signalEndOfCurrentInputStream() {
        outputSlot = -1;
        super.signalEndOfCurrentInputStream();
    }
}
