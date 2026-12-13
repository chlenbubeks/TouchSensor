package com.nodeframe.mobile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.math.BigDecimal;
import java.util.Arrays;

final class IndexedFrameProbe {
    public static void main(String[] args) throws Exception {
        long[] decodeOrder = Files.lines(Path.of(args[0])).filter(s -> !s.isBlank())
                .mapToLong(s -> new BigDecimal(s.trim()).movePointRight(6).longValueExact()).toArray();
        long[] times = decodeOrder.clone();
        Arrays.sort(times);
        if (Arrays.equals(decodeOrder, times)) throw new AssertionError("B-frame fixture did not reorder");
        if (times[0] != 0 || times[1] - times[0] == times[2] - times[1]) {
            throw new AssertionError("Fixture should have a zero origin and variable PTS spacing");
        }
        for (long us = -5_000; us <= times[times.length - 1] + 30_000; us += 113) verify(times, us);
        for (long us = times[times.length - 1]; us >= 0; us -= 2083) verify(times, us);
        long[] exactTies = {0, 1000, 2000, 9000};
        for (long us : new long[]{0, 500, 1000, 1500, 2000, 5500, 9000, 10000}) verify(exactTies, us);
        System.out.println("Indexed frame choice matches scan reference across VFR/B-frames, ties, reverse, and EOF.");
    }

    private static void verify(long[] times, long us) {
        long difference = Long.MAX_VALUE;
        int expected = -1;
        for (int i = 0; i < times.length; i++) {
            long distance = Math.abs(times[i] - us);
            if (distance <= difference) {
                difference = distance;
                expected = i;
            }
        }
        int actual = IndexedExportVideo.closestIndex(times, us);
        if (actual != expected) throw new AssertionError(actual + " != " + expected + " at " + us);
    }
}
