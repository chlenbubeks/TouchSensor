package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import android.graphics.Bitmap;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.os.Build;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Offscreen GLSL ES 1.00 execution for one graph rendering session. */
public final class TopShader implements AutoCloseable {
    public static final String DEFAULT = """
            precision mediump float;
            uniform sampler2D uTexture;
            uniform vec2 uResolution;
            uniform float uValue;
            uniform float uTime;
            varying vec2 vUv;

            void main() {
                vec4 color = texture2D(uTexture, vUv);
                gl_FragColor = vec4(color.rgb * uValue, color.a);
            }
            """;

    private static final int MAX_SHADER_LENGTH = 24_000;
    private static final int MAX_EDGE = 4096;
    private static final int MAX_PIXELS = 4096 * 2160;
    private static final int MAX_PROGRAMS = 8;
    private static final int INPUTS = 8;
    private static final float[] QUAD = {-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f};
    private static final Pattern TD_HELPER = Pattern.compile("\\b(vUV|sTD2DInputs|TDOutputSwizzle)\\b");
    private static final Pattern TD_OUTPUT = Pattern.compile(
            "(?m)^\\h*(?:layout\\h*\\(\\h*location\\h*=\\h*0\\h*\\)\\h*)?"
                    + "out\\h+(?:(?:lowp|mediump|highp)\\h+)?vec4\\h+([a-zA-Z_]\\w*)\\h*;");
    private static final Pattern VERSION = Pattern.compile("(?m)^\\h*#\\h*version\\b[^\\r\\n]*");
    private static final Pattern EXTENSION = Pattern.compile("(?m)^\\h*#\\h*extension\\b[^\\r\\n]*");

    private final Map<String, Program> programs = new LinkedHashMap<>(8, .75f, true);
    private final FloatBuffer quad = ByteBuffer.allocateDirect(QUAD.length * Float.BYTES)
            .order(ByteOrder.nativeOrder()).asFloatBuffer();
    private final int[] textures = new int[INPUTS + 1];
    private final int[] inputWidths = new int[INPUTS];
    private final int[] inputHeights = new int[INPUTS];
    private final boolean[] inputBlank = new boolean[INPUTS];
    private final int[] framebuffer = new int[1];
    private EGLDisplay display = EGL14.EGL_NO_DISPLAY;
    private EGLContext context = EGL14.EGL_NO_CONTEXT;
    private EGLSurface surface = EGL14.EGL_NO_SURFACE;
    private int[] pixels;
    private ByteBuffer rgba;
    private IntBuffer packedRgba;
    private int width;
    private int height;
    private int textureLimit;
    private boolean closed;

    public TopShader() {
        quad.put(QUAD).position(0);
    }

    public synchronized Bitmap render(Bitmap source, String code, float value, float time) {
        if (source == null || source.isRecycled()) {
            throw new ShaderException(tr("No source frame for GLSL", "Нет исходного кадра для GLSL"));
        }
        return renderFrame(new Bitmap[]{source}, code, source.getWidth(), source.getHeight(), value, time, null);
    }

    synchronized Bitmap render(Bitmap[] sources, String code, int width, int height, float value, float time) {
        return renderFrame(sources, code, width, height, value, time, null);
    }

    synchronized Bitmap renderPlugin(Bitmap[] sources, String code, int width, int height, float time,
                                     GraphDocument.Step step) {
        if (sources.length > 4) {
            throw new ShaderException(tr("GLSL supports up to four inputs",
                    "Поддерживается не больше четырёх входов GLSL"));
        }
        return renderFrame(sources, code, width, height, 1f, time, step);
    }

