package com.nodeframe.mobile;

import android.content.Context;
import android.net.Uri;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;

import java.util.Objects;

/** Foreground audio-only playback. All calls are made on the preview's main thread. */
@OptIn(markerClass = UnstableApi.class)
final class AudioOutput {
    private static final String TAG = "TouchSensorAudio";
    private static final long SYNC_TOLERANCE_MS = 350;
    private static final long RESYNC_INTERVAL_MS = 700;

    private final Context context;
    private final Runnable changed;
    private Uri source;
    private ExoPlayer player;
    private boolean failed;
    private int savedPosition;
    private long pendingSeek = -1;
    private float speed = 1f;
    private long lastResync;

    AudioOutput(Context context, Runnable changed) {
        this.context = context.getApplicationContext();
        this.changed = changed;
    }

    void update(Uri selected, float volume, float playbackSpeed, boolean enabled, boolean play, long timelinePosition) {
        if (!Objects.equals(source, selected)) {
            close();
            source = selected;
            savedPosition = 0;
            failed = false;
        }
        boolean changedSpeed = speed != playbackSpeed;
        speed = playbackSpeed;
        if (!enabled || source == null) {
            close();
            failed = false;
            return;
        }
        if (player == null) {
            if (!failed) {
                open(volume, play, timelinePosition);
            }
            return;
        }
        if (player.getVolume() != volume) {
            player.setVolume(volume);
        }
        if (changedSpeed) {
            player.setPlaybackSpeed(speed);
            if (timelinePosition >= 0) {
                pendingSeek = timelinePosition;
            }
        }
        if (pendingSeek >= 0 && isReady()) {
            long target = play && timelinePosition >= 0 ? timelinePosition : pendingSeek;
            pendingSeek = -1;
            synchronize(target, true, 0);
        } else if (timelinePosition >= 0 && play) {
            synchronize(timelinePosition, false, SYNC_TOLERANCE_MS);
        }
        player.setPlayWhenReady(play);
    }

    void seekToTimeline(long position, boolean exact) {
        if (isReady()) {
            pendingSeek = -1;
            synchronize(position, true, exact ? 0 : 25);
        } else {
            pendingSeek = position;
        }
    }

    boolean isReady() {
        return player != null && player.getPlaybackState() == Player.STATE_READY;
    }

    int position() {
        return player == null ? savedPosition : millis(player.getCurrentPosition());
    }

    int duration() {
        return player == null ? 0 : millis(player.getDuration());
    }

    void close() {
        if (player != null) {
            savedPosition = position();
            ExoPlayer previous = player;
            player = null;
            previous.release();
        }
        lastResync = 0;
        pendingSeek = -1;
    }

    private void open(float volume, boolean play, long timelinePosition) {
        try {
            ExoPlayer audio = new ExoPlayer.Builder(context).build();
            player = audio;
            audio.setTrackSelectionParameters(audio.getTrackSelectionParameters().buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .build());
            audio.setVolume(volume);
            audio.setPlaybackSpeed(speed);
            audio.setRepeatMode(Player.REPEAT_MODE_ONE);
            audio.addListener(new Player.Listener() {
                @Override
                public void onPlaybackStateChanged(int state) {
                    if (audio == player && state == Player.STATE_READY) {
                        changed.run();
                    }
                }

                @Override
                public void onPlayerError(PlaybackException error) {
                    if (audio == player) {
                        fail(error.errorCode);
                        changed.run();
                    }
                }
            });
            // Duration is unknown until preparation. Linked playback seeks after the first READY event.
            pendingSeek = timelinePosition;
            audio.setMediaItem(MediaItem.fromUri(source), timelinePosition < 0 ? savedPosition : 0);
            audio.setPlayWhenReady(play && timelinePosition < 0);
            audio.prepare();
        } catch (RuntimeException error) {
            fail(0);
        }
    }

    private void synchronize(long timelinePosition, boolean immediate, long tolerance) {
        int length = duration();
        if (!isReady() || length <= 0) {
            return;
        }
        long now = SystemClock.elapsedRealtime();
        long expected = (long) (timelinePosition * (double) speed) % length;
        long offset = Math.abs(expected - position()) % length;
        long drift = Math.min(offset, length - offset);
        if (drift > tolerance && (immediate || now - lastResync >= RESYNC_INTERVAL_MS)) {
            lastResync = now;
            player.seekTo(expected);
        }
    }

    private void fail(int errorCode) {
        failed = true;
        close();
        Log.w(TAG, "Audio playback failed (code=" + errorCode + ")");
    }

    private static int millis(long value) {
        return (int) Math.min(Integer.MAX_VALUE, Math.max(0, value));
    }
}
