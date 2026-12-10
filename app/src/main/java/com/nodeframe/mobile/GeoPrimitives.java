package com.nodeframe.mobile;

import static com.nodeframe.mobile.GeoScene.limit;
import static com.nodeframe.mobile.GeoScene.segments;
import static com.nodeframe.mobile.GeoScene.size;

import java.util.HashMap;
import java.util.Map;

/** Indexed surface generators in right-handed, Y-up coordinates. */
final class GeoPrimitives {
    private static final double PHI = (1 + Math.sqrt(5)) / 2;
    private static final double[] ICOSAHEDRON_DIRECTIONS = {
            -1, PHI, 0,  1, PHI, 0,  -1, -PHI, 0,  1, -PHI, 0,
            0, -1, PHI,  0, 1, PHI,  0, -1, -PHI,  0, 1, -PHI,
            PHI, 0, -1,  PHI, 0, 1,  -PHI, 0, -1,  -PHI, 0, 1
    };
    private static final int[] ICOSAHEDRON_FACES = {
            0, 11, 5,  0, 5, 1,  0, 1, 7,  0, 7, 10,  0, 10, 11,
            1, 5, 9,  5, 11, 4,  11, 10, 2,  10, 7, 6,  7, 1, 8,
            3, 9, 4,  3, 4, 2,  3, 2, 6,  3, 6, 8,  3, 8, 9,
            4, 9, 5,  2, 4, 11,  6, 2, 10,  8, 6, 7,  9, 8, 1
    };
    private static final int MAX_ICO_SUBDIVISIONS = 6;

    private GeoPrimitives() { }

    static GeoScene evaluate(GraphDocument.Step step) {
        return switch (step.type) {
            case GEO_GRID -> grid(size(step, 0), size(step, 1), segments(step, 2, 1), segments(step, 3, 1));
            case GEO_DISK -> disk(size(step, 0), step.safeValue(1), segments(step, 2, 3));
            case GEO_CONE -> cone(size(step, 0), size(step, 1), segments(step, 2, 3), step.safeValue(3) >= .5f);
            case GEO_CAPSULE -> capsule(size(step, 0), limit(step.safeValue(1), 0, 10_000f, 1.5f),
                    segments(step, 2, 1), segments(step, 3, 3));
            case GEO_ICOSPHERE -> icosphere(size(step, 0), Math.round(limit(step.safeValue(1), 0, MAX_ICO_SUBDIVISIONS, 2)));
            case GEO_SUPERELLIPSOID -> superellipsoid(size(step, 0), size(step, 1), size(step, 2),
                    limit(step.safeValue(3), .15f, 2, .65f), limit(step.safeValue(4), .15f, 2, .65f),
                    segments(step, 5, 2), segments(step, 6, 3));
            default -> GeoScene.EMPTY;
        };
    }

    private static GeoScene grid(float width, float depth, int columns, int rows) {
        int stride = columns + 1;
        GeoScene.Builder mesh = new GeoScene.Builder(stride * (rows + 1), 2 * columns * rows);
        for (int row = 0; row <= rows; row++) {
            double z = (row / (double) rows - .5) * depth;
            for (int col = 0; col <= columns; col++) {
                double x = (col / (double) columns - .5) * width;
                mesh.vertex(x, 0, z, 0, 1, 0);
            }
        }
        for (int row = 0; row < rows; row++) {
            for (int col = 0; col < columns; col++) {
                int a = row * stride + col;
                mesh.triangle(a, a + stride, a + 1);
                mesh.triangle(a + 1, a + stride, a + stride + 1);
            }
        }
        return mesh.scene();
    }

    private static GeoScene disk(float outer, float innerRadius, int count) {
        float inner = limit(innerRadius, 0, outer * .999f, 0f);
        GeoScene.Circle circle = new GeoScene.Circle(count);
        if (inner == 0f) {
            GeoScene.Builder mesh = new GeoScene.Builder(count + 1, count);
            GeoScene.cap(mesh, circle, outer, 0, 1);
            return mesh.scene();
        }
        GeoScene.Builder mesh = new GeoScene.Builder(2 * count, 2 * count);
        for (float radius : new float[]{inner, outer}) {
            for (int col = 0; col < count; col++) {
                mesh.vertex(radius * circle.cos[col], 0, radius * circle.sin[col], 0, 1, 0);
            }
        }
        mesh.connectRings(0, count, count);
        return mesh.scene();
    }

