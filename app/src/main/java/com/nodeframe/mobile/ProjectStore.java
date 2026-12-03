package com.nodeframe.mobile;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public final class ProjectStore {
    private static final String CATALOG_KEY = "project_catalog";
    private static final String FILE_FORMAT = "TouchSensorProject";
    private static final Object LOCK = new Object();

    public static final class Project {
        public final String id;
        public final String name;
        public final String selectedNodeId;
        public final ProjectSettings settings;
        private final String graph;

        private Project(String id, String name, String graph, String selectedNodeId, ProjectSettings settings) {
            this.id = id;
            this.name = name;
            this.graph = graph;
            this.selectedNodeId = selectedNodeId;
            this.settings = settings;
        }

        public GraphDocument document() {
            return GraphDocument.fromJson(graph);
        }
    }

    private static final class Catalog {
        final List<Project> projects;
        int currentIndex;

        Catalog(List<Project> projects, String currentId) {
            this.projects = projects;
            currentIndex = Math.max(0, indexOf(currentId));
        }

        int indexOf(String id) {
            for (int index = 0; index < projects.size(); index++) {
                if (projects.get(index).id.equals(id)) {
                    return index;
                }
            }
            return -1;
        }

        Project current() {
            return projects.get(currentIndex);
        }
    }

    private final SharedPreferences preferences;

    public ProjectStore(Context context) {
        preferences = context.getSharedPreferences("projects", Context.MODE_PRIVATE);
    }

    public List<Project> projects() {
        synchronized (LOCK) {
            return Collections.unmodifiableList(readCatalog().projects);
        }
    }

    public Project current() {
        synchronized (LOCK) {
            return readCatalog().current();
        }
    }

    public Project create(String name) {
        return create(name, ProjectSettings.DEFAULT);
    }

    public Project create(String name, ProjectSettings settings) {
        synchronized (LOCK) {
            Catalog catalog = readCatalog();
            String title = trimmed(name);
            if (title == null) {
                title = nextName(catalog.projects);
            }
            return append(catalog, title, new GraphDocument().toJson(), null, settings);
        }
    }

    public Project duplicate(String id) {
        synchronized (LOCK) {
            Catalog catalog = readCatalog();
            int index = catalog.indexOf(id);
            if (index < 0) throw new IllegalArgumentException("Проект не найден");
            Project source = catalog.projects.get(index);
            String title = copyName(source.name, catalog.projects);
            return append(catalog, title, source.graph, source.selectedNodeId, source.settings);
        }
    }

    public boolean delete(String id) {
        synchronized (LOCK) {
            Catalog catalog = readCatalog();
            int index = catalog.indexOf(id);
            if (index < 0) return false;
            catalog.projects.remove(index);
            if (catalog.projects.isEmpty()) {
                append(catalog, "Проект 1", new GraphDocument().toJson(), null, ProjectSettings.DEFAULT);
            } else {
                if (index < catalog.currentIndex) catalog.currentIndex--;
                catalog.currentIndex = Math.min(catalog.currentIndex, catalog.projects.size() - 1);
                writeCatalog(catalog);
            }
            return true;
        }
    }

    private Project append(Catalog catalog, String name, String graph, String selected, ProjectSettings settings) {
        Project project = new Project(UUID.randomUUID().toString(), name, graph, selected,
                Objects.requireNonNull(settings));
        catalog.projects.add(project);
        catalog.currentIndex = catalog.projects.size() - 1;
        writeCatalog(catalog);
        return project;
    }

    public boolean select(String id) {
        synchronized (LOCK) {
            Catalog catalog = readCatalog();
            int index = catalog.indexOf(id);
            if (index < 0) {
                return false;
            }
            if (catalog.currentIndex != index) {
                catalog.currentIndex = index;
                writeCatalog(catalog);
            }
            return true;
        }
    }

    public boolean rename(String id, String name) {
        String title = trimmed(name);
        if (title == null) {
            return false;
        }
        synchronized (LOCK) {
            Catalog catalog = readCatalog();
            int index = catalog.indexOf(id);
            if (index < 0) {
                return false;
            }
            Project project = catalog.projects.get(index);
            if (!project.name.equals(title)) {
                catalog.projects.set(index, new Project(id, title, project.graph, project.selectedNodeId,
                        project.settings));
                writeCatalog(catalog);
            }
            return true;
        }
    }

    public boolean saveSettings(String id, ProjectSettings settings) {
        Objects.requireNonNull(settings);
        synchronized (LOCK) {
            Catalog catalog = readCatalog();
            int index = catalog.indexOf(id);
            if (index < 0) return false;
            Project project = catalog.projects.get(index);
            if (!project.settings.equals(settings)) {
                catalog.projects.set(index, new Project(id, project.name, project.graph, project.selectedNodeId,
                        settings));
                writeCatalog(catalog);
            }
            return true;
        }
    }

    public String exportProject(String id) {
        Project project;
        synchronized (LOCK) {
            Catalog catalog = readCatalog();
            int index = catalog.indexOf(id);
            if (index < 0) throw new IllegalArgumentException("Проект не найден");
            project = catalog.projects.get(index);
        }
        try {
            JSONObject file = new JSONObject();
            file.put("format", FILE_FORMAT);
            file.put("version", 1);
            file.put("name", project.name);
            file.put("settings", project.settings.toJson());
            file.put("selectedNodeId", project.selectedNodeId);
            file.put("graph", new JSONObject(project.graph));
            return file.toString(2);
        } catch (JSONException malformed) {
            throw new IllegalArgumentException("Не удалось подготовить JSON проекта", malformed);
        }
    }

    public Project importProject(String json) {
        String title;
        String selected;
        GraphDocument document;
        ProjectSettings settings;
        try {
            JSONObject file = readObject(json);
            if (file.has("format") && !FILE_FORMAT.equals(file.optString("format"))) {
                throw new IllegalArgumentException("Файл должен содержать проект TouchSensor");
            }
            JSONObject graph = file.optJSONObject("graph");
            if (graph == null && file.opt("graph") instanceof String) {
                graph = readObject(file.getString("graph"));
            }
            if (graph == null) graph = file;
            document = readImportedGraph(graph);
            title = value(file, "name");
            selected = validSelection(document, value(file, "selectedNodeId"));
            JSONObject projectSettings = file.optJSONObject("settings");
            if (projectSettings == null && !file.isNull("settings")) {
                throw new IllegalArgumentException("Настройки проекта должны быть объектом JSON");
            }
            settings = ProjectSettings.fromJson(projectSettings);
        } catch (JSONException malformed) {
            throw new IllegalArgumentException("Не удалось прочитать JSON проекта", malformed);
        }
        synchronized (LOCK) {
            Catalog catalog = readCatalog();
            String name = title == null ? nextName(catalog.projects) : title;
            return append(catalog, name, document.toJson(), selected, settings);
        }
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

    private static GraphDocument readImportedGraph(JSONObject graph) throws JSONException {
        JSONArray nodes = graph.getJSONArray("nodes");
        Set<String> ids = new HashSet<>();
        for (int index = 0; index < nodes.length(); index++) {
            JSONObject node = nodes.getJSONObject(index);
            String id = value(node, "id");
            String type = value(node, "type");
            if (id == null || type == null || !ids.add(id)) {
                throw new IllegalArgumentException("Проверьте идентификаторы и типы нод в проекте");
            }
            try {
                GraphDocument.Type.valueOf(type);
            } catch (IllegalArgumentException unknown) {
                throw new IllegalArgumentException("В проекте есть неподдерживаемый тип ноды " + type, unknown);
            }
        }
        GraphDocument document = GraphDocument.fromJson(graph.toString());
        if (document.nodes().size() != nodes.length()) {
            throw new IllegalArgumentException("Не удалось прочитать все ноды проекта");
        }
        return document;
    }

    public void saveCurrent(GraphDocument document, String selectedNodeId) {
        synchronized (LOCK) {
            Catalog catalog = readCatalog();
            save(catalog, catalog.currentIndex, document, selectedNodeId);
        }
    }

    public boolean save(String id, GraphDocument document, String selectedNodeId) {
        synchronized (LOCK) {
            Catalog catalog = readCatalog();
            int index = catalog.indexOf(id);
            if (index < 0) {
                return false;
            }
            save(catalog, index, document, selectedNodeId);
            return true;
        }
    }

    private void save(Catalog catalog, int index, GraphDocument document, String selectedNodeId) {
        Project project = catalog.projects.get(index);
        String selected = validSelection(document, selectedNodeId);
        catalog.projects.set(index, new Project(project.id, project.name, document.toJson(), selected,
                project.settings));
        writeCatalog(catalog);
    }

    private Catalog readCatalog() {
        String encoded = readPreference(CATALOG_KEY);
        if (encoded != null) {
            try {
                JSONObject saved = new JSONObject(encoded);
                JSONArray entries = saved.getJSONArray("projects");
                List<Project> projects = new ArrayList<>();
                Set<String> ids = new HashSet<>();
                for (int index = 0; index < entries.length(); index++) {
                    JSONObject entry = entries.optJSONObject(index);
                    if (entry == null) {
                        continue;
                    }
                    String id = value(entry, "id");
                    String name = value(entry, "name");
                    String graph = value(entry, "graph");
                    if (id != null && name != null && graph != null && ids.add(id)) {
                        projects.add(new Project(id, name, graph, value(entry, "selectedNodeId"),
                                readSettings(entry)));
                    }
                }
                if (!projects.isEmpty()) {
                    return new Catalog(projects, value(saved, "currentId"));
                }
            } catch (JSONException ignored) {
                // Recover from the legacy scene if the catalog cannot be decoded.
            }
        }

        String legacy = readPreference("last_scene");
        GraphDocument document = trimmed(legacy) == null
                ? new GraphDocument() : GraphDocument.fromJson(legacy);
        String selected = validSelection(document, readPreference("selected_node"));
        Project project = new Project(UUID.randomUUID().toString(), "Проект 1", document.toJson(), selected,
                ProjectSettings.DEFAULT);
        List<Project> projects = new ArrayList<>();
        projects.add(project);
        Catalog catalog = new Catalog(projects, project.id);
        writeCatalog(catalog);
        return catalog;
    }

    private void writeCatalog(Catalog catalog) {
        try {
            JSONObject saved = new JSONObject();
            saved.put("currentId", catalog.current().id);
            JSONArray entries = new JSONArray();
            for (Project project : catalog.projects) {
                JSONObject entry = new JSONObject();
                entry.put("id", project.id);
                entry.put("name", project.name);
                entry.put("graph", project.graph);
                entry.put("selectedNodeId", project.selectedNodeId);
                entry.put("settings", project.settings.toJson());
                entries.put(entry);
            }
            saved.put("projects", entries);
            preferences.edit().putString(CATALOG_KEY, saved.toString()).apply();
        } catch (JSONException exception) {
            throw new IllegalStateException("Could not serialize projects", exception);
        }
    }

    private String readPreference(String key) {
        try {
            return preferences.getString(key, null);
        } catch (ClassCastException invalidPreference) {
            return null;
        }
    }

    private static ProjectSettings readSettings(JSONObject entry) {
        try {
            return ProjectSettings.fromJson(entry.optJSONObject("settings"));
        } catch (IllegalArgumentException malformed) {
            return ProjectSettings.DEFAULT;
        }
    }

    private static String validSelection(GraphDocument document, String id) {
        return document.find(id) == null ? null : id;
    }

    private static String value(JSONObject entry, String key) {
        Object value = entry.opt(key);
        return value instanceof String ? trimmed((String) value) : null;
    }

    private static String trimmed(String text) {
        if (text == null || text.trim().isEmpty()) {
            return null;
        }
        return text.trim();
    }

    private static String nextName(List<Project> projects) {
        Set<String> names = new HashSet<>();
        for (Project project : projects) {
            names.add(project.name);
        }
        int number = 1;
        while (names.contains("Проект " + number)) {
            number++;
        }
        return "Проект " + number;
    }

    private static String copyName(String source, List<Project> projects) {
        Set<String> names = new HashSet<>();
        for (Project project : projects) names.add(project.name);
        String base = source + " — копия";
        String title = base;
        int number = 1;
        while (names.contains(title)) title = base + " " + ++number;
        return title;
    }
}
