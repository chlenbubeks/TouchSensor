package com.nodeframe.mobile;

/** Immutable glTF base-color material. UV and vertex RGBA are interpolated in perspective. */
final class GeoSurface {
    static final int STRIDE = 6;
    final float[] attrs;
    final Texture texture;
    final float alpha, cutoff, metallic, roughness;
    final int mode; // glTF OPAQUE, MASK and BLEND
    final boolean unlit, doubleSided;
    final float[] emission;

    GeoSurface(
            float[] attrs,
            Texture texture,
            float alpha,
            float cutoff,
            int mode,
            boolean unlit,
            boolean two,
            float metal,
            float roughness,
            float[] emission) {
        this.attrs = attrs;
        this.texture = texture;
        this.alpha = alpha;
        this.cutoff = cutoff;
        this.mode = mode;
        this.unlit = unlit;
        doubleSided = two;
        metallic = metal;
        this.roughness = roughness;
        this.emission = emission;
    }

    GeoSurface remap(float[] updated) {
        return new GeoSurface(
                updated,
                texture,
                alpha,
                cutoff,
                mode,
                unlit,
                doubleSided,
                metallic,
                roughness,
                emission);
    }

    boolean sameVertex(int a, int b) {
        for (int k = 0; k < STRIDE; k++)
            if (attrs[a * STRIDE + k] != attrs[b * STRIDE + k]) return false;
        return true;
    }

    record Texture(int width, int height, int[] pixels, int wrapS, int wrapT, boolean nearest) {
        static int address(int i, int n, int mode) {
            if (mode == 33071) return Math.min(n - 1, Math.max(0, i));
            if (mode == 33648) {
                i = Math.floorMod(i, 2 * n);
                return i >= n ? 2 * n - i - 1 : i;
            }
            return Math.floorMod(i, n);
        }

        int sample(double u, double v) {
            double x = u * width - .5, y = v * height - .5;
            if (nearest)
                return pixels[
                        width * address((int) Math.floor(y + .5), height, wrapT)
                                + address((int) Math.floor(x + .5), width, wrapS)];
            int l = (int) Math.floor(x), t = (int) Math.floor(y);
            int x0 = address(l, width, wrapS), x1 = address(l + 1, width, wrapS);
            int y0 = address(t, height, wrapT) * width, y1 = address(t + 1, height, wrapT) * width;
            float k = (float) (x - l);
            return TopRaster.mix(
                    TopRaster.mix(pixels[y0 + x0], pixels[y0 + x1], k),
                    TopRaster.mix(pixels[y1 + x0], pixels[y1 + x1], k),
                    (float) (y - t));
        }
    }
}
