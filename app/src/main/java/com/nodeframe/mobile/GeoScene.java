package com.nodeframe.mobile;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Immutable triangle meshes in a right-handed, Y-up coordinate system. */
final class GeoScene {
    static final int MAX_MESHES = 128;
    static final int MAX_VERTICES = 60_000;
    static final int MAX_TRIANGLES = 90_000;
    private static final int MAX_SEGMENTS = 128;
    private static final float MAX_POSITION = 1_000_000f;
    private static final float DEFAULT_RED = .30f;
    private static final float DEFAULT_GREEN = .65f;
    private static final float DEFAULT_BLUE = .95f;
    static final GeoScene EMPTY = new GeoScene(Collections.emptyList());

    record Bounds(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
        private Bounds union(Bounds other) {
            return new Bounds(Math.min(minX, other.minX), Math.min(minY, other.minY), Math.min(minZ, other.minZ),
                    Math.max(maxX, other.maxX), Math.max(maxY, other.maxY), Math.max(maxZ, other.maxZ));
        }

        private static Bounds measure(float[] xyz) {
            float minX = xyz[0], minY = xyz[1], minZ = xyz[2];
            float maxX = minX, maxY = minY, maxZ = minZ;
            for (int i = 3; i < xyz.length; i += 3) {
                minX = Math.min(minX, xyz[i]);
                minY = Math.min(minY, xyz[i + 1]);
                minZ = Math.min(minZ, xyz[i + 2]);
                maxX = Math.max(maxX, xyz[i]);
                maxY = Math.max(maxY, xyz[i + 1]);
                maxZ = Math.max(maxZ, xyz[i + 2]);
            }
            return new Bounds(minX, minY, minZ, maxX, maxY, maxZ);
        }
    }

    /** Indexed triangles have counterclockwise winding when viewed from outside. */
    static final class Mesh {
        // Arrays are shared between immutable meshes. Operations copy before writing.
        final float[] positions;
        final float[] normals;
        final int[] indices;
        private final Bounds bounds;
        private final float red, green, blue;
        final GeoSurface surface;

        private Mesh(float[] positions, float[] normals, int[] indices, Bounds bounds,
                     float red, float green, float blue) {
            this(positions,normals,indices,bounds,red,green,blue,null);
        }
        private Mesh(float[] positions,float[] normals,int[] indices,Bounds bounds,
                     float red,float green,float blue,GeoSurface material) {
            if(material!=null&&material.attrs.length!=positions.length/3*GeoSurface.STRIDE)throw Timeline.invalid();
            this.surface=material;
            this.positions = positions;
            this.normals = normals;
            this.indices = indices;
            this.bounds = bounds;
            this.red = red;
            this.green = green;
            this.blue = blue;
        }

        int vertexCount() { return positions.length / 3; }
        int triangleCount() { return indices.length / 3; }
        float position(int vertex, int axis) { return positions[vertex * 3 + axis]; }
        float normal(int vertex, int axis) { return normals[vertex * 3 + axis]; }
        int index(int triangle, int corner) { return indices[triangle * 3 + corner]; }
        float red() { return red; }
        float green() { return green; }
        float blue() { return blue; }

        private Mesh color(float newRed, float newGreen, float newBlue) {
            if (red == newRed && green == newGreen && blue == newBlue) return this;
            return new Mesh(positions, normals, indices, bounds, newRed, newGreen, newBlue,surface);
        }
    }

    private final List<Mesh> meshes;
    private final Bounds bounds;

    GeoScene(List<Mesh> meshes) {
        this.meshes = Collections.unmodifiableList(new ArrayList<>(meshes));
        Bounds total = null;
        for (Mesh mesh : meshes) total = total == null ? mesh.bounds : total.union(mesh.bounds);
        bounds = total == null ? new Bounds(0, 0, 0, 0, 0, 0) : total;
    }

    List<Mesh> meshes() { return meshes; }
    Bounds bounds() { return bounds; }

    static Mesh meshLike(Mesh source, float[] positions, float[] normals, int[] indices) {
        return meshLike(source,positions,normals,indices,source.surface);
    }
    static Mesh meshLike(Mesh source,float[] positions,float[] normals,int[] indices,GeoSurface material){
        return new Mesh(positions,normals,indices,Bounds.measure(positions),source.red,source.green,source.blue,material);
    }
    static Mesh imported(float[] positions,float[] normals,int[] indices,float[] tint,GeoSurface material){
        return new Mesh(positions,normals,indices,Bounds.measure(positions),tint[0],tint[1],tint[2],material);
    }

