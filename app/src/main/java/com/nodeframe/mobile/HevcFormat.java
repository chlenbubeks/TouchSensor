package com.nodeframe.mobile;

import android.media.MediaFormat;
import java.nio.ByteBuffer;

/** A missing KEY_PROFILE does not rule out a Main stream. Read the bounded prefix of every
 * Annex B SPS in Android's csd-0 without advancing the extractor or the format's buffers. */
final class HevcFormat {
    private HevcFormat() {}

    static boolean main8(MediaFormat format) {
        try {
            ByteBuffer data = format.getByteBuffer("csd-0");
            if (data == null || data.remaining() > 1_048_576) return false;
            int start = -1, zeros = 0;
            boolean found = false;
            for (int i = data.position(); i <= data.limit(); i++) {
                int value = i == data.limit() ? -1 : data.get(i) & 255;
                if (value == -1 || (value == 1 && zeros >= 2)) {
                    if (start >= 0) {
                        int end = i - zeros;
                        if (end < start + 2 || data.get(start) < 0 || (data.get(start+1) & 7) == 0)
                            return false;
                        if (((data.get(start) >> 1) & 63) == 33) {
                            if (!sps(data,start + 2,end)) return false;
                            found = true;
                        }
                    }
                    start = i + 1;
                } else if (start < 0 && value != 0) return false;
                zeros = value == 0 ? zeros + 1 : 0;
            }
            return found;
        } catch (RuntimeException malformed) {
            return false;
        }
    }

    private static boolean sps(ByteBuffer data, int start, int end) {
        Bits bits = new Bits();
        // Remove emulation prevention bytes. Only parse through bit_depth_chroma_minus8.
        int zeros = 0;
        for (int i = start; i < end && bits.length < bits.bytes.length; i++) {
            byte b = data.get(i);
            if (b == 3 && zeros >= 2) {
                if (i+1 == end || (data.get(i+1)&255) > 3) return false;
                zeros = 0;
                continue;
            }
            bits.bytes[bits.length++] = b;
            zeros = b == 0 ? zeros + 1 : 0;
        }
        bits.skip(4);
        int layers = bits.read(3);
        if (layers > 6) return false;
        bits.skip(1);
        // profile_space 0, either tier, general_profile_idc 1 (Main).
        if ((bits.read(8) & 0xdf) != 1) return false;
        bits.skip(88);
        int extra = 0;
        for (int i = 0; i < layers; i++) {
            if (bits.read(1) != 0) extra += 88;
            if (bits.read(1) != 0) extra += 8;
        }
        if (layers > 0) bits.skip(2 * (8 - layers) + extra);
        if (bits.ue() > 15 || bits.ue() != 1) return false; // SPS id and 4:2:0
        if (bits.ue() == 0 || bits.ue() == 0) return false;
        if (bits.read(1) != 0) for (int i=0; i<4; i++) bits.ue();
        return bits.ue() == 0 && bits.ue() == 0;
    }

    private static final class Bits {
        final byte[] bytes = new byte[192];
        int length, bit;
        void skip(int n) {
            bit += n;
            if (bit > length * 8) throw new IllegalArgumentException();
        }
        int read(int n) {
            int value = 0;
            for (int i=0; i<n; i++) {
                if (bit >= length * 8) throw new IllegalArgumentException();
                value = (value << 1) | ((bytes[bit >>> 3] >>> (7 - (bit & 7))) & 1);
                bit++;
            }
            return value;
        }
        int ue() {
            int n = 0;
            while (read(1) == 0) if (++n > 16) throw new IllegalArgumentException();
            return (1 << n) - 1 + read(n);
        }
    }
}
