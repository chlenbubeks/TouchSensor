package com.nodeframe.mobile;

import java.nio.file.Files;
import java.nio.file.Path;
import org.json.JSONObject;

/** Run on a JVM with the app classes and a real org.json implementation. */
public final class CheckAssets {
    public static void main(String[] args) throws Exception {
        if (args.length == 0) throw new IllegalArgumentException("Pass project or plugin JSON paths");
        for (String file : args) {
            String text = Files.readString(Path.of(file));
            if (file.endsWith(".plugin.json")) {
                NodePlugin.fromJson(text);
            } else if (Timeline.FORMAT.equals(new JSONObject(text).optString("format"))) {
                Timeline t = new Timeline(text);
                new Timeline(t.data.toString());
            } else {
                TextProject p = TextProject.read(text);
                TextProject.read(TextProject.write(p.name, p.selectedNodeId, p.document, p.settings));
            }
            System.out.println("PASS " + file);
        }
    }
}