    static GeoScene evaluate(GraphDocument.Step step, GeoScene[] inputs) {
        return switch (step.type) {
            case GEO_BOX -> box(size(step, 0), size(step, 1), size(step, 2));
            case GEO_SPHERE -> sphere(size(step, 0), segments(step, 1, 2), segments(step, 2, 3));
            case GEO_PLANE -> plane(size(step, 0), size(step, 1));
            case GEO_CYLINDER -> cylinder(size(step, 0), size(step, 1), segments(step, 2, 3), step.safeValue(3) >= .5f);
            case GEO_TORUS -> torus(size(step, 0), size(step, 1), segments(step, 2, 3), segments(step, 3, 3));
            case GEO_TRANSFORM -> first(inputs).transform(step);
            case GEO_MERGE -> merge(inputs);
            case GEO_COLOR -> first(inputs).color(channel(step, 0), channel(step, 1), channel(step, 2));
            case GEO_NULL -> first(inputs);
            case GEO_SWITCH -> input(inputs, switchPort(step));
            case GEO_COPY -> first(inputs).copy(step);
            case GEO_FIELD -> first(inputs).field(step,input(inputs,1));
            case GEO_MIRROR -> first(inputs).mirror(step);
            case GEO_ALIGN -> first(inputs).align(step);
            case GEO_SUBDIVIDE, GEO_WELD, GEO_FLAT_NORMALS, GEO_REVERSE, GEO_TRIANGLE_FILTER ->
                    GeoMeshOps.evaluate(step, first(inputs));
            case GEO_TWIST, GEO_BEND, GEO_TAPER, GEO_SHEAR, GEO_SPHERIZE ->
                    GeoDeform.evaluate(step, first(inputs));
            case GEO_GRID, GEO_DISK, GEO_CONE, GEO_CAPSULE, GEO_ICOSPHERE, GEO_SUPERELLIPSOID ->
                    GeoPrimitives.evaluate(step);
            default -> EMPTY;
        };
    }

    static int switchPort(GraphDocument.Step step) {
        return Math.round(limit(step.safeValue(0), 0, 3, 0));
    }

    private static GeoScene first(GeoScene[] inputs) {
        return input(inputs, 0);
    }

    private static GeoScene input(GeoScene[] inputs, int index) {
        return index >= inputs.length || inputs[index] == null ? EMPTY : inputs[index];
    }

    private static GeoScene merge(GeoScene[] inputs) {
        List<Mesh> merged = new ArrayList<>();
        int vertices = 0;
        int triangles = 0;
        for (GeoScene input : inputs) {
            if (input == null) continue;
            for (Mesh mesh : input.meshes) {
                if (merged.size() >= MAX_MESHES) return new GeoScene(merged);
                if (vertices + mesh.vertexCount() > MAX_VERTICES
                        || triangles + mesh.triangleCount() > MAX_TRIANGLES) {
                    continue;
                }
                vertices += mesh.vertexCount();
                triangles += mesh.triangleCount();
                merged.add(mesh);
            }
        }
        return merged.isEmpty() ? EMPTY : new GeoScene(merged);
    }

    private GeoScene color(float red, float green, float blue) {
        if (meshes.isEmpty()) return this;
        List<Mesh> recolored = new ArrayList<>(meshes.size());
        for (Mesh mesh : meshes) recolored.add(mesh.color(red, green, blue));
        return new GeoScene(recolored);
    }

    private GeoScene transform(GraphDocument.Step step) {
        if (meshes.isEmpty()) return this;
        double tx = limit(step.safeValue(0), -MAX_POSITION, MAX_POSITION, 0f);
        double ty = limit(step.safeValue(1), -MAX_POSITION, MAX_POSITION, 0f);
        double tz = limit(step.safeValue(2), -MAX_POSITION, MAX_POSITION, 0f);
        double rx = angle(step, 3), ry = angle(step, 4), rz = angle(step, 5);
        double sx = limit(step.safeValue(6), -1_000f, 1_000f, 1f);
        double sy = limit(step.safeValue(7), -1_000f, 1_000f, 1f);
        double sz = limit(step.safeValue(8), -1_000f, 1_000f, 1f);
        return transform(tx, ty, tz, rx, ry, rz, sx, sy, sz);
    }

