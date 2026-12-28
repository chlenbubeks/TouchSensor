package com.nodeframe.mobile;

import android.media.AudioTimestamp;
import android.media.AudioTrack;
import android.os.SystemClock;

/** Anchor fingers to played samples, not to time spent constructing the decoder or queued audio. */
final class BeatClock {
    private volatile AudioTrack player;
    private final AudioTimestamp stamp = new AudioTimestamp();

    void attach(AudioTrack track) {
        player = track;
    }

    int read(int first, int fps, long eventTime, int fallback) {
        AudioTrack track = player;
        if (track == null) return fallback;
        try {
            long head = Integer.toUnsignedLong(track.getPlaybackHeadPosition());
            long age = 0;
            if (track.getTimestamp(stamp)) {
                long since = System.nanoTime() - stamp.nanoTime;
                if (since >= -200_000_000L && since < 150_000_000L && stamp.framePosition >= 0) {
                    head = stamp.framePosition;
                    age = since;
                }
            }
            return BeatTake.position(first, fps, head, age, SystemClock.uptimeMillis() - eventTime);
        } catch (IllegalStateException released) {
            return fallback;
        }
    }
}
