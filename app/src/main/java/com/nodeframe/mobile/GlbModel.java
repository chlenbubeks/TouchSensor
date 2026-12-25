package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import org.json.*;

import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Static glTF 2.0 scenes in a self-contained GLB. No resolution of external URLs. */
final class GlbModel {
    private static final int GLTF = 0x46546C67, JSON = 0x4E4F534A, BIN = 0x004E4942;
    private static final int POSITION_LIMIT = GeoScene.MAX_VERTICES,
            INDEX_LIMIT = GeoScene.MAX_TRIANGLES * 3;
    private static final LinkedHashMap<String, GlbModel> cache = new LinkedHashMap<>(4, .75f, true);
    private final List<List<GeoScene.Mesh>> parts = new ArrayList<>();
    private final List<String> labels = new ArrayList<>();
    private final List<GeoScene.Mesh> all = new ArrayList<>();
    private int vertices, indices;

    interface ImageDecoder {
        GeoSurface.Texture decode(
                byte[] bytes, int offset, int length, int wrapS, int wrapT, boolean nearest)
                throws IOException;
    }

    private static IOException bad() {
        return new IOException(tr("Invalid binary glTF 2.0 scene", "Повреждённая сцена GLB 2.0"));
    }

    private static IOException complex() {
        return new IOException(
                tr(
                        "GLB exceeds the scene budget (60k vertices, 90k triangles, 128 meshes or"
                                + " texture memory).",
                        "GLB превышает лимиты сцены (60 тыс. вершин, 90 тыс. треугольников, 128"
                                + " сеток или память текстур)."));
    }

    static IOException unsupported() {
        return new IOException(
                tr(
                        "Use a static GLB 2.0 with triangles and embedded PNG/JPEG. Unpack Draco,"
                                + " Meshopt and external resources first.",
                        "Нужен статический GLB 2.0 с треугольниками и встроенными PNG/JPEG."
                                + " Распакуй Draco, Meshopt и вложи внешние ресурсы."));
    }

    static GlbModel load(Context context, String path, boolean reload) throws IOException {
        return load(context, path, reload, DeliveryInputs.Versions.UNCHECKED);
    }

    static GlbModel load(
            Context context, String path, boolean reload, DeliveryInputs.Versions versions)
            throws IOException {
        String key = versions.key(path);
        synchronized (cache) {
            if (!reload && cache.containsKey(key)) return cache.get(key);
        }
        Uri uri = Uri.parse(path);
        if (!"content".equals(uri.getScheme())) throw bad();
        try (InputStream stream = context.getContentResolver().openInputStream(uri)) {
            if (stream == null) throw bad();
            long[] budget = {Math.min(10L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 40)};
            GlbModel model =
                    read(
                            stream,
                            (bytes, offset, len, s, t, n) -> {
                                BitmapFactory.Options options = new BitmapFactory.Options();
                                options.inJustDecodeBounds = true;
                                BitmapFactory.decodeByteArray(bytes, offset, len, options);
                                long area = (long) options.outWidth * options.outHeight;
                                if (options.outWidth < 1 || options.outHeight < 1) throw bad();
                                if (area > budget[0]
                                        || options.outWidth > 8192
                                        || options.outHeight > 8192) throw complex();
                                budget[0] -= area;
                                options.inJustDecodeBounds = false;
                                options.inScaled = false;
                                options.inPreferredConfig = Bitmap.Config.ARGB_8888;
                                Bitmap image =
                                        BitmapFactory.decodeByteArray(bytes, offset, len, options);
                                if (image == null) throw bad();
                                try {
                                    return new GeoSurface.Texture(
                                            image.getWidth(),
                                            image.getHeight(),
                                            LayerWarp.read(image),
                                            s,
                                            t,
                                            n);
                                } finally {
                                    image.recycle();
                                }
                            });
            synchronized (cache) {
                cache.put(key, model);
                while (cache.size() > 2) cache.remove(cache.keySet().iterator().next());
            }
            return model;
        } catch (OutOfMemoryError tooLarge) {
            throw complex();
        }
    }

    String[] names() {
        String[] labels = new String[parts.size() + 1];
        labels[0] = tr("All objects", "Все объекты");
        for (int i = 1; i < labels.length; i++) labels[i] = i + " · " + this.labels.get(i - 1);
        return labels;
    }

