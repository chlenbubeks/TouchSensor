package com.nodeframe.mobile;

import static com.nodeframe.mobile.KnotExample.array;
import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineCheck.ok;

import static java.lang.Math.*;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;

import org.json.*;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/**
 * An original landscape for the portable video demo. Rebuilds the entire backdrop with the app's
 * GLB import, perspective camera, TOPs and time node.
 */
public final class AlpineExample {
    static final String uri = "content://studio/skyline.glb";

    static double hash(int x, int y) {
        int k = x * 202289 + y * 5825896;
        k = (k ^ (k >>> 13)) * 152527;
        return ((k ^ (k >>> 15)) & 65535) / 32767.5 - 1;
    }

    static double smooth(double x) {
        return x * x * (3 - 2 * x);
    }

    static double lerp(double a, double b, double v) {
        return a + (b - a) * v;
    }

    static double sat(double v) {
        return min(1, max(0, v));
    }

    static double noise(double x, double z) {
        int i = (int) floor(x), j = (int) floor(z);
        double tx = smooth(x - i), tz = smooth(z - j);
        return lerp(
                lerp(hash(i, j), hash(i + 1, j), tx),
                lerp(hash(i, j + 1), hash(i + 1, j + 1), tx),
                tz);
    }

    static double height(double x, double z) {
        double r = 0, amount = .52, weight = 1;
        double u = x * .8 + 2.7, v = z * .73 + 5.23;
        for (int i = 0; i < 6; i++) {
            double n = 1 - abs(noise(u, v));
            n = n * n * weight;
            weight = min(1, n * 1.89 + .17);
            r += amount * n;
            double tmp = u;
            u = 1.65 * u + 1.235 * v - 3.13;
            v = -1.235 * tmp + 1.65 * v + 2.35;
            amount *= .555;
        }
        double x0 = x + .5 * sin(z * 1.4);
        double range = abs(z + 5.9 + .36 * sin(1.65 * x) + .17 * sin(3.75 * x));
        double peaks = max(3.42 - abs(x + .96) * .84, 2.73 - abs(x - 4.1) * .52);
        peaks = max(peaks, 2.38 - abs(x + 4.4) * .7);
        double foreground = 1.41 - .33 * abs(z - 1.6 - .61 * sin(.85 * x)) - .48 * abs(x - 3.75);
        double west = 1.72 - .41 * abs(z + .6 + .45 * sin(1.2 * x)) - .28 * abs(x + 4.2);
        double distant = 2.10 + .56 * sin(x * .85) + .21 * sin(x * 2.7 + .66) - .55 * abs(z + 10.7);
        double field = max(max(peaks - range * .83, max(foreground, west)), distant);
        return max(
                -.62,
                .14
                        + max(-.45, field) * .91
                        + (r - .44) * (.46 + .32 * sat(field * .5))
                        + .064 * abs(x0));
    }

    static int ramp(int a, int b, double t) {
        int rgb = 0;
        for (int shift = 0; shift < 24; shift += 8)
            rgb |= ((int) round(lerp(a >> shift & 255, b >> shift & 255, sat(t)))) << shift;
        return rgb;
    }

    static int color(double x, double y, double z) {
        double dx = (height(x + .04, z) - height(x - .04, z)) / .08;
        double dz = (height(x, z + .04) - height(x, z - .04)) / .08;
        double spec = (-dx * .95 + .38 + dz * .17) / sqrt(1 + dx * dx + dz * dz);
        double light = smooth(sat((spec + .04) * 1.75));
        double snow =
                smooth(sat((y - 1.92 + noise(x * 5, z * 5) * .11 - .18 * min(2, abs(dx))) * 6));
        double sheen = smooth(sat((y - .35) / 2));
        int base = ramp(0x0b1634, 0x3e4288, sheen);
        int rock = ramp(base, 0xfe716b, light * (.12 + sheen * .75));
        int color = ramp(rock, ramp(0xa2a6ed, 0xffedc9, light), snow);

        int fog = ramp(0x82c4e6, 0xff9c97, smooth(sat((-z - 2) / 8)));
        double haze = sat((2 - z) / 13.15);
        color =
                ramp(
                        color,
                        fog,
                        .03 + .73 * pow(haze, 2) + .32 * sat((1.66 - y) * .72) * sat((1 - z) / 3));
        return ramp(
                color,
                0xffb775,
                .34
                        * exp(-.081 * pow(x - 3.56, 2) - .08 * pow(z + 6.5, 2))
                        * sat((y - 1.4) * 1.45));
    }

