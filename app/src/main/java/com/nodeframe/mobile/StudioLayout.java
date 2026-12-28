package com.nodeframe.mobile;

/** Decisions shared by the library, landscape editor and vertical tool shelf. Units are dp. */
final class StudioLayout {
    private StudioLayout() {}

    static int columns(int available, int gap, int minimum) {
        return Math.max(
                1, Math.min(3, (Math.max(available, 0) + gap) / Math.max(1, minimum + gap)));
    }

    static int inspector(int available, float scale) {
        int wanted = Math.round(Math.min(326f * scale, Math.max(240f * scale, available * .385f)));
        // Two inspectors must leave the centre of the graph accessible.
        return Math.max(1, Math.min(wanted, (available - Math.round(38 * scale)) / 2));
    }

    static int shelf(int h, boolean collapsed) {
        if (collapsed) return CutLayout.TAB + 4;
        return h >= 525 ? 116 : h >= 385 ? 110 : 102;
    }

    static int timelineTracks(int h, float ratio, int tools) {
        int room = Math.max(0, h - tools - 10);
        int keep = Math.min(room, Math.max(Math.min(76, room / 2), Math.round(h * .37f)));
        return Math.max(0, Math.min(room - keep, Math.max(47, Math.round(h * ratio))));
    }

    static int panelWidth(int width, float ratio) {
        int keep = Math.min(278, Math.max(84, Math.round(width * .43f)));
        return Math.max(0, Math.min(width - keep - 11, Math.max(224, Math.round(width * ratio))));
    }

    static String key(String s) {
        return s.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е').trim();
    }

    static boolean matches(String text, int type, int filter, String[] words) {
        if (filter != 0 && type != filter) return false;
        for (String word : words) if (!text.contains(word)) return false;
        return true;
    }
}
