package com.nodeframe.mobile;

import java.util.ArrayList;
import java.util.List;

/** Position deformations over all meshes in a common scene coordinate frame. */
final class GeoDeform {
    private static final int COARSE_TRIANGLE_LIMIT = 128;

    private GeoDeform() { }

    static GeoScene evaluate(GraphDocument.Step step, GeoScene scene) {
        if (scene.meshes().isEmpty()) return scene;
        GeoScene.Bounds bounds = scene.bounds();
        double[] center = {middle(bounds.minX(), bounds.maxX()), middle(bounds.minY(), bounds.maxY()),
                middle(bounds.minZ(), bounds.maxZ())};
        double[] span = {(double) bounds.maxX() - bounds.minX(), (double) bounds.maxY() - bounds.minY(),
                (double) bounds.maxZ() - bounds.minZ()};
        switch (step.type) {
            case GEO_TWIST:
                return twist(scene, center, span, axis(step, 1), radians(step, 720));
            case GEO_BEND:
                return bend(scene, center, span, axis(step, 1), radians(step, 360));
            case GEO_TAPER:
                return taper(scene, center, span, axis(step, 2), limit(step.safeValue(0), 0, 32),
                        limit(step.safeValue(1), 0, 32));
            case GEO_SHEAR:
                return shear(scene, step);
            case GEO_SPHERIZE:
                return spherize(scene, center, limit(step.safeValue(0), 0, 1), limit(step.safeValue(1), 0, 1_000_000));
            default:
                return scene;
        }
    }

    private static GeoScene twist(GeoScene scene, double[] center, double[] span, int axis, double angle) {
        if (angle == 0 || span[axis] == 0) return scene;
        int first = (axis + 1) % 3;
        int second = (axis + 2) % 3;
        return warp(scene, point -> {
            double phase = angle * ((point[axis] - center[axis]) / span[axis]);
            double cos = Math.cos(phase);
            double sin = Math.sin(phase);
            double u = point[first] - center[first];
            double v = point[second] - center[second];
            point[first] = center[first] + cos * u - sin * v;
            point[second] = center[second] + sin * u + cos * v;
        }, false, true);
    }

    private static GeoScene bend(GeoScene scene, double[] center, double[] span, int axis, double angle) {
        if (angle == 0 || span[axis] == 0) return scene;
        int toward = (axis + 1) % 3;
        double radius = span[axis] / angle;
        return warp(scene, point -> {
            double along = point[axis] - center[axis];
            double across = point[toward] - center[toward];
            double phase = angle * (along / span[axis]);
            double ring = radius - across;
            double halfSin = Math.sin(phase * .5);
            point[axis] = center[axis] + ring * Math.sin(phase);
            point[toward] += ring * 2 * halfSin * halfSin;
        }, false, true);
    }

    private static GeoScene taper(GeoScene scene, double[] center, double[] span, int axis, double start, double end) {
        if (start == 1 && end == 1) return scene;
        int first = (axis + 1) % 3;
        int second = (axis + 2) % 3;
        return warp(scene, point -> {
            double progress = span[axis] == 0 ? .5 : .5 + (point[axis] - center[axis]) / span[axis];
            double scale = start + progress * (end - start);
            point[first] = center[first] + (point[first] - center[first]) * scale;
            point[second] = center[second] + (point[second] - center[second]) * scale;
        }, false, false);
    }

    private static GeoScene shear(GeoScene scene, GraphDocument.Step step) {
        double xy = limit(step.safeValue(0), -64, 64);
        double xz = limit(step.safeValue(1), -64, 64);
        double yx = limit(step.safeValue(2), -64, 64);
        double yz = limit(step.safeValue(3), -64, 64);
        double zx = limit(step.safeValue(4), -64, 64);
        double zy = limit(step.safeValue(5), -64, 64);
        if (xy == 0 && xz == 0 && yx == 0 && yz == 0 && zx == 0 && zy == 0) return scene;
        double determinant = 1 - yz * zy - xy * (yx - yz * zx) + xz * (yx * zy - zx);
        return warp(scene, point -> {
            double x = point[0];
            double y = point[1];
            double z = point[2];
            point[0] = x + xy * y + xz * z;
            point[1] = y + yx * x + yz * z;
            point[2] = z + zx * x + zy * y;
        }, determinant < 0, false);
    }

    private static GeoScene spherize(GeoScene scene, double[] center, double amount, double requestedRadius) {
        if (amount == 0) return scene;
        double radius = requestedRadius == 0 ? enclosingRadius(scene, center) : requestedRadius;
        if (radius == 0) return scene;
        return warp(scene, point -> {
            double x = point[0] - center[0];
            double y = point[1] - center[1];
            double z = point[2] - center[2];
            double distance = Math.sqrt(x * x + y * y + z * z);
            if (distance == 0) return;
            double scale = 1 - amount + amount * radius / distance;
            point[0] = center[0] + x * scale;
            point[1] = center[1] + y * scale;
            point[2] = center[2] + z * scale;
        }, false, true);
    }

