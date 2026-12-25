package com.nodeframe.mobile;

import static com.nodeframe.mobile.TimelineCheck.ok;

import android.content.Context;
import android.graphics.Bitmap;

import org.json.*;

import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/**
 * Treat the guides as project fixtures and check parameter positions against the shipped catalog.
 */
public final class GuideCheck {
    private static void picture(String source, String name) throws Exception {
        DeliveryPlan base = Studio16Examples.plan(source, name);
        DeliveryPlan plan =
                new DeliveryPlan(
                        DeliveryPlan.Mode.PNG,
                        name,
                        base.project,
                        base.options,
                        null,
                        base.source,
                        base.target,
                        111);
        Context ctx = new Context();
        try (var render = new DeliveryFrames(ctx, plan, 0, new TimelineAudio(ctx), () -> false)) {
            int first = 0, last = 0;
            for (int frame : new int[] {0, 30, 62, plan.frames - 1, 0}) {
                Bitmap img = render.owned(frame);
                int[] pixels = TopRaster.pixels(img);
                int hash = Arrays.hashCode(pixels);
                if (plan.graph != null) {
                    ok((pixels[0] >>> 24) == 0, "orbit must be transparent");
                    ok(
                            (img.getPixel(img.getWidth() / 2, img.getHeight() / 2) >>> 24) > 0,
                            "orbit location");
                }
                if (frame == 0) {
                    if (first == 0) first = hash;
                    else ok(first == hash, "repeatable seek");
                }
                if (frame == 30 || frame == 62) ok(first != hash && last != hash, "static example");
                last = hash;
                img.recycle();
            }
        }
    }

    private static void guide(String suffix) throws Exception {
        String raw = Files.readString(Path.of("../../SKILL" + suffix + ".md"));
        JSONObject types =
                new JSONObject(Files.readString(Path.of("../../docs/nodes" + suffix + ".json")))
                        .getJSONObject("types");
        Matcher sections =
                Pattern.compile("(?ms)^#### ([A-Z0-9_]+)\\n(.*?)(?=^#{2,4} |\\z)").matcher(raw);
        Set<String> seen = new HashSet<>();
        int count = 0, samples = 0;
        while (sections.find()) {
            String id = sections.group(1);
            ok(seen.add(id), "duplicate " + id);
            JSONArray values = types.getJSONObject(id).optJSONArray("values");
            Matcher rows =
                    Pattern.compile("(?m)^\\| `(\\d+)` \\| .*? \\| `([-\\d.]+)` \\|")
                            .matcher(sections.group(2));
            int next = 0;
            while (rows.find()) {
                ok(Integer.parseInt(rows.group(1)) == next, "missing index " + id);
                double number = Double.parseDouble(rows.group(2));
                ok(
                        Math.abs(number - values.getJSONObject(next).getDouble("default")) <= 1e-6,
                        "default " + id + "." + next);
                next++;
            }
            ok(next == (values == null ? 0 : values.length()), "parameter count " + id);
        }
        ok(seen.size() == types.length(), "missing node reference");
        Matcher projects = Pattern.compile("(?ms)^```json\\n(.*?)\\n```").matcher(raw);
        while (projects.find()) {
            String source = projects.group(1);
            if (!source.trim().startsWith("{")) continue;
            JSONObject spec = new JSONObject(source);
            switch (spec.optString("format")) {
                case "TouchSensorProject" -> {
                    TextProject graph = TextProject.read(source);
                    TextProject.read(
                            TextProject.write(
                                    graph.name,
                                    graph.document.outputId(),
                                    graph.document,
                                    graph.settings));
                }
                case "TouchSensor.Timeline" -> new Timeline(new Timeline(spec).data.toString());
                default -> {
                    continue;
                }
            }
            if (count < 2) {
                picture(source, spec.optString("name"));
                samples++;
            }
            count++;
        }
        ok(count >= 8 && samples == 2, "guide coverage");
        System.out.println(
                "PASS SKILL"
                        + suffix
                        + ".md · "
                        + seen.size()
                        + " references · "
                        + count
                        + " projects reopened · 2 example renders");
    }

    public static void main(String[] args) throws Exception {
        guide("");
        guide(".ru");
    }
}