    String describe() {
        return String.format(
                Locale.ROOT,
                "%d %s  ·  %d △  ·  %d %s",
                vertices,
                tr("vertices", "вершин"),
                indices / 3,
                labels.size(),
                tr("objects", "объектов"));
    }

    GeoScene scene(GraphDocument.Step step) {
        int index = Math.round(step.safeValue(0));
        GeoScene scene =
                new GeoScene(index > 0 && index <= parts.size() ? parts.get(index - 1) : all);
        GeoScene.Bounds b = scene.bounds();
        if (step.safeValue(1) >= .5) {
            double d =
                    Math.max(
                            b.maxX() - b.minX(),
                            Math.max(b.maxY() - b.minY(), b.maxZ() - b.minZ()));
            double scale = Math.max(.00001, step.safeValue(2)) / Math.max(.000001, d);
            scene =
                    scene.transform(
                            -(b.minX() + b.maxX()) * .5 * scale,
                            -(b.minY() + b.maxY()) * .5 * scale,
                            -(b.minZ() + b.maxZ()) * .5 * scale,
                            0,
                            0,
                            0,
                            scale,
                            scale,
                            scale);
        }
        return scene.transform(
                step.safeValue(6),
                step.safeValue(7),
                step.safeValue(8),
                Math.toRadians(step.safeValue(3) % 360),
                Math.toRadians(step.safeValue(4) % 360),
                Math.toRadians(step.safeValue(5) % 360),
                1,
                1,
                1);
    }

    static GlbModel read(InputStream stream, ImageDecoder decoder) throws IOException {
        DataInputStream in = new DataInputStream(new BufferedInputStream(stream));
        try {
            if (le(in) != GLTF || le(in) != 2) throw bad();
            int total = le(in);
            if (total < 32) throw bad();
            if (total > Math.min(96L << 20, Runtime.getRuntime().maxMemory() / 4)) throw complex();
            byte[] metadata = null, blob = null;
            for (int offset = 12; offset < total; ) {
                int n = le(in), type = le(in);
                if (n < 0 || (n & 3) != 0 || n > total - offset - 8) throw bad();
                if (offset == 12 && type != JSON) throw bad();
                if (type == JSON) {
                    if (n > 8 << 20 || metadata != null) throw complex();
                    in.readFully(metadata = new byte[n]);
                } else if (type == BIN) {
                    if (blob != null) throw bad();
                    in.readFully(blob = new byte[n]);
                } else {
                    int left = n;
                    while (left > 0) {
                        int skipped = in.skipBytes(left);
                        if (skipped <= 0) throw bad();
                        left -= skipped;
                    }
                }
                offset += 8 + n;
            }
            if (metadata == null || blob == null) throw unsupported();
            String source = new String(metadata, StandardCharsets.UTF_8);
            int depth = 0;
            boolean quote = false;
            for (int i = 0; i < source.length(); i++) {
                char c = source.charAt(i);
                if (quote && c == '\\') {
                    i++;
                    continue;
                }
                if (c == '"') quote = !quote;
                if (!quote) {
                    if (c == '[' || c == '{') depth++;
                    if (c == ']' || c == '}') depth--;
                    if (depth > 64) throw bad();
                }
            }
            JSONObject root = new JSONObject(source);
            return new Reader(root, blob, decoder).build();
        } catch (JSONException | RuntimeException | EOFException malformed) {
            throw bad();
        }
    }

    private static int le(DataInputStream stream) throws IOException {
        return Integer.reverseBytes(stream.readInt());
    }

    private record View(int base, int length, int stride) {}

    private record Attribute(float[] data, int count, int components) {}

    private static final class Reader {
        final JSONObject root;
        final byte[] bytes;
        final ByteBuffer buf;
        final ImageDecoder decoder;
        final GlbModel model = new GlbModel();
        final Map<Integer, GeoSurface.Texture> textures = new HashMap<>();
        final Set<Integer> visited = new HashSet<>();

        Reader(JSONObject root, byte[] bytes, ImageDecoder decoder) {
            this.root = root;
            this.bytes = bytes;
            this.decoder = decoder;
            buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        }

        JSONObject item(String key, int index) throws IOException {
            JSONArray list = root.optJSONArray(key);
            if (index < 0
                    || list == null
                    || index >= list.length()
                    || list.optJSONObject(index) == null) throw bad();
            return list.optJSONObject(index);
        }

