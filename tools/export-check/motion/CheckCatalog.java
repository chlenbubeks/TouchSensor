package com.nodeframe.mobile;

import static com.nodeframe.mobile.TimelineCheck.ok;

import android.content.Context;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/** Read the portable pack, validating names, timings, visible frames, and project loading. */
public final class CheckCatalog {
    public static void main(String[] args) throws Exception {
        Context ctx = new Context();
        Set<String> names = new HashSet<>();
        int graphics = 0, scenes = 0;
        try (ZipFile zip = new ZipFile(args[0]);
                TimelineRenderer r =
                        new TimelineRenderer(ctx, new TimelineAudio(ctx), false, () -> false)) {
            for (Enumeration<? extends ZipEntry> it = zip.entries(); it.hasMoreElements(); ) {
                ZipEntry entry = it.nextElement();
                String name = entry.getName();
                if (entry.isDirectory()) continue;
                ok(name.endsWith(".touchsensor.json") && names.add(name), "unique JSON " + name);
                Timeline t;
                try (java.io.InputStream in = zip.getInputStream(entry)) {
                    t = new Timeline(new String(in.readAllBytes(), StandardCharsets.UTF_8));
                }
                ok(t.duration() == 120 && t.fps == 30, "duration");
                if (name.startsWith("Scenes/")) scenes++;
                else if (name.startsWith("Graphics/")) graphics++;
                else throw new AssertionError(name);
                int[] pixels = TopRaster.pixels(r.render(t, 40, 320, 180));
                int changes = 0;
                for (int pixel : pixels) if (pixel != pixels[0]) changes++;
                ok(changes > 4, "render " + name);
            }
        }
        ok(graphics == 112 && scenes == 24, "catalog counts");
        System.out.println(
                "PASS Offline pack · 24 scenes and 112 graphic projects opened and rendered");
    }
}