    GeoScene transform(double tx, double ty, double tz, double rx, double ry, double rz,
                               double sx, double sy, double sz) {
        if (meshes.isEmpty()) return this;
        if (tx == 0 && ty == 0 && tz == 0 && rx == 0 && ry == 0 && rz == 0 && sx == 1 && sy == 1 && sz == 1) {
            return this;
        }
        Rotation rotation = new Rotation(rx, ry, rz);
        boolean mirrored = (sx < 0) ^ (sy < 0) ^ (sz < 0);
        List<Mesh> transformed = new ArrayList<>(meshes.size());
        for (Mesh mesh : meshes) {
            float[] positions = new float[mesh.positions.length];
            float[] normals = new float[mesh.normals.length];
            for (int i = 0; i < positions.length; i += 3) {
                double x = mesh.positions[i] * sx, y = mesh.positions[i + 1] * sy, z = mesh.positions[i + 2] * sz;
                positions[i] = world(rotation.x(x, y, z) + tx);
                positions[i + 1] = world(rotation.y(x, y, z) + ty);
                positions[i + 2] = world(rotation.z(x, y, z) + tz);

                // Cofactors implement the inverse transpose up to scale and also work when one axis is flat.
                x = mesh.normals[i] * sy * sz;
                y = mesh.normals[i + 1] * sz * sx;
                z = mesh.normals[i + 2] * sx * sy;
                double length = Math.sqrt(x * x + y * y + z * z);
                if (length == 0) {
                    x = mesh.normals[i];
                    y = mesh.normals[i + 1];
                    z = mesh.normals[i + 2];
                    length = 1;
                } else if (mirrored) {
                    length = -length;
                }
                normals[i] = (float) (rotation.x(x, y, z) / length);
                normals[i + 1] = (float) (rotation.y(x, y, z) / length);
                normals[i + 2] = (float) (rotation.z(x, y, z) / length);
            }
            int[] indices = mesh.indices;
            if (mirrored) {
                indices = indices.clone();
                for (int i = 0; i < indices.length; i += 3) {
                    int swap = indices[i + 1];
                    indices[i + 1] = indices[i + 2];
                    indices[i + 2] = swap;
                }
            }
            transformed.add(meshLike(mesh, positions, normals, indices));
        }
        return new GeoScene(transformed);
    }

    private GeoScene field(GraphDocument.Step step,GeoScene center){
        if(meshes.isEmpty())return this;
        double x=step.safeValue(0),y=step.safeValue(1),z=step.safeValue(2);
        double radius=Math.max(.0001,step.safeValue(3));
        if(center!=null&&!center.meshes.isEmpty()){
            Bounds b=center.bounds;
            x+=(b.minX+b.maxX)*.5;y+=(b.minY+b.maxY)*.5;z+=(b.minZ+b.maxZ)*.5;
            if(step.safeValue(18)>=.5)radius=Math.max(.0001,.5*Math.max(b.maxX-b.minX,Math.max(b.maxY-b.minY,b.maxZ-b.minZ)));
        }
        List<Mesh> result=new ArrayList<>();
        for(Mesh m:meshes){
            Bounds b=m.bounds;
            double cx=(b.minX+b.maxX)*.5,cy=(b.minY+b.maxY)*.5,cz=(b.minZ+b.maxZ)*.5;
            double dist=Math.hypot(cx-x,Math.hypot(cy-y,cz-z));
            if(dist>=radius){result.add(m);continue;}
            double u=Math.min(1,(1-dist/radius)/Math.max(.0001,1-channel(step,4)));
            u=switch(Math.round(step.safeValue(17))){
                case 1->u;
                case 2->1;
                case 3->.5-.5*Math.cos(Math.PI*u);
                default->u*u*(3-2*u);
            };
            double k=u*limit(step.safeValue(5),-100,100,1);
            double rx=k*angle(step,9),ry=k*angle(step,10),rz=k*angle(step,11);
            Rotation r=new Rotation(rx,ry,rz);
            double s=Math.max(.0001,Math.min(1000,1+k*(step.safeValue(12)-1)));
            double tx=cx-s*r.x(cx,cy,cz)+k*step.safeValue(6);
            double ty=cy-s*r.y(cx,cy,cz)+k*step.safeValue(7);
            double tz=cz-s*r.z(cx,cy,cz)+k*step.safeValue(8);
            Mesh q=new GeoScene(Collections.singletonList(m)).transform(tx,ty,tz,rx,ry,rz,s,s,s).meshes.get(0);
            float f=(float)Math.min(1,Math.abs(k)*channel(step,13));
            result.add(q.color(q.red+(channel(step,14)-q.red)*f,q.green+(channel(step,15)-q.green)*f,q.blue+(channel(step,16)-q.blue)*f));
        }
        return new GeoScene(result);
    }