    private static GeoScene cone(float radius, float height, int count, boolean cap) {
        GeoScene.Builder mesh = new GeoScene.Builder(count * 2 + (cap ? count + 1 : 0), count * (cap ? 2 : 1));
        GeoScene.Circle circle = new GeoScene.Circle(count);
        double length = Math.hypot(height, radius);
        double radialNormal = height / length;
        double normalY = radius / length;
        float baseY = -height / 2;
        for (int col = 0; col < count; col++) {
            double x = circle.cos[col], z = circle.sin[col];
            mesh.vertex(radius * x, baseY, radius * z, radialNormal * x, normalY, radialNormal * z);
        }
        // The tip has one normal per sector because its surface normal is discontinuous.
        for (int col = 0; col < count; col++) {
            double angle = (col + .5) * (2 * Math.PI / count);
            int tip = mesh.vertex(0, -baseY, 0, radialNormal * Math.cos(angle), normalY,
                    radialNormal * Math.sin(angle));
            mesh.triangle(col, tip, (col + 1) % count);
        }
        if (cap) GeoScene.cap(mesh, circle, radius, baseY, -1);
        return mesh.scene();
    }

    private static GeoScene capsule(float radius, float middle, int hemisphere, int count) {
        int ringCount = 2 * hemisphere - (middle == 0f ? 1 : 0);
        GeoScene.Builder mesh = new GeoScene.Builder(2 + ringCount * count, 2 * ringCount * count);
        GeoScene.Circle circle = new GeoScene.Circle(count);
        double half = middle / 2d;
        double angleStep = Math.PI / (2 * hemisphere);
        for (int row = 1; row < hemisphere; row++) {
            double angle = row * angleStep;
            capsuleRing(mesh, circle, radius, half, Math.sin(angle), Math.cos(angle));
        }
        capsuleRing(mesh, circle, radius, half, 1, 0);
        if (middle != 0f) capsuleRing(mesh, circle, radius, -half, 1, 0);
        for (int row = 1; row < hemisphere; row++) {
            double angle = row * angleStep;
            capsuleRing(mesh, circle, radius, -half, Math.cos(angle), -Math.sin(angle));
        }
        closeRoundSurface(mesh, ringCount, count, half + radius);
        return mesh.scene();
    }

    private static void capsuleRing(GeoScene.Builder mesh, GeoScene.Circle circle, float radius,
                                    double center, double radial, double normalY) {
        double y = center + radius * normalY;
        for (int col = 0; col < circle.cos.length; col++) {
            double nx = radial * circle.cos[col], nz = radial * circle.sin[col];
            mesh.vertex(radius * nx, y, radius * nz, nx, normalY, nz);
        }
    }

    private static GeoScene icosphere(float radius, int subdivisions) {
        // Each iteration quadruples the triangle count. At six subdivisions this is 81,920 triangles.
        int scale = 1 << (2 * subdivisions);
        int vertices = 10 * scale + 2;
        double[] directions = new double[vertices * 3];
        double baseLength = Math.hypot(1, PHI);
        for (int i = 0; i < ICOSAHEDRON_DIRECTIONS.length; i++) {
            directions[i] = ICOSAHEDRON_DIRECTIONS[i] / baseLength;
        }
        int[] faces = ICOSAHEDRON_FACES;
        int nextVertex = ICOSAHEDRON_DIRECTIONS.length / 3;
        for (int level = 0; level < subdivisions; level++) {
            int[] nextFaces = new int[faces.length * 4];
            Map<Long, Integer> midpoints = new HashMap<>(2 * faces.length / 3);
            for (int face = 0; face < faces.length; face += 3) {
                int a = faces[face], b = faces[face + 1], c = faces[face + 2];
                int ab = midpoint(directions, midpoints, a, b, nextVertex);
                if (ab == nextVertex) nextVertex++;
                int bc = midpoint(directions, midpoints, b, c, nextVertex);
                if (bc == nextVertex) nextVertex++;
                int ca = midpoint(directions, midpoints, c, a, nextVertex);
                if (ca == nextVertex) nextVertex++;
                int offset = face * 4;
                setTriangle(nextFaces, offset, a, ab, ca);
                setTriangle(nextFaces, offset + 3, b, bc, ab);
                setTriangle(nextFaces, offset + 6, c, ca, bc);
                setTriangle(nextFaces, offset + 9, ab, bc, ca);
            }
            faces = nextFaces;
        }
        GeoScene.Builder mesh = new GeoScene.Builder(vertices, faces.length / 3);
        for (int i = 0; i < directions.length; i += 3) {
            double x = directions[i], y = directions[i + 1], z = directions[i + 2];
            mesh.vertex(radius * x, radius * y, radius * z, x, y, z);
        }
        for (int face = 0; face < faces.length; face += 3) {
            mesh.triangle(faces[face], faces[face + 1], faces[face + 2]);
        }
        return mesh.scene();
    }

