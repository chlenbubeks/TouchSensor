package com.nodeframe.mobile;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.math.BigDecimal;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Converts between the editable project file and the editor's graph snapshot. */
final class TextProject {
    private static final String FORMAT = "TouchSensorProject";
    private static final int VERSION = 2;
    private static final String[] TRANSFORM_FIELDS = {
            "scale", "rotation", "offsetX", "offsetY", "scaleX", "scaleY", "pivotX", "pivotY",
            "sampling", "transformOrder", "translateUnit", "pivotUnit", "growPixels",
            "transformExtend", "backgroundR", "backgroundG", "backgroundB", "backgroundA"
    };

    final String name;
    final String selectedNodeId;
    final GraphDocument document;
    final ProjectSettings settings;

    private TextProject(String name, String selectedNodeId, GraphDocument document, ProjectSettings settings) {
        this.name = name;
        this.selectedNodeId = selectedNodeId;
        this.document = document;
        this.settings = settings;
    }

    static String write(String name, String selectedNodeId, GraphDocument document, ProjectSettings settings) {
        try {
            JSONObject graph = new JSONObject(document.toJson());
            JSONArray nodes = graph.getJSONArray("nodes");
            JSONArray connections = new JSONArray();
            for (int index = 0; index < nodes.length(); index++) {
                JSONObject saved = nodes.getJSONObject(index);
                GraphDocument.Node node = document.find(saved.getString("id"));
                for (int input = 0; input < node.inputCount(); input++) {
                    String source = node.input(input);
                    if (source == null) continue;
                    connections.put(new JSONObject().put("from", source).put("to", node.id).put("input", input));
                }
                saved.remove("inputId");
                saved.remove("extraInputs");
            }
            graph.put("connections", connections);
            return new JSONObject()
                    .put("format", FORMAT)
                    .put("version", VERSION)
                    .put("name", name)
                    .put("settings", settings.toJson())
                    .put("selectedNodeId", selectedNodeId)
                    .put("graph", graph)
                    .toString(2);
        } catch (JSONException malformed) {
            throw new IllegalArgumentException("Не удалось подготовить JSON проекта", malformed);
        }
    }

    static TextProject read(String json) {
        try {
            JSONObject file = readObject(json);
            if (file.has("format") && !FORMAT.equals(file.opt("format"))) {
                throw invalid("format", "ожидается " + FORMAT);
            }
            boolean wrapped = file.has("graph") || file.has("format");
            int version = wrapped && file.has("version") ? integer(file.opt("version"), "version") : 1;
            if (wrapped && (version < 1 || version > VERSION)) {
                throw invalid("version", "эта версия файла проекта не поддерживается");
            }
            boolean portable = wrapped && version == VERSION;
            JSONObject graph = wrapped && (portable || file.has("graph")) ? graphObject(file) : file;
            if (portable) {
                int revision = new JSONObject(new GraphDocument().toJson()).getInt("version");
                if (!graph.has("version")) {
                    graph.put("version", revision);
                } else {
                    int savedRevision = integer(graph.opt("version"), "graph.version");
                    if (savedRevision < 0 || savedRevision > revision) {
                        throw invalid("graph.version", "эта версия графа не поддерживается");
                    }
                }
            }

            JSONArray nodes = array(graph.opt("nodes"), "graph.nodes");
            Map<String, NodeRecord> records = readNodes(nodes, portable);
            boolean hasConnections = graph.has("connections");
            if (hasConnections) {
                applyConnections(records, array(graph.opt("connections"), "graph.connections"));
                graph.remove("connections");
            }
            GraphDocument document = GraphDocument.fromJson(graph.toString());
            for (NodeRecord record : records.values()) {
                GraphDocument.Node node = document.find(record.id);
                if (node == null || node.type != record.type) {
                    throw invalid(record.path, "не удалось загрузить ноду");
                }
                if (portable || hasConnections) verifyNode(document, node, record);
            }
            if (portable) {
                verifyOutput(document, graph, "outputId", GraphDocument.Type.OUTPUT);
                verifyOutput(document, graph, "audioOutputId", GraphDocument.Type.AUDIO_OUT);
                verifyOutput(document, graph, "previewId", null);
            }

            Object rawSettings = optional(file, "settings");
            if (rawSettings != null && !(rawSettings instanceof JSONObject)) {
                throw invalid("settings", "ожидается объект JSON");
            }
            ProjectSettings settings = readSettings((JSONObject) rawSettings, portable);
            String name = legacyText(portable ? optionalText(file, "name", "name") : file.opt("name"));
            String selected = portable ? optionalText(file, "selectedNodeId", "selectedNodeId")
                    : legacyText(file.opt("selectedNodeId"));
            if (selected != null && document.find(selected) == null) {
                if (portable) throw invalid("selectedNodeId", "нода «" + selected + "» не найдена");
                selected = null;
            }
            return new TextProject(name, selected, document, settings);
        } catch (JSONException malformed) {
            throw new IllegalArgumentException("Не удалось прочитать JSON проекта", malformed);
        }
    }