    private GeoScene copy(GraphDocument.Step step) {
        if (meshes.isEmpty()) return this;
        int count = Math.round(limit(step.safeValue(0), 1, 128, 3));
        long vertices = 0, triangles = 0;
        for (Mesh mesh : meshes) {
            vertices += mesh.vertexCount();
            triangles += mesh.triangleCount();
        }
        // Keep complete copies of the input group. Both the original and every copy count.
        count = (int) Math.min(count, Math.min(MAX_MESHES / meshes.size(),
                Math.min(MAX_VERTICES / Math.max(1, vertices), MAX_TRIANGLES / Math.max(1, triangles))));
        if (count <= 1) return this;
        double dx = limit(step.safeValue(1), -MAX_POSITION, MAX_POSITION, 1.5f);
        double dy = limit(step.safeValue(2), -MAX_POSITION, MAX_POSITION, 0f);
        double dz = limit(step.safeValue(3), -MAX_POSITION, MAX_POSITION, 0f);
        double rx = angle(step, 4), ry = angle(step, 5), rz = angle(step, 6);
        double factor = limit(step.safeValue(7), .001f, 10f, 1f);
        List<Mesh> copies = new ArrayList<>(count * meshes.size());
        copies.addAll(meshes);
        for (int index = 1; index < count; index++) {
            double scale = Math.max(.001d, Math.min(1_000d, Math.pow(factor, index)));
            copies.addAll(transform(index * dx, index * dy, index * dz,
                    index * rx, index * ry, index * rz, scale, scale, scale).meshes);
        }
        return new GeoScene(copies);
    }

    private GeoScene mirror(GraphDocument.Step step) {
        if (meshes.isEmpty()) return this;
        int axis = Math.round(limit(step.safeValue(0), 0, 2, 0));
        double offset = 2d * limit(step.safeValue(1), -MAX_POSITION, MAX_POSITION, 0f);
        GeoScene mirrored = transform(axis == 0 ? offset : 0, axis == 1 ? offset : 0, axis == 2 ? offset : 0,
                0, 0, 0, axis == 0 ? -1 : 1, axis == 1 ? -1 : 1, axis == 2 ? -1 : 1);
        return step.safeValue(2) >= .5f ? merge(new GeoScene[]{this, mirrored}) : mirrored;
    }

    private GeoScene align(GraphDocument.Step step) {
        if (meshes.isEmpty()) return this;
        double x = alignment(step, 0, bounds.minX(), bounds.maxX());
        double y = alignment(step, 1, bounds.minY(), bounds.maxY());
        double z = alignment(step, 2, bounds.minZ(), bounds.maxZ());
        return transform(x, y, z, 0, 0, 0, 1, 1, 1);
    }

    private static double alignment(GraphDocument.Step step, int axis, float min, float max) {
        return switch (Math.round(limit(step.safeValue(axis), 0, 3, 0))) {
            case 1 -> -min;
            case 2 -> -(min + (double) max) / 2;
            case 3 -> -max;
            default -> 0;
        };
    }

    private static final class Rotation {
        private final double xx, xy, xz, yx, yy, yz, zx, zy, zz;

