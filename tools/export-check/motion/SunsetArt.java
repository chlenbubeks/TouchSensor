package com.nodeframe.mobile;

import static java.lang.Math.*;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.Random;

import javax.imageio.ImageIO;

/** Original animation plates. Four camera setups with lead-in and run-out for real trim handles. */
public final class SunsetArt {
    static final int W = 720,
            H = 1280,
            SHOTS = 4,
            LENGTH = 60,
            HANDLE = 8,
            TAKE = LENGTH + HANDLE * 2;
    final int shot;
    final double t;
    Graphics2D g;
    static final int INK = 0x101d33, DARK = 0x172d44, BRIGHT = 0xffe8a1, HOT = 0xff6942;

    SunsetArt(int index) {
        shot = index / TAKE;
        t = (index % TAKE - HANDLE) / 60.;
    }

    static Color color(int rgb) {
        return new Color(rgb);
    }

    void paint(int rgb) {
        g.setColor(color(rgb));
    }

    void fade(int rgb, int alpha) {
        g.setColor(new Color(rgb & 0xffffff | alpha << 24, true));
    }

    void grad(double y1, double y2, int... stops) {
        float[] values = new float[stops.length];
        Color[] colors = new Color[stops.length];
        for (int i = 0; i < stops.length; i++) {
            values[i] = (float) i / (stops.length - 1);
            colors[i] = color(stops[i]);
        }
        g.setPaint(new LinearGradientPaint(0, (float) y1, 0, (float) y2, values, colors));
    }

    void glow(double x, double y, double r, int rgb, int strength) {
        g.setPaint(
                new RadialGradientPaint(
                        (float) x,
                        (float) y,
                        (float) r,
                        new float[] {0, 1},
                        new Color[] {
                            new Color(rgb & 0xffffff | strength << 24, true),
                            new Color(rgb & 0xffffff, true)
                        }));
        oval(x, y, r, r);
    }

    void rect(double x, double y, double w, double h) {
        g.fill(new Rectangle2D.Double(x, y, w, h));
    }

    void round(double x, double y, double w, double h, double r) {
        g.fill(new RoundRectangle2D.Double(x, y, w, h, r, r));
    }

    void oval(double x, double y, double w, double h) {
        g.fill(new Ellipse2D.Double(x - w, y - h, w * 2, h * 2));
    }

    void line(double w, double... xy) {
        g.setStroke(new BasicStroke((float) w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(path(xy));
    }

    Path2D path(double... xy) {
        Path2D.Double p = new Path2D.Double();
        p.moveTo(xy[0], xy[1]);
        for (int i = 2; i < xy.length; i += 2) p.lineTo(xy[i], xy[i + 1]);
        return p;
    }

    void poly(double... xy) {
        g.fill(path(xy));
    }

    void type(String text, double x, double y, int size) {
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, size));
        g.drawString(text, (float) x, (float) y);
    }

