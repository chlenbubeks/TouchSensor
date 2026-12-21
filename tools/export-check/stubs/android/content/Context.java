package android.content;
public class Context {
    public static final int MODE_PRIVATE = 0;
    public java.io.File getCacheDir(){return new java.io.File(System.getProperty("java.io.tmpdir"));}
    public java.io.File getFilesDir(){throw new AssertionError("Files require a test directory");}
    public Context getApplicationContext() { return this; }
    public ContentResolver getContentResolver() { throw new AssertionError("ContentResolver requires a host override"); }
    public SharedPreferences getSharedPreferences(String name, int mode) {
        throw new AssertionError("Preferences require a host override");
    }
}