    private static JSONObject graphObject(JSONObject file) throws JSONException {
        Object graph = file.opt("graph");
        if (graph instanceof JSONObject) return (JSONObject) graph;
        if (graph instanceof String) return readObject((String) graph);
        throw invalid("graph", "ожидается объект JSON");
    }

    private static JSONObject readObject(String json) throws JSONException {
        if (json == null) throw new JSONException("Missing project JSON");
        String text = json.startsWith("\uFEFF") ? json.substring(1) : json;
        JSONTokener tokenizer = new JSONTokener(text);
        Object object = tokenizer.nextValue();
        if (!(object instanceof JSONObject) || tokenizer.nextClean() != '\0') {
            throw new JSONException("Expected one JSON object");
        }
        return (JSONObject) object;
    }

    private static Map<String, NodeRecord> readNodes(JSONArray nodes, boolean portable) {
        Map<String, NodeRecord> records = new LinkedHashMap<>();
        Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (int index = 0; index < nodes.length(); index++) {
            String path = "graph.nodes[" + index + "]";
            JSONObject record = nodes.optJSONObject(index);
            if (record == null) throw invalid(path, "ожидается объект JSON");
            String id = text(record.opt("id"), path + ".id");
            if (portable && !id.equals(id.trim())) throw invalid(path + ".id", "уберите пробелы по краям");
            path = "Нода «" + id + "»";
            String typeName = text(record.opt("type"), path + ".type");
            GraphDocument.Type type;
            try {
                type = GraphDocument.Type.valueOf(typeName.trim());
            } catch (IllegalArgumentException unknown) {
                throw invalid(path + ".type", "неизвестный тип «" + typeName + "»");
            }
            if (portable && !type.name().equals(typeName)) throw invalid(path + ".type", "уберите пробелы по краям");
            if (records.containsKey(id)) throw invalid(path + ".id", "такой идентификатор уже есть в проекте");
            NodePlugin plugin = readPlugin(type, record.optJSONObject("plugin"), path);
            NodeRecord entry = new NodeRecord(id, type, path, record, plugin);
            records.put(id, entry);
            if (!portable) continue;
            String name = optionalText(record, "name", path + ".name");
            if (name != null && !names.add(name.trim())) {
                throw invalid(path + ".name", "имя «" + name + "» уже используется");
            }
            checkNumericField(record, "x", path);
            checkNumericField(record, "y", path);
            numericArray(record, "values", entry.valueCount, path);
            numericArray(record, "common", GraphDocument.COMMON.size(), path);
            if (type == GraphDocument.Type.TRANSFORM) {
                for (String field : TRANSFORM_FIELDS) checkNumericField(record, field, path);
            }
            Object extraInputs = optional(record, "extraInputs");
            if (extraInputs != null) array(extraInputs, path + ".extraInputs");
            for (String field : new String[]{"uri", "label", "text"}) {
                Object value = optional(record, field);
                if (value != null && !(value instanceof String)) throw invalid(path + "." + field, "ожидается строка");
            }
        }
        return records;
    }

    private static NodePlugin readPlugin(GraphDocument.Type type, JSONObject manifest, String path) {
        if (type != GraphDocument.Type.PLUGIN) return null;
        if (manifest == null) throw invalid(path + ".plugin", "ожидается объект с описанием GLSL-плагина");
        try {
            return NodePlugin.fromJson(manifest);
        } catch (JSONException | IllegalArgumentException malformed) {
            throw invalid(path + ".plugin", malformed.getMessage());
        }
    }