    /** Sky, illuminated cumulus, distant ridges and a mirrored harbour. */
    void coast(double sun, double sea, double pan) {
        grad(-150, sea, 0x0e2248, 0x225983, 0x4998aa, 0xf79c82, 0xffac64, 0xffce7c);
        rect(-720, -600, 2400, sea + 600);
        Random rng = new Random(717);
        double sy = sea - 246;
        glow(sun, sy, 430, 0xff9245, 143);
        for (int i = 0; i < 46; i++) {
            double x = rng.nextDouble() * 1720 - 460 - pan * .08 - t * 18;
            double y = rng.nextDouble() * (sea - 220) - 80;
            double h = 2 + rng.nextDouble() * 24, w = h * (3 + rng.nextDouble() * 11);
            if (abs(x - sun) < 180 && y < sy + 80) continue;
            fade(y < sy - 100 ? 0xff9980 : 0xffb86d, 146);
            poly(
                    x - w, y, x + w, y - h * .42, x + w * .4, y - h * .59, x + w * .2, y - h,
                    x - w * .21, y - h * .56);
            fade(0xffdd92, 175);
            poly(x - w * 1.4, y + 3, x + w, y - h * .42, x + w * .1, y + 1);
        }
        double sr = shot == 2 ? 93 : 108;
        glow(sun, sy, sr * 2, 0xffdb74, 192);
        grad(sy - sr, sy + sr, 0xfffee4, 0xffefa8, 0xffda78);
        oval(sun, sy, sr, sr);
        for (int i = 0; i < 9; i++) {
            double y = sy + 49 + i * 13;
            fade(0xff8958, 100);
            poly(sun - 185, y, sun + 150, y - 5, sun - 70, y + 1 + i);
        }
        for (int s = 0; s < 3; s++) {
            double offset = pan * (.11 + .09 * s);
            paint(new int[] {0xc46565, 0x834965, 0x493955}[s]);
            Path2D.Double p = new Path2D.Double();
            p.moveTo(-700, sea);
            for (int x = -700; x < 1500; x += 7) {
                double d = x + offset;
                double height =
                        (1 - s * .25)
                                * (95
                                        + 56 * cos(d * .013 + 1.9 * s)
                                        + 66 * cos(d * .0054 + .5 * s)
                                        + 14 * sin(d * .06)
                                        + rng.nextDouble() * 7);
                p.lineTo(x, min(sea, sea - height));
            }
            p.lineTo(1520, sea);
            g.fill(p);
        }
        // Pull the near silhouettes across the far shore independently of the mountains.
        rng = new Random(123);
        for (double i = -470; i < 1710; ) {
            int w = 7 + rng.nextInt(28), h = 15 + rng.nextInt(96);
            if (rng.nextDouble() < .09) h += 76;
            double x = i - pan * .42, y = sea - h;
            paint(0x323451);
            rect(x, y, w, h + 5);
            rect(x + w * .3, y - 6, w * .44, 6);
            if (h > 80) line(1, x + w * .5, y, x + w * .5, y - 24);
            paint(x > sun ? 0xef8663 : 0xf8af6d);
            rect(x > sun ? x : x + w - 1.8, y, 1.8, h);
            for (int k = 0; k < 6; k++) {
                fade(0xffbf66, 70 + rng.nextInt(136));
                rect(x + rng.nextDouble() * (w - 5), y + 5 + rng.nextDouble() * (h - 8), 3, 2);
            }
            i += w + 1;
        }
        glow(sun, sea - 54, 274, 0xff7131, 132);
        grad(sea, sea + 672, 0xd66658, 0x56516a, 0x214560, 0x121e39, 0x0b1627);
        rect(-720, sea, 2400, 1600);
        for (int i = 0; i < 2000; i++) {
            double u = rng.nextDouble(),
                    v = rng.nextDouble(),
                    x = -160 + u * 1070 - pan * .16,
                    y = sea + 610 * v * v;
            double k = abs(x - sun) / (65 + v * 100);
            boolean light = k < rng.nextDouble() * 1.6;
            fade(
                    light ? 0xffc06c : 0x1e304e,
                    light ? 100 + rng.nextInt(130) : rng.nextInt(95) + 30);
            rect(x + 9 * sin(v * 104 + t * 5), y, rng.nextDouble() * (6 + v * 60), .8 + v * 2.2);
        }
        glow(sun, sea + 20, 180, 0xff964b, 90);
        for (int i = 0; i < 10; i++) {
            double x = 150 + i * 16 + sin(i) * 67 + t * 130,
                    y = sy - 122 + i * 10 + cos(i) * 52 - t * 21;
            double r = (5 + 3 * cos(i * 1.7)), wing = r * (.4 + .45 * sin(t * 10 + i));
            paint(DARK);
            poly(
                    x - r,
                    y - wing,
                    x - r * .24,
                    y - 2,
                    x,
                    y,
                    x + r * .36,
                    y - 3,
                    x + r,
                    y - wing * .68,
                    x,
                    y + 2.3);
        }
    }

