package com.nodeframe.mobile;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Project-local revisions. Continuous edits on the same control form one step. */
final class GraphHistory {
    private static final int LIMIT = 64;
    private static final long MERGE_NANOS = 450_000_000L;
    private final List<String> revisions = new ArrayList<>();
    private int cursor;
    private String key;
    private long lastEdit;

    GraphHistory(GraphDocument initial) { this(initial.toJson()); }

    GraphHistory(String initial) { revisions.add(Objects.requireNonNull(initial)); }

    boolean record(String json) { return record(json, null); }

    boolean record(String json, String coalesceKey) {
        if (Objects.equals(json, revisions.get(cursor))) {
            if (coalesceKey == null) finishEdit();
            return false;
        }
        long now = System.nanoTime();
        boolean replace = cursor > 0 && cursor == revisions.size() - 1 && coalesceKey != null
                && coalesceKey.equals(key) && now - lastEdit <= MERGE_NANOS;
        if (replace && json.equals(revisions.get(cursor - 1))) {
            revisions.remove(cursor);
            cursor--;
            finishEdit();
            return true;
        }
        if (replace) {
            revisions.set(cursor, json);
        } else {
            revisions.subList(cursor + 1, revisions.size()).clear();
            revisions.add(json);
            cursor++;
            if (revisions.size() > LIMIT) {
                revisions.remove(0);
                cursor--;
            }
        }
        key = coalesceKey;
        lastEdit = now;
        return true;
    }

    boolean canUndo() { return cursor > 0; }
    boolean canRedo() { return cursor + 1 < revisions.size(); }

    String undo() {
        finishEdit();
        return canUndo() ? revisions.get(--cursor) : null;
    }

    String redo() {
        finishEdit();
        return canRedo() ? revisions.get(++cursor) : null;
    }

    void finishEdit() { key = null; }
}
