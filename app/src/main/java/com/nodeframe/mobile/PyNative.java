package com.nodeframe.mobile;

/** The Android editor uses only the service client. Also loaded by the host JNI checks. */
final class PyNative {
    static { System.loadLibrary("tspython"); }
    static synchronized native byte[] execute(byte[] bootstrap, byte[] source, byte[] packet,
                                              byte[] result, int millis);
}