    /** A train side in longitudinal coordinates. Windows, doors and bogies move with the car. */
    void car(double x, double y, double scale, boolean front, int index) {
        AffineTransform before = g.getTransform();
        g.translate(x, y);
        g.scale(scale, scale);
        paint(INK);
        rect(-755, -119, 770, 84);
        for (int i = -705; i <= -84; i += 536) {
            for (int j = 0; j < 2; j++) {
                paint(0x0b1427);
                oval(i + j * 84, -30, 28, 28);
                paint(0x41415a);
                oval(i + j * 84, -30, 18, 18);
                paint(INK);
                oval(i + j * 84, -30, 11, 11);
            }
            paint(DARK);
            round(i - 37, -61, 155, 35, 10);
            paint(INK);
            rect(i - 25, -46, 132, 9);
            paint(0x84606a);
            line(2, i - 23, -50, i + 110, -50);
        }
        paint(0x33364a);
        rect(-556, -84, 430, 47);
        paint(INK);
        for (int i = -548; i < -154; i += 38) rect(i, -78, 31, 34);
        paint(0x121f33);
        round(-748, -328, 748, 254, 24);
        paint(0x3c4455);
        rect(-664, -338, 450, 22);
        paint(0xffbb67);
        rect(-667, -339, 456, 3);
        for (int i = -647; i < -230; i += 10) {
            paint(0x233144);
            rect(i, -334, 4, 14);
        }
        if (index % 2 == 0) {
            paint(INK);
            line(6, -155, -331, -234, -378, -147, -411);
            line(3, -207, -336, -242, -376, -167, -412);
            line(5, -202, -412, -94, -412);
            paint(HOT);
            line(1.5, -198, -415, -101, -415);
        }
        grad(-330, -72, 0xffc277, 0xc2b8a0, 0x738494, 0x415474);
        round(-743, -321, 746, 246, 17);
        paint(0x2a3e57);
        rect(-742, -287, 745, 141);
        paint(0xf04c37);
        rect(-742, -147, 745, 33);
        paint(0xffbc72);
        rect(-742, -151, 745, 4);
        paint(0x233450);
        rect(-742, -108, 745, 9);
        paint(0xffc36d);
        rect(-720, -316, 723, 3);
        for (int i = 0; i < 6; i++) {
            int vx = -724 + i * 117;
            boolean door = i == 1 || i == 4;
            if (door) {
                paint(0x172b40);
                round(vx, -298, 110, 221, 6);
                paint(0x718092);
                round(vx + 3, -296, 104, 212, 4);
                paint(0xd44536);
                rect(vx + 3, -147, 104, 33);
                paint(0x162c43);
                rect(vx + 53, -296, 4, 216);
            }
            for (int j = 0; j < (door ? 2 : 1); j++) {
                int left = vx + (door ? 8 + j * 51 : 0), w = door ? 41 : 108;
                paint(INK);
                round(left, -279, w, 112, 10);
                grad(-273, -171, 0xd18c65, 0xffe494, 0xef7f40);
                round(left + 4, -275, w - 8, 102, 7);
                paint(0x402e43);
                rect(left + 5, -258, w - 10, 3);
                if (!door) {
                    paint(0x554451);
                    rect(left + w * .6, -274, 4, 96);
                    for (int h = 0; h < 3; h++) {
                        int r = left + 14 + 25 * h;
                        line(1.4, r, -255, r, -239);
                        oval(r, -236, 3.7, 4);
                    }
                    paint(0x48374b);
                    round(left + 6, -198, 38, 25, 9);
                    round(left + 48, -194, 54, 21, 7);
                    fade(0xfffdd7, 88);
                    poly(left + 9, -176, left + 63, -275, left + 91, -275, left + 36, -176);
                }
            }
            if (i == 3) {
                paint(BRIGHT);
                type("SUNSET   /   07", vx, -125, 12);
            }
        }
        if (front) cab();
        g.setTransform(before);
    }

