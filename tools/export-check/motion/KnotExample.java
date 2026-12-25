package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;
import static com.nodeframe.mobile.TimelineCheck.ok;

import static java.lang.Math.*;

import android.content.ContentResolver;
import android.content.Context;

import org.json.*;

import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

import javax.imageio.ImageIO;

/** Original textured trefoil with a pair of companion strands. Regenerates the portable example. */
public final class KnotExample {
    static final double TAU = 2 * PI;
    static final String path = "../../examples/gyro-knot.touchsensor.zip";
    static final String uri = "content://studio/gyro-knot.glb";

    record Point(double x, double y, double z) {
        Point plus(Point q) {
            return new Point(x + q.x, y + q.y, z + q.z);
        }

        Point sub(Point q) {
            return new Point(x - q.x, y - q.y, z - q.z);
        }

        Point cross(Point q) {
            return new Point(y * q.z - z * q.y, z * q.x - x * q.z, x * q.y - y * q.x);
        }

        Point scale(double f) {
            return new Point(x * f, y * f, z * f);
        }

        Point unit() {
            return scale(1 / sqrt(x * x + y * y + z * z));
        }

        void write(ByteBuffer b) {
            b.putFloat((float) x).putFloat((float) y).putFloat((float) z);
        }

        double get(int i) {
            return i == 0 ? x : i == 1 ? y : z;
        }
    }

    static Point base(double t) {
        double r = 2.24 + .92 * cos(t * 3);
        return new Point(r * cos(t * 2), r * sin(t * 2), .98 * sin(t * 3));
    }

    static Point center(double t, int id) {
        Point p = base(t);
        if (id == 0) return p;
        Point tangent = base(t + .0001).sub(base(t - .0001)).unit();
        Point first = tangent.cross(new Point(0, 0, 1)).unit(), second = tangent.cross(first);
        double an = 5 * t + (id == 2 ? PI : 0);
        return p.plus(first.scale(.77 * cos(an))).plus(second.scale(.77 * sin(an)));
    }

    final ByteBuffer body = ByteBuffer.allocate(2 << 20).order(ByteOrder.LITTLE_ENDIAN);
    final JSONArray views = new JSONArray(),
            accessors = new JSONArray(),
            meshes = new JSONArray(),
            nodes = new JSONArray();

    static int aligned(int x) {
        return (x + 3) / 4 * 4;
    }

    int view(int start, int stride) {
        JSONObject info =
                obj("buffer", 0, "byteOffset", start, "byteLength", body.position() - start);
        if (stride > 0) put(info, "byteStride", stride);
        views.put(info);
        while ((body.position() & 3) != 0) body.put((byte) 0);
        return views.length() - 1;
    }

    int stream(int view, int off, int type, int n, String shape) {
        accessors.put(
                obj(
                        "bufferView",
                        view,
                        "byteOffset",
                        off,
                        "componentType",
                        type,
                        "count",
                        n,
                        "type",
                        shape));
        return accessors.length() - 1;
    }

    void strand(int id, String name, int nu, int nv, double radius) {
        int start = body.position();
        double[] min = {100, 100, 100}, max = {-100, -100, -100};
        for (int i = 0; i <= nu; i++) {
            double t = TAU * i / nu;
            Point p = center(t, id);
            Point tangent = center(t + .0001, id).sub(center(t - .0001, id)).unit();
            Point first = tangent.cross(new Point(0, 0, 1)).unit(), second = tangent.cross(first);
            for (int j = 0; j <= nv; j++) {
                double v = TAU * j / nv;
                Point normal = first.scale(cos(v)).plus(second.scale(sin(v)));
                Point pos = p.plus(normal.scale(radius));
                pos.write(body);
                normal.write(body);
                body.putFloat((float) i / nu);
                body.putFloat((float) j / nv);
                for (int k = 0; k < 3; k++) {
                    min[k] = min(min[k], (float) pos.get(k));
                    max[k] = max(max[k], (float) pos.get(k));
                }
            }
        }
        int vertex = view(start, 32), n = (nu + 1) * (nv + 1);
        int xyz = stream(vertex, 0, 5126, n, "VEC3"),
                normal = stream(vertex, 12, 5126, n, "VEC3"),
                uv = stream(vertex, 24, 5126, n, "VEC2");
        put(accessors.optJSONObject(xyz), "min", array(min));
        put(accessors.optJSONObject(xyz), "max", array(max));
        start = body.position();
        for (int i = 0; i < nu; i++)
            for (int j = 0; j < nv; j++) {
                int a = i * (nv + 1) + j, b = a + (nv + 1);
                for (int k : new int[] {a, a + 1, b, b, a + 1, b + 1}) body.putShort((short) k);
            }
        int index = stream(view(start, 0), 0, 5123, nu * nv * 6, "SCALAR");
        meshes.put(
                obj(
                        "name",
                        name,
                        "primitives",
                        new JSONArray()
                                .put(
                                        obj(
                                                "material",
                                                id,
                                                "indices",
                                                index,
                                                "attributes",
                                                obj(
                                                        "POSITION",
                                                        xyz,
                                                        "NORMAL",
                                                        normal,
                                                        "TEXCOORD_0",
                                                        uv)))));
        nodes.put(obj("name", name, "mesh", id));
    }

