package com.nodeframe.mobile;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.provider.DocumentsContract;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/** Exercises the APK's compiled ExportFolder with an in-memory provider on the host JVM. */
public final class FolderCheck extends Context implements SharedPreferences, SharedPreferences.Editor {
    private final Map<String, Object> values = new HashMap<>();
    private final ContentResolver resolver = new ContentResolver();
    public ContentResolver getContentResolver() { return resolver; }
    public SharedPreferences getSharedPreferences(String file, int mode) { return this; }
    public String getString(String key, String fallback) { return (String) values.getOrDefault(key, fallback); }
    public int getInt(String key, int fallback) { return (Integer) values.getOrDefault(key, fallback); }
    public Editor edit() { return this; }
    public Editor putString(String key, String value) { values.put(key, value); return this; }
    public Editor putInt(String key, int value) { values.put(key, value); return this; }
    public Editor remove(String key) { values.remove(key); return this; }
    public void apply() {}

    interface Op { void run() throws IOException; }
    static void fails(Op op) throws IOException {
        try { op.run(); } catch (IOException expected) { return; }
        throw new AssertionError("Expected save rejection");
    }
    static void check(boolean value, String reason) { if (!value) throw new AssertionError(reason); }

    public static void main(String[] args) throws Exception {
        FolderCheck app = new FolderCheck();
        ContentResolver provider = app.resolver;
        Uri first = Uri.parse("content://test/tree/Movies");
        Uri second = Uri.parse("content://test/tree/Projects");
        ExportFolder initial = new ExportFolder(app);
        check(initial.tree() == null, "Ask each time by default");
        fails(() -> initial.remember(first, 1));
        fails(() -> initial.remember(Uri.parse("content://test/document/x"), 3));
        initial.remember(first, 3);
        initial.remember(first, 3);
        ExportFolder restored = new ExportFolder(app);
        check(first.equals(restored.tree()) && restored.name().equals("My exports"), "Folder restored");
        String movie = ExportFolder.filename("Клип/a?b", false, 1234);
        String recording = ExportFolder.filename("Клип/a?b", true, 1234);
        check(movie.startsWith("Клип_a_b-") && recording.contains("-rec-"), "Safe recording and movie names");
        check(!movie.equals(ExportFolder.filename("Клип/a?b", false, 1235)), "Milliseconds included");
        check(ExportFolder.filename("?", false, 1234).startsWith("TouchSensor-"), "Fallback name");
        check(!restored.create(first, movie).equals(restored.create(first, recording)), "Two new files");
        provider.persistable = false;
        fails(() -> restored.remember(second, 3));
        provider.persistable = true;
        provider.writable = false;
        fails(() -> restored.remember(second, 3));
        check(first.equals(restored.tree()) && !provider.grants.containsKey(second), "Selection rollback");
        check(provider.closed == 3, "Cursors closed");
        DocumentsContract.offline = true;
        fails(() -> restored.create(first, movie));
        check(first.equals(restored.tree()), "Transient failures preserve the chosen folder");
        DocumentsContract.offline = false;
        provider.writable = true;
        provider.grants.put(second, 1);
        restored.remember(second, 3);
        check(!provider.grants.containsKey(first), "Old folder released");
        restored.clear(first);
        fails(() -> restored.create(first, movie));
        check(second.equals(restored.tree()), "Stale request cannot clear a newer choice");
        restored.clear(second);
        check(provider.grants.get(second) == 1 && initial.tree() == null, "Preserve another feature's read grant");
        restored.remember(first, 3);
        provider.grants.remove(first);
        fails(() -> restored.create(first, movie));
        check(restored.tree() == null && DocumentsContract.files == 2, "Revocation returns to ask each time");
        System.out.println("PASS Export folder: restore, names, recording, rollback, revocation and access ownership");
    }
}
