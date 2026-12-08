package com.nodeframe.mobile;

import android.graphics.Bitmap;

import java.util.Arrays;

/** Projects and rasterizes opaque triangle meshes into a TOP with a possibly transparent background. */
final class GeoRenderer {
    private static final double NEAR = .01;
    private static final int MAX_EDGE = 4096;
    private static final int MAX_PIXELS = 8_388_608;
    private static final int CLIP_PLANES = 5;
    private static final int MAX_POLYGON = 3 + CLIP_PLANES;
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 DEFAULT_EYE = new Vec3(4, 3, 6);

    private GeoRenderer() { }

    static Bitmap render(GeoScene scene, GraphDocument.Step settings, int width, int height) {
        int w = Math.max(1, width);
        int h = Math.max(1, height);
        long pixelBudget = Math.min(MAX_PIXELS, Math.max(1_048_576, Runtime.getRuntime().maxMemory() / 24));
        double scale = Math.min(Math.min(1, MAX_EDGE / (double) Math.max(w, h)),
                Math.sqrt(pixelBudget / ((double) w * h)));
        w = Math.max(1, (int) Math.floor(w * scale));
        h = Math.max(1, (int) Math.floor(h * scale));
        int color = background(settings);
        if (scene == null || scene.meshes().isEmpty()) {
            Bitmap result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            if (color != 0) result.eraseColor(color);
            return result;
        }

        Camera camera = new Camera(scene.bounds(), settings, w, h);
        Rasterizer raster = new Rasterizer(camera, w, h, color);
        boolean wireframe = value(settings, 9, 0) >= .5;
        for (GeoScene.Mesh mesh : scene.meshes()) {
            raster.mesh(mesh, wireframe, false);
        }
        if (wireframe) {
            for (GeoScene.Mesh mesh : scene.meshes()) {
                raster.mesh(mesh, false, true);
            }
        }
        return Bitmap.createBitmap(raster.colors, w, h, Bitmap.Config.ARGB_8888);
    }

    private static int background(GraphDocument.Step settings) {
        int alpha = channel(value(settings, 16, 0));
        if (alpha == 0) return 0;
        return alpha << 24 | channel(value(settings, 13, 0)) << 16
                | channel(value(settings, 14, 0)) << 8 | channel(value(settings, 15, 0));
    }

    private static double value(GraphDocument.Step settings, int index, double fallback) {
        if (settings == null || index >= settings.valueCount()) return fallback;
        double value = settings.safeValue(index);
        return Double.isFinite(value) ? value : fallback;
    }

