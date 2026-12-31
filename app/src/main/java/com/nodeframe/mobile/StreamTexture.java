package com.nodeframe.mobile;

import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.opengl.*;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.Surface;

import java.io.IOException;
import java.nio.*;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * One external video texture per active decoder. Bind only during a read: the serial prefetch
 * worker and the renderer can exchange ownership, and a GLSL composition may already be current.
 */
final class StreamTexture implements AutoCloseable {
    private static final int EXTERNAL = GLES11Ext.GL_TEXTURE_EXTERNAL_OES;
    private static final String VERTEX =
            "attribute vec2 position; uniform mat4 st; uniform vec4 basis; varying highp vec2 uv;\n"
                    + "void main(){gl_Position=vec4(position,0.,1.);"
                    + "vec2 p=vec2(dot(basis.xy,position),dot(basis.zw,position));"
                    + "uv=(st*vec4(.5+.5*p.x,.5-.5*p.y,0.,1.)).xy;}";
    private static final String FRAGMENT =
            "#extension GL_OES_EGL_image_external : require\n"
                + "precision highp float; uniform samplerExternalOES frame; varying highp vec2"
                + " uv;\n"
                + "void main(){gl_FragColor=vec4(texture2D(frame,uv).rgb,1.);}";

    private final HandlerThread receiver = new HandlerThread("TouchSensor-video-ready");
    private final Semaphore available = new Semaphore(0);
    private final float[] st = new float[16];
    private final FloatBuffer quad =
            ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer();
    private EGLDisplay display = EGL14.EGL_NO_DISPLAY;
    private EGLContext context = EGL14.EGL_NO_CONTEXT;
    private EGLSurface buffer = EGL14.EGL_NO_SURFACE;
    private EGLConfig config;
    private SurfaceTexture external;
    private Surface surface;
    private int width, height, program, matrix;
    private ByteBuffer rgba;

    private static void require(boolean ok) throws IOException {
        if (!ok) throw new IOException("Video texture unavailable");
    }

    private static int shader(int kind, String code) throws IOException {
        int id = GLES20.glCreateShader(kind);
        GLES20.glShaderSource(id, code);
        GLES20.glCompileShader(id);
        int[] status = new int[1];
        GLES20.glGetShaderiv(id, GLES20.GL_COMPILE_STATUS, status, 0);
        require(status[0] != 0);
        return id;
    }

    // GL's first readback row goes into row zero of the bitmap. The producer transform accounts
    // for the crop and GL vertical origin. Rotation metadata was cleared on codec configuration.
    static float[] basis(int angle) {
        return switch (angle) {
            case 90 -> new float[] {0, 1, -1, 0};
            case 180 -> new float[] {-1, 0, 0, -1};
            case 270 -> new float[] {0, -1, 1, 0};
            default -> new float[] {1, 0, 0, 1};
        };
    }

