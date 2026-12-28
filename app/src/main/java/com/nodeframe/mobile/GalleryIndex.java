package com.nodeframe.mobile;

import java.util.*;

/** One sorted stream per MediaStore collection. Preserve the user's selection order across tabs. */
final class GalleryIndex {
    static final int PHOTO = 1, VIDEO = 2, AUDIO = 4, VISUAL = PHOTO | VIDEO, SOUND = AUDIO | VIDEO;

    record Item(
            String uri, String name, int kind, String folder, long date, long duration, long id) {}

    static final Comparator<Item> NEWEST =
            Comparator.comparingLong(Item::date)
                    .thenComparingLong(Item::id)
                    .reversed()
                    .thenComparing(Item::uri);

    static List<Item> filter(List<Item> all, int mask, String folder) {
        ArrayList<Item> result = new ArrayList<>();
        for (Item item : all) {
            if ((item.kind & mask) == 0) continue;
            if (folder.isEmpty() || folder.equals(item.folder)) result.add(item);
        }
        return result;
    }

    static String duration(long ms) {
        long seconds = Math.max(0, ms / 1000);
        return (seconds >= 3600 ? seconds / 3600 + ":" : "")
                + (seconds >= 3600 && seconds / 60 % 60 < 10 ? "0" : "")
                + seconds / 60 % 60
                + ":"
                + (seconds % 60 < 10 ? "0" : "")
                + seconds % 60;
    }

    private GalleryIndex() {}
}