    private Bitmap renderFrame(Bitmap[] sources, String code, int w, int h, float value, float time,
                               GraphDocument.Step step) {
        if (closed) {
            throw new ShaderException(tr("The GLSL renderer is closed", "Рендерер GLSL закрыт"));
        }
        if (code == null || code.trim().isEmpty()) {
            throw new ShaderException(tr("Enter GLSL fragment shader code", "Введите код фрагментного шейдера GLSL"));
        }
        if (code.length() > MAX_SHADER_LENGTH) {
            throw new ShaderException(tr("GLSL code exceeds 24,000 characters", "Код GLSL превышает 24000 символов"));
        }
        checkFrameSize(w, h);

        EGLDisplay previousDisplay = EGL14.eglGetCurrentDisplay();
        EGLContext previousContext = EGL14.eglGetCurrentContext();
        EGLSurface previousDraw = EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW);
        EGLSurface previousRead = EGL14.eglGetCurrentSurface(EGL14.EGL_READ);
        initializeContext();
        if (!EGL14.eglMakeCurrent(display, surface, surface, context)) {
            throw eglError(tr("Could not open the GLSL context", "Не удалось открыть контекст GLSL"));
        }
        try {
            Program program = program(code, Math.max(4, sources.length));
            prepareFrame(w, h);
            for (int input = 0; input < INPUTS; input++) {
                if (!program.usesInput(input)) continue;
                upload(input, input < sources.length ? sources[input] : null);
            }
            return draw(program, value, time, step);
        } finally {
            if (EGL14.EGL_NO_CONTEXT.equals(previousContext)
                    || !EGL14.eglMakeCurrent(previousDisplay, previousDraw, previousRead, previousContext)) {
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE,
                        EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
            }
        }
    }

    private static void checkFrameSize(int width, int height) {
        if (width < 1 || height < 1 || width > MAX_EDGE || height > MAX_EDGE
                || (long) width * height > MAX_PIXELS) {
            throw new ShaderException(tr("Unsupported GLSL frame size", "Неподдерживаемый размер кадра GLSL"));
        }
    }

    private void initializeContext() {
        if (!EGL14.EGL_NO_CONTEXT.equals(context)) {
            return;
        }
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        int[] version = new int[2];
        if (EGL14.EGL_NO_DISPLAY.equals(display)
                || !EGL14.eglInitialize(display, version, 0, version, 1)) {
            throw eglError(tr("OpenGL ES is unavailable", "OpenGL ES недоступен"));
        }
        int[] attributes = {
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_NONE
        };
        EGLConfig[] configs = new EGLConfig[1];
        int[] count = new int[1];
        if (!EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0)
                || count[0] == 0) {
            throw eglError(tr("Could not configure OpenGL ES", "Не удалось настроить OpenGL ES"));
        }
        int[] contextAttributes = {EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE};
        EGLContext created = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT,
                contextAttributes, 0);
        if (EGL14.EGL_NO_CONTEXT.equals(created)) {
            throw eglError(tr("Could not create the GLSL context", "Не удалось создать контекст GLSL"));
        }
        int[] surfaceAttributes = {EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE};
        EGLSurface target = EGL14.eglCreatePbufferSurface(display, configs[0], surfaceAttributes, 0);
        if (EGL14.EGL_NO_SURFACE.equals(target)) {
            ShaderException error = eglError(tr("Could not create the GLSL surface", "Не удалось создать поверхность GLSL"));
            EGL14.eglDestroyContext(display, created);
            throw error;
        }
        context = created;
        surface = target;
    }

    private Program program(String code, int samplerCount) {
        String key = samplerCount + ":" + code;
        Program cached = programs.get(key);
        if (cached != null) {
            return cached;
        }
        int fragment;
        try {
            fragment = compile(GLES20.GL_FRAGMENT_SHADER, code);
        } catch (ShaderException originalError) {
            String adapted = adaptTdFragment(code, samplerCount);
            if (adapted.equals(code)) throw originalError;
            fragment = compile(GLES20.GL_FRAGMENT_SHADER, adapted);
        }
        String log = "";
        try {
            // In ES 1.00 varying precision has to match between stages.
            for (String precision : new String[]{"mediump", "highp", "lowp"}) {
                String vertexCode = "attribute vec2 aPosition;\nvarying " + precision + " vec2 vUv;\n"
                        + "void main() { gl_Position = vec4(aPosition, 0.0, 1.0);"
                        + " vUv = (aPosition + 1.0) * 0.5; }\n";
                int vertex = compile(GLES20.GL_VERTEX_SHADER, vertexCode);
                int linked = GLES20.glCreateProgram();
                if (linked == 0) {
                    GLES20.glDeleteShader(vertex);
                    throw new ShaderException(tr("Could not create the GLSL program", "Не удалось создать программу GLSL"));
                }
                GLES20.glAttachShader(linked, vertex);
                GLES20.glAttachShader(linked, fragment);
                GLES20.glLinkProgram(linked);
                GLES20.glDeleteShader(vertex);
                if (status(linked, GLES20.GL_LINK_STATUS, false)) {
                    Program result = new Program(linked);
                    programs.put(key, result);
                    if (programs.size() > MAX_PROGRAMS) {
                        String oldest = programs.keySet().iterator().next();
                        GLES20.glDeleteProgram(programs.remove(oldest).id);
                    }
                    return result;
                }
                log = GLES20.glGetProgramInfoLog(linked);
                GLES20.glDeleteProgram(linked);
            }
        } finally {
            GLES20.glDeleteShader(fragment);
        }
        throw shaderError(tr("GLSL link error", "Ошибка связывания GLSL"), log);
    }

    static String adaptTdFragment(String code) {
        return adaptTdFragment(code, 4);
    }

    private static String adaptTdFragment(String code, int samplerCount) {
        if (!TD_HELPER.matcher(code).find()) return code;
        String fragment = VERSION.matcher(code).replaceAll("");
        Matcher output = TD_OUTPUT.matcher(fragment);
        if (output.find()) {
            int start = output.start();
            int end = output.end();
            String name = output.group(1);
            if (output.find()) return code;
            fragment = fragment.substring(0, start) + "\n#define " + name + " gl_FragColor\n"
                    + fragment.substring(end);
        }

        StringBuilder prefix = new StringBuilder();
        Matcher extension = EXTENSION.matcher(fragment);
        while (extension.find()) prefix.append(extension.group()).append('\n');
        fragment = EXTENSION.matcher(fragment).replaceAll("");
        prefix.append("precision mediump float;\n");
        if (Pattern.compile("\\bvUV\\b").matcher(fragment).find()) {
            if (!Pattern.compile("\\bvarying\\s+(?:(?:lowp|mediump|highp)\\s+)?vec2\\s+vUv\\b")
                    .matcher(fragment).find()) {
                prefix.append("varying mediump vec2 vUv;\n");
            }
            prefix.append("#define vUV (vec3(vUv, 0.0))\n");
        }
        if (Pattern.compile("\\bsTD2DInputs\\b").matcher(fragment).find()
                && !Pattern.compile("\\b(?:lowp\\s+|mediump\\s+|highp\\s+)?sampler2D\\s+sTD2DInputs\\b")
                .matcher(fragment).find()) {
            prefix.append("uniform sampler2D sTD2DInputs[").append(samplerCount).append("];\n");
        }
        if (Pattern.compile("\\bTDOutputSwizzle\\b").matcher(fragment).find()
                && !Pattern.compile("\\bvec4\\s+TDOutputSwizzle\\s*\\(").matcher(fragment).find()) {
            prefix.append("#define TDOutputSwizzle(value) (value)\n");
        }
        return prefix.append("#line 1\n").append(fragment.replaceAll("\\btexture\\s*\\(", "texture2D(")).toString();
    }

    private static int compile(int type, String source) {
        int shader = GLES20.glCreateShader(type);
        if (shader == 0) {
            throw new ShaderException(tr("Could not create the GLSL shader", "Не удалось создать шейдер GLSL"));
        }
        GLES20.glShaderSource(shader, source);
        GLES20.glCompileShader(shader);
        if (!status(shader, GLES20.GL_COMPILE_STATUS, true)) {
            String log = GLES20.glGetShaderInfoLog(shader);
            GLES20.glDeleteShader(shader);
            throw shaderError(tr("GLSL compilation error", "Ошибка компиляции GLSL"), log);
        }
        return shader;
    }

    private static boolean status(int object, int flag, boolean shader) {
        int[] result = new int[1];
        if (shader) {
            GLES20.glGetShaderiv(object, flag, result, 0);
        } else {
            GLES20.glGetProgramiv(object, flag, result, 0);
        }
        return result[0] != 0;
    }

    private void prepareFrame(int w, int h) {
        if (textureLimit == 0) {
            int[] limit = new int[1];
            GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, limit, 0);
            textureLimit = limit[0];
            GLES20.glGenTextures(textures.length, textures, 0);
            GLES20.glGenFramebuffers(framebuffer.length, framebuffer, 0);
            for (int texture : textures) {
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
            }
        }
        if (w > textureLimit || h > textureLimit) {
            throw new ShaderException(tr("The frame exceeds the device texture size limit",
                    "Кадр превышает размер текстуры устройства"));
        }
        if (width == w && height == h) {
            return;
        }

        allocateStaging(w * h);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[INPUTS]);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0,
                GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, framebuffer[0]);
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0,
                GLES20.GL_TEXTURE_2D, textures[INPUTS], 0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0);
        checkGl(tr("Could not prepare the GLSL frame", "Не удалось подготовить кадр GLSL"));
        if (GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) != GLES20.GL_FRAMEBUFFER_COMPLETE) {
            throw new ShaderException(tr("The device does not support the GLSL framebuffer",
                    "Устройство не поддерживает буфер кадра GLSL"));
        }
        width = w;
        height = h;
    }

    private void allocateStaging(int area) {
        if (pixels == null || pixels.length < area) {
            pixels = new int[area];
            rgba = ByteBuffer.allocateDirect(area * Integer.BYTES).order(ByteOrder.BIG_ENDIAN);
            packedRgba = rgba.asIntBuffer();
        }
    }

    private void upload(int input, Bitmap source) {
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + input);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[input]);
        if (source == null) {
            if (inputBlank[input]) return;
            packedRgba.clear();
            packedRgba.put(0);
            uploadPixels(input, 1, 1);
            inputBlank[input] = true;
            return;
        }

        if (source.isRecycled()) {
            throw new ShaderException(tr("The GLSL texture is no longer available",
                    "Текстура GLSL больше недоступна"));
        }
        int sourceWidth = source.getWidth();
        int sourceHeight = source.getHeight();
        checkFrameSize(sourceWidth, sourceHeight);
        if (sourceWidth > textureLimit || sourceHeight > textureLimit) {
            throw new ShaderException(tr("The GLSL input exceeds the device texture size limit",
                    "Вход GLSL превышает размер текстуры устройства"));
        }
        allocateStaging(sourceWidth * sourceHeight);
        Bitmap readable = source;
        if (Build.VERSION.SDK_INT >= 26 && source.getConfig() == Bitmap.Config.HARDWARE) {
            readable = source.copy(Bitmap.Config.ARGB_8888, false);
            if (readable == null) {
                throw new ShaderException(tr("Could not read the GLSL texture", "Не удалось прочитать текстуру GLSL"));
            }
        }
        try {
            readable.getPixels(pixels, 0, sourceWidth, 0, 0, sourceWidth, sourceHeight);
        } finally {
            if (readable != source) {
                readable.recycle();
            }
        }
        packedRgba.clear();
        for (int y = sourceHeight - 1; y >= 0; y--) {
            int start = y * sourceWidth;
            for (int i = start, end = start + sourceWidth; i < end; i++) {
                packedRgba.put(pixels[i] << 8 | pixels[i] >>> 24);
            }
        }
        uploadPixels(input, sourceWidth, sourceHeight);
        inputBlank[input] = false;
    }

    private void uploadPixels(int input, int sourceWidth, int sourceHeight) {
        rgba.position(0);
        if (inputWidths[input] == sourceWidth && inputHeights[input] == sourceHeight) {
            GLES20.glTexSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, sourceWidth, sourceHeight,
                    GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, rgba);
        } else {
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, sourceWidth, sourceHeight, 0,
                    GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, rgba);
        }
        checkGl(tr("Could not upload the GLSL texture", "Не удалось загрузить текстуру GLSL"));
        inputWidths[input] = sourceWidth;
        inputHeights[input] = sourceHeight;
    }

    private Bitmap draw(Program program, float value, float time, GraphDocument.Step step) {
        GLES20.glViewport(0, 0, width, height);
        GLES20.glClearColor(0f, 0f, 0f, 0f);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        GLES20.glUseProgram(program.id);
        GLES20.glUniform1i(program.texture, 0);
        for (int input = 0; input < INPUTS; input++) {
            GLES20.glUniform1i(program.inputTextures[input], input);
            GLES20.glUniform1i(program.tdInputTextures[input], input);
        }
        GLES20.glUniform2f(program.resolution, width, height);
        GLES20.glUniform1f(program.time, Float.isFinite(time) ? time : 0f);
        if (step == null) GLES20.glUniform1f(program.value, Float.isFinite(value) ? value : 0f);
        else setPluginUniforms(program, step);
        GLES20.glEnableVertexAttribArray(program.position);
        GLES20.glVertexAttribPointer(program.position, 2, GLES20.GL_FLOAT, false, 0, quad);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glDisableVertexAttribArray(program.position);
        rgba.position(0);
        GLES20.glReadPixels(0, 0, width, height, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, rgba);
        checkGl(tr("Could not render GLSL", "Не удалось отрисовать GLSL"));

        packedRgba.clear();
        for (int y = height - 1; y >= 0; y--) {
            int start = y * width;
            for (int i = start, end = start + width; i < end; i++) {
                int color = packedRgba.get();
                pixels[i] = color >>> 8 | color << 24;
            }
        }
        return Bitmap.createBitmap(pixels, 0, width, width, height, Bitmap.Config.ARGB_8888);
    }

    private static void setPluginUniforms(Program program, GraphDocument.Step step) {
        NodePlugin plugin = step.plugin();
        for (int index = 0; index < step.valueCount(); index++) {
            int location = program.uniform(plugin.uniform(index));
            if (location < 0) continue;
            float value = step.safeValue(index);
            switch (plugin.uniformType(index)) {
                case FLOAT:
                    GLES20.glUniform1f(location, value);
                    break;
                case BOOL:
                    GLES20.glUniform1i(location, value >= .5f ? 1 : 0);
                    break;
                default:
                    GLES20.glUniform1i(location, Math.round(value));
                    break;
            }
        }
        checkGl(tr("GLSL parameter types must match the plugin manifest",
                "Типы параметров GLSL должны совпадать с манифестом плагина"));
    }

    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        if (!EGL14.EGL_NO_SURFACE.equals(surface)) {
            EGL14.eglDestroySurface(display, surface);
        }
        if (!EGL14.EGL_NO_CONTEXT.equals(context)) {
            EGL14.eglDestroyContext(display, context);
        }
        programs.clear();
        pixels = null;
        rgba = null;
        packedRgba = null;
    }

    private static ShaderException shaderError(String message, String log) {
        return new ShaderException(log == null || log.trim().isEmpty()
                ? message : message + "\n" + log.substring(0, Math.min(1500, log.length())).trim());
    }

    private static ShaderException eglError(String message) {
        return new ShaderException(message + " (EGL 0x" + Integer.toHexString(EGL14.eglGetError()) + ")");
    }

    private static void checkGl(String message) {
        int error = GLES20.glGetError();
        if (error != GLES20.GL_NO_ERROR) {
            throw new ShaderException(message + " (GL 0x" + Integer.toHexString(error) + ")");
        }
    }

    static final class ShaderException extends IllegalArgumentException {
        ShaderException(String message) {
            super(message);
        }
    }

    private static final class Program {
        final int id;
        final int position;
        final int texture;
        final int[] inputTextures = new int[INPUTS];
        final int[] tdInputTextures = new int[INPUTS];
        final int resolution;
        final int value;
        final int time;
        private final Map<String, Integer> pluginUniforms = new LinkedHashMap<>();

        Program(int id) {
            this.id = id;
            position = GLES20.glGetAttribLocation(id, "aPosition");
            texture = GLES20.glGetUniformLocation(id, "uTexture");
            for (int input = 0; input < INPUTS; input++) {
                inputTextures[input] = GLES20.glGetUniformLocation(id, "uTexture" + input);
                tdInputTextures[input] = GLES20.glGetUniformLocation(id, "sTD2DInputs[" + input + "]");
            }
            resolution = GLES20.glGetUniformLocation(id, "uResolution");
            value = GLES20.glGetUniformLocation(id, "uValue");
            time = GLES20.glGetUniformLocation(id, "uTime");
        }

        boolean usesInput(int input) {
            return inputTextures[input] >= 0 || tdInputTextures[input] >= 0 || input == 0 && texture >= 0;
        }

        int uniform(String name) {
            return pluginUniforms.computeIfAbsent(name, key -> GLES20.glGetUniformLocation(id, key));
        }
    }
}
