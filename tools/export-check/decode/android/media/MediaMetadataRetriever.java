package android.media;
import android.content.Context;
import android.net.Uri;
import android.graphics.Bitmap;
import java.util.*;
public class MediaMetadataRetriever {
    public static volatile java.util.function.BiConsumer<Integer,Integer> beforeRead;
    public static boolean failIndex;
    public static int w=1920,h=1080,frames=30,fps=30,shift=0;
    public static int batch,returned,scaled,opens;
    public static String mime="video/mp4";
    public void setDataSource(Context c,Uri uri) { opens++; }
    public String extractMetadata(int key){
        return switch(key) {
            case 9 -> ""+(1000L*frames/fps);
            case 12 -> mime;
            case 18 -> ""+w;
            case 19 -> ""+h;
            case 24 -> "0";
            case 25 -> ""+fps;
            case 32 -> ""+frames;
            default -> null;
        };
    }
    Bitmap frame(int x,int y,int i){
        Bitmap b=Bitmap.createBitmap(x,y,Bitmap.Config.ARGB_8888);
        b.eraseColor(0xff000000|((i%255)*0x10101));
        return b;
    }
    public List<Bitmap> getFramesAtIndex(int first,int count){
        var hook=beforeRead;
        if(hook!=null) hook.accept(first,count);
        batch++;
        if (failIndex)throw new IllegalArgumentException("simulated failure");
        returned+=count;
        List<Bitmap> result=new ArrayList<>();
        for(int i=first;i<first+count;i++) result.add(frame(w,h,i));
        return result;
    }
    public Bitmap getScaledFrameAtTime(long us,int option,int x,int y){
        scaled++;
        int i=Math.max(0,Math.min(frames-1,Math.round((us-shift)*fps/1000000f)));
        return frame(x,x*h/w,i);
    }
    public void release(){}
}