        View view(int index) throws IOException {
            JSONObject o = item("bufferViews", index);
            if (o.optInt("buffer", -1) != 0
                    || o.optJSONObject("extensions") != null
                            && o.optJSONObject("extensions").has("EXT_meshopt_compression"))
                throw unsupported();
            int offset = o.optInt("byteOffset"),
                    length = o.optInt("byteLength", -1),
                    stride = o.optInt("byteStride");
            if (offset < 0
                    || length <= 0
                    || offset > bytes.length - length
                    || stride < 0
                    || stride > 252) throw bad();
            return new View(offset, length, stride);
        }

        private static int size(int component) throws IOException {
            return switch (component) {
                case 5120, 5121 -> 1;
                case 5122, 5123 -> 2;
                case 5125, 5126 -> 4;
                default -> throw unsupported();
            };
        }

        private float component(int p, int type, boolean norm) throws IOException {
            double value =
                    switch (type) {
                        case 5120 -> norm ? Math.max(-1, bytes[p] / 127f) : bytes[p];
                        case 5121 -> (bytes[p] & 255) / (norm ? 255. : 1.);
                        case 5122 ->
                                norm ? Math.max(-1, buf.getShort(p) / 32767f) : buf.getShort(p);
                        case 5123 -> (buf.getShort(p) & 65535) / (norm ? 65535. : 1.);
                        case 5125 -> (buf.getInt(p) & 0xffffffffL) / (norm ? 4294967295. : 1.);
                        case 5126 -> buf.getFloat(p);
                        default -> throw bad();
                    };
            if (!Double.isFinite(value) || Math.abs(value) > 1e9) throw bad();
            return (float) value;
        }

        private int checked(View v, int offset, int count, int width) throws IOException {
            int stride = v.stride == 0 ? width : v.stride;
            if (offset < 0 || width > stride || offset + (count - 1L) * stride + width > v.length)
                throw bad();
            return stride;
        }

        Attribute attribute(int index, int components, boolean indices) throws IOException {
            JSONObject acc = item("accessors", index);
            int type = acc.optInt("componentType", -1),
                    n = acc.optInt("count", -1),
                    sz = size(type);
            int vector =
                    switch (acc.optString("type")) {
                        case "SCALAR" -> 1;
                        case "VEC2" -> 2;
                        case "VEC3" -> 3;
                        case "VEC4" -> 4;
                        default -> throw unsupported();
                    };
            boolean norm = acc.optBoolean("normalized");
            if ((components == 0 ? vector < 3 : components != vector)
                    || n < 1
                    || indices && (norm || type != 5121 && type != 5123 && type != 5125))
                throw bad();
            if (n > (indices ? INDEX_LIMIT : POSITION_LIMIT)) throw complex();
            float[] data = new float[n * vector];
            if (acc.has("bufferView")) {
                View view = view(acc.optInt("bufferView", -1));
                int offset = acc.optInt("byteOffset");
                int stride = checked(view, offset, n, vector * sz);
                for (int i = 0, k = 0; i < n; i++)
                    for (int j = 0; j < vector; j++)
                        data[k++] = component(view.base + offset + i * stride + j * sz, type, norm);
            }
            if (acc.has("sparse")) {
                JSONObject sparse = acc.optJSONObject("sparse");
                int count = sparse.optInt("count", -1);
                if (count < 1 || count > n) throw bad();
                JSONObject ids = sparse.optJSONObject("indices"),
                        values = sparse.optJSONObject("values");
                View a = view(ids.optInt("bufferView", -1)),
                        b = view(values.optInt("bufferView", -1));
                int ai = ids.optInt("byteOffset"),
                        bi = values.optInt("byteOffset"),
                        num = ids.optInt("componentType");
                if (num != 5121 && num != 5123 && num != 5125) throw bad();
                int strideA = checked(a, ai, count, size(num)),
                        strideB = checked(b, bi, count, vector * sz),
                        prev = -1;
                for (int i = 0; i < count; i++) {
                    int id = (int) component(a.base + ai + strideA * i, num, false);
                    if (id <= prev || id >= n) throw bad();
                    prev = id;
                    for (int j = 0; j < vector; j++)
                        data[id * vector + j] =
                                component(b.base + bi + strideB * i + j * sz, type, norm);
                }
            }
            return new Attribute(data, n, vector);
        }