    private static void applyConnections(Map<String, NodeRecord> nodes, JSONArray connections) throws JSONException {
        for (int index = 0; index < connections.length(); index++) {
            String path = "graph.connections[" + index + "]";
            JSONObject wire = connections.optJSONObject(index);
            if (wire == null) throw invalid(path, "ожидается объект JSON");
            String from = text(wire.opt("from"), path + ".from");
            String to = text(wire.opt("to"), path + ".to");
            if (!nodes.containsKey(from)) throw invalid(path + ".from", "нода «" + from + "» не найдена");
            NodeRecord target = nodes.get(to);
            if (target == null) throw invalid(path + ".to", "нода «" + to + "» не найдена");
            int port = wire.has("input") ? integer(wire.opt("input"), path + ".input") : 0;
            if (port < 0 || port >= target.inputCount) {
                throw invalid(path + ".input", "у ноды «" + to + "» нет входа " + port);
            }
            Object previous = target.input(port);
            if (previous != null && previous != JSONObject.NULL) {
                throw invalid(path, "вход " + port + " ноды «" + to + "» уже подключён");
            }
            target.setInput(port, from);
        }
    }

    private static void verifyNode(GraphDocument document, GraphDocument.Node node, NodeRecord record) {
        String path = record.path;
        String primary = optionalText(record.json, "inputId", path + ".inputId");
        if (primary != null) verifyLink(document, node, 0, primary, path + ".inputId");
        Object rawExtra = optional(record.json, "extraInputs");
        if (rawExtra != null) {
            JSONArray extra = array(rawExtra, path + ".extraInputs");
            for (int index = 0; index < extra.length(); index++) {
                Object source = extra.opt(index);
                if (source == null || source == JSONObject.NULL) continue;
                String property = path + ".extraInputs[" + index + "]";
                verifyLink(document, node, index + 1, text(source, property), property);
            }
        }

        String reference = optionalText(record.json, "referenceId", path + ".referenceId");
        if (reference != null && !reference.equals(node.referenceId)) {
            throw invalid(path + ".referenceId", "нельзя использовать ноду «" + reference + "» как ссылку");
        }
        verifyBindings(record, node);
    }

    private static void verifyLink(GraphDocument document, GraphDocument.Node target, int port, String source, String path) {
        if (port >= target.inputCount()) throw invalid(path, "нет входа " + port);
        if (source.equals(target.input(port))) return;
        if (document.find(source) == null) throw invalid(path, "нода «" + source + "» не найдена");
        String error = document.connectionError(source, target.id, port);
        throw invalid(path, error == null ? "не удалось загрузить связь" : error);
    }

    private static void verifyBindings(NodeRecord record, GraphDocument.Node node) {
        JSONObject expressions = optionalObject(record.json, "bindings", record.path);
        if (expressions != null) {
            for (Iterator<String> keys = expressions.keys(); keys.hasNext();) {
                String key = keys.next();
                String path = record.path + ".bindings." + key;
                int slot = bindingSlot(node, key, path);
                String expression = text(expressions.opt(key), path);
                try {
                    ChannelExpression.parse(expression);
                } catch (IllegalArgumentException malformed) {
                    throw invalid(path, "ошибка в формуле");
                }
                if (!expression.trim().equals(node.binding(slot))) {
                    throw invalid(path, "формула создаёт цикл или ссылается на несовместимую ноду");
                }
            }
        }
        JSONObject adjustments = optionalObject(record.json, "bindingAdjustments", record.path);
        if (adjustments != null) {
            for (Iterator<String> keys = adjustments.keys(); keys.hasNext();) {
                String key = keys.next();
                String path = record.path + ".bindingAdjustments." + key;
                bindingSlot(node, key, path);
                JSONArray pair = array(adjustments.opt(key), path);
                if (pair.length() != 2) throw invalid(path, "ожидается массив [множитель, смещение]");
                finiteNumber(pair.opt(0), path + "[0]");
                finiteNumber(pair.opt(1), path + "[1]");
            }
        }
    }

    private static int bindingSlot(GraphDocument.Node node, String key, String path) {
        int slot = integer(key, path);
        if (!Integer.toString(slot).equals(key) || !node.supportsBinding(slot)) {
            throw invalid(path, "недоступный номер параметра");
        }
        return slot;
    }

    private static void verifyOutput(GraphDocument document, JSONObject graph, String field, GraphDocument.Type type) {
        String path = "graph." + field;
        String id = optionalText(graph, field, path);
        if (id == null) return;
        GraphDocument.Node node = document.find(id);
        if (node == null) throw invalid(path, "нода «" + id + "» не найдена");
        if (type != null && node.type != type) throw invalid(path, "ожидается нода типа " + type.name());
    }

