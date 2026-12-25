package com.nodeframe.mobile;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;

/** Geometry editing operations. Never changes an input scene or shared mesh arrays. */
final class GeoMeshOps {
    private GeoMeshOps() { }

    static GeoScene evaluate(GraphDocument.Step step, GeoScene input) {
        if (input == null || input.meshes().isEmpty()) return GeoScene.EMPTY;
        return switch (step.type) {
            case GEO_SUBDIVIDE -> subdivide(input, Math.round(limit(step.safeValue(0), 0, 3)));
            case GEO_FLAT_NORMALS -> flatNormals(input);
            case GEO_REVERSE -> reverse(input);
            case GEO_TRIANGLE_FILTER -> filter(input, limit(step.safeValue(0), 0, 1), Math.round(step.safeValue(1)));
            case GEO_WELD -> weld(input, limit(step.safeValue(0), 0, 1_000_000));
            default -> input;
        };
    }

    static GeoScene subdivide(GeoScene input, int levels) {
        GeoScene current = input;
        for (int level = 0; level < levels; level++) {
            int faces = 0, vertices = 0;
            for (GeoScene.Mesh mesh : current.meshes()) {
                faces += mesh.triangleCount();
                vertices += mesh.vertexCount();
            }
            if (faces > GeoScene.MAX_TRIANGLES / 4) break;
            int available = GeoScene.MAX_VERTICES - vertices;
            List<Subdivision> plans = new ArrayList<>(current.meshes().size());
            for (GeoScene.Mesh mesh : current.meshes()) {
                Subdivision plan = new Subdivision(mesh, available);
                if (plan.edgeCount() > available) return current;
                available -= plan.edgeCount();
                plans.add(plan);
            }
            List<GeoScene.Mesh> meshes = new ArrayList<>(plans.size());
            for (Subdivision plan : plans) meshes.add(plan.apply());
            current = new GeoScene(meshes);
        }
        return current;
    }

    private static final class Subdivision {
        final GeoScene.Mesh mesh;
        final Map<Long, Integer> midpoints = new HashMap<>();
        final int firstMidpoint;

        Subdivision(GeoScene.Mesh mesh, int remaining) {
            this.mesh = mesh;
            firstMidpoint = mesh.vertexCount();
            int[] triangles = mesh.indices;
            for (int i = 0; i < triangles.length && midpoints.size() <= remaining; i += 3) {
                addEdge(triangles[i], triangles[i + 1]);
                addEdge(triangles[i + 1], triangles[i + 2]);
                addEdge(triangles[i + 2], triangles[i]);
            }
        }

        int edgeCount() { return midpoints.size(); }

        private void addEdge(int a, int b) {
            if (a != b) midpoints.putIfAbsent(edgeKey(a, b), firstMidpoint + midpoints.size());
        }

        private int midpoint(int a, int b) { return a == b ? a : midpoints.get(edgeKey(a, b)); }

        private static long edgeKey(int a, int b) {
            return ((long) Math.min(a, b) << 32) | (Math.max(a, b) & 0xFFFFFFFFL);
        }

        GeoScene.Mesh apply() {
            int size = (firstMidpoint + edgeCount()) * 3;
            float[] positions = Arrays.copyOf(mesh.positions, size);
            float[] normals = Arrays.copyOf(mesh.normals, size);
            float[] attrs=mesh.surface==null?null:Arrays.copyOf(mesh.surface.attrs,size/3*GeoSurface.STRIDE);
            for (Map.Entry<Long, Integer> edge : midpoints.entrySet()) {
                long key = edge.getKey();
                int a = (int) (key >>> 32) * 3, b = (int) key * 3, mid = edge.getValue() * 3;
                for (int axis = 0; axis < 3; axis++) {
                    positions[mid + axis] = (positions[a + axis] + positions[b + axis]) * .5f;
                }
                if(attrs!=null)for(int k=0;k<GeoSurface.STRIDE;k++)
                    attrs[mid/3*GeoSurface.STRIDE+k]=(attrs[a/3*GeoSurface.STRIDE+k]+attrs[b/3*GeoSurface.STRIDE+k])*.5f;
                writeNormal(normals, mid, normals[a] + normals[b], normals[a + 1] + normals[b + 1],
                        normals[a + 2] + normals[b + 2], normals[a], normals[a + 1], normals[a + 2]);
            }
            int[] result = new int[mesh.indices.length * 4];
            for (int i = 0, out = 0; i < mesh.indices.length; i += 3, out += 12) {
                int a = mesh.indices[i], b = mesh.indices[i + 1], c = mesh.indices[i + 2];
                int ab = midpoint(a, b), bc = midpoint(b, c), ca = midpoint(c, a);
                writeTriangle(result, out, a, ab, ca);
                writeTriangle(result, out + 3, ab, b, bc);
                writeTriangle(result, out + 6, ca, bc, c);
                writeTriangle(result, out + 9, ab, bc, ca);
            }
            return GeoScene.meshLike(mesh,positions,normals,result,attrs==null?null:mesh.surface.remap(attrs));
        }
    }

