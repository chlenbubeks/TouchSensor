package com.nodeframe.mobile;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Project-local revisions. Continuous edits on the same control form one step. */
final class GraphHistory {
    private static final int LIMIT = 64;
    private static final long MERGE_NANOS = 450_000_000L;
    private record Revision(String json, ProjectSettings before, ProjectSettings after) {}
    private final List<Revision> revisions = new ArrayList<>();
    private int cursor;
    private String key;
    private long lastEdit;

    GraphHistory(GraphDocument initial) { this(initial.toJson()); }

    GraphHistory(String initial) { revisions.add(new Revision(Objects.requireNonNull(initial), null, null)); }

    boolean record(String json) { return record(json, null); }

    boolean record(String json, String coalesceKey) { return record(json, coalesceKey, null, null); }

    // A montage commit may resize the timeline in the same undo step as it changes the graph.
    boolean record(String json, String coalesceKey, ProjectSettings before, ProjectSettings after) {
        boolean resized = before != null && after != null && !before.equals(after);
        if (resized) coalesceKey = null;
        Revision entry = new Revision(json, resized ? before : null, resized ? after : null);
        if (!resized && Objects.equals(json, revisions.get(cursor).json)) {
            if (coalesceKey == null) finishEdit();
            return false;
        }
        long now = System.nanoTime();
        boolean replace = cursor > 0 && cursor == revisions.size() - 1 && coalesceKey != null
                && coalesceKey.equals(key) && now - lastEdit <= MERGE_NANOS;
        if (replace && json.equals(revisions.get(cursor - 1).json)) {
            revisions.remove(cursor);
            cursor--;
            finishEdit();
            return true;
        }
        if (replace) {
            revisions.set(cursor, entry);
        } else {
            revisions.subList(cursor + 1, revisions.size()).clear();
            revisions.add(entry);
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

    void collectSnapshots(List<String> sink) {
        for (Revision r : revisions) sink.add(r.json);
    }

    boolean canUndo() { return cursor > 0; }
    boolean canRedo() { return cursor + 1 < revisions.size(); }

    /** Preserve any project settings the user has since changed independently. */
    ProjectSettings settingsForStep(boolean forward, ProjectSettings current) {
        if (forward ? !canRedo() : !canUndo()) return current;
        Revision step = revisions.get(forward ? cursor + 1 : cursor);
        if (!current.equals(forward ? step.before : step.after)) return current;
        return forward ? step.after : step.before;
    }

    String undo() {
        finishEdit();
        return canUndo() ? revisions.get(--cursor).json : null;
    }

    String redo() {
        finishEdit();
        return canRedo() ? revisions.get(++cursor).json : null;
    }

    void finishEdit() { key = null; }
}
