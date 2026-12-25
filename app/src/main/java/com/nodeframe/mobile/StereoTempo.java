package com.nodeframe.mobile;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.SonicAudioProcessor;
import androidx.media3.common.util.UnstableApi;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Preserve stereo phase when estimating pitch at a new playback speed. */
@androidx.annotation.OptIn(markerClass = UnstableApi.class)
final class StereoTempo implements AudioProcessor {
    private final SonicAudioProcessor sonic = new SonicAudioProcessor();
    private boolean stereo, pendingStereo;
    private ByteBuffer scratch = EMPTY_BUFFER;
    private ByteBuffer stereoOut = EMPTY_BUFFER;

    void setSpeed(float speed) {
        sonic.setSpeed(speed);
    }

    @Override
    public AudioFormat configure(AudioFormat format) throws UnhandledAudioFormatException {
        pendingStereo = format.channelCount == 2 && format.encoding == C.ENCODING_PCM_16BIT;
        if (!pendingStereo) return sonic.configure(format);
        sonic.configure(new AudioFormat(format.sampleRate, 3, format.encoding));
        return format;
    }

    @Override
    public long getDurationAfterProcessorApplied(long us) {
        return sonic.getDurationAfterProcessorApplied(us);
    }

    @Override
    public boolean isActive() {
        return sonic.isActive();
    }

    @Override
    public void flush() {
        sonic.flush();
        stereo = pendingStereo;
    }

    @Override
    public void reset() {
        sonic.reset();
        stereo = pendingStereo = false;
        scratch = stereoOut = EMPTY_BUFFER;
    }

    @Override
    public boolean isEnded() {
        return sonic.isEnded();
    }

    @Override
    public void queueEndOfStream() {
        sonic.queueEndOfStream();
    }

    private static ByteBuffer capacity(ByteBuffer old, int n) {
        if (old.capacity() < n) return ByteBuffer.allocateDirect(n).order(ByteOrder.nativeOrder());
        old.clear();
        return old;
    }

    @Override
    public void queueInput(ByteBuffer input) {
        if (!stereo) {
            sonic.queueInput(input);
            return;
        }
        // Sonic estimates the period from the mean of all channels. When L+R cancels
        // the waveform, temporarily supply a third guide channel that cancels R only.
        // The original pair still shares exactly one set of overlap/skip decisions.
        int frames = input.remaining() / 4;
        if (frames == 0) return;
        scratch = capacity(scratch, frames * 6);
        input.order(ByteOrder.nativeOrder());
        while (frames > 0) {
            int end = input.position() + Math.min(512, frames) * 4;
            long energy = 0, mid = 0;
            for (int i = input.position(); i < end; i += 4) {
                long l = input.getShort(i), r = input.getShort(i + 2);
                energy += l * l + r * r;
                mid += (l + r) * (l + r);
            }
            boolean side = mid * 8 < energy;
            while (input.position() < end) {
                short l = input.getShort(), r = input.getShort();
                scratch.putShort(l).putShort(r).putShort((short) (side ? Math.min(32767, -r) : 0));
                frames--;
            }
        }
        scratch.flip();
        sonic.queueInput(scratch);
    }

    @Override
    public ByteBuffer getOutput() {
        ByteBuffer result = sonic.getOutput();
        if (!stereo || !result.hasRemaining()) return result;
        stereoOut = capacity(stereoOut, result.remaining() / 6 * 4);
        while (result.remaining() >= 6) {
            stereoOut.putShort(result.getShort()).putShort(result.getShort());
            result.getShort();
        }
        stereoOut.flip();
        return stereoOut;
    }
}
