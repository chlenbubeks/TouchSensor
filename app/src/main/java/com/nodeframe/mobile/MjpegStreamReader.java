package com.nodeframe.mobile;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Reads bounded JPEG parts from an HTTP multipart MJPEG response. */
final class MjpegStreamReader {
    private static final int MAX_FRAME_BYTES = 8 * 1024 * 1024;
    private static final int MAX_HEADER_BYTES = 16 * 1024;
    private static final int MAX_LINE_BYTES = 4 * 1024;

    private final InputStream input;
    private final String boundary;

    MjpegStreamReader(InputStream input, String type) throws IOException {
        this.input = input;
        boundary = parseBoundary(type);
    }

    static String parseBoundary(String type) throws IOException {
        for (String item : type.split(";")) {
            int separator = item.indexOf('=');
            if (separator < 0 || !"boundary".equalsIgnoreCase(item.substring(0, separator).trim())) continue;
            String value = item.substring(separator + 1).trim();
            if (value.startsWith("\"") && value.endsWith("\"") && value.length() > 1) {
                value = value.substring(1, value.length() - 1);
            }
            if (value.isEmpty() || value.length() > 70) break;
            for (int index = 0; index < value.length(); index++) {
                char character = value.charAt(index);
                if (character < 32 || character > 126) throw invalid();
            }
            return "--" + value;
        }
        throw invalid();
    }

    byte[] nextFrame() throws IOException {
        String line;
        int bytes = 0;
        do {
            line = readLine();
            if (line == null || isBoundary(line, true)) return null;
            bytes += line.length() + 1;
            if (bytes > MAX_HEADER_BYTES) throw invalid();
        } while (!isBoundary(line, false));

        int length = -1;
        bytes = 0;
        while (!(line = requireLine()).isEmpty()) {
            bytes += line.length() + 1;
            if (bytes > MAX_HEADER_BYTES) throw invalid();
            int separator = line.indexOf(':');
            if (separator < 0) continue;
            String name = line.substring(0, separator).trim().toLowerCase(Locale.ROOT);
            String value = line.substring(separator + 1).trim();
            if ("content-length".equals(name)) length = parseLength(value);
        }
        return length > 0 ? readExactly(input, length) : readJpeg(input);
    }

    static byte[] readSingleFrame(InputStream input, long reportedLength) throws IOException {
        if (reportedLength > MAX_FRAME_BYTES) throw invalid();
        return reportedLength > 0 ? readExactly(input, (int) reportedLength) : readJpeg(input);
    }

    private boolean isBoundary(String line, boolean end) {
        // MIME delimiters may carry transport padding after the boundary or closing "--".
        int trimmedLength = line.length();
        while (trimmedLength > 0) {
            char character = line.charAt(trimmedLength - 1);
            if (character != ' ' && character != '\t') break;
            trimmedLength--;
        }
        String delimiter = line.substring(0, trimmedLength);
        String suffix = end ? "--" : "";
        if (delimiter.equals(boundary + suffix)) return true;
        // Some camera servers include the leading '--' in the MIME boundary parameter.
        return boundary.startsWith("----") && delimiter.equals(boundary.substring(2) + suffix);
    }

    private static int parseLength(String value) throws IOException {
        try {
            int length = Integer.parseInt(value);
            if (length < 1 || length > MAX_FRAME_BYTES) throw invalid();
            return length;
        } catch (NumberFormatException invalid) {
            throw invalid();
        }
    }

    private static byte[] readExactly(InputStream input, int size) throws IOException {
        byte[] frame = new byte[size];
        int offset = 0;
        while (offset < size) {
            int read = input.read(frame, offset, size - offset);
            if (read < 0) throw new EOFException("Incomplete JPEG part");
            offset += read;
        }
        return frame;
    }

    private String requireLine() throws IOException {
        String line = readLine();
        if (line == null) throw new EOFException("Incomplete MJPEG headers");
        return line;
    }

    private String readLine() throws IOException {
        ByteArrayOutputStream line = new ByteArrayOutputStream(128);
        int value;
        int bytes = 0;
        while ((value = input.read()) != -1) {
            if (value == '\n') break;
            if (++bytes > MAX_LINE_BYTES) throw invalid();
            if (value != '\r') line.write(value);
        }
        return value < 0 && line.size() == 0 ? null : new String(line.toByteArray(), StandardCharsets.ISO_8859_1);
    }

    /** Handles omitted Content-Length, including JPEG segments with embedded EXIF thumbnails. */
    private static byte[] readJpeg(InputStream input) throws IOException {
        ByteArrayOutputStream frame = new ByteArrayOutputStream(32 * 1024);
        if (read(input, frame) != 255 || read(input, frame) != 216) throw invalid();
        boolean entropy = false;
        while (true) {
            if (read(input, frame) != 255) {
                if (entropy) continue;
                throw invalid();
            }
            int marker;
            do {
                marker = read(input, frame);
            } while (marker == 255);
            if (marker == 217) return frame.toByteArray();
            if (entropy && (marker == 0 || marker >= 208 && marker <= 215)) continue;
            if (marker < 192 || marker >= 208 && marker <= 216) throw invalid();
            int segment = (read(input, frame) << 8) | read(input, frame);
            if (segment < 2) throw invalid();
            for (int offset = 2; offset < segment; offset++) read(input, frame);
            entropy = marker == 218;
        }
    }

    private static int read(InputStream input, ByteArrayOutputStream frame) throws IOException {
        if (frame.size() >= MAX_FRAME_BYTES) throw invalid();
        int value = input.read();
        if (value < 0) throw new EOFException("Incomplete JPEG frame");
        frame.write(value);
        return value;
    }

    private static IOException invalid() {
        return new IOException("Invalid or oversized MJPEG response");
    }
}
