package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;

import android.content.Context;
import android.util.AtomicFile;

import org.json.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Files are app-private. Each successful atomic write also becomes a restorable version. */
final class TimelineStore {
    final File root;
    static final int HISTORY = 40;

    record Entry(String id, String name, int fps, int frames, long modified) {}

    TimelineStore(Context ctx) {
        root = new File(ctx.getFilesDir(), "timelines");
        root.mkdirs();
    }

    static String uid() {
        return UUID.randomUUID().toString();
    }

    File dir(String id) {
        return new File(root, UUID.fromString(id).toString());
    }

    List<File> history(String id) {
        File[] arr = dir(id).listFiles((d, n) -> n.matches("[0-9]+[.]json"));
        List<File> out = new ArrayList<>();
        if (arr != null) Collections.addAll(out, arr);
        out.sort((a, b) -> b.getName().compareTo(a.getName()));
        return out;
    }

    static String read(File f) throws IOException {
        return new String(new AtomicFile(f).readFully(), StandardCharsets.UTF_8);
    }

    Timeline load(String id) throws IOException {
        for (File file : history(id)) {
            try {
                return new Timeline(read(file));
            } catch (RuntimeException | IOException ignored) {
            }
        }
        throw new IOException("Timeline unavailable");
    }

    List<Entry> projects() {
        List<Entry> out = new ArrayList<>();
        File[] files = root.listFiles(File::isDirectory);
        if (files != null)
            for (File file : files)
                try {
                    String id = file.getName();
                    Timeline t = load(id);
                    out.add(
                            new Entry(
                                    id,
                                    t.data.optString("name"),
                                    t.fps,
                                    t.duration(),
                                    file.lastModified()));
                } catch (IOException | RuntimeException ignored) {
                }
        out.sort((a, b) -> Long.compare(b.modified, a.modified));
        return out;
    }

    static void write(File dest, String data) throws IOException {
        AtomicFile file = new AtomicFile(dest);
        FileOutputStream out = file.startWrite();
        try {
            out.write(data.getBytes(StandardCharsets.UTF_8));
            file.finishWrite(out);
        } catch (IOException ex) {
            file.failWrite(out);
            throw ex;
        }
    }

    synchronized void save(String id, String text) throws IOException {
        List<File> old = history(id);
        long stamp = System.currentTimeMillis();
        if (!old.isEmpty())
            stamp = Math.max(stamp, Long.parseLong(old.get(0).getName().split("[.]")[0]) + 1);
        File folder = dir(id);
        folder.mkdirs();
        write(new File(folder, stamp + ".json"), text);
        for (int i = HISTORY - 1; i < old.size(); i++) new AtomicFile(old.get(i)).delete();
    }

    void delete(String id) {
        RenderTrace.event("timeline.delete");
        for (File f : history(id)) new AtomicFile(f).delete();
        dir(id).delete();
    }

    JSONObject sceneLibrary() {
        try {
            return parse(read(new File(root, "scenes.json")));
        } catch (Exception ex) {
            return new JSONObject();
        }
    }

    void saveScene(String name, Timeline scene) throws IOException {
        RenderTrace.event("timeline.saveScene");
        JSONObject all = sceneLibrary();
        if (scene == null) all.remove(name);
        else put(all, name, scene.data);
        write(new File(root, "scenes.json"), all.toString());
    }

    JSONObject motionPresets() {
        try {
            return parse(read(new File(root, "motion-presets.json")));
        } catch (Exception ex) {
            return new JSONObject();
        }
    }

    void saveMotion(String name, JSONObject sample) throws IOException {
        RenderTrace.event("timeline.saveMotion");
        JSONObject all = motionPresets();
        if (sample == null) all.remove(name);
        else put(all, name, sample);
        write(new File(root, "motion-presets.json"), all.toString());
    }

    JSONObject graphics() {
        try {
            return parse(read(new File(root, "graphics.json")));
        } catch (Exception ex) {
            return new JSONObject();
        }
    }

    void saveGraphic(String name, JSONObject clip) throws IOException {
        RenderTrace.event("timeline.saveGraphic");
        JSONObject library = graphics();
        if (clip == null) library.remove(name);
        else put(library, name, clip);
        write(new File(root, "graphics.json"), library.toString());
    }

    JSONObject effects() {
        try {
            return parse(read(new File(root, "effects.json")));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    void saveEffect(String name, JSONObject fx) throws IOException {
        RenderTrace.event("timeline.saveEffect");
        JSONObject library = effects();
        put(library, name, fx);
        write(new File(root, "effects.json"), library.toString());
    }
}
