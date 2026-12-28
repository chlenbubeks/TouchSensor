package android.media;

import java.util.Map;
import java.util.HashMap;

public class MediaFormat {
    public static final Map<String, Integer> fields = new HashMap<>();
    public static String codec = "video/avc";
    public static long duration = 1000000;
    public String getString(String key){return codec;}
    public boolean containsKey(String key){return fields.containsKey(key) || key.equals("durationUs");}
    public void setInteger(String key,int value){fields.put(key,value);}
    public int getInteger(String key){return fields.get(key);}
    public long getLong(String key){return duration;}
}