    private static GeoScene flatNormals(GeoScene input) {
        int available = GeoScene.MAX_VERTICES;
        for (GeoScene.Mesh mesh : input.meshes()) available -= mesh.vertexCount();
        boolean changed = false;
        List<GeoScene.Mesh> meshes = new ArrayList<>(input.meshes().size());
        for (GeoScene.Mesh mesh : input.meshes()) {
            int additional = mesh.indices.length - mesh.vertexCount();
            if (additional > available) {
                meshes.add(mesh);
                continue;
            }
            available -= additional;
            changed = true;
            meshes.add(flatNormals(mesh));
        }
        return changed ? new GeoScene(meshes) : input;
    }

    private static GeoScene.Mesh flatNormals(GeoScene.Mesh mesh) {
        int[] indices = new int[mesh.indices.length];
        float[] positions = new float[indices.length * 3];
        float[] normals = new float[positions.length];
        for (int i = 0; i < indices.length; i += 3) {
            int target = i * 3;
            int a = mesh.indices[i] * 3, b = mesh.indices[i + 1] * 3, c = mesh.indices[i + 2] * 3;
            System.arraycopy(mesh.positions, a, positions, target, 3);
            System.arraycopy(mesh.positions, b, positions, target + 3, 3);
            System.arraycopy(mesh.positions, c, positions, target + 6, 3);
            double ux = (double) mesh.positions[b] - mesh.positions[a];
            double uy = (double) mesh.positions[b + 1] - mesh.positions[a + 1];
            double uz = (double) mesh.positions[b + 2] - mesh.positions[a + 2];
            double vx = (double) mesh.positions[c] - mesh.positions[a];
            double vy = (double) mesh.positions[c + 1] - mesh.positions[a + 1];
            double vz = (double) mesh.positions[c + 2] - mesh.positions[a + 2];
            writeNormal(normals, target, uy * vz - uz * vy, uz * vx - ux * vz, ux * vy - uy * vx,
                    mesh.normals[a], mesh.normals[a + 1], mesh.normals[a + 2]);
            System.arraycopy(normals, target, normals, target + 3, 3);
            System.arraycopy(normals, target, normals, target + 6, 3);
            writeTriangle(indices, i, i, i + 1, i + 2);
        }
        if(mesh.surface==null)return GeoScene.meshLike(mesh,positions,normals,indices);
        float[] attrs=new float[indices.length*GeoSurface.STRIDE];
        for(int i=0;i<indices.length;i++)
            System.arraycopy(mesh.surface.attrs,mesh.indices[i]*GeoSurface.STRIDE,attrs,i*GeoSurface.STRIDE,GeoSurface.STRIDE);
        return GeoScene.meshLike(mesh,positions,normals,indices,mesh.surface.remap(attrs));
    }

    private static GeoScene reverse(GeoScene input) {
        List<GeoScene.Mesh> meshes = new ArrayList<>(input.meshes().size());
        for (GeoScene.Mesh mesh : input.meshes()) {
            int[] indices = mesh.indices.clone();
            float[] normals = new float[mesh.normals.length];
            for (int i = 0; i < indices.length; i += 3) {
                int swap = indices[i + 1];
                indices[i + 1] = indices[i + 2];
                indices[i + 2] = swap;
            }
            for (int i = 0; i < normals.length; i++) normals[i] = -mesh.normals[i];
            meshes.add(GeoScene.meshLike(mesh, mesh.positions, normals, indices));
        }
        return new GeoScene(meshes);
    }