    static byte[] model() {
        KnotExample geo = new KnotExample();
        int nu = 276, nv = 159;
        double[] lower = {99, 99, 99}, upper = {-99, -99, -99};
        Random rng = new Random(21881);
        for (int i = 0; i <= nv; i++) {
            for (int j = 0; j <= nu; j++) {
                double v = (i + (i == 0 || i == nv ? 0 : (rng.nextFloat() - .5) * .46)) / nv;
                double z = 4.4 - 16.5 * pow(v, 1.22);
                double u =
                        2 * (j + (j == 0 || j == nu ? 0 : (rng.nextFloat() - .5) * .46)) / nu - 1;
                double x = (u + .25 * u * u * u * u * u) * (4.2 + (4.4 - z) * .79);
                double y = height(x, z);
                int k = 0;
                for (double n : new double[] {x, y, z}) {
                    lower[k] = min(lower[k], (float) n);
                    upper[k] = max(upper[k], (float) n);
                    geo.body.putFloat((float) n);
                    k++;
                }
                int rgb = color(x, y, z);
                for (int s = 16; s >= 0; s -= 8) {
                    double c = (rgb >> s & 255) / 255.;
                    geo.body.putFloat(
                            (float) (c <= .04045 ? c / 12.92 : pow((c + .055) / 1.055, 2.4)));
                }
            }
        }
        int lakeX = 17, lakeZ = 60;
        int landCount = (nu + 1) * (nv + 1);
        for (int i = 0; i <= lakeZ; i++)
            for (int j = 0; j <= lakeX; j++) {
                double x = (j / (double) lakeX - .5) * 12;
                double z = 4.25 - i * 12.2 / lakeZ;
                geo.body.putFloat((float) x).putFloat(.085f).putFloat((float) z);
                int blue =
                        ramp(
                                0x287a95,
                                0xb5e7ee,
                                .31
                                        + .53 * sat((4 - z) / 7)
                                        + .09 * (rng.nextFloat() - .5)
                                        + .06 * sin(i * 7.52));
                int rgb =
                        ramp(
                                blue,
                                0xffd392,
                                .8 * exp(-5 * pow(x - 1.6 + .24 * z, 2)) * rng.nextDouble());
                for (int s = 16; s >= 0; s -= 8) {
                    double c = (rgb >> s & 255) / 255.;
                    geo.body.putFloat((float) pow((c + .055) / 1.055, 2.4));
                }
            }
        int vertex = geo.view(0, 24), n = landCount + (lakeX + 1) * (lakeZ + 1);
        int pos = geo.stream(vertex, 0, 5126, n, "VEC3"),
                rgba = geo.stream(vertex, 12, 5126, n, "VEC3");
        put(geo.accessors.optJSONObject(pos), "min", array(lower));
        put(geo.accessors.optJSONObject(pos), "max", array(upper));
        int start = geo.body.position();
        for (int i = 0; i < nv; i++)
            for (int j = 0; j < nu; j++) {
                int a = i * (nu + 1) + j, b = a + (nu + 1);
                for (int k :
                        ((i + j) % 2 == 0
                                ? new int[] {a, a + 1, b, b, a + 1, b + 1}
                                : new int[] {a, a + 1, b + 1, a, b + 1, b}))
                    geo.body.putShort((short) k);
            }
        for (int i = 0; i < lakeZ; i++)
            for (int j = 0; j < lakeX; j++) {
                int a = landCount + i * (lakeX + 1) + j, b = a + (lakeX + 1);
                for (int k : new int[] {a, a + 1, b, b, a + 1, b + 1}) geo.body.putShort((short) k);
            }
        int index =
                geo.stream(geo.view(start, 0), 0, 5123, (nu * nv + lakeX * lakeZ) * 6, "SCALAR");
        geo.meshes.put(
                obj(
                        "name",
                        "Summit",
                        "primitives",
                        new JSONArray()
                                .put(
                                        obj(
                                                "material",
                                                0,
                                                "indices",
                                                index,
                                                "attributes",
                                                obj("POSITION", pos, "COLOR_0", rgba)))));
        geo.nodes.put(obj("name", "North Ridge", "mesh", 0));
        JSONObject unlit =
                obj(
                        "doubleSided",
                        true,
                        "extensions",
                        obj("KHR_materials_unlit", new JSONObject()));
        return geo.finish(
                obj(
                        "asset",
                        obj("version", "2.0", "generator", "TouchSensor AlpineExample"),
                        "scenes",
                        new JSONArray().put(obj("nodes", new JSONArray().put(0))),
                        "scene",
                        0,
                        "nodes",
                        geo.nodes,
                        "meshes",
                        geo.meshes,
                        "materials",
                        new JSONArray().put(unlit),
                        "extensionsUsed",
                        new JSONArray().put("KHR_materials_unlit"),
                        "buffers",
                        new JSONArray().put(obj("byteLength", geo.body.position())),
                        "bufferViews",
                        geo.views,
                        "accessors",
                        geo.accessors));
    }