    void cab() {
        paint(INK);
        round(-22, -318, 263, 266, 42);
        paint(0xd0ab83);
        round(-18, -318, 259, 241, 39);
        grad(-325, -64, 0xffdc8c, 0xffb55f, 0xf76842, 0x8e343c);
        round(-13, -313, 254, 236, 37);
        paint(0x132337);
        round(-11, -305, 250, 163, 32);
        grad(-292, -151, 0x3f6680, 0x203f58, 0x172743);
        round(-3, -295, 231, 137, 21);
        fade(0xa1ecf3, 58);
        poly(16, -163, 99, -295, 133, -295, 53, -163);
        poly(65, -164, 145, -295, 156, -295, 77, -164);
        paint(INK);
        rect(112, -294, 8, 139);
        rect(-4, -169, 228, 11);
        round(47, -296, 134, 38, 7);
        paint(0xffed99);
        type("07   COAST", 61, -270, 19);
        paint(0x111b2a);
        line(3, 6, -155, 84, -196);
        line(3, 55, -184, 103, -210);
        line(3, 124, -155, 209, -196);
        line(3, 173, -184, 216, -203);
        paint(0x191f32);
        round(-12, -137, 251, 29, 10);
        paint(0xe3ad78);
        type("S  /  L", 94, -113, 16);
        for (int x : new int[] {29, 198}) {
            paint(BRIGHT);
            round(x - 25, -132, 50, 18, 5);
            paint(0xfffff5);
            round(x - 20, -130, 40, 13, 4);
            glow(x, -123, 75, 0xff9b3e, 174);
            fade(0xffe397, 200);
            poly(x - 115, -124, x, -126, x + 132, -123, x, -121);
        }
        paint(INK);
        round(6, -89, 216, 46, 11);
        paint(0x334154);
        rect(15, -83, 201, 12);
        paint(0x0c1325);
        rect(85, -92, 59, 38);
        paint(0x6a5660);
        rect(89, -90, 52, 8);
        paint(HOT);
        line(2, -8, -306, 2, -318, 205, -318, 222, -311);
    }

    void bridge(double rail, double scale, double offset) {
        AffineTransform m = g.getTransform();
        g.translate(0, rail);
        g.scale(1, scale);
        paint(INK);
        rect(-1200, -4, 3200, 36);
        rect(-1200, 121, 3200, 13);
        for (int i = -15; i <= 15; i++) {
            double x = i * 134 - offset % 536;
            rect(x, 10, 12, 120);
            line(12, x, 118, x + 132, 33);
            line(4, x, 32, x + 132, 116);
            paint(0x624354);
            line(2, x, 110, x + 118, 33);
            paint(INK);
            if ((i % 4 + 4) % 4 == 0) {
                rect(x - 30, 130, 74, 710);
                rect(x - 57, 139, 126, 50);
                paint(0x423248);
                rect(x + 31, 141, 11, 600);
                paint(INK);
            }
        }
        paint(0xf07f4c);
        rect(-1120, -9, 3300, 5);
        paint(0x565164);
        rect(-1100, 8, 3200, 4);
        paint(0x0d192b);
        rect(-1080, 23, 3200, 9);
        for (int i = -1200; i < 1860; i += 33) rect(i - offset % 33, -27, 3, 28);
        rect(-1400, -29, 3500, 3);
        g.setTransform(m);
    }

    void pole(double x, double ground, double width) {
        AffineTransform m = g.getTransform();
        g.translate(x, ground);
        g.scale(width, width);
        paint(INK);
        poly(-12, 400, -6, -850, 7, -850, 11, 400);
        rect(-104, -760, 221, 10);
        rect(-61, -622, 153, 10);
        line(6, -84, -751, 4, -664, 94, -756);
        for (int i = -2; i <= 2; i++) {
            rect(i * 43 - 3, -794, 7, 36);
            for (int h = 1; h <= 5; h++) rect(i * 43 - 5, -799 + h * 6, 11, 3);
        }
        rect(-20, -440, 45, 60);
        paint(0xff9248);
        rect(-19, -430, 42, 6);
        paint(0x4e3e50);
        rect(5, -615, 2, 632);
        g.setTransform(m);
    }