    private static ProjectSettings readSettings(JSONObject settings, boolean portable) {
        if (settings == null || !portable) return ProjectSettings.fromJson(settings);
        for (String field : new String[]{"width", "height", "fps"}) {
            if (!settings.has(field)) continue;
            int value = integer(settings.opt(field), "settings." + field);
            if (value <= 0 || (!field.equals("fps") && value % 2 != 0)) {
                throw invalid("settings." + field, field.equals("fps") ? "FPS должен быть положительным"
                        : "размер должен быть положительным и чётным");
            }
        }
        if (settings.has("durationUnit")) {
            String unit = text(settings.opt("durationUnit"), "settings.durationUnit");
            if (!unit.equalsIgnoreCase("FRAMES") && !unit.equalsIgnoreCase("SECONDS")) {
                throw invalid("settings.durationUnit", "используйте FRAMES или SECONDS");
            }
        }
        for (String field : new String[]{"durationFrames", "durationSeconds"}) {
            if (!settings.has(field)) continue;
            if (field.equals("durationFrames")) integer(settings.opt(field), "settings." + field);
            else finiteNumber(settings.opt(field), "settings." + field);
        }
        try {
            return ProjectSettings.fromJson(settings);
        } catch (IllegalArgumentException malformed) {
            throw invalid(settings.has("durationSeconds") ? "settings.durationSeconds" : "settings.durationFrames",
                    "некорректная длительность проекта");
        }
    }

    private static void checkNumericField(JSONObject json, String field, String path) {
        if (json.has(field)) finiteNumber(json.opt(field), path + "." + field);
    }

    private static void numericArray(JSONObject json, String field, int maxSize, String path) {
        Object object = optional(json, field);
        if (object == null) return;
        String at = path + "." + field;
        JSONArray values = array(object, at);
        if (values.length() > maxSize) throw invalid(at, "доступно параметров: " + maxSize);
        for (int index = 0; index < values.length(); index++) {
            if (!values.isNull(index)) finiteNumber(values.opt(index), at + "[" + index + "]");
        }
    }

    private static JSONObject optionalObject(JSONObject json, String field, String path) {
        Object object = optional(json, field);
        if (object == null || object instanceof JSONObject) return (JSONObject) object;
        throw invalid(path + "." + field, "ожидается объект JSON");
    }

    private static Object optional(JSONObject json, String field) {
        return json.isNull(field) ? null : json.opt(field);
    }

    private static String optionalText(JSONObject json, String field, String path) {
        Object object = optional(json, field);
        return object == null ? null : text(object, path);
    }

    private static String legacyText(Object value) {
        if (!(value instanceof String)) return null;
        String trimmed = ((String) value).trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String text(Object object, String path) {
        if (!(object instanceof String) || ((String) object).trim().isEmpty()) {
            throw invalid(path, "ожидается непустая строка");
        }
        return (String) object;
    }

    private static JSONArray array(Object object, String path) {
        if (!(object instanceof JSONArray)) throw invalid(path, "ожидается массив JSON");
        return (JSONArray) object;
    }

    private static int integer(Object object, String path) {
        try {
            return new BigDecimal(String.valueOf(object)).intValueExact();
        } catch (NumberFormatException | ArithmeticException invalidNumber) {
            throw invalid(path, "ожидается целое число");
        }
    }

    private static void finiteNumber(Object object, String path) {
        try {
            if (Float.isFinite(new BigDecimal(String.valueOf(object)).floatValue())) return;
        } catch (NumberFormatException invalidNumber) {
            // Report the original JSON path below.
        }
        throw invalid(path, "ожидается конечное число");
    }

    private static IllegalArgumentException invalid(String path, String reason) {
        return new IllegalArgumentException(path + ": " + reason);
    }

    private static final class NodeRecord {
        final String id;
        final GraphDocument.Type type;
        final String path;
        final JSONObject json;
        final int inputCount;
        final int valueCount;

        NodeRecord(String id, GraphDocument.Type type, String path, JSONObject json, NodePlugin plugin) {
            this.id = id;
            this.type = type;
            this.path = path;
            this.json = json;
            inputCount = plugin == null ? type.inputs() : plugin.inputCount();
            valueCount = plugin == null ? type.parameters().size() : plugin.parameters().size();
        }

        Object input(int port) {
            if (port == 0) return json.opt("inputId");
            JSONArray list = json.optJSONArray("extraInputs");
            return list == null ? null : list.opt(port - 1);
        }

        void setInput(int port, String source) throws JSONException {
            if (port == 0) {
                json.put("inputId", source);
            } else {
                JSONArray list = json.optJSONArray("extraInputs");
                if (list == null) {
                    list = new JSONArray();
                    json.put("extraInputs", list);
                }
                list.put(port - 1, source);
            }
        }
    }
}
