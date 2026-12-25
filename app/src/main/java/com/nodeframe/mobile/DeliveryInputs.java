package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.RenderJournal.check;

import org.json.JSONObject;

import java.io.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.zip.CRC32;

/**
 * Checkpoint identity for a frozen scene. Providers can expose a pipe, an unknown size or no
 * last-modified column. Read sequentially, including the gaps between the header, middle and tail
 * of large inputs.
 */
final class DeliveryInputs {
    private DeliveryInputs() {}

    /** Stable cache namespace per file. An unverified preview can never seed a verified export. */
    static final class Versions {
        static final Versions UNCHECKED = new Versions(new JSONObject());
        private final Map<String, String> identities = new HashMap<>();

        Versions(JSONObject verified) {
            for (Iterator<String> it = verified.keys(); it.hasNext(); ) {
                String key = it.next();
                identities.put(key, "checked:" + verified.optString(key) + ":" + key);
            }
        }

        String key(String uri) {
            return identities.getOrDefault(uri, uri);
        }
    }

    interface Open {
        InputStream open(String id, boolean cube) throws IOException;
    }

    interface Status {
        void reading(int index, int total, long bytes);
    }

    static Map<String, Boolean> collect(DeliveryPlan p) throws IOException {
        LinkedHashMap<String, Boolean> ids = new LinkedHashMap<>();
        if (p.program != null) {
            p.program.collectMedia(ids);
            if (p.options.includeAudio && DeliveryAudio.audible(p.sound))
                ids.put(p.sound.uri, false);
        } else {
            for (int i = 0; i < p.cut.clips.length(); i++) {
                JSONObject c = p.cut.clips.optJSONObject(i);
                if (!p.cut.enabled(Timeline.track(c))) continue;
                // Include audio even in video-only renders. It can drive keyframes.
                PortableProject.walk(
                        c,
                        (ref, lut) -> {
                            if (lut || ref.startsWith("content://")) ids.put(ref, lut);
                            return ref;
                        },
                        0);
            }
        }
        return ids;
    }

    static JSONObject scan(DeliveryPlan plan, Open source, Status status, BooleanSupplier stop)
            throws IOException {
        Map<String, Boolean> files = collect(plan);
        JSONObject result = new JSONObject();
        byte[] buffer = new byte[256 * 1024];
        int index = 0;
        for (var item : files.entrySet()) {
            check(stop);
            index++;
            String id = item.getKey();
            boolean lut = item.getValue();
            if (lut ? !PortableProject.uuid(id) : !id.startsWith("content://"))
                throw PortableProject.invalidPack();
            status.reading(index, files.size(), 0);
            try (InputStream input = source.open(id, lut)) {
                if (input == null) throw new FileNotFoundException();
                CRC32 crc = new CRC32();
                long length = 0, next = 1 << 20;
                for (; ; ) {
                    check(stop);
                    int n = input.read(buffer);
                    if (n < 0) break;
                    if (n == 0) throw new EOFException();
                    crc.update(buffer, 0, n);
                    length += n;
                    if (length >= next) {
                        status.reading(index, files.size(), length);
                        next = length + (1 << 20);
                    }
                }
                if (length == 0) throw new EOFException();
                Timeline.put(
                        result, id, (lut ? "cube/" : "media/") + length + "/" + crc.getValue());
            } catch (InterruptedIOException interrupted) {
                throw interrupted;
            } catch (IOException | RuntimeException failure) {
                throw new IOException(
                        String.format(
                                AppLanguage.locale(),
                                tr(
                                        "Cannot read %s %d of %d. Restore the original and retry.",
                                        "Не читается %s %d из %d. Верни исходный файл и повтори."),
                                lut ? "LUT" : tr("source", "источник"),
                                index,
                                files.size()),
                        failure);
            }
        }
        check(stop);
        return result;
    }

    static boolean same(JSONObject expected, JSONObject actual) {
        if (expected == null || actual == null || expected.length() != actual.length())
            return false;
        for (Iterator<String> it = expected.keys(); it.hasNext(); ) {
            String id = it.next();
            if (!actual.has(id) || !expected.optString(id).equals(actual.optString(id)))
                return false;
        }
        return true;
    }
}
