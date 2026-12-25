package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.f;

import static java.lang.Math.*;

import org.json.JSONObject;

import java.util.Arrays;

/**
 * Time integral of speed curves which can overshoot the playback limits. Only extrema and crossings
 * matter. Even a multi-hour Bezier needs a handful of doubles, and values on either side of a cut
 * share the same source clock. For Beziers u is the parameter along the curve and x(u) is edit
 * time.
 */
final class BoundedRate {
    private static final double LOW = .05f, HIGH = 16;
    private static final double A = 9 * log(2), B = 14, C = 1.70158, D = 2.59491;
    private final String shape;
    private final double start, range;
    private final double x1, x2, x3, y1, y2, y3;
    private final boolean weighted;
    private final double[] breaks, prefix, floor;

    BoundedRate(JSONObject left, JSONObject right, double a, double d, String kind) {
        start = a;
        range = d;
        shape = kind;
        double[] extrema = new double[8];
        int n = 0;
        extrema[n++] = 0;
        weighted = shape.equals("Bezier") && (left.has("outTime") || right.has("inTime"));
        if (weighted) {
            double x = MotionEase.weight(left, "out"), y = 1.0 - MotionEase.weight(right, "in");
            x1 = 3 * x;
            x2 = 3 * (y - 2 * x);
            x3 = 1 - x1 - x2;
        } else {
            x1 = 1;
            x2 = x3 = 0;
        }
        if (shape.equals("Bezier")) {
            double p = f(left, "out", (float) a), q = f(right, "in", (float) (a + d));
            if (!Double.isFinite(p) || !Double.isFinite(q)) throw Timeline.invalid();
            y1 = 3 * (p - a);
            y2 = 3 * (q - 2 * p + a);
            y3 = d - y1 - y2;
            // Roots of the derivative of the vertical Bezier coordinate.
            if (y3 == 0) {
                if (y2 != 0) n = add(extrema, n, -y1 / (2 * y2));
            } else {
                double discriminant = y2 * y2 - 3 * y3 * y1;
                if (discriminant > 0) {
                    double s = -y2 - copySign(sqrt(discriminant), y2);
                    n = add(extrema, n, s / (3 * y3));
                    n = add(extrema, n, y1 / s);
                }
            }
        } else {
            y1 = y2 = y3 = 0;
            switch (kind) {
                case "Elastic" -> {
                    for (int i = 1; i <= 5; i++) n = add(extrema, n, (i * PI - atan(A / B)) / B);
                }
                case "BackIn" -> extrema[n++] = 2 * C / (3 * (C + 1));
                case "BackOut" -> extrema[n++] = 1 - 2 * C / (3 * (C + 1));
                case "BackInOut" -> {
                    extrema[n++] = D / (3 * (D + 1));
                    extrema[n++] = 1 - D / (3 * (D + 1));
                }
                default -> throw Timeline.invalid();
            }
        }
        extrema[n++] = 1;
        Arrays.sort(extrema, 0, n);
        double[] split = new double[3 * n];
        int count = 1;
        for (int i = 1; i < n; i++) {
            double l = extrema[i - 1], r = extrema[i];
            if (!(l < r)) continue;
            double v0 = rate(l), v1 = rate(r);
            // Split each monotone portion at the 0.05x and 16x limits.
            for (int j = 0; j < 2; j++) {
                double boundary = (j == 0) == (v0 < v1) ? LOW : HIGH;
                if (boundary <= min(v0, v1) || boundary >= max(v0, v1)) continue;
                double lo = l, hi = r;
                for (int trial = 0; trial < 54; trial++) {
                    double mid = (lo + hi) * .5;
                    if ((rate(mid) < boundary) == (v0 < v1)) lo = mid;
                    else hi = mid;
                }
                split[count++] = (lo + hi) * .5;
            }
            split[count++] = r;
        }
        breaks = Arrays.copyOf(split, count);
        prefix = new double[count];
        floor = new double[count - 1];
        for (int i = 0; i < count - 1; i++) {
            double mid = rate((breaks[i] + breaks[i + 1]) * .5);
            floor[i] = mid < LOW ? LOW : mid > HIGH ? HIGH : 0;
            prefix[i + 1] = prefix[i] + section(i, breaks[i + 1]);
        }
    }

    private static int add(double[] a, int n, double value) {
        if (value > 0 && value < 1) a[n++] = value;
        return n;
    }

    private double time(double u) {
        return u * (x1 + u * (x2 + u * x3));
    }

    private double parameter(double x) {
        if (!weighted || x <= 0 || x >= 1) return x;
        double l = 0, r = 1, u = x;
        // A Newton step handles most samples. Fall back to the remaining
        // bracket near a stationary tangent, including the case x1=3, x2=-6.
        for (int i = 0; i < 52; i++) {
            double err = time(u) - x;
            if (abs(err) < 1e-14) return u;
            if (err > 0) r = u;
            else l = u;
            double derivative = x1 + u * (2 * x2 + 3 * u * x3);
            double candidate = u - err / derivative;
            u = candidate > l && candidate < r && i < 12 ? candidate : (l + r) * .5;
        }
        return u;
    }

    private static double back(double t, double c) {
        return t * t * ((1 + c) * t - c);
    }

    private static double primitive(double t, double c) {
        return t * t * t * ((1 + c) * t / 4 - c / 3);
    }

    private double rate(double u) {
        if (shape.equals("Bezier")) return start + u * (y1 + u * (y2 + u * y3));
        double t =
                switch (shape) {
                    case "Elastic" -> 1 - exp(-A * u) * cos(B * u);
                    case "BackIn" -> back(u, C);
                    case "BackOut" -> 1 - back(1 - u, C);
                    default -> u < .5 ? .5 * back(2 * u, D) : 1 - .5 * back(2 - 2 * u, D);
                };
        return start + range * t;
    }

    private double integral(double u) {
        if (shape.equals("Bezier")) {
            // Integrate the product y(u) * x'(u), a polynomial of degree five.
            double p0 = start * x1;
            double p1 = start * x2 + y1 * x1 / 2;
            double p2 = start * x3 + (2 * y1 * x2 + y2 * x1) / 3;
            double p3 = (3 * y1 * x3 + 2 * y2 * x2 + y3 * x1) / 4;
            double p4 = (3 * y2 * x3 + 2 * y3 * x2) / 5;
            double p5 = y3 * x3 / 2;
            return u * (p0 + u * (p1 + u * (p2 + u * (p3 + u * (p4 + u * p5)))));
        }
        double t =
                switch (shape) {
                    case "Elastic" ->
                            u
                                    - (A + exp(-A * u) * (B * sin(B * u) - A * cos(B * u)))
                                            / (A * A + B * B);
                    case "BackIn" -> primitive(u, C);
                    case "BackOut" -> u - primitive(1, C) + primitive(1 - u, C);
                    default ->
                            u < .5
                                    ? .25 * primitive(2 * u, D)
                                    : u - .5 + .25 * primitive(2 - 2 * u, D);
                };
        return start * u + range * t;
    }

    private double section(int i, double u) {
        double left = breaks[i];
        if (floor[i] > 0) return floor[i] * (time(u) - time(left));
        return integral(u) - integral(left);
    }

    double area(double x) {
        if (x >= 1) return prefix[prefix.length - 1];
        if (x <= 0) return 0;
        double u = parameter(x);
        int i = 0;
        while (i + 2 < breaks.length && u > breaks[i + 1]) i++;
        return prefix[i] + section(i, u);
    }
}
