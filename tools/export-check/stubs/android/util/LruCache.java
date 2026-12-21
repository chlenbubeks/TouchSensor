package android.util;

import java.util.LinkedHashMap;

public class LruCache<K, V> {
    private final LinkedHashMap<K, V> values = new LinkedHashMap<>(10, .75f, true);
    private final int max;

    public LruCache(int count) {
        max = count;
    }

    public V get(K k) {
        return values.get(k);
    }

    public V put(K k, V v) {
        if (!values.containsKey(k) && values.size() >= max)
            remove(values.keySet().iterator().next());
        return values.put(k, v);
    }

    public V remove(K k) {
        V old = values.remove(k);
        if (old != null) entryRemoved(true, k, old, null);
        return old;
    }

    public void evictAll() {
        while (!values.isEmpty()) remove(values.keySet().iterator().next());
    }

    protected void entryRemoved(boolean e, K k, V old, V now) {}
}
