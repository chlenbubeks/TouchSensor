package com.nodeframe.mobile;

import static com.nodeframe.mobile.GraphDocument.Type.*;
import static com.nodeframe.mobile.TimelineCheck.ok;

import android.graphics.Bitmap;

import org.json.*;

import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

import javax.imageio.ImageIO;

public final class Geometry16Check {
    static int align(int n) {
        return (n + 3) & ~3;
    }

    static byte[] model(String mode) throws Exception {
        BufferedImage png = new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB);
        png.setRGB(0, 0, 0xffff0000);
        png.setRGB(1, 0, 0xff00ff00);
        png.setRGB(0, 1, 0xff0000ff);
        png.setRGB(1, 1, 0x7fffffff);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(png, "png", out);
        byte[] texture = out.toByteArray();
        byte[] json =
                ("""
{
  "asset":{"version":"2.0"}, "scene":0,"scenes":[{"nodes":[0]}],
  "nodes":[{"children":[1,2]},{"name":"Color card","mesh":0},{"name":"Mirrored","mesh":0,"scale":[-1,1,1],"translation":[2.5,0,0]}],
  "meshes":[{"primitives":[{"material":0,"indices":2,"attributes":{"POSITION":0,"TEXCOORD_0":1}}]}],
  "materials":[{"alphaMode":"%s","extensions":{"KHR_materials_unlit":{}},
                "pbrMetallicRoughness":{"baseColorTexture":{"index":0}}}],
  "textures":[{"source":0,"sampler":0}],"samplers":[{"magFilter":9728}],
  "images":[{"bufferView":2,"mimeType":"image/png"}],
  "extensionsUsed":["KHR_materials_unlit"],
  "buffers":[{"byteLength":%d}],
  "bufferViews":[{"buffer":0,"byteLength":80,"byteStride":20},{"buffer":0,"byteOffset":80,"byteLength":12},
                 {"buffer":0,"byteOffset":92,"byteLength":%d}],
  "accessors":[{"bufferView":0,"componentType":5126,"count":4,"type":"VEC3","min":[-1,-1,0],"max":[1,1,0]},
               {"bufferView":0,"byteOffset":12,"componentType":5126,"count":4,"type":"VEC2"},
               {"bufferView":1,"componentType":5123,"count":6,"type":"SCALAR"}]
}
""")
                        .formatted(mode, 92 + texture.length, texture.length)
                        .getBytes(StandardCharsets.UTF_8);
        int total = 28 + align(json.length) + align(92 + texture.length);
        ByteBuffer b = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(0x46546c67)
                .putInt(2)
                .putInt(total)
                .putInt(align(json.length))
                .putInt(0x4e4f534a)
                .put(json);
        while (b.position() % 4 != 0) b.put((byte) 32);
        b.putInt(align(92 + texture.length)).putInt(0x004e4942);
        float[] values = {-1, -1, 0, 0, 1, 1, -1, 0, 1, 1, 1, 1, 0, 1, 0, -1, 1, 0, 0, 0};
        for (float n : values) b.putFloat(n);
        for (int i : new int[] {0, 1, 2, 2, 3, 0}) b.putShort((short) i);
        b.put(texture);
        return b.array();
    }

    static GlbModel parse(byte[] bytes) throws Exception {
        return GlbModel.read(
                new ByteArrayInputStream(bytes),
                (source, offset, length, s, t, n) -> {
                    BufferedImage image =
                            ImageIO.read(new ByteArrayInputStream(source, offset, length));
                    int w = image.getWidth(), h = image.getHeight();
                    return new GeoSurface.Texture(
                            w, h, image.getRGB(0, 0, w, h, null, 0, w), s, t, n);
                });
    }

    static GraphDocument.Node node(GraphDocument.Type type) {
        return new GraphDocument().add(type, 0, 0);
    }

    static void check(String mode) throws Exception {
        byte[] data = model(mode);
        GlbModel model = parse(data);
        ok(
                model.names().length == 3 && model.names()[1].contains("Color card"),
                "select GLB object");
        GraphDocument g = new GraphDocument();
        var file = g.add(GEO_GLB, 0, 0);
        file.uri = "content://sample/model";
        file.label = "card.glb";
        file.setValue(0, 1);
        var camera = g.add(GEO_RENDER, 200, 0);
        camera.setValue(1, 0);
        camera.setValue(2, 0);
        camera.setValue(3, 4);
        g.connect(file.id, camera.id);
        ok(
                "content://sample/model"
                        .equals(GraphDocument.fromJson(g.toJson()).find(file.id).uri),
                "GLB URI");
        for (int id = 1; id <= 2; id++) {
            file.setValue(0, id);
            GeoScene scene = model.scene(new GraphDocument.Step(file));
            ok(scene.meshes().size() == 1 && scene.bounds().minX() == -1, "normalize");
            for (GraphDocument.Type op :
                    new GraphDocument.Type[] {
                        GEO_NULL, GEO_TRANSFORM, GEO_SUBDIVIDE, GEO_FLAT_NORMALS, GEO_WELD
                    }) {
                var effect = node(op);
                GeoScene processed =
                        GeoScene.evaluate(new GraphDocument.Step(effect), new GeoScene[] {scene});
                Bitmap b = GeoRenderer.render(processed, new GraphDocument.Step(camera), 128, 128);
                int left = id == 1 ? 44 : 84, right = id == 1 ? 84 : 44;
                ok(
                        b.getPixel(left, 44) == 0xffff0000
                                && b.getPixel(right, 44) == 0xff00ff00
                                && b.getPixel(left, 84) == 0xff0000ff,
                        "uv " + op + " " + id + " " + Integer.toHexString(b.getPixel(left, 44)));
                int expect = mode.equals("OPAQUE") ? 255 : mode.equals("MASK") ? 0 : 127;
                ok(
                        (b.getPixel(right, 84) >>> 24) == expect,
                        "alpha " + op + " " + id + " " + (b.getPixel(right, 84) >>> 24));
            }
        }
        for (int len : new int[] {0, 12, data.length - 3}) {
            boolean failed = false;
            try {
                parse(Arrays.copyOf(data, len));
            } catch (IOException e) {
                failed = true;
            }
            ok(failed, "truncated GLB");
        }
        data[8] = 0;
        data[9] = 0;
        boolean failed = false;
        try {
            parse(data);
        } catch (IOException e) {
            failed = true;
        }
        ok(failed, "chunk bounds");
    }

    static void field() {
        var box = node(GEO_BOX);
        var instance = node(GEO_COPY);
        GeoScene scene = GeoScene.evaluate(new GraphDocument.Step(box), new GeoScene[0]);
        GeoScene copies =
                GeoScene.evaluate(new GraphDocument.Step(instance), new GeoScene[] {scene});
        var field = node(GEO_FIELD);
        field.setValue(0, 1.5f);
        field.setValue(3, 1f);
        GeoScene result = GeoScene.evaluate(new GraphDocument.Step(field), new GeoScene[] {copies});
        ok(result.meshes().size() == 3, "field count");
        ok(
                result.meshes().get(0) == copies.meshes().get(0)
                        && result.meshes().get(2) == copies.meshes().get(2),
                "outer field unaffected");
        ok(
                result.meshes().get(1).position(0, 1) == copies.meshes().get(1).position(0, 1) + 1
                        && result.meshes().get(1).red() > copies.meshes().get(1).red(),
                "lift and tint");
    }

    static void bands() {
        int rate = 48000;
        BandWindow win = new BandWindow(rate, 0, rate);
        for (int i = 0; i < rate; i++) {
            float x = (float) Math.sin(2 * Math.PI * i * (i < rate / 2 ? 62 : 8000) / rate);
            win.stereo[2 * i] = x;
            win.stereo[2 * i + 1] = -x;
        }
        var band = node(AUDIO_BAND);
        band.setValue(3, 45);
        var low = new GraphDocument.Step(band);
        band.setValue(0, 6000);
        band.setValue(1, 10000);
        var hi = new GraphDocument.Step(band);
        ok(
                win.value(low, 400000) > .5
                        && win.value(low, 950000) < .01
                        && win.value(hi, 400000) < .01
                        && win.value(hi, 950000) > .5,
                "custom band");
    }

    public static void main(String[] args) throws Exception {
        field();
        bands();
        for (String mode : new String[] {"OPAQUE", "MASK", "BLEND"}) check(mode);
        if (args.length == 2 && args[0].equals("--fixture"))
            Files.write(Path.of(args[1]), model("BLEND"));
        System.out.println(
                "PASS GLB hierarchy, mirroring, embedded PNG, UV, OPAQUE/MASK/BLEND, mesh"
                    + " operations, malformed chunks, sphere field and node bands");
    }
}