    Surface start(int w, int h, int angle) throws IOException {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        int[] v = new int[2];
        require(!EGL14.EGL_NO_DISPLAY.equals(display) && EGL14.eglInitialize(display, v, 0, v, 1));
        int[] attrs = {
            EGL14.EGL_SURFACE_TYPE,
            EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RENDERABLE_TYPE,
            EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_RED_SIZE,
            8,
            EGL14.EGL_GREEN_SIZE,
            8,
            EGL14.EGL_BLUE_SIZE,
            8,
            EGL14.EGL_ALPHA_SIZE,
            8,
            EGL14.EGL_NONE
        };
        EGLConfig[] configs = new EGLConfig[1];
        require(EGL14.eglChooseConfig(display, attrs, 0, configs, 0, 1, v, 0) && v[0] > 0);
        config = configs[0];
        context =
                EGL14.eglCreateContext(
                        display,
                        config,
                        EGL14.EGL_NO_CONTEXT,
                        new int[] {EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE},
                        0);
        require(!EGL14.EGL_NO_CONTEXT.equals(context));
        resize(w, h);
        try (Binding ignored = new Binding()) {
            program = GLES20.glCreateProgram();
            int vertex = shader(GLES20.GL_VERTEX_SHADER, VERTEX);
            int fragment = shader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT);
            GLES20.glAttachShader(program, vertex);
            GLES20.glAttachShader(program, fragment);
            GLES20.glLinkProgram(program);
            GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, v, 0);
            require(v[0] != 0);
            GLES20.glDeleteShader(vertex);
            GLES20.glDeleteShader(fragment);
            GLES20.glUseProgram(program);
            GLES20.glDisable(GLES20.GL_DITHER);
            int position = GLES20.glGetAttribLocation(program, "position");
            matrix = GLES20.glGetUniformLocation(program, "st");
            GLES20.glUniform4fv(GLES20.glGetUniformLocation(program, "basis"), 1, basis(angle), 0);
            GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "frame"), 0);
            quad.put(new float[] {-1, -1, 1, -1, -1, 1, 1, 1}).position(0);
            GLES20.glEnableVertexAttribArray(position);
            GLES20.glVertexAttribPointer(position, 2, GLES20.GL_FLOAT, false, 0, quad);
            GLES20.glGenTextures(1, v, 0);
            GLES20.glBindTexture(EXTERNAL, v[0]);
            GLES20.glTexParameteri(EXTERNAL, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(EXTERNAL, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(EXTERNAL, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(EXTERNAL, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
            require(GLES20.glGetError() == GLES20.GL_NO_ERROR);
            external = new SurfaceTexture(v[0]);
            receiver.start();
            external.setOnFrameAvailableListener(
                    t -> available.release(), new Handler(receiver.getLooper()));
            surface = new Surface(external);
            return surface;
        }
    }

    private void resize(int w, int h) throws IOException {
        // Only the viewport and readback rectangle shrink during adaptive playback.
        if (w <= width && h <= height) return;
        EGLSurface target =
                EGL14.eglCreatePbufferSurface(
                        display,
                        config,
                        new int[] {EGL14.EGL_WIDTH, w, EGL14.EGL_HEIGHT, h, EGL14.EGL_NONE},
                        0);
        require(!EGL14.EGL_NO_SURFACE.equals(target));
        if (!EGL14.EGL_NO_SURFACE.equals(buffer)) EGL14.eglDestroySurface(display, buffer);
        buffer = target;
        int bytes = w * h * 4;
        if (rgba == null || rgba.capacity() < bytes) rgba = ByteBuffer.allocateDirect(bytes);
        width = w;
        height = h;
    }

    Bitmap read(long pts, int w, int h, BooleanSupplier cancelled) throws IOException {
        try {
            for (int i = 0; !available.tryAcquire(10, TimeUnit.MILLISECONDS); i++)
                require(i < 49 && !cancelled.getAsBoolean());
        } catch (InterruptedException stop) {
            Thread.currentThread().interrupt();
            throw new IOException(stop);
        }
        return draw(pts, w, h, true);
    }

    Bitmap draw(long pts, int w, int h, boolean latch) throws IOException {
        resize(w, h);
        try (Binding ignored = new Binding()) {
            if (latch) external.updateTexImage();
            require(external.getTimestamp() == pts * 1000L);
            external.getTransformMatrix(st);
            GLES20.glViewport(0, 0, w, h);
            GLES20.glUniformMatrix4fv(matrix, 1, false, st, 0);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
            rgba.clear();
            GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, rgba);
            require(GLES20.glGetError() == GLES20.GL_NO_ERROR);
            Bitmap result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            rgba.rewind();
            result.copyPixelsFromBuffer(rgba);
            result.setHasAlpha(false);
            return result;
        }
    }

    private final class Binding implements AutoCloseable {
        final EGLDisplay previous = EGL14.eglGetCurrentDisplay();
        final EGLContext saved = EGL14.eglGetCurrentContext();
        final EGLSurface draw = EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW);
        final EGLSurface read = EGL14.eglGetCurrentSurface(EGL14.EGL_READ);

        Binding() throws IOException {
            require(EGL14.eglMakeCurrent(display, buffer, buffer, context));
        }

        @Override
        public void close() {
            if (EGL14.EGL_NO_CONTEXT.equals(saved)
                    || !EGL14.eglMakeCurrent(previous, draw, read, saved))
                EGL14.eglMakeCurrent(
                        display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
        }
    }

    @Override
    public void close() {
        if (surface != null) surface.release();
        if (external != null) external.release();
        if (receiver.isAlive()) receiver.quitSafely();
        if (!EGL14.EGL_NO_SURFACE.equals(buffer)) EGL14.eglDestroySurface(display, buffer);
        if (!EGL14.EGL_NO_CONTEXT.equals(context)) EGL14.eglDestroyContext(display, context);
        rgba = null;
    }
}