    static String project() {
        return """
{
  "format":"TouchSensorProject","version":2,"name":"First light",
  "settings":{"width":1280,"height":720,"fps":30,"durationUnit":"FRAMES","durationFrames":180},
  "selectedNodeId":"camera",
  "graph":{"previewId":"out","outputId":"out","nodes":[
    {"id":"time","type":"MATH_TIMELINE","name":"Time","x":0,"y":0},
    {"id":"model","type":"GEO_GLB","name":"Ridge","uri":"content://studio/skyline.glb","label":"skyline.glb","x":0,"y":174,
      "values":[0,0,1,0,0,0]},
    {"id":"camera","type":"GEO_RENDER","name":"Camera","x":240,"y":174,
      "values":[0,0,2.32,6.6,0,1.74,-3,44,5,0,1,-34,41,0,0,0,0],
      "bindings":{"1":"-1.05 + Time.seconds * 0.39","2":"2.32 + Time.seconds * 0.048",
                  "3":"6.6 - Time.seconds * 0.439","4":"0.62 - Time.seconds * 0.123"}},
    {"id":"sun","type":"CIRCLE","name":"Sun","x":240,"y":352,
      "values":[0.696,0.297,0.131,0.131,0,0,1,0.956,0.752,1],
      "bindings":{"0":"0.696 + Time.seconds * 0.006","1":"0.35 - Time.seconds * 0.022"}},
    {"id":"sky","type":"RAMP","name":"Sky","x":240,"y":532,
      "values":[0,90,2.15,0,0,0.5,0.5,0.174,0.215,0.573,1,0.656,0.515,1,1,1]},
    {"id":"finish","type":"COMPOSITE","name":"Dawn","x":483,"y":288},
    {"id":"out","type":"OUTPUT","name":"Output","x":722,"y":288}
  ],"connections":[{"from":"model","to":"camera","input":0},
    {"from":"camera","to":"finish","input":0},{"from":"sun","to":"finish","input":1},
    {"from":"sky","to":"finish","input":2},{"from":"finish","to":"out","input":0}]}
}
""";
    }

    static void export(String file, byte[] bytes) throws Exception {
        try (OutputStream output = Files.newOutputStream(Path.of(file))) {
            PortableProject.write(
                    output,
                    project(),
                    new PortableProject.Source() {
                        public InputStream open(String ref, boolean lut) {
                            ok(ref.equals(uri) && !lut, "unexpected dependency");
                            return new ByteArrayInputStream(bytes);
                        }

                        public String name(String key) {
                            return "skyline.glb";
                        }

                        public String mime(String key) {
                            return "model/gltf-binary";
                        }
                    },
                    (i, n, k) -> {});
        }
    }

    public static void main(String[] args) throws Exception {
        byte[] binary = model();
        if (args[0].equals("--save")) {
            export(args[1], binary);
            return;
        }
        ContentResolver resolver = new ContentResolver(uri, binary);
        Context ctx =
                new Context() {
                    public ContentResolver getContentResolver() {
                        return resolver;
                    }
                };
        var plan = Studio16Examples.plan(project(), "first-light");
        int w = Integer.parseInt(args[0]), h = w * 9 / 16;
        try (TopProgram.Session render = new TopProgram.Session(ctx, true, null, true);
                OutputStream out =
                        args.length == 2
                                ? new BufferedOutputStream(new FileOutputStream(args[1]))
                                : null) {
            byte[] data = new byte[w * h * 3];
            for (int i = 0; i < (out == null ? args.length - 2 : 180); i++) {
                int f = out == null ? Integer.parseInt(args[2 + i]) : i;
                Bitmap b = render.render(plan.program, w, h, 1000L * f / 30, f, 30);
                if (out == null) MotionCheck.save(b, args[1] + "-" + f + ".png");
                else {
                    int j = 0;
                    for (int px : TopRaster.pixels(b)) {
                        data[j++] = (byte) (px >> 16);
                        data[j++] = (byte) (px >> 8);
                        data[j++] = (byte) px;
                    }
                    out.write(data);
                }
            }
        }
    }
}
