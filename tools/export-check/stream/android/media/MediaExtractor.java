package android.media;

import android.content.Context;
import android.net.Uri;

import java.nio.ByteBuffer;
import java.util.Map;

public final class MediaExtractor {
    int pos;
    public static long[] times;
    public static int advances;

    public void setDataSource(Context c, Uri u, Map<String, String> headers) {}

    public int getTrackCount() {
        return 1;
    }

    public MediaFormat getTrackFormat(int index) {
        return new MediaFormat();
    }

    public void selectTrack(int index) {}

    public long getSampleTime() {
        if (times!=null) return pos<times.length ? times[pos] : -1;
        return pos * 1000000L / MediaMetadataRetriever.fps;
    }

    public int getSampleFlags() {
        return pos % 15 == 0 ? 1 : 0;
    }

    public void seekTo(long pts, int mode) {
        if(times!=null){
            pos=0;
            while(pos+15<times.length && times[pos+15]<=pts)pos+=15;
            return;
        }
        pos = (int) ((pts * MediaMetadataRetriever.fps + 999999L) / 1000000L) / 15 * 15;
    }

    public int readSampleData(ByteBuffer b, int offset) {
        return pos < MediaMetadataRetriever.frames ? 4 : -1;
    }

    public boolean advance() {
        advances++;
        return ++pos < MediaMetadataRetriever.frames;
    }

    public void release() {}
}