    void draw() {
        double t = this.t;
        double pan = new double[] {t * 184, t * 503, t * 450, 180 * t}[shot];
        double sea = new double[] {756, 761, 790, 759}[shot];
        double sun = new double[] {505, 201, 562, 362}[shot] - t * 29;
        coast(sun, sea, pan);
        AffineTransform saved = g.getTransform();
        double scale = new double[] {.74 + .27 * t, .44, 1.47 - .16 * t, .29}[shot];
        double rail = new double[] {922 + t * 56, 816, 994, 745}[shot];
        double slope = new double[] {.18, .015, -.18, -.055}[shot];
        double engine =
                new double[] {206 + 193 * t, 125 + 928 * t, 1080 - 874 * t, 10 + 692 * t}[shot];
        g.translate(360, rail);
        g.shear(0, slope);
        g.translate(-360, -rail);
        paint(DARK);
        for (int j = -1; j <= 2; j++) {
            double u = 154 + 610 * j - pan % 610;
            rect(u - 3, rail - 560 * scale, 8, 564 * scale);
            line(6, u - 34, rail - 506 * scale, u + 152, rail - 506 * scale);
            line(3, u + 4, rail - 461 * scale, u + 109, rail - 505 * scale);
            line(2, u + 71, rail - 504 * scale, u + 71, rail - 411 * scale);
        }
        line(2, -770, rail - 411 * scale, 1510, rail - 411 * scale);
        line(1.4, -770, rail - 452 * scale, 1510, rail - 452 * scale);
        for (int k = 4; k >= 0; k--)
            car(engine - k * 761 * scale, rail + sin(t * 19 + k) * .48, scale, k == 0, k);
        bridge(rail, max(.72, scale), pan);
        g.setTransform(saved);
        glow(sun, sea - 119, 209, 0xff8844, 60);
        // Outside the focus plane the power lines and foreground move fastest.
        for (int k = 0; k < 3; k++) {
            g.setStroke(new BasicStroke(k == 0 ? 3 : 1.6f));
            paint(INK);
            double shift = pan * .46;
            g.draw(
                    new QuadCurve2D.Double(
                            -530 - shift,
                            -90 + 27 * k,
                            70 - shift,
                            376 + 26 * k,
                            1320 - shift,
                            6 + 6 * k));
        }
        if (shot == 0) pole(75 - 350 * t, 1110, 1.37);
        if (shot == 1) pole(1110 - 1200 * t, 1040, 1.24);
        if (shot == 2) pole(1150 - 1670 * t, 1120, 1.45);
        if (shot == 3) pole(713 - 96 * t, 955, 1.14);
        for (int j = 0; j < 2; j++) {
            Random rng = new Random(47 + j);
            paint(j == 0 ? 0x1a283b : 0x0c1629);
            for (int i = -120; i <= 210; i++) {
                double x = i * 12 - pan * (j + 1) * 1.55,
                        y =
                                1270
                                        + j * 52
                                        - 81 * sin(i * .044 + j)
                                        - 35 * cos(i * .19)
                                        - rng.nextDouble() * 42;
                double r = 11 + rng.nextDouble() * 26;
                oval(x, y, r, r);
                rect(x - 12, y, 26, 320);
                if (i % 2 == 0) line(2.5, x, y, x - 6, y - r - 18);
            }
        }
        if (shot == 3) {
            paint(0x10192d);
            line(15, -50, 1151, 935, 1046);
            line(4, -80, 1175, 942, 1066);
            for (int i = 0; i < 7; i++) {
                double x = i * 192 - 300 * t;
                rect(x, 1140 - .105 * x, 12, 215);
            }
        }
    }

    BufferedImage frame(int width) {
        int height = width * 16 / 9;
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(
                RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.scale(width / 720., height / 1280.);
        draw();
        g.dispose();
        return img;
    }

    public static void main(String[] args) throws Exception {
        int width = Integer.parseInt(args[0]), h = width * 16 / 9;
        if (args.length > 1) {
            for (int i = 1; i < args.length; i++)
                ImageIO.write(
                        new SunsetArt(Integer.parseInt(args[i])).frame(width),
                        "png",
                        new File("take-" + args[i] + ".png"));
            return;
        }
        byte[] row = new byte[3 * width * h];
        BufferedOutputStream out = new BufferedOutputStream(System.out);
        for (int i = 0; i < TAKE * SHOTS; i++) {
            BufferedImage b = new SunsetArt(i).frame(width);
            int j = 0;
            for (int px :
                    ((java.awt.image.DataBufferInt) b.getRaster().getDataBuffer()).getData()) {
                row[j++] = (byte) (px >> 16);
                row[j++] = (byte) (px >> 8);
                row[j++] = (byte) px;
            }
            out.write(row);
        }
        out.flush();
    }
}
