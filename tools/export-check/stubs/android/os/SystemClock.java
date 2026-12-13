package android.os;
public class SystemClock {
    public static long timeMs;
    public static long elapsedRealtime() { return timeMs; }
}
