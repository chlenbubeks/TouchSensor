package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.obj;
import static com.nodeframe.mobile.TimelineCheck.ok;

import org.json.*;

import java.math.BigDecimal;
import java.nio.file.*;
import java.util.*;

/** Machine-readable reference regenerated directly from the same enum as the Android picker. */
public final class CatalogCheck {
    private static BigDecimal number(float x) {
        return new BigDecimal(Float.toString(x)).stripTrailingZeros();
    }

    private static JSONArray params(List<GraphDocument.Parameter> source) {
        JSONArray values = new JSONArray();
        for (GraphDocument.Parameter p : source) {
            JSONObject entry =
                    obj(
                            "index",
                            values.length(),
                            "label",
                            p.label(),
                            "default",
                            number(p.defaultValue),
                            "min",
                            number(p.min),
                            "max",
                            number(p.max),
                            "step",
                            number(p.step));
            if (p.choices.length > 0) {
                JSONArray choices = new JSONArray();
                for (String label : p.choices()) choices.put(label);
                Timeline.put(entry, "choices", choices);
            }
            values.put(entry);
        }
        return values;
    }

    private static void create(boolean ru, boolean save) throws Exception {
        var field = AppLanguage.class.getDeclaredField("locale");
        field.setAccessible(true);
        field.set(null, ru ? Locale.forLanguageTag("ru") : Locale.ENGLISH);
        JSONObject types = obj();
        Map<GraphDocument.Category, Integer> counts = new EnumMap<>(GraphDocument.Category.class);
        int fields = 0;
        for (var type : GraphDocument.Type.values()) {
            counts.merge(type.category(), 1, Integer::sum);
            JSONArray ports = new JSONArray(), channels = new JSONArray();
            for (int i = 0; i < type.inputs(); i++) ports.put(type.inputCategory(i).name());
            for (int i = 0; i < type.signalChannelCount(); i++) {
                String name = BindingChannelMenu.channelName(type, i);
                ok(type.channelIndex(name) == i, "unknown signal " + name);
                channels.put(
                        obj(
                                "name",
                                name,
                                "description",
                                BindingChannelMenu.channelDescription(type, i)));
            }
            JSONObject node =
                    obj(
                            "category",
                            type.category().name(),
                            "title",
                            type.title(),
                            "description",
                            NodeHelp.description(type),
                            "inputs",
                            ports,
                            "channels",
                            channels);
            if (type == GraphDocument.Type.TRANSFORM) {
                var g = new GraphDocument();
                GraphDocument.Step step = new GraphDocument.Step(g.add(type, 0, 0));
                String[] keys = {
                    "scale",
                    "rotation",
                    "offsetX",
                    "offsetY",
                    "scaleX",
                    "scaleY",
                    "pivotX",
                    "pivotY",
                    "sampling",
                    "transformOrder",
                    "translateUnit",
                    "pivotUnit",
                    "growPixels",
                    "transformExtend",
                    "backgroundR",
                    "backgroundG",
                    "backgroundB",
                    "backgroundA"
                };
                JSONArray named = new JSONArray();
                ok(step.valueCount() == keys.length, "update named transform fields");
                for (int i = 0; i < keys.length; i++)
                    named.put(
                            obj(
                                    "bindingIndex",
                                    i,
                                    "field",
                                    keys[i],
                                    "default",
                                    number(step.value(i))));
                fields += keys.length;
                node.put("named", named);
            } else if (type == GraphDocument.Type.PLUGIN) {
                node.remove("inputs");
                node.put("dynamic", "plugin");
            } else {
                node.put("values", params(type.parameters()));
                fields += type.parameters().size();
            }
            types.put(type.name(), node);
        }
        String text =
                obj(
                                        "app",
                                        "TouchSensor",
                                        "version",
                                        "1.71.5",
                                        "language",
                                        ru ? "ru" : "en",
                                        "common",
                                        params(GraphDocument.COMMON),
                                        "types",
                                        types)
                                .toString(2)
                        + "\n";
        Path path = Path.of("../../docs/nodes" + (ru ? ".ru" : "") + ".json");
        if (save) Files.writeString(path, text);
        ok(
                Files.readString(path).equals(text),
                "stale " + path + " (regenerate CatalogCheck --write)");
        System.out.println(
                "PASS "
                        + path
                        + " · "
                        + counts
                        + " · "
                        + types.length()
                        + " IDs · "
                        + fields
                        + " static parameter slots");
        field.set(null, Locale.ENGLISH);
    }

    public static void main(String[] args) throws Exception {
        boolean save = args.length == 1 && "--write".equals(args[0]);
        create(false, save);
        create(true, save);
    }
}