        Rotation(double x, double y, double z) {
            double cx = Math.cos(x), sx = Math.sin(x);
            double cy = Math.cos(y), sy = Math.sin(y);
            double cz = Math.cos(z), sz = Math.sin(z);
            xx = cz * cy;
            xy = cz * sy * sx - sz * cx;
            xz = cz * sy * cx + sz * sx;
            yx = sz * cy;
            yy = sz * sy * sx + cz * cx;
            yz = sz * sy * cx - cz * sx;
            zx = -sy;
            zy = cy * sx;
            zz = cy * cx;
        }

        double x(double x, double y, double z) { return xx * x + xy * y + xz * z; }
        double y(double x, double y, double z) { return yx * x + yy * y + yz * z; }
        double z(double x, double y, double z) { return zx * x + zy * y + zz * z; }
    }

    private static GeoScene box(float width, float height, float depth) {
        float x = width / 2f, y = height / 2f, z = depth / 2f;
        Builder mesh = new Builder(24, 12);
        mesh.face(x, 0, 0, 0, 0, -z, 0, y, 0, 1, 0, 0);
        mesh.face(-x, 0, 0, 0, 0, z, 0, y, 0, -1, 0, 0);
        mesh.face(0, y, 0, x, 0, 0, 0, 0, -z, 0, 1, 0);
        mesh.face(0, -y, 0, x, 0, 0, 0, 0, z, 0, -1, 0);
        mesh.face(0, 0, z, x, 0, 0, 0, y, 0, 0, 0, 1);
        mesh.face(0, 0, -z, -x, 0, 0, 0, y, 0, 0, 0, -1);
        return mesh.scene();
    }

    private static GeoScene plane(float width, float depth) {
        Builder mesh = new Builder(4, 2);
        mesh.face(0, 0, 0, width / 2f, 0, 0, 0, 0, -depth / 2f, 0, 1, 0);
        return mesh.scene();
    }

    private static GeoScene sphere(float radius, int latitude, int longitude) {
        int ringCount = latitude - 1;
        Builder mesh = new Builder(2 + ringCount * longitude, 2 * ringCount * longitude);
        Circle circle = new Circle(longitude);
        for (int row = 0; row < ringCount; row++) {
            double angle = (row + 1) * Math.PI / latitude;
            double ring = Math.sin(angle);
            double ny = Math.cos(angle);
            for (int col = 0; col < longitude; col++) {
                double nx = ring * circle.cos[col];
                double nz = ring * circle.sin[col];
                mesh.vertex(radius * nx, radius * ny, radius * nz, nx, ny, nz);
            }
        }
        int north = mesh.vertex(0, radius, 0, 0, 1, 0);
        int south = mesh.vertex(0, -radius, 0, 0, -1, 0);
        int lastRing = (ringCount - 1) * longitude;
        for (int col = 0; col < longitude; col++) {
            int next = (col + 1) % longitude;
            mesh.triangle(north, next, col);
            mesh.triangle(lastRing + col, lastRing + next, south);
        }
        for (int row = 0; row < ringCount - 1; row++) {
            mesh.connectRings(row * longitude, (row + 1) * longitude, longitude);
        }
        return mesh.scene();
    }

    private static GeoScene cylinder(float radius, float height, int count, boolean caps) {
        Builder mesh = new Builder(caps ? count * 4 + 2 : count * 2, (caps ? 4 : 2) * count);
        Circle circle = new Circle(count);
        for (int side = 0; side < 2; side++) {
            float y = side == 0 ? height / 2f : -height / 2f;
            for (int i = 0; i < count; i++) {
                double x = circle.cos[i], z = circle.sin[i];
                mesh.vertex(x * radius, y, z * radius, x, 0, z);
            }
        }
        mesh.connectRings(0, count, count);
        if (caps) {
            cap(mesh, circle, radius, height / 2f, 1);
            cap(mesh, circle, radius, -height / 2f, -1);
        }
        return mesh.scene();
    }

    static void cap(Builder mesh, Circle circle, float radius, float y, int normalY) {
        int center = mesh.vertex(0, y, 0, 0, normalY, 0);
        int count = circle.cos.length;
        for (int i = 0; i < count; i++) {
            mesh.vertex(circle.cos[i] * radius, y, circle.sin[i] * radius, 0, normalY, 0);
        }
        for (int i = 0; i < count; i++) {
            int a = center + 1 + i;
            int b = center + 1 + (i + 1) % count;
            if (normalY > 0) mesh.triangle(center, b, a);
            else mesh.triangle(center, a, b);
        }
    }

