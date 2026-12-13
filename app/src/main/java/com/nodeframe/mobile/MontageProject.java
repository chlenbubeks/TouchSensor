package com.nodeframe.mobile;

import java.util.List;

/** Assemble a non-destructive first edit without copying or transcoding source files. */
final class MontageProject {
    record Item(String uri, String label, boolean video, int frames, int width, int height) {}
    final GraphDocument document = new GraphDocument();
    final GraphDocument.Node montage;
    final ProjectSettings settings;

    MontageProject(List<Item> sources, int rate) {
        if (sources.isEmpty() || sources.size() > Montage.PORTS) throw new IllegalArgumentException();
        float center = 30 + (sources.size() - 1) * 72;
        montage = document.add(GraphDocument.Type.TOP_MONTAGE, 300, center);
        GraphDocument.Node output = document.add(GraphDocument.Type.OUTPUT, 560, center);
        Montage.Shot[] clips = new Montage.Shot[sources.size()];
        for (int i = 0; i < sources.size(); i++) {
            Item file = sources.get(i);
            GraphDocument.Node media = document.add(file.video ? GraphDocument.Type.VIDEO : GraphDocument.Type.IMAGE,
                    40, 30 + i * 144);
            media.uri = file.uri;
            media.label = file.label;
            document.connect(media.id, montage.id, i);
            clips[i] = Montage.Shot.cut(i, file.frames);
        }
        montage.setMontage(new Montage(clips));
        document.connect(montage.id, output.id);
        document.setPreview(output.id);
        Item first = sources.get(0);
        int width = 1280, height = 720;
        if (first.width > 0 && first.height > 0) {
            double scale = Math.min(1, 1920d / Math.max(first.width, first.height));
            width = Math.max(2, 2 * (int) Math.round(first.width * scale / 2));
            height = Math.max(2, 2 * (int) Math.round(first.height * scale / 2));
        }
        settings = new ProjectSettings(width, height, rate, ProjectSettings.DurationUnit.FRAMES,
                Integer.toString(montage.montage().frames));
    }
}
