package android.database;

public interface Cursor extends java.io.Closeable {
    boolean moveToFirst();
    int getColumnIndex(String key);
    boolean isNull(int index);
    String getString(int index);
    int getInt(int index);
    void close();
}