    private static GeoScene filter(GeoScene input, double fraction, long seed) {
        if (fraction == 0) return GeoScene.EMPTY;
        if (fraction == 1) return input;
        int remaining = 0;
        for (GeoScene.Mesh mesh : input.meshes()) remaining += mesh.triangleCount();
        int needed = (int) Math.round(remaining * fraction);
        if (needed == 0) return GeoScene.EMPTY;
        if (needed == remaining) return input;
        SplittableRandom random = new SplittableRandom(seed);
        List<GeoScene.Mesh> meshes = new ArrayList<>(input.meshes().size());
        for (GeoScene.Mesh mesh : input.meshes()) {
            int[] selected = new int[Math.min(mesh.triangleCount(), needed) * 3];
            int length = 0;
            for (int i = 0; i < mesh.indices.length; i += 3) {
                if (needed != 0 && (needed == remaining || random.nextInt(remaining) < needed)) {
                    System.arraycopy(mesh.indices, i, selected, length, 3);
                    length += 3;
                    needed--;
                }
                remaining--;
            }
            if (length == mesh.indices.length) meshes.add(mesh);
            else if (length > 0) meshes.add(compact(mesh, mesh.positions, mesh.normals, selected, length));
        }
        return new GeoScene(meshes);
    }

    private static GeoScene weld(GeoScene input, double epsilon) {
        List<GeoScene.Mesh> meshes = new ArrayList<>(input.meshes().size());
        boolean changed = false;
        for (GeoScene.Mesh mesh : input.meshes()) {
            GeoScene.Mesh welded = weld(mesh, epsilon);
            if (welded != null) meshes.add(welded);
            changed |= welded != mesh;
        }
        return changed ? new GeoScene(meshes) : input;
    }

    private static GeoScene.Mesh weld(GeoScene.Mesh mesh, double epsilon) {
        float[] positions = mesh.positions;
        int vertices = mesh.vertexCount();
        int[] groups = new int[vertices];
        double[] sums = new double[positions.length];
        Neighbors neighbors = epsilon > 0 ? new Neighbors(positions, epsilon) : null;
        Map<Point, Integer> exact = new HashMap<>();
        boolean merged = false;
        for (int i = 0; i < vertices; i++) {
            int offset = i * 3;
            Point point = new Point(zero(positions[offset]), zero(positions[offset + 1]), zero(positions[offset + 2]));
            Integer representative = exact.get(point);
            if (representative == null) {
                representative = neighbors == null ? i : neighbors.join(i, point);
                exact.put(point, representative);
            }
            if(mesh.surface!=null&&!mesh.surface.sameVertex(i,representative))representative=i;
            groups[i] = representative;
            merged |= representative != i;
            int target = representative * 3;
            for (int axis = 0; axis < 3; axis++) sums[target + axis] += mesh.normals[offset + axis];
        }

        int[] triangles = new int[mesh.indices.length];
        Set<Face> seen = new HashSet<>();
        int count = 0;
        for (int i = 0; i < mesh.indices.length; i += 3) {
            int a = groups[mesh.indices[i]], b = groups[mesh.indices[i + 1]], c = groups[mesh.indices[i + 2]];
            if (a == b || b == c || c == a || !hasArea(positions, a, b, c) || !seen.add(faceKey(a, b, c))) continue;
            writeTriangle(triangles, count, a, b, c);
            count += 3;
        }
        if (count == 0) return null;
        if (!merged && count == triangles.length) return mesh;
        float[] normals = mesh.normals.clone();
        if (merged) {
            for (int i = 0; i < groups.length; i++) {
                if (groups[i] != i) continue;
                int offset = i * 3;
                writeNormal(normals, offset, sums[offset], sums[offset + 1], sums[offset + 2],
                        normals[offset], normals[offset + 1], normals[offset + 2]);
            }
        }
        return compact(mesh, positions, normals, triangles, count);
    }

    private record Point(float x, float y, float z) { }

    private record Cell(long x, long y, long z) { }

    private record Face(int a, int b, int c) { }

    private static final class Neighbors {
        private final float[] positions;
        private final double cellSize;
        private final double distanceSquared;
        private final Map<Cell, List<Integer>> cells = new HashMap<>();