        GlbModel build() throws IOException {
            if (!item("buffers", 0).optString("uri").isEmpty()
                    || root.optJSONArray("buffers").length() != 1) throw unsupported();
            int length = item("buffers", 0).optInt("byteLength", -1);
            if (length <= 0 || length > bytes.length || length < bytes.length - 3) throw bad();
            if (root.optJSONObject("asset") == null
                    || !root.optJSONObject("asset").optString("version").equals("2.0"))
                throw unsupported();
            JSONArray required = root.optJSONArray("extensionsRequired");
            for (int i = 0; required != null && i < required.length(); i++) {
                String ext = required.optString(i);
                if (!ext.equals("KHR_materials_unlit")
                        && !ext.equals("KHR_texture_transform")
                        && !ext.equals("KHR_mesh_quantization")) throw unsupported();
            }
            JSONArray scenes = root.optJSONArray("scenes"), nodes = root.optJSONArray("nodes");
            if (scenes != null && scenes.length() > 0) {
                JSONArray initial = item("scenes", root.optInt("scene")).optJSONArray("nodes");
                for (int i = 0; initial != null && i < initial.length(); i++)
                    visit(initial.optInt(i, -1), identity(), 0);
            } else if (nodes != null) {
                if (nodes.length() > 4096) throw complex();
                Set<Integer> children = new HashSet<>();
                for (int i = 0; i < nodes.length(); i++) {
                    JSONArray targets = item("nodes", i).optJSONArray("children");
                    for (int j = 0; targets != null && j < targets.length(); j++)
                        children.add(targets.optInt(j, -1));
                }
                for (int i = 0; i < nodes.length(); i++)
                    if (!children.contains(i)) visit(i, identity(), 0);
            } else {
                JSONArray meshes = root.optJSONArray("meshes");
                if (meshes == null) throw bad();
                for (int i = 0; i < meshes.length(); i++) mesh(i, "", identity());
            }
            if (model.all.isEmpty()) throw bad();
            return model;
        }

        void visit(int nodeIndex, double[] parent, int depth) throws IOException {
            if (depth > 80 || visited.size() > 4096) throw complex();
            if (!visited.add(nodeIndex)) throw bad();
            JSONObject node = item("nodes", nodeIndex);
            double[] m = multiply(parent, local(node));
            if (node.has("mesh")) mesh(node.optInt("mesh", -1), node.optString("name"), m);
            JSONArray children = node.optJSONArray("children");
            for (int i = 0; children != null && i < children.length(); i++)
                visit(children.optInt(i, -1), m, depth + 1);
        }

