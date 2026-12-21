package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;

import android.content.Context;
import android.graphics.Bitmap;

import org.json.*;

import java.io.*;
import java.nio.file.*;

/** Generates portable starter projects and a strip of preview frames for each template. */
public final class MotionCatalog {
    public static void main(String[] args) throws Exception {
        Path dir = Files.createDirectories(Path.of(args[0]));
        JSONArray library = new JSONArray();
        Context ctx = new Context();
        final int width = 320, height = 180;
        byte[] rgb = new byte[3 * width * height];
        boolean scenes = args.length > 1 && args[1].equals("scenes");
        for (int i = 0; i < (scenes ? MotionScenes.ALL.length : MotionClip.LIBRARY.length); i++) {
            Timeline t;
            String id, en, ru;
            if (scenes) {
                MotionScenes.Recipe scene = MotionScenes.ALL[i];
                id = "scene-" + scene.id();
                en = scene.english();
                ru = scene.russian();
                t = new MotionScenes.Draft(scene, 120, true).build(1280, 720, 30);
            } else {
                MotionClip.Template item = MotionClip.LIBRARY[i];
                id = item.id();
                en = item.english();
                ru = item.russian();
                t = new Timeline(item.english(), 1280, 720, 30);
                put(t.add("solid", "Paper", "", 0, 0, 120), "color", 0xff101521);
                MotionClip.add(t, item, 0, 120);
            }
            put(t.data, "name", en);
            new Timeline(t.data.toString());
            library.put(obj("id", id, "en", en, "ru", ru, "project", t.data));
            try (TimelineRenderer r =
                            new TimelineRenderer(ctx, new TimelineAudio(ctx), false, () -> false);
                    OutputStream out =
                            new BufferedOutputStream(
                                    Files.newOutputStream(dir.resolve(id + ".rgb")))) {
                for (int at = 0; at < 120; at += 3) {
                    Bitmap frame = r.render(t, at, width, height);
                    int k = 0;
                    for (int pixel : TopRaster.pixels(frame)) {
                        rgb[k++] = (byte) (pixel >> 16);
                        rgb[k++] = (byte) (pixel >> 8);
                        rgb[k++] = (byte) pixel;
                    }
                    out.write(rgb);
                }
            }
        }
        Files.writeString(dir.resolve("catalog.json"), library.toString());
    }
}