        Neighbors(float[] positions, double epsilon) {
            this.positions = positions;
            // GeoScene coordinates are bounded; the floor cannot overflow even for tiny epsilon.
            cellSize = Math.max(epsilon, 1e-12);
            distanceSquared = epsilon * epsilon;
        }

        int join(int index, Point point) {
            long x = (long) Math.floor(point.x / cellSize);
            long y = (long) Math.floor(point.y / cellSize);
            long z = (long) Math.floor(point.z / cellSize);
            double best = distanceSquared;
            int match = index;
            for (long dx = -1; dx <= 1; dx++) {
                for (long dy = -1; dy <= 1; dy++) {
                    for (long dz = -1; dz <= 1; dz++) {
                        List<Integer> candidates = cells.get(new Cell(x + dx, y + dy, z + dz));
                        if (candidates == null) continue;
                        for (int candidate : candidates) {
                            int start = candidate * 3;
                            double cx = (double) point.x - positions[start];
                            double cy = (double) point.y - positions[start + 1];
                            double cz = (double) point.z - positions[start + 2];
                            double distance = cx * cx + cy * cy + cz * cz;
                            if (distance < best || (distance == best && candidate < match)) {
                                best = distance;
                                match = candidate;
                            }
                        }
                    }
                }
            }
            if (match == index) cells.computeIfAbsent(new Cell(x, y, z), unused -> new ArrayList<>()).add(index);
            return match;
        }
    }

    private static Face faceKey(int a, int b, int c) {
        if (a < b && a < c) return new Face(a, b, c);
        return b < c ? new Face(b, c, a) : new Face(c, a, b);
    }

    private static boolean hasArea(float[] positions, int a, int b, int c) {
        a *= 3;
        b *= 3;
        c *= 3;
        double ux = (double) positions[b] - positions[a];
        double uy = (double) positions[b + 1] - positions[a + 1];
        double uz = (double) positions[b + 2] - positions[a + 2];
        double vx = (double) positions[c] - positions[a];
        double vy = (double) positions[c + 1] - positions[a + 1];
        double vz = (double) positions[c + 2] - positions[a + 2];
        return uy * vz != uz * vy || uz * vx != ux * vz || ux * vy != uy * vx;
    }

    private static GeoScene.Mesh compact(GeoScene.Mesh source, float[] positions, float[] normals,
                                          int[] availableIndices, int count) {
        int[] remap = new int[positions.length / 3];
        Arrays.fill(remap, -1);
        int vertices = 0;
        for (int i = 0; i < count; i++) {
            int old = availableIndices[i];
            if (remap[old] == -1) remap[old] = vertices++;
            availableIndices[i] = remap[old];
        }
        float[] compactPositions = new float[vertices * 3];
        float[] compactNormals = new float[compactPositions.length];
        float[] attrs=source.surface==null?null:new float[vertices*GeoSurface.STRIDE];
        for (int old = 0; old < remap.length; old++) {
            if (remap[old] == -1) continue;
            int destination = remap[old] * 3;
            if(attrs!=null)System.arraycopy(source.surface.attrs,old*GeoSurface.STRIDE,attrs,remap[old]*GeoSurface.STRIDE,GeoSurface.STRIDE);
            System.arraycopy(positions, old * 3, compactPositions, destination, 3);
            System.arraycopy(normals, old * 3, compactNormals, destination, 3);
        }
        return GeoScene.meshLike(source, compactPositions, compactNormals, Arrays.copyOf(availableIndices, count),
                attrs==null?null:source.surface.remap(attrs));
    }

    private static void writeTriangle(int[] destination, int offset, int a, int b, int c) {
        destination[offset] = a;
        destination[offset + 1] = b;
        destination[offset + 2] = c;
    }

    private static void writeNormal(float[] destination, int offset, double x, double y, double z,
                                    float fallbackX, float fallbackY, float fallbackZ) {
        double length = Math.sqrt(x * x + y * y + z * z);
        destination[offset] = length > 0 ? (float) (x / length) : fallbackX;
        destination[offset + 1] = length > 0 ? (float) (y / length) : fallbackY;
        destination[offset + 2] = length > 0 ? (float) (z / length) : fallbackZ;
    }

    private static float zero(float value) { return value == 0 ? 0 : value; }

    private static float limit(float value, float min, float max) {
        return Float.isFinite(value) ? Math.max(min, Math.min(max, value)) : min;
    }
}
