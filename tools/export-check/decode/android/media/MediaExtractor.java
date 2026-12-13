package android.media;
import android.content.Context;
import android.net.Uri;
import java.util.Map;
public class MediaExtractor {
    int pos=0;
    public void setDataSource(Context c,Uri uri,Map<String,String> headers) {}
    public int getTrackCount(){return 1;}
    public MediaFormat getTrackFormat(int i){return new MediaFormat();}
    public void selectTrack(int i){}
    public long getSampleTime(){return 1000000L*pos/MediaMetadataRetriever.fps + MediaMetadataRetriever.shift;}
    public int getSampleFlags(){return pos==0 ? 1:0;}
    public boolean advance(){return ++pos<MediaMetadataRetriever.frames;}
    public void release(){}
}