    private static double enclosingRadius(GeoScene scene, double[] center) {
        double squared = 0;
        for (GeoScene.Mesh mesh : scene.meshes()) {
            for (int vertex = 0; vertex < mesh.vertexCount(); vertex++) {
                double x = mesh.position(vertex, 0) - center[0];
                double y = mesh.position(vertex, 1) - center[1];
                double z = mesh.position(vertex, 2) - center[2];
                squared = Math.max(squared, x * x + y * y + z * z);
            }
        }
        return Math.sqrt(squared);
    }

    private interface PointWarp {
        void apply(double[] point);
    }

    private static GeoScene warp(GeoScene scene, PointWarp warp, boolean mirrored, boolean curved) {
        if (curved && isCoarse(scene)) scene = GeoMeshOps.subdivide(scene, 1);
        List<GeoScene.Mesh> meshes = new ArrayList<>(scene.meshes().size());
        double[] point = new double[3];
        for (GeoScene.Mesh source : scene.meshes()) {
            int count = source.vertexCount();
            float[] xyz = new float[count * 3];
            for (int vertex = 0; vertex < count; vertex++) {
                for (int axis = 0; axis < 3; axis++) point[axis] = source.position(vertex, axis);
                warp.apply(point);
                for (int axis = 0; axis < 3; axis++) xyz[vertex * 3 + axis] = GeoScene.world(point[axis]);
            }
            int[] indices = new int[source.triangleCount() * 3];
            for (int triangle = 0; triangle < source.triangleCount(); triangle++) {
                indices[triangle * 3] = source.index(triangle, 0);
                indices[triangle * 3 + 1] = source.index(triangle, mirrored ? 2 : 1);
                indices[triangle * 3 + 2] = source.index(triangle, mirrored ? 1 : 2);
            }
            meshes.add(GeoScene.meshLike(source, xyz, normals(source, xyz, indices), indices));
        }
        return new GeoScene(meshes);
    }

    private static boolean isCoarse(GeoScene scene) {
        int triangles = 0;
        for (GeoScene.Mesh mesh : scene.meshes()) {
            triangles += mesh.triangleCount();
            if (triangles > COARSE_TRIANGLE_LIMIT) return false;
        }
        return true;
    }

    private static float[] normals(GeoScene.Mesh source, float[] xyz, int[] indices) {
        double[] sum = new double[xyz.length];
        for (int triangle = 0; triangle < indices.length; triangle += 3) {
            int a = indices[triangle] * 3;
            int b = indices[triangle + 1] * 3;
            int c = indices[triangle + 2] * 3;
            double ux = (double) xyz[b] - xyz[a];
            double uy = (double) xyz[b + 1] - xyz[a + 1];
            double uz = (double) xyz[b + 2] - xyz[a + 2];
            double vx = (double) xyz[c] - xyz[a];
            double vy = (double) xyz[c + 1] - xyz[a + 1];
            double vz = (double) xyz[c + 2] - xyz[a + 2];
            double x = uy * vz - uz * vy;
            double y = uz * vx - ux * vz;
            double z = ux * vy - uy * vx;
            for (int corner = triangle; corner < triangle + 3; corner++) {
                int offset = indices[corner] * 3;
                sum[offset] += x;
                sum[offset + 1] += y;
                sum[offset + 2] += z;
            }
        }
        float[] normals = new float[xyz.length];
        for (int offset = 0; offset < xyz.length; offset += 3) {
            double x = sum[offset];
            double y = sum[offset + 1];
            double z = sum[offset + 2];
            double length = Math.sqrt(x * x + y * y + z * z);
            if (length > 0) {
                normals[offset] = (float) (x / length);
                normals[offset + 1] = (float) (y / length);
                normals[offset + 2] = (float) (z / length);
            } else {
                for (int axis = 0; axis < 3; axis++) normals[offset + axis] = source.normal(offset / 3, axis);
            }
        }
        return normals;
    }

    private static int axis(GraphDocument.Step step, int slot) {
        return Math.max(0, Math.min(2, Math.round(step.safeValue(slot))));
    }

    private static double radians(GraphDocument.Step step, double maximum) {
        return Math.toRadians(limit(step.safeValue(0), -maximum, maximum));
    }

    private static double middle(float min, float max) {
        return min + ((double) max - min) * .5;
    }

    private static double limit(double value, double minimum, double maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }
}
