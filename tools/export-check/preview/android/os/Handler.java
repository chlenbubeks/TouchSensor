package android.os;

import java.util.ArrayDeque;

/** Virtual main thread. An idle turn only runs when advanced by the host check. */
public final class Handler {
    public final ArrayDeque<Runnable> tasks = new ArrayDeque<>();
    public boolean post(Runnable action) { return tasks.offer(action); }
    public boolean postDelayed(Runnable action, long delay) { return tasks.offer(action); }
    public void removeCallbacks(Runnable action) { tasks.removeIf(task -> task == action); }
}
