package com.nodeframe.mobile;
/** The CPU-only probe never invokes EGL or shader rendering. */
final class TopShader implements AutoCloseable {
    static final String DEFAULT = "void main() { gl_FragColor = vec4(1.0); }";
    @Override public void close() { }
}
