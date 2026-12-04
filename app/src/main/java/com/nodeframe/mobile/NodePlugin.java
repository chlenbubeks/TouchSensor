package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/** A data-only definition of an image node powered by a GLSL fragment shader. */
public final class NodePlugin {
    public enum UniformType { FLOAT, INT, BOOL, CHOICE }

    static final int MAX_MANIFEST_LENGTH = 128 * 1024;
    static final int MAX_FRAGMENT_LENGTH = 24_000;
    private static final int MAX_INPUTS = 4;
    private static final int MAX_PARAMETERS = 16;
    private static final int MAX_CHOICES = 16;
    private static final int MAX_LABEL_LENGTH = 96;
    private static final float NUMERIC_LIMIT = 1_000_000f;
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.-]{0,63}");
    private static final Pattern UNIFORM = Pattern.compile("[A-Za-z_][A-Za-z0-9_]{0,63}");
    private static final Pattern RESERVED = Pattern.compile("(?:uTexture[0-9]*|uResolution|uTime|gl_.*)");
    private static final String COLOR_FLOW_ID = "touchsensor-color-flow";
    private static final String IMAGE_GAIN_ID = "touchsensor-image-gain";
    private static final String TEXTURE_MIXER_ID = "touchsensor-texture-mixer";

    private final String id;
    private final String name;
    private final List<String> inputs;
    private final String output;
    private final List<Uniform> uniforms;
    private final List<GraphDocument.Parameter> parameters;
    private final String fragment;

    private NodePlugin(String id, String name, List<String> inputs, String output,
                       List<Uniform> uniforms, String fragment) {
        this.id = id;
        this.name = name;
        this.inputs = Collections.unmodifiableList(new ArrayList<>(inputs));
        this.output = output;
        this.uniforms = Collections.unmodifiableList(new ArrayList<>(uniforms));
        List<GraphDocument.Parameter> controls = new ArrayList<>(uniforms.size());
        for (Uniform uniform : uniforms) {
            controls.add(uniform.control(isExampleId(id) ? exampleEnglishLabel(uniform.label) : uniform.label));
        }
        parameters = Collections.unmodifiableList(controls);
        this.fragment = validFragment(fragment);
    }

    public String id() { return id; }
    public String name() { return name; }
    public String displayName() {
        if (COLOR_FLOW_ID.equals(id) && "Color Flow".equals(name)) return tr(name, "Цветовой поток");
        if (IMAGE_GAIN_ID.equals(id) && "Image Gain".equals(name)) return tr(name, "Усиление изображения");
        if (TEXTURE_MIXER_ID.equals(id) && "Texture Mixer".equals(name)) return tr(name, "Микшер текстур");
        return name;
    }
    public int inputCount() { return inputs.size(); }
    public String inputLabel(int index) { return inputs.get(index); }
    public String outputLabel() { return output; }
    public String displayInputLabel(int index) { return displayPortLabel(inputLabel(index)); }
    public String displayOutputLabel() { return displayPortLabel(outputLabel()); }
    public List<GraphDocument.Parameter> parameters() { return parameters; }
    public String uniform(int index) { return uniforms.get(index).name; }
    public UniformType uniformType(int index) { return uniforms.get(index).type; }
    public String fragment() { return fragment; }

    public NodePlugin withFragment(String shader) {
        return fragment.equals(shader) ? this : new NodePlugin(id, name, inputs, output, uniforms, shader);
    }

    public NodePlugin withName(String title) {
        String clean = label(title, tr("Plugin name", "Название плагина"));
        return name.equals(clean) ? this : new NodePlugin(id, clean, inputs, output, uniforms, fragment);
    }

    public static NodePlugin template(String name) {
        return template(name, 1);
    }

    public static NodePlugin template(String name, int example) {
        return example("plugin-" + UUID.randomUUID(), label(name, tr("Plugin name", "Название плагина")), example);
    }

    static List<NodePlugin> examples() {
        return Arrays.asList(example(COLOR_FLOW_ID, "Color Flow", 0),
                example(IMAGE_GAIN_ID, "Image Gain", 1),
                example(TEXTURE_MIXER_ID, "Texture Mixer", 2));
    }

    static boolean isExampleId(String id) {
        return COLOR_FLOW_ID.equals(id) || IMAGE_GAIN_ID.equals(id) || TEXTURE_MIXER_ID.equals(id);
    }

    static boolean isValidId(String id) { return id != null && ID.matcher(id).matches(); }

    private String displayPortLabel(String label) {
        return isExampleId(id) ? tr(exampleEnglishLabel(label), label) : label;
    }

    private static String templateLabel(String id, String label) {
        // Built-in specifications stay canonical. User-created templates get authored labels in the selected language.
        return isExampleId(id) ? label : tr(exampleEnglishLabel(label), label);
    }

    private static String exampleEnglishLabel(String label) {
        return switch (label) {
            case "Выход" -> "Output";
            case "Изображение" -> "Image";
            case "Текстура A" -> "Texture A";
            case "Текстура B" -> "Texture B";
            case "Скорость" -> "Speed";
            case "Насыщенность" -> "Saturation";
            case "Усиление" -> "Gain";
            case "Инверсия" -> "Invert";
            case "Смешивание" -> "Blend";
            case "Режим" -> "Mode";
            default -> label;
        };
    }

    private static NodePlugin example(String id, String name, int kind) {
        String output = templateLabel(id, "Выход");
        switch (kind) {
            case 0:
                return new NodePlugin(id, name, Collections.emptyList(), output,
                        Arrays.asList(floating(templateLabel(id, "Скорость"), "uSpeed", .7f, 0f, 4f),
                                floating(templateLabel(id, "Насыщенность"), "uSaturation", .8f, 0f, 1f)), """
                        precision mediump float;
                        uniform float uTime;
                        uniform float uSpeed;
                        uniform float uSaturation;
                        varying vec2 vUv;

                        void main() {
                            float wave = 6.28318 * vUv.x + 3.14159 * vUv.y + uTime * uSpeed;
                            vec3 rgb = 0.5 + 0.5 * cos(wave + vec3(0.0, 2.0944, 4.1888));
                            gl_FragColor = vec4(mix(vec3(0.5), rgb, clamp(uSaturation, 0.0, 1.0)), 1.0);
                        }
                        """);
            case 1:
                return new NodePlugin(id, name, Collections.singletonList(templateLabel(id, "Изображение")), output,
                        Arrays.asList(floating(templateLabel(id, "Усиление"), "uAmount", 1f, 0f, 3f),
                                new Uniform(templateLabel(id, "Инверсия"), "uInvert", UniformType.BOOL,
                                        0f, 0f, 1f, 1f, Collections.emptyList())), """
                        precision mediump float;
                        uniform sampler2D uTexture0;
                        uniform float uAmount;
                        uniform bool uInvert;
                        varying vec2 vUv;

                        void main() {
                            vec4 image = texture2D(uTexture0, vUv);
                            vec3 changed = clamp(image.rgb * uAmount, 0.0, 1.0);
                            if (uInvert) changed = 1.0 - changed;
                            gl_FragColor = vec4(changed, image.a);
                        }
                        """);
            case 2:
                return new NodePlugin(id, name, Arrays.asList(templateLabel(id, "Текстура A"),
                        templateLabel(id, "Текстура B")), output,
                        Arrays.asList(floating(templateLabel(id, "Смешивание"), "uMix", .5f, 0f, 1f),
                                new Uniform(templateLabel(id, "Режим"), "uMode", UniformType.CHOICE,
                                        0f, 0f, 1f, 1f, Arrays.asList("Mix", "Add"))), """
                        precision mediump float;
                        uniform sampler2D uTexture0;
                        uniform sampler2D uTexture1;
                        uniform float uMix;
                        uniform int uMode;
                        varying vec2 vUv;

                        void main() {
                            vec4 a = texture2D(uTexture0, vUv);
                            vec4 b = texture2D(uTexture1, vUv);
                            float amount = clamp(uMix, 0.0, 1.0);
                            vec3 rgb = mix(a.rgb * a.a, b.rgb * b.a, amount);
                            float alpha = mix(a.a, b.a, amount);
                            if (uMode == 1) {
                                rgb = a.rgb * a.a + b.rgb * b.a * amount;
                                alpha = max(a.a, b.a * amount);
                            }
                            gl_FragColor = vec4(clamp(rgb / max(alpha, 0.0001), 0.0, 1.0), alpha);
                        }
                        """);
            default:
                throw new IllegalArgumentException(tr("Unknown plugin template", "Нет такого шаблона плагина"));
        }
    }

    private static Uniform floating(String label, String name, float initial, float min, float max) {
        return new Uniform(label, name, UniformType.FLOAT, initial, min, max, .01f, Collections.emptyList());
    }

    public static NodePlugin fromJson(String json) throws JSONException {
        if (json == null || json.length() > MAX_MANIFEST_LENGTH) {
            throw new IllegalArgumentException(tr("Plugin file exceeds the size limit",
                    "Файл плагина превышает допустимый размер"));
        }
        return fromManifest(new JSONObject(json), null);
    }

    public static NodePlugin fromJson(JSONObject manifest) throws JSONException {
        return fromManifest(manifest, null);
    }

    static NodePlugin fromManifest(JSONObject manifest, String externalFragment) throws JSONException {
        if (manifest == null) throw new IllegalArgumentException(tr("No plugin manifest", "Нет описания плагина"));
        String id = string(manifest.opt("id"), "id");
        if (!isValidId(id)) {
            throw new IllegalArgumentException(tr("The id can contain only ASCII letters, digits, periods, hyphens, and underscores",
                    "В id допустимы латинские буквы, цифры, точка, дефис и подчёркивание"));
        }
        String name = label(string(manifest.opt("name"), "name"), tr("Plugin name", "Название плагина"));
        List<String> inputs = readInputs(manifest.opt("inputs"));
        String output = readOutput(manifest.opt("outputs"));
        List<Uniform> uniforms = readParameters(manifest.opt("parameters"));
        String shader = externalFragment != null ? externalFragment : string(manifest.opt("fragment"), "fragment");
        return new NodePlugin(id, name, inputs, output, uniforms, shader);
    }

    public JSONObject toJson() throws JSONException {
        JSONObject manifest = new JSONObject();
        manifest.put("id", id);
        manifest.put("name", name);
        JSONArray inputArray = new JSONArray();
        for (String input : inputs) inputArray.put(port(input));
        manifest.put("inputs", inputArray);
        manifest.put("outputs", new JSONArray().put(port(output)));
        JSONArray parameterArray = new JSONArray();
        for (Uniform uniform : uniforms) parameterArray.put(uniform.toJson());
        manifest.put("parameters", parameterArray);
        manifest.put("fragment", fragment);
        return manifest;
    }

    public String toJsonString() {
        try {
            return toJson().toString(2);
        } catch (JSONException impossible) {
            throw new IllegalStateException(tr("Could not write the plugin", "Не удалось записать плагин"), impossible);
        }
    }

    @Override public boolean equals(Object object) {
        if (this == object) return true;
        if (!(object instanceof NodePlugin)) return false;
        NodePlugin other = (NodePlugin) object;
        return id.equals(other.id) && name.equals(other.name) && inputs.equals(other.inputs)
                && output.equals(other.output) && uniforms.equals(other.uniforms) && fragment.equals(other.fragment);
    }

    @Override public int hashCode() {
        return Objects.hash(id, name, inputs, output, uniforms, fragment);
    }

    private static String validFragment(String shader) {
        if (shader == null || shader.trim().isEmpty() || shader.length() > MAX_FRAGMENT_LENGTH
                || shader.indexOf('\0') >= 0) {
            throw new IllegalArgumentException(tr("A GLSL fragment of 1 to 24,000 characters is required",
                    "Нужен GLSL-фрагмент от 1 до 24000 символов"));
        }
        return shader;
    }

    private static List<String> readInputs(Object value) {
        List<String> result = new ArrayList<>();
        if (value == null || value instanceof Number) {
            int count = value == null ? 1 : exactInteger(value, "inputs");
            if (count < 0 || count > MAX_INPUTS) throw invalidInputCount();
            for (int i = 0; i < count; i++) result.add("Вход " + (i + 1));
        } else if (value instanceof JSONArray) {
            JSONArray ports = (JSONArray) value;
            if (ports.length() > MAX_INPUTS) throw invalidInputCount();
            for (int i = 0; i < ports.length(); i++) result.add(portName(ports.opt(i)));
        } else {
            throw new IllegalArgumentException(tr("inputs must be a number or an array of texture ports",
                    "inputs должен быть числом или списком текстурных портов"));
        }
        return result;
    }

    private static IllegalArgumentException invalidInputCount() {
        return new IllegalArgumentException(tr("Up to four inputs are allowed", "Допустимо до четырёх входов"));
    }

    private static String readOutput(Object value) {
        if (value == null || value instanceof Number && exactInteger(value, "outputs") == 1) {
            return "Выход";
        }
        if (value instanceof JSONArray && ((JSONArray) value).length() == 1) {
            return portName(((JSONArray) value).opt(0));
        }
        throw new IllegalArgumentException(tr("A plugin must have one image output",
                "Плагин должен иметь один выход изображения"));
    }

    private static String portName(Object value) {
        if (value instanceof JSONObject) {
            JSONObject port = (JSONObject) value;
            String type = port.optString("type", "texture").toLowerCase(Locale.ROOT);
            if (!type.equals("texture") && !type.equals("top")) {
                throw new IllegalArgumentException(tr("GLSL ports can only carry textures",
                        "GLSL-порты передают только текстуры"));
            }
            value = port.opt("name");
        }
        String field = tr("Port name", "Имя порта");
        return label(string(value, field), field);
    }

    private static JSONObject port(String name) throws JSONException {
        return new JSONObject().put("name", name).put("type", "texture");
    }

    private static List<Uniform> readParameters(Object value) {
        if (value == null) return Collections.emptyList();
        if (!(value instanceof JSONArray)) throw new IllegalArgumentException(tr("parameters must be an array",
                "parameters должен быть списком"));
        JSONArray array = (JSONArray) value;
        if (array.length() > MAX_PARAMETERS) throw new IllegalArgumentException(tr("Up to 16 parameters are allowed",
                "Допустимо до 16 параметров"));
        List<Uniform> result = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item == null) throw new IllegalArgumentException(tr("Invalid definition for parameter ",
                    "Неверное описание параметра ") + (i + 1));
            String name = string(item.opt("uniform"), "uniform");
            if (!UNIFORM.matcher(name).matches() || RESERVED.matcher(name).matches() || !names.add(name)) {
                throw new IllegalArgumentException(tr("Invalid or duplicate uniform name ",
                        "Недопустимое или повторное имя uniform ") + name);
            }
            String title = item.has("name") ? string(item.opt("name"), "name") : name;
            title = label(title, tr("Parameter label", "Подпись параметра"));
            UniformType type;
            try {
                type = UniformType.valueOf(item.optString("type", "float").toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException unsupported) {
                throw new IllegalArgumentException(tr("The parameter type must be float, int, bool, or choice",
                        "Тип параметра должен быть float, int, bool или choice"));
            }
            result.add(readUniform(item, title, name, type));
        }
        return result;
    }

    private static Uniform readUniform(JSONObject item, String title, String name, UniformType type) {
        Object configuredDefault = item.opt("default");
        if (type == UniformType.BOOL) {
            int index = configuredDefault instanceof Boolean ? ((Boolean) configuredDefault ? 1 : 0)
                    : configuredDefault == null ? 0 : exactInteger(configuredDefault, "default");
            if (index < 0 || index > 1) throw new IllegalArgumentException(tr("A bool value must be true or false",
                    "Значение bool должно быть true или false"));
            return new Uniform(title, name, type, index, 0, 1, 1, Collections.emptyList());
        }
        if (type == UniformType.CHOICE) {
            JSONArray options = item.optJSONArray("choices");
            if (options == null || options.length() < 2 || options.length() > MAX_CHOICES) {
                throw new IllegalArgumentException(tr("A choice parameter needs 2 to 16 options",
                        "Параметру choice нужны от 2 до 16 вариантов"));
            }
            List<String> choices = new ArrayList<>();
            Set<String> unique = new HashSet<>();
            for (int i = 0; i < options.length(); i++) {
                String field = tr("Choice option", "Вариант choice");
                String option = label(string(options.opt(i), field), field);
                if (!unique.add(option)) throw new IllegalArgumentException(tr("Choice options must be unique",
                        "Варианты choice должны различаться"));
                choices.add(option);
            }
            int index = configuredDefault instanceof String ? choices.indexOf(configuredDefault)
                    : configuredDefault == null ? 0 : exactInteger(configuredDefault, "default");
            if (index < 0 || index >= choices.size()) throw new IllegalArgumentException(tr("Invalid default option",
                    "Нет такого варианта по умолчанию"));
            return new Uniform(title, name, type, index, 0, choices.size() - 1, 1, choices);
        }
        boolean integer = type == UniformType.INT;
        float initial = finiteNumber(configuredDefault, 0f, "default", integer);
        float min = finiteNumber(item.opt("min"), Math.min(-10f, initial), "min", integer);
        float max = finiteNumber(item.opt("max"), Math.max(10f, initial), "max", integer);
        float step = finiteNumber(item.opt("step"), integer ? 1f : .01f, "step", integer);
        if (min >= max || initial < min || initial > max || step <= 0f || step > max - min) {
            throw new IllegalArgumentException(tr("Check min, max, default, and step for ",
                    "Проверьте min, max, default и step у ") + name);
        }
        return new Uniform(title, name, type, initial, min, max, step, Collections.emptyList());
    }

    private static float finiteNumber(Object value, float fallback, String key, boolean integer) {
        if (value == null) return fallback;
        if (!(value instanceof Number)) throw new IllegalArgumentException(key + tr(" must be a number", " должен быть числом"));
        double number = ((Number) value).doubleValue();
        if (!Double.isFinite(number) || Math.abs(number) > NUMERIC_LIMIT || integer && number != Math.rint(number)) {
            throw new IllegalArgumentException(tr("Invalid number in field ", "Недопустимое число в поле ") + key);
        }
        return (float) number;
    }

    private static int exactInteger(Object value, String key) {
        return (int) finiteNumber(value, 0f, key, true);
    }

    private static String string(Object value, String key) {
        if (!(value instanceof String)) throw new IllegalArgumentException(tr("Field ", "Поле ") + key
                + tr(" must be a string", " должно быть строкой"));
        return (String) value;
    }

    private static String label(String value, String label) {
        String clean = value == null ? "" : value.trim();
        if (clean.isEmpty() || clean.length() > MAX_LABEL_LENGTH || clean.indexOf('\0') >= 0) {
            throw new IllegalArgumentException(label + tr(" must contain 1 to 96 characters",
                    " должно содержать от 1 до 96 символов"));
        }
        return clean;
    }

    private static final class Uniform {
        final String label;
        final String name;
        final UniformType type;
        final float initial;
        final float min;
        final float max;
        final float step;
        final List<String> choices;

        Uniform(String label, String name, UniformType type, float initial, float min, float max,
                float step, List<String> choices) {
            this.label = label;
            this.name = name;
            this.type = type;
            this.initial = initial;
            this.min = min;
            this.max = max;
            this.step = step;
            this.choices = Collections.unmodifiableList(new ArrayList<>(choices));
        }

        GraphDocument.Parameter control(String englishLabel) {
            switch (type) {
                case BOOL: return new GraphDocument.Parameter(label, englishLabel, (int) initial,
                        new String[]{"Выкл.", "Вкл."});
                case CHOICE: return new GraphDocument.Parameter(label, englishLabel, (int) initial,
                        choices.toArray(new String[0]));
                default: return new GraphDocument.Parameter(label, englishLabel, initial, min, max, step);
            }
        }

        JSONObject toJson() throws JSONException {
            JSONObject result = new JSONObject().put("name", label).put("uniform", name)
                    .put("type", type.name().toLowerCase(Locale.ROOT));
            if (type == UniformType.BOOL) return result.put("default", initial != 0f);
            result.put("default", (double) initial);
            if (type == UniformType.CHOICE) return result.put("choices", new JSONArray(choices));
            return result.put("min", (double) min).put("max", (double) max).put("step", (double) step);
        }

        @Override public boolean equals(Object object) {
            if (this == object) return true;
            if (!(object instanceof Uniform)) return false;
            Uniform other = (Uniform) object;
            return label.equals(other.label) && name.equals(other.name) && type == other.type
                    && Float.compare(initial, other.initial) == 0 && Float.compare(min, other.min) == 0
                    && Float.compare(max, other.max) == 0 && Float.compare(step, other.step) == 0
                    && choices.equals(other.choices);
        }

        @Override public int hashCode() { return Objects.hash(label, name, type, initial, min, max, step, choices); }
    }
}
