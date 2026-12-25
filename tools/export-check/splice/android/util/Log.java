package android.util;

public class Log {
    public static int w(String key, String value) {
        System.err.println(key + " " + value);
        return 0;
    }

    public static int e(String key, String value) {
        return w(key, value);
    }

    public static int i(String key, String value) {
        return 0;
    }

    public static int d(String key, String value) {
        return 0;
    }
}