    private static int midpoint(double[] directions, Map<Long, Integer> midpoints, int a, int b, int index) {
        long key = ((long) Math.min(a, b) << 32) | Math.max(a, b);
        Integer previous = midpoints.putIfAbsent(key, index);
        if (previous != null) return previous;
        int first = a * 3, second = b * 3, offset = index * 3;
        double x = directions[first] + directions[second];
        double y = directions[first + 1] + directions[second + 1];
        double z = directions[first + 2] + directions[second + 2];
        double length = Math.sqrt(x * x + y * y + z * z);
        directions[offset] = x / length;
        directions[offset + 1] = y / length;
        directions[offset + 2] = z / length;
        return index;
    }

    private static void setTriangle(int[] faces, int offset, int a, int b, int c) {
        faces[offset] = a;
        faces[offset + 1] = b;
        faces[offset + 2] = c;
    }

    private static GeoScene superellipsoid(float rx, float ry, float rz, double latExponent,
                                          double lonExponent, int latitude, int longitude) {
        int ringCount = latitude - 1;
        GeoScene.Builder mesh = new GeoScene.Builder(2 + ringCount * longitude, 2 * ringCount * longitude);
        GeoScene.Circle circle = new GeoScene.Circle(longitude);
        double[] longitudeX = new double[longitude], longitudeZ = new double[longitude];
        double[] normalX = new double[longitude], normalZ = new double[longitude];
        for (int col = 0; col < longitude; col++) {
            longitudeX[col] = signedPower(circle.cos[col], lonExponent) * rx;
            longitudeZ[col] = signedPower(circle.sin[col], lonExponent) * rz;
            normalX[col] = signedPower(circle.cos[col], 2 - lonExponent) / rx;
            normalZ[col] = signedPower(circle.sin[col], 2 - lonExponent) / rz;
        }
        for (int row = 1; row < latitude; row++) {
            double angle = row * Math.PI / latitude;
            double radial = Math.sin(angle), vertical = Math.cos(angle);
            double ring = Math.pow(radial, latExponent);
            double y = signedPower(vertical, latExponent) * ry;
            // The gradient of the implicit surface gives the normal including non-uniform radii.
            double normalRadial = Math.pow(radial, 2 - latExponent);
            double ny = signedPower(vertical, 2 - latExponent) / ry;
            for (int col = 0; col < longitude; col++) {
                double nx = normalRadial * normalX[col], nz = normalRadial * normalZ[col];
                double length = Math.sqrt(nx * nx + ny * ny + nz * nz);
                mesh.vertex(ring * longitudeX[col], y, ring * longitudeZ[col], nx / length, ny / length, nz / length);
            }
        }
        closeRoundSurface(mesh, ringCount, longitude, ry);
        return mesh.scene();
    }

    private static double signedPower(double value, double exponent) {
        double absolute = Math.abs(value);
        return absolute < 1e-12 ? 0 : Math.copySign(Math.pow(absolute, exponent), value);
    }

    private static void closeRoundSurface(GeoScene.Builder mesh, int rings, int count, double poleY) {
        int north = mesh.vertex(0, poleY, 0, 0, 1, 0);
        int south = mesh.vertex(0, -poleY, 0, 0, -1, 0);
        int lastRing = (rings - 1) * count;
        for (int col = 0; col < count; col++) {
            int next = (col + 1) % count;
            mesh.triangle(north, next, col);
            mesh.triangle(lastRing + col, lastRing + next, south);
        }
        for (int row = 0; row < rings - 1; row++) {
            mesh.connectRings(row * count, (row + 1) * count, count);
        }
    }
}
