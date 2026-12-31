package com.nodeframe.mobile;

import android.content.Context;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** Test-only URI set in the app's private read-only provider. Never resolve a path from URI data. */
enum BenchMedia {
    AVC("avc.mp4", "video/mp4"), HEVC("hevc.mp4", "video/mp4"), MODEL("orbit.glb", "model/gltf-binary");

    private final String asset;
    final String uri;

    BenchMedia(String asset, String mime) {
        this.asset = asset;
        uri = "content://" + PortableProject.AUTHORITY + "/bench/" + asset + "?mime=" + mime;
    }

    private File path(Context context) {
        return new File(context.getCacheDir(), "ts-bench-v1-" + asset);
    }

    static final String PERSONAL="content://"+PortableProject.AUTHORITY+"/bench/personal?mime=video/mp4";

    static File personal(Context app) { return new File(app.getCacheDir(),"ts-bench-personal.tmp"); }

    static File file(Context app, Uri uri) {
        if (PERSONAL.equals(uri.toString())) return personal(app);
        if (!uri.toString().startsWith("content://" + PortableProject.AUTHORITY + "/bench/")) return null;
        for (BenchMedia sample : values()) if (sample.uri.equals(uri.toString())) return sample.path(app);
        return null;
    }

    // Install only the requested fixture, outside the measured interval. Close the renderer before cleanup.
    void stage(Context context) throws IOException {
        try (InputStream in = context.getAssets().open("bench/" + asset);
             FileOutputStream out = new FileOutputStream(path(context))) {
            byte[] bytes = new byte[16384];
            for (int n; (n = in.read(bytes)) != -1; ) out.write(bytes, 0, n);
        }
    }

    static void clean(Context context) {
        personal(context).delete();
        BenchEncoder.output(context).delete();
        for (BenchMedia sample : values()) sample.path(context).delete();
    }
}
