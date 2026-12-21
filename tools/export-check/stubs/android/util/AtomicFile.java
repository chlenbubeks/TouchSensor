package android.util;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/** Host-only double. Exercises the version store, not Android crash recovery. */
public final class AtomicFile {
    private final File file, staging;

    public AtomicFile(File f) {
        file = f;
        staging = new File(file.getPath() + ".pending");
    }

    public FileOutputStream startWrite() throws IOException {
        return new FileOutputStream(staging);
    }

    public void finishWrite(FileOutputStream out) throws IOException {
        out.close();
        Files.move(staging.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }

    public void failWrite(FileOutputStream out) {
        try {
            out.close();
        } catch (IOException ignored) {
        }
        staging.delete();
    }

    public byte[] readFully() throws IOException {
        return Files.readAllBytes(file.toPath());
    }

    public void delete() {
        file.delete();
        staging.delete();
    }
}
