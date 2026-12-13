package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Objects;

/** Local editing transaction. The live graph is updated only by applyTo. */
final class MontageDraft {
    private record State(Montage edit, String[] inputs, int selected, int frame) {}
    private final ArrayDeque<State> past = new ArrayDeque<>(), future = new ArrayDeque<>();
    final GraphDocument graph;
    final GraphDocument.Node node;
    int selected;
    int cursor;

    MontageDraft(GraphDocument document, String id) {
        graph = GraphDocument.fromJson(document.toJson());
        node = graph.find(id);
        if (node == null || node.montage() == null) throw new IllegalArgumentException("Unknown montage");
    }

    Montage edit() { return node.montage(); }
    Montage.Shot current() { return edit().shot(selected); }
    GraphDocument.Node source(int port) { return graph.find(node.input(port)); }
    boolean canUndo() { return !past.isEmpty(); }
    boolean canRedo() { return !future.isEmpty(); }

    private State snapshot() {
        String[] links = new String[Montage.PORTS];
        for (int i = 0; i < links.length; i++) links[i] = node.input(i);
        return new State(edit(), links, selected, cursor);
    }
    private static void restore(GraphDocument target, String id, State state) {
        GraphDocument.Node dest = target.find(id);
        for (int i = 0; i < state.inputs.length; i++) {
            String next = state.inputs[i];
            if (next != null && target.connectionError(next, id, i) != null) {
                throw new IllegalArgumentException(tr("A source has changed", "Один из источников изменился"));
            }
        }
        for (int i = 0; i < state.inputs.length; i++) {
            String next = state.inputs[i];
            if (Objects.equals(next, dest.input(i))) continue;
            if (next == null) target.disconnect(id, i);
            else target.connect(next, id, i);
        }
        dest.setMontage(state.edit);
    }
    void applyTo(GraphDocument target) { restore(target, node.id, snapshot()); }

    void history(boolean forward) {
        ArrayDeque<State> from = forward ? future : past;
        if (from.isEmpty()) return;
        (forward ? past : future).push(snapshot());
        State state = from.pop();
        restore(graph, node.id, state);
        cursor = state.frame;
        selected = state.selected;
    }
    private void commit(Montage edit, String[] inputs, int index, int frame) {
        State previous = snapshot();
        if (previous.edit.equals(edit) && Arrays.equals(previous.inputs, inputs)) return;
        restore(graph, node.id, new State(edit, inputs, index, frame));
        future.clear();
        past.push(previous);
        if (past.size() > 64) past.removeLast();
        selected = index;
        cursor = Math.max(0, Math.min(edit.frames - 1, frame));
    }
    void seek(int frame) {
        cursor = Math.max(0, Math.min(edit().frames - 1, frame));
        selected = edit().indexAt(cursor);
    }
    void select(int index) {
        selected = Math.max(0, Math.min(edit().size() - 1, index));
        cursor = edit().start(selected);
    }
    void replace(Montage.Shot shot) {
        Montage next = edit().replace(selected, shot);
        int local = Math.min(shot.frames() - 1, Math.max(0, cursor - edit().start(selected)));
        commit(next, snapshot().inputs, selected, next.start(selected) + local);
    }
    void insert(Montage.Shot shot) {
        Montage next = edit().insert(selected + 1, shot);
        commit(next, snapshot().inputs, selected + 1, next.start(selected + 1));
    }
    void split() {
        commit(edit().split(selected, cursor), snapshot().inputs, selected + 1, cursor);
    }
    void trim(boolean head) {
        int local = cursor - edit().start(selected);
        Montage.Shot shot = current();
        if (local < 0 || local >= shot.frames()) return;
        if (head) {
            Montage.Shot first = new Montage.Shot(shot.port(), shot.frames() - local, shot.source(local),
                    shot.speed(), shot.transition(), shot.overlap());
            Montage next = edit().replace(selected, first);
            commit(next, snapshot().inputs, selected, next.start(selected));
        } else {
            replace(shot.duration(local + 1));
        }
    }
    void remove() {
        if (edit().size() == 1) return;
        Montage next = edit().remove(selected);
        int index = Math.min(selected, next.size() - 1);
        commit(next, snapshot().inputs, index, next.start(index));
    }
    void move(int delta) {
        int dest = selected + delta;
        if (dest < 0 || dest >= edit().size()) return;
        Montage next = edit().move(selected, dest);
        commit(next, snapshot().inputs, dest, next.start(dest));
    }
    int portOf(String sourceId) {
        for (int i = 0; i < Montage.PORTS; i++) if (sourceId.equals(node.input(i))) return i;
        return -1;
    }
    void assign(String sourceId, boolean insert, int length) {
        String error = graph.connectionError(sourceId, node.id, 0);
        if (error != null) throw new IllegalArgumentException(error);
        String[] links = snapshot().inputs;
        int port = portOf(sourceId);
        if (port < 0) {
            if (!insert && links[current().port()] == null) port = current().port();
            for (int i = 0; i < links.length && port < 0; i++) if (links[i] == null) port = i;
            if (port < 0) throw new IllegalArgumentException(tr("Disconnect an unused input first (six sources maximum)",
                    "Сначала отключи лишний вход. Доступно шесть источников"));
            links[port] = sourceId;
        }
        int index = insert ? selected + 1 : selected;
        Montage next = insert ? edit().insert(index, Montage.Shot.cut(port, length))
                : edit().replace(index, current().withPort(port));
        commit(next, links, index, next.start(index));
    }
}