        static double[] identity() {
            return new double[] {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
        }

        static double[] multiply(double[] a, double[] b) throws IOException {
            double[] c = new double[16];
            for (int r = 0; r < 4; r++)
                for (int col = 0; col < 4; col++) {
                    for (int k = 0; k < 4; k++) c[r + col * 4] += a[r + k * 4] * b[k + col * 4];
                    if (!Double.isFinite(c[r + col * 4]) || Math.abs(c[r + col * 4]) > 1e10)
                        throw bad();
                }
            return c;
        }

        static double[] array(JSONObject o, String key, double... fallback) throws IOException {
            if (o == null || !o.has(key)) return fallback;
            JSONArray a = o.optJSONArray(key);
            if (a == null || a.length() != fallback.length) throw bad();
            for (int i = 0; i < fallback.length; i++) {
                fallback[i] = a.optDouble(i, Double.NaN);
                if (!Double.isFinite(fallback[i])) throw bad();
            }
            return fallback;
        }

        static double[] local(JSONObject node) throws IOException {
            if (node.has("matrix")) return array(node, "matrix", identity());
            double[] t = array(node, "translation", 0, 0, 0),
                    q = array(node, "rotation", 0, 0, 0, 1),
                    s = array(node, "scale", 1, 1, 1);
            double x = q[0], y = q[1], z = q[2], w = q[3], f = 2 / (x * x + y * y + z * z + w * w);
            return new double[] {
                s[0] * (1 - f * (y * y + z * z)),
                s[0] * f * (x * y + w * z),
                s[0] * f * (x * z - w * y),
                0,
                s[1] * f * (x * y - w * z),
                s[1] * (1 - f * (x * x + z * z)),
                s[1] * f * (y * z + w * x),
                0,
                s[2] * f * (x * z + w * y),
                s[2] * f * (y * z - w * x),
                s[2] * (1 - f * (x * x + y * y)),
                0,
                t[0],
                t[1],
                t[2],
                1
            };
        }

        void mesh(int index, String name, double[] world) throws IOException {
            JSONObject mesh = item("meshes", index);
            String label = name.isEmpty() ? mesh.optString("name", "Mesh " + index) : name;
            JSONArray primitives = mesh.optJSONArray("primitives");
            if (primitives == null || primitives.length() == 0) throw bad();
            ArrayList<GeoScene.Mesh> list = new ArrayList<>();
            for (int i = 0; i < primitives.length(); i++) {
                if (model.all.size() + list.size() >= GeoScene.MAX_MESHES) throw complex();
                list.add(primitive(primitives.optJSONObject(i), world));
            }
            model.parts.add(list);
            model.all.addAll(list);
            model.labels.add(label);
        }

        private int[] triangles(JSONObject part, int vertexCount) throws IOException {
            int mode = part.optInt("mode", 4);
            if (mode != 4 && mode != 5 && mode != 6) throw unsupported();
            Attribute ids =
                    part.has("indices") ? attribute(part.optInt("indices", -1), 1, true) : null;
            int length = ids == null ? vertexCount : ids.count();
            if (length < 3 || mode == 4 && length % 3 != 0) throw bad();
            int count = mode == 4 ? length : (length - 2) * 3;
            if (model.indices + count > INDEX_LIMIT) throw complex();
            model.indices += count;
            int[] triangles = new int[count];
            for (int k = 0; k < count; k++) {
                int i = k / 3, j = k % 3;
                int v =
                        mode == 4
                                ? k
                                : mode == 5
                                        ? i + ((i % 2 == 0 || j == 2) ? j : 1 - j)
                                        : j == 0 ? 0 : i + j;
                int id = ids == null ? v : (int) ids.data[v];
                if (id < 0 || id >= vertexCount) throw bad();
                triangles[k] = id;
            }
            return triangles;
        }

        GeoScene.Mesh primitive(JSONObject p, double[] m) throws IOException {
            JSONObject attrs = p.optJSONObject("attributes");
            if (attrs == null || !attrs.has("POSITION")) throw unsupported();
            Attribute position = attribute(attrs.optInt("POSITION", -1), 3, false);
            int n = position.count;
            if (model.vertices + n > POSITION_LIMIT) throw complex();
            model.vertices += n;
            int[] indices = triangles(p, n);
            float[] xyz = position.data;
            for (int i = 0; i < xyz.length; i += 3) {
                double x = xyz[i], y = xyz[i + 1], z = xyz[i + 2];
                for (int j = 0; j < 3; j++)
                    xyz[i + j] = GeoScene.world(x * m[j] + y * m[4 + j] + z * m[8 + j] + m[12 + j]);
            }
            double[] cof = new double[9];
            for (int c = 0; c < 3; c++) {
                int a = (c + 1) % 3 * 4, b = (c + 2) % 3 * 4;
                for (int r = 0; r < 3; r++)
                    cof[c * 3 + r] =
                            m[a + (r + 1) % 3] * m[b + (r + 2) % 3]
                                    - m[a + (r + 2) % 3] * m[b + (r + 1) % 3];
            }
            boolean negative = cof[0] * m[0] + cof[1] * m[1] + cof[2] * m[2] < 0;
            if (negative)
                for (int i = 0; i < indices.length; i += 3) {
                    int swap = indices[i + 2];
                    indices[i + 2] = indices[i + 1];
                    indices[i + 1] = swap;
                }
            float[] normals = new float[xyz.length];
            if (attrs.has("NORMAL")) {
                Attribute normal = attribute(attrs.optInt("NORMAL", -1), 3, false);
                if (normal.count != n) throw bad();
                for (int i = 0; i < normals.length; i += 3)
                    for (int j = 0; j < 3; j++)
                        normals[i + j] =
                                (float)
                                        ((negative ? -1 : 1)
                                                * (normal.data[i] * cof[j]
                                                        + normal.data[i + 1] * cof[j + 3]
                                                        + normal.data[i + 2] * cof[j + 6]));
            } else
                for (int i = 0; i < indices.length; i += 3) {
                    int a = indices[i] * 3, b = indices[i + 1] * 3, c = indices[i + 2] * 3;
                    for (int j = 0; j < 3; j++) {
                        int u = (j + 1) % 3, v = (j + 2) % 3;
                        float k =
                                (xyz[b + u] - xyz[a + u]) * (xyz[c + v] - xyz[a + v])
                                        - (xyz[b + v] - xyz[a + v]) * (xyz[c + u] - xyz[a + u]);
                        normals[a + j] += k;
                        normals[b + j] += k;
                        normals[c + j] += k;
                    }
                }
            for (int i = 0; i < normals.length; i += 3) {
                double d = Math.hypot(normals[i], Math.hypot(normals[i + 1], normals[i + 2]));
                if (d > 0) for (int j = 0; j < 3; j++) normals[i + j] /= d;
                else normals[i + 2] = 1;
            }
            JSONObject material =
                    p.has("material")
                            ? item("materials", p.optInt("material", -1))
                            : new JSONObject();
            JSONObject pbr = material.optJSONObject("pbrMetallicRoughness");
            if (pbr == null) pbr = new JSONObject();
            double[] color = array(pbr, "baseColorFactor", 1, 1, 1, 1),
                    emission = array(material, "emissiveFactor", 0, 0, 0);
            int mode =
                    switch (material.optString("alphaMode", "OPAQUE")) {
                        case "MASK" -> 1;
                        case "BLEND" -> 2;
                        case "OPAQUE" -> 0;
                        default -> throw bad();
                    };
            float[] fields = new float[n * GeoSurface.STRIDE];
            Arrays.fill(fields, 1);
            if (attrs.has("COLOR_0")) {
                Attribute a = attribute(attrs.optInt("COLOR_0", -1), 0, false);
                if (a.count != n) throw bad();
                for (int i = 0; i < n; i++)
                    System.arraycopy(
                            a.data,
                            i * a.components,
                            fields,
                            i * GeoSurface.STRIDE + 2,
                            a.components);
            }
            GeoSurface.Texture texture = null;
            JSONObject image = pbr.optJSONObject("baseColorTexture");
            if (image != null) {
                texture = texture(image.optInt("index", -1));
                int set = image.optInt("texCoord");
                JSONObject ext = image.optJSONObject("extensions");
                JSONObject shift = ext == null ? null : ext.optJSONObject("KHR_texture_transform");
                if (shift != null) set = shift.optInt("texCoord", set);
                Attribute uv = attribute(attrs.optInt("TEXCOORD_" + set, -1), 2, false);
                if (uv.count != n) throw bad();
                double[] offset = array(shift, "offset", 0, 0), scale = array(shift, "scale", 1, 1);
                double angle = shift == null ? 0 : shift.optDouble("rotation", 0);
                double c = Math.cos(angle), s = Math.sin(angle);
                for (int i = 0; i < n; i++) {
                    double u = uv.data[2 * i] * scale[0], v = uv.data[2 * i + 1] * scale[1];
                    fields[GeoSurface.STRIDE * i] = (float) (offset[0] + u * c - v * s);
                    fields[GeoSurface.STRIDE * i + 1] = (float) (offset[1] + u * s + v * c);
                }
            }
            JSONObject extensions = material.optJSONObject("extensions");
            GeoSurface surface =
                    new GeoSurface(
                            fields,
                            texture,
                            (float) color[3],
                            (float) material.optDouble("alphaCutoff", .5),
                            mode,
                            extensions != null && extensions.has("KHR_materials_unlit"),
                            material.optBoolean("doubleSided"),
                            (float) pbr.optDouble("metallicFactor", 1),
                            (float) pbr.optDouble("roughnessFactor", 1),
                            new float[] {
                                (float) emission[0], (float) emission[1], (float) emission[2]
                            });
            return GeoScene.imported(
                    xyz,
                    normals,
                    indices,
                    new float[] {(float) color[0], (float) color[1], (float) color[2]},
                    surface);
        }

        GeoSurface.Texture texture(int id) throws IOException {
            GeoSurface.Texture found = textures.get(id);
            if (found != null) return found;
            JSONObject t = item("textures", id);
            JSONObject image = item("images", t.optInt("source", -1));
            if (image.has("uri")
                    || !image.has("bufferView")
                    || !Arrays.asList("image/png", "image/jpeg")
                            .contains(image.optString("mimeType"))) throw unsupported();
            JSONObject sampler =
                    t.has("sampler") ? item("samplers", t.optInt("sampler", -1)) : new JSONObject();
            View bytesView = view(image.optInt("bufferView", -1));
            GeoSurface.Texture decoded =
                    decoder.decode(
                            bytes,
                            bytesView.base,
                            bytesView.length,
                            sampler.optInt("wrapS", 10497),
                            sampler.optInt("wrapT", 10497),
                            sampler.optInt("magFilter", 9729) == 9728);
            textures.put(id, decoded);
            return decoded;
        }
    }
}