    private static GeoScene torus(float major, float minor, int rowCount, int colCount) {
        // Keep the radius of the ring strictly positive at the innermost surface.
        double tube = Math.min(minor, major * .999);
        Builder mesh = new Builder(rowCount * colCount, 2 * rowCount * colCount);
        Circle ring = new Circle(rowCount);
        Circle section = new Circle(colCount);
        for (int row = 0; row < rowCount; row++) {
            double cx = ring.cos[row], cz = ring.sin[row];
            for (int col = 0; col < colCount; col++) {
                double c = section.cos[col], s = section.sin[col];
                double r = major + tube * c;
                mesh.vertex(r * cx, tube * s, r * cz, c * cx, s, c * cz);
            }
        }
        for (int row = 0; row < rowCount; row++) {
            mesh.connectRings(row * colCount, ((row + 1) % rowCount) * colCount, colCount);
        }
        return mesh.scene();
    }

    static final class Circle {
        final double[] cos, sin;

        Circle(int count) {
            cos = new double[count];
            sin = new double[count];
            for (int i = 0; i < count; i++) {
                double radians = i * (2 * Math.PI / count);
                cos[i] = Math.cos(radians);
                sin[i] = Math.sin(radians);
            }
        }
    }

    static final class Builder {
        private final float[] positions, normals;
        private final int[] indices;
        private int vertexCount, triangleCount;

        Builder(int vertices, int triangles) {
            positions = new float[vertices * 3];
            normals = new float[vertices * 3];
            indices = new int[triangles * 3];
        }

        int vertex(double x, double y, double z, double nx, double ny, double nz) {
            int offset = vertexCount * 3;
            positions[offset] = (float) x;
            positions[offset + 1] = (float) y;
            positions[offset + 2] = (float) z;
            normals[offset] = (float) nx;
            normals[offset + 1] = (float) ny;
            normals[offset + 2] = (float) nz;
            return vertexCount++;
        }

        void triangle(int a, int b, int c) {
            int offset = triangleCount++ * 3;
            indices[offset] = a;
            indices[offset + 1] = b;
            indices[offset + 2] = c;
        }

        void connectRings(int start, int end, int count) {
            for (int i = 0; i < count; i++) {
                int next = (i + 1) % count;
                triangle(start + i, start + next, end + i);
                triangle(start + next, end + next, end + i);
            }
        }

        void face(float x, float y, float z, float ux, float uy, float uz,
                  float vx, float vy, float vz, float nx, float ny, float nz) {
            int a = vertex(x - ux - vx, y - uy - vy, z - uz - vz, nx, ny, nz);
            int b = vertex(x + ux - vx, y + uy - vy, z + uz - vz, nx, ny, nz);
            int c = vertex(x + ux + vx, y + uy + vy, z + uz + vz, nx, ny, nz);
            int d = vertex(x - ux + vx, y - uy + vy, z - uz + vz, nx, ny, nz);
            triangle(a, b, c);
            triangle(a, c, d);
        }

        GeoScene scene() {
            Mesh mesh = new Mesh(positions, normals, indices, Bounds.measure(positions),
                    DEFAULT_RED, DEFAULT_GREEN, DEFAULT_BLUE);
            return new GeoScene(Collections.singletonList(mesh));
        }
    }

    static float size(GraphDocument.Step step, int slot) {
        return limit(step.safeValue(slot), .001f, 10_000f, 1f);
    }

    static int segments(GraphDocument.Step step, int slot, int minimum) {
        return Math.round(limit(step.safeValue(slot), minimum, MAX_SEGMENTS, minimum));
    }

    private static float channel(GraphDocument.Step step, int slot) {
        return limit(step.safeValue(slot), 0f, 1f, 0f);
    }

    private static double angle(GraphDocument.Step step, int slot) {
        float degrees = step.safeValue(slot);
        return Float.isFinite(degrees) ? Math.toRadians(degrees % 360f) : 0;
    }

    static float limit(float value, float min, float max, float fallback) {
        return Float.isFinite(value) ? Math.max(min, Math.min(max, value)) : fallback;
    }

    static float world(double coordinate) {
        return (float) Math.max(-MAX_POSITION, Math.min(MAX_POSITION, coordinate));
    }
}