    static JSONArray array(double... values) {
        JSONArray a = new JSONArray();
        for (double n : values) a.put((Object) n);
        return a;
    }

    int texture() throws IOException {
        int w = 768, h = 128;
        BufferedImage tex = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        int[] stops = {
            0xff7341ff,
            0xff3769ff,
            0xff3aedfc,
            0xffa4ffe2,
            0xfffffbcc,
            0xffff7053,
            0xffff3c81,
            0xffe841ee,
            0xff7341ff
        };
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                double t = x * TAU / w, v = y * TAU / h;
                double u = (t * 3 + v + .6 * sin(4 * t + v * 3) + .15 * sin(9 * t - 2 * v)) / TAU;
                double shade = .84 + .16 * cos(u * TAU * 8);
                int k = (int) ((u - floor(u)) * 8);
                int color = TopRaster.mix(stops[k], stops[k + 1], (float) ((u - floor(u)) * 8 - k));
                color = TopRaster.mix(0xff130b38, color, (float) shade);
                if (y == 5 || y == 6 || y == 8 || y == 71 || y == 72) color = 0xfffaffef;
                if (y >= 53 && y <= 61) color = x % 16 > 3 ? 0xff171128 : 0xfff9faef;
                tex.setRGB(x, y, color);
            }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(tex, "png", bytes);
        int start = body.position();
        body.put(bytes.toByteArray());
        return view(start, 0);
    }

    byte[] model() throws Exception {
        strand(0, "Prism", 192, 24, .555);
        strand(1, "Porcelain", 224, 10, .06);
        strand(2, "Copper", 224, 10, .047);
        int texture = texture();
        JSONArray materials = new JSONArray();
        materials.put(
                obj(
                        "pbrMetallicRoughness",
                        obj(
                                "baseColorTexture",
                                obj("index", 0),
                                "metallicFactor",
                                .32,
                                "roughnessFactor",
                                .37)));
        materials.put(
                obj(
                        "pbrMetallicRoughness",
                        obj(
                                "baseColorFactor",
                                array(.98, .96, 1, 1),
                                "metallicFactor",
                                .1,
                                "roughnessFactor",
                                .56)));
        materials.put(
                obj(
                        "pbrMetallicRoughness",
                        obj(
                                "baseColorFactor",
                                array(1, .51, .18, 1),
                                "metallicFactor",
                                .28,
                                "roughnessFactor",
                                .48)));
        JSONObject root =
                obj(
                        "asset",
                        obj("version", "2.0", "generator", "TouchSensor KnotExample"),
                        "scenes",
                        new JSONArray().put(obj("nodes", new JSONArray().put(0).put(1).put(2))),
                        "scene",
                        0,
                        "nodes",
                        nodes,
                        "meshes",
                        meshes,
                        "materials",
                        materials,
                        "images",
                        new JSONArray().put(obj("bufferView", texture, "mimeType", "image/png")),
                        "textures",
                        new JSONArray().put(obj("source", 0)),
                        "buffers",
                        new JSONArray().put(obj("byteLength", body.position())),
                        "bufferViews",
                        views,
                        "accessors",
                        accessors);
        return finish(root);
    }

    byte[] finish(JSONObject root) {
        byte[] raw = root.toString().getBytes(StandardCharsets.UTF_8);
        int length = 28 + aligned(raw.length) + body.position();
        ByteBuffer b = ByteBuffer.allocate(length).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(0x46546c67)
                .putInt(2)
                .putInt(length)
                .putInt(aligned(raw.length))
                .putInt(0x4e4f534a)
                .put(raw);
        while ((b.position() & 3) != 0) b.put((byte) 32);
        b.putInt(body.position()).putInt(0x004e4942).put(body.array(), 0, body.position());
        return b.array();
    }

    static String project() {
        return """
{
  "format":"TouchSensorProject","version":2,"name":"Gyro Knot",
  "settings":{"width":1080,"height":1080,"fps":30,"durationUnit":"FRAMES","durationFrames":180},
  "selectedNodeId":"gyro",
  "graph":{"previewId":"out","outputId":"out","nodes":[
    {"id":"time","type":"MATH_TIMELINE","name":"Time","x":20,"y":0},
    {"id":"gyro","type":"MATH_GYRO","name":"Tilt","values":[0,1,80,0,0,0],"x":20,"y":164},
    {"id":"model","type":"GEO_GLB","name":"Knot","uri":"content://studio/gyro-knot.glb","label":"gyro-knot.glb","x":258,"y":52,
      "values":[0,1,3.8,0,0,0],
      "bindings":{"3":"18 * sin(Time.seconds * pi / 3) + Tilt.pitch",
                  "4":"Time.seconds * 60 + Tilt.roll","5":"Tilt.yaw + Time.seconds * 60"}},
    {"id":"camera","type":"GEO_RENDER","name":"Camera","x":490,"y":52,
      "values":[0,0,0,6.45,0,0,0,41,5,0,0.31,-34,41,0.043,0.034,0.098,1]},
    {"id":"out","type":"OUTPUT","name":"Output","x":722,"y":52}
  ],"connections":[{"from":"model","to":"camera","input":0},{"from":"camera","to":"out","input":0}]}
}
""";
    }

    static void save() throws Exception {
        byte[] binary = new KnotExample().model();
        try (OutputStream output = Files.newOutputStream(Path.of(path))) {
            PortableProject.write(
                    output,
                    project(),
                    new PortableProject.Source() {
                        public InputStream open(String ref, boolean lut) {
                            ok(ref.equals(uri) && !lut, "unexpected dependency");
                            return new ByteArrayInputStream(binary);
                        }

                        public String name(String key) {
                            return "gyro-knot.glb";
                        }

                        public String mime(String key) {
                            return "model/gltf-binary";
                        }
                    },
                    (i, n, k) -> {});
        }
    }

    record Loaded(Context ctx, String project) {}

    static Loaded load() throws Exception {
        File temp = Files.createTempDirectory("gyro-knot").toFile();
        try {
            PortableProject.Saved saved;
            try (InputStream input = Files.newInputStream(Path.of(path))) {
                saved = PortableProject.read(input, temp, (i, n, b) -> {});
            }
            TextProject scene = TextProject.read(saved.project());
            String mapped = scene.document.find("model").uri;
            ok(
                    mapped.startsWith("content://" + PortableProject.AUTHORITY + "/")
                            && !mapped.equals(uri),
                    "relink");
            ContentResolver resolver =
                    new ContentResolver(
                            mapped, Files.readAllBytes(new File(saved.dir(), "0").toPath()));
            Context context =
                    new Context() {
                        public ContentResolver getContentResolver() {
                            return resolver;
                        }
                    };
            GlbModel model = GlbModel.load(context, mapped, true);
            var first = new DeliveryInputs.Versions(obj(mapped, "media/123/456"));
            var second = new DeliveryInputs.Versions(obj(mapped, "media/123/457"));
            GlbModel verified = GlbModel.load(context, mapped, false, first);
            ok(verified != model, "unverified GLB");
            ok(GlbModel.load(context, mapped, false, first) == verified, "verified GLB cache");
            ok(
                    GlbModel.load(context, mapped, false, second) != verified,
                    "same-address GLB replacement");
            ok(
                    model.names().length == 4 && model.names()[2].contains("Porcelain"),
                    "object hierarchy");
            System.out.println("PASS GLB restore · " + model.describe());
            return new Loaded(context, saved.project());
        } finally {
            try (var files = Files.walk(temp.toPath())) {
                files.sorted(Comparator.reverseOrder()).forEach(f -> f.toFile().delete());
            }
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("--save")) save();
        load();
    }
}