    private static double limit(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private static int channel(double value) {
        return (int) Math.round(limit(value, 0, 1) * 255);
    }

    private record Vec3(double x, double y, double z) {
        Vec3 subtract(Vec3 other) { return new Vec3(x - other.x, y - other.y, z - other.z); }

        Vec3 add(Vec3 other) { return new Vec3(x + other.x, y + other.y, z + other.z); }

        Vec3 scale(double factor) { return new Vec3(x * factor, y * factor, z * factor); }

        Vec3 cross(Vec3 other) {
            return new Vec3(y * other.z - z * other.y, z * other.x - x * other.z, x * other.y - y * other.x);
        }

        double length() { return Math.sqrt(x * x + y * y + z * z); }

        Vec3 unit() { return scale(1d / length()); }
    }

    private static final class Camera {
        final boolean orthographic;
        final Vec3 eye;
        final Vec3 forward;
        final Vec3 right;
        final Vec3 up;
        final Vec3 light;
        final double ambient;
        final double halfX;
        final double halfY;

        Camera(GeoScene.Bounds bounds, GraphDocument.Step settings, int width, int height) {
            orthographic = value(settings, 0, 0) >= .5;
            double aspect = width / (double) height;
            double fov = Math.toRadians(limit(value(settings, 7, 45), 5, 160));
            double halfFovTangent = Math.tan(fov * .5);
            halfY = orthographic ? limit(value(settings, 8, 6), .01, 1e8) * .5 : halfFovTangent;
            halfX = halfY * aspect;
            Vec3 target;
            if (settings == null) {
                double dx = (double) bounds.maxX() - bounds.minX();
                double dy = (double) bounds.maxY() - bounds.minY();
                double dz = (double) bounds.maxZ() - bounds.minZ();
                target = new Vec3((double) bounds.minX() + dx * .5, (double) bounds.minY() + dy * .5,
                        (double) bounds.minZ() + dz * .5);
                double radius = Math.sqrt(dx * dx + dy * dy + dz * dz) * .5;
                double halfSmallFov = Math.atan(halfFovTangent * Math.min(1, aspect));
                double distance = Math.max(1, 1.12 * radius / Math.sin(halfSmallFov));
                eye = target.add(DEFAULT_EYE.unit().scale(distance));
            } else {
                eye = new Vec3(value(settings, 1, 4), value(settings, 2, 3), value(settings, 3, 6));
                target = new Vec3(value(settings, 4, 0), value(settings, 5, 0), value(settings, 6, 0));
            }
            Vec3 direction = target.subtract(eye);
            forward = direction.length() < 1e-9 ? new Vec3(0, 0, -1) : direction.unit();
            Vec3 horizontal = forward.cross(UP);
            right = horizontal.length() < 1e-9 ? forward.cross(new Vec3(0, 0, 1)).unit() : horizontal.unit();
            up = right.cross(forward);
            ambient = limit(value(settings, 10, .25), 0, 1);
            double azimuth = Math.toRadians(value(settings, 11, 35) % 360);
            double elevation = Math.toRadians(limit(value(settings, 12, 50), -90, 90));
            light = new Vec3(Math.sin(azimuth) * Math.cos(elevation), Math.sin(elevation),
                    Math.cos(azimuth) * Math.cos(elevation));
        }

        void transform(GeoScene.Mesh mesh, int vertex, Vertex out) {
            double x = mesh.position(vertex, 0) - eye.x;
            double y = mesh.position(vertex, 1) - eye.y;
            double z = mesh.position(vertex, 2) - eye.z;
            out.x = x * right.x + y * right.y + z * right.z;
            out.y = x * up.x + y * up.y + z * up.z;
            out.z = x * forward.x + y * forward.y + z * forward.z;
            double diffuse = mesh.normal(vertex, 0) * light.x + mesh.normal(vertex, 1) * light.y
                    + mesh.normal(vertex, 2) * light.z;
            out.shade = ambient + (1 - ambient) * limit(diffuse, 0, 1);
        }

        double distance(Vertex vertex, int plane) {
            double extent = orthographic ? 1 : vertex.z;
            return switch (plane) {
                case 0 -> vertex.z - NEAR;
                case 1 -> extent * halfX + vertex.x;
                case 2 -> extent * halfX - vertex.x;
                case 3 -> extent * halfY + vertex.y;
                case 4 -> extent * halfY - vertex.y;
                default -> throw new AssertionError(plane);
            };
        }

        int outside(Vertex vertex) {
            int flags = 0;
            for (int plane = 0; plane < CLIP_PLANES; plane++) {
                if (distance(vertex, plane) < 0) flags |= 1 << plane;
            }
            return flags;
        }

        void project(Vertex vertex, ScreenVertex out, int width, int height) {
            double reciprocal = orthographic ? 1 : 1 / vertex.z;
            out.x = (vertex.x * reciprocal / halfX + 1) * width * .5;
            out.y = (1 - vertex.y * reciprocal / halfY) * height * .5;
            out.depth = orthographic ? -vertex.z : reciprocal;
            out.shade = vertex.shade * reciprocal;
        }
    }

    private static final class Vertex {
        double x, y, z, shade;

        void set(Vertex other) {
            x = other.x;
            y = other.y;
            z = other.z;
            shade = other.shade;
        }

        void interpolate(Vertex from, Vertex to, double fraction) {
            x = lerp(from.x, to.x, fraction);
            y = lerp(from.y, to.y, fraction);
            z = lerp(from.z, to.z, fraction);
            shade = lerp(from.shade, to.shade, fraction);
        }
    }

    private static final class ScreenVertex {
        double x, y, depth, shade;
    }

    private static double lerp(double a, double b, double t) { return a + (b - a) * t; }

    private static Vertex[] vertices(int count) {
        Vertex[] result = new Vertex[count];
        Arrays.setAll(result, i -> new Vertex());
        return result;
    }

    private static final class Rasterizer {
        final int[] colors;
        private final float[] depth;
        private final Camera camera;
        private final int width, height;
        private final Vertex[] polygon = vertices(MAX_POLYGON);
        private final Vertex[] clipped = vertices(MAX_POLYGON);
        private final ScreenVertex[] screen = new ScreenVertex[MAX_POLYGON];
        private final Vertex lineStart = new Vertex();
        private final Vertex lineEnd = new Vertex();

        Rasterizer(Camera camera, int width, int height, int background) {
            this.camera = camera;
            this.width = width;
            this.height = height;
            colors = new int[width * height];
            if (background != 0) Arrays.fill(colors, background);
            depth = new float[colors.length];
            Arrays.fill(depth, Float.NEGATIVE_INFINITY);
            Arrays.setAll(screen, i -> new ScreenVertex());
        }

        void mesh(GeoScene.Mesh mesh, boolean depthOnly, boolean wire) {
            Vertex[] transformed = vertices(mesh.vertexCount());
            int[] outside = new int[mesh.vertexCount()];
            for (int i = 0; i < transformed.length; i++) {
                camera.transform(mesh, i, transformed[i]);
                outside[i] = camera.outside(transformed[i]);
            }
            int tint = 0xFF000000 | channel(mesh.red()) << 16 | channel(mesh.green()) << 8 | channel(mesh.blue());
            for (int triangle = 0; triangle < mesh.triangleCount(); triangle++) {
                int a = mesh.index(triangle, 0), b = mesh.index(triangle, 1), c = mesh.index(triangle, 2);
                int aOutside = outside[a], bOutside = outside[b], cOutside = outside[c];
                if ((aOutside & bOutside & cOutside) != 0) continue;
                if (wire) {
                    segment(transformed[a], transformed[b], aOutside, bOutside, tint);
                    segment(transformed[b], transformed[c], bOutside, cOutside, tint);
                    segment(transformed[c], transformed[a], cOutside, aOutside, tint);
                    continue;
                }
                int anyOutside = aOutside | bOutside | cOutside;
                Vertex[] points = polygon;
                int count = 3;
                if (anyOutside == 0) {
                    camera.project(transformed[a], screen[0], width, height);
                    camera.project(transformed[b], screen[1], width, height);
                    camera.project(transformed[c], screen[2], width, height);
                } else {
                    polygon[0].set(transformed[a]);
                    polygon[1].set(transformed[b]);
                    polygon[2].set(transformed[c]);
                    for (int plane = 0; plane < CLIP_PLANES && count >= 3; plane++) {
                        if ((anyOutside & (1 << plane)) == 0) continue;
                        Vertex[] destination = points == polygon ? clipped : polygon;
                        count = clipPolygon(points, count, destination, plane);
                        points = destination;
                    }
                    for (int i = 0; i < count; i++) camera.project(points[i], screen[i], width, height);
                }
                for (int i = 1; i + 1 < count; i++) {
                    triangle(screen[0], screen[i], screen[i + 1], tint, depthOnly);
                }
            }
        }

        private int clipPolygon(Vertex[] from, int count, Vertex[] to, int plane) {
            int written = 0;
            Vertex previous = from[count - 1];
            double before = camera.distance(previous, plane);
            for (int i = 0; i < count; i++) {
                Vertex current = from[i];
                double after = camera.distance(current, plane);
                if ((before < 0 && after > 0) || (before > 0 && after < 0)) {
                    to[written++].interpolate(previous, current, before / (before - after));
                }
                if (after >= 0) to[written++].set(current);
                previous = current;
                before = after;
            }
            return written;
        }

        private void triangle(ScreenVertex a, ScreenVertex b, ScreenVertex c, int tint, boolean depthOnly) {
            double area = edge(a, b, c.x, c.y);
            if (Math.abs(area) < 1e-9) return;
            if (area < 0) {
                ScreenVertex swap = b;
                b = c;
                c = swap;
                area = -area;
            }
            int x0 = Math.max(0, (int) Math.ceil(Math.min(a.x, Math.min(b.x, c.x)) - .5));
            int y0 = Math.max(0, (int) Math.ceil(Math.min(a.y, Math.min(b.y, c.y)) - .5));
            int x1 = Math.min(width - 1, (int) Math.floor(Math.max(a.x, Math.max(b.x, c.x)) - .5));
            int y1 = Math.min(height - 1, (int) Math.floor(Math.max(a.y, Math.max(b.y, c.y)) - .5));
            double dA = b.y - c.y, dB = c.y - a.y, dC = a.y - b.y;
            double invArea = 1 / area;
            for (int y = y0; y <= y1; y++) {
                double wa = edge(b, c, x0 + .5, y + .5);
                double wb = edge(c, a, x0 + .5, y + .5);
                double wc = edge(a, b, x0 + .5, y + .5);
                int pixel = y * width + x0;
                for (int x = x0; x <= x1; x++, pixel++, wa += dA, wb += dB, wc += dC) {
                    if (wa < -1e-7 || wb < -1e-7 || wc < -1e-7) continue;
                    double z = (wa * a.depth + wb * b.depth + wc * c.depth) * invArea;
                    float storedDepth = (float) z;
                    if (storedDepth <= depth[pixel]) continue;
                    depth[pixel] = storedDepth;
                    if (!depthOnly) {
                        double shade = (wa * a.shade + wb * b.shade + wc * c.shade) * invArea;
                        colors[pixel] = shaded(tint, camera.orthographic ? shade : shade / z);
                    }
                }
            }
        }

        private void segment(Vertex a, Vertex b, int aOutside, int bOutside, int color) {
            if ((aOutside & bOutside) != 0) return;
            double start = 0, end = 1;
            int either = aOutside | bOutside;
            for (int plane = 0; plane < CLIP_PLANES; plane++) {
                if ((either & (1 << plane)) == 0) continue;
                double first = camera.distance(a, plane), second = camera.distance(b, plane);
                double fraction = first / (first - second);
                if (first < 0) start = Math.max(start, fraction);
                else end = Math.min(end, fraction);
            }
            if (start > end) return;
            lineStart.interpolate(a, b, start);
            lineEnd.interpolate(a, b, end);
            ScreenVertex p = screen[0], q = screen[1];
            camera.project(lineStart, p, width, height);
            camera.project(lineEnd, q, width, height);
            double length = Math.max(Math.abs(p.x - q.x), Math.abs(p.y - q.y));
            int steps = Math.max(1, (int) Math.ceil(length));
            for (int i = 0; i <= steps; i++) {
                double fraction = i / (double) steps;
                int x = (int) Math.floor(lerp(p.x, q.x, fraction));
                int y = (int) Math.floor(lerp(p.y, q.y, fraction));
                if (x < 0 || x >= width || y < 0 || y >= height) continue;
                int pixel = y * width + x;
                float z = (float) lerp(p.depth, q.depth, fraction);
                // The line sample and the surface sample may be on opposite sides of the pixel center.
                float bias = camera.orthographic ? (float) (camera.halfY / height * .3)
                        : Math.abs(z) * .003f;
                bias = Math.max(bias, 2 * Math.ulp(z));
                if (z + bias >= depth[pixel]) {
                    colors[pixel] = color;
                    depth[pixel] = Math.max(depth[pixel], z);
                }
            }
        }

        private static double edge(ScreenVertex a, ScreenVertex b, double x, double y) {
            return (b.x - a.x) * (y - a.y) - (b.y - a.y) * (x - a.x);
        }

        private static int shaded(int color, double shade) {
            int red = (int) Math.round(((color >>> 16) & 255) * shade);
            int green = (int) Math.round(((color >>> 8) & 255) * shade);
            int blue = (int) Math.round((color & 255) * shade);
            return 0xFF000000 | red << 16 | green << 8 | blue;
        }
    }
}
