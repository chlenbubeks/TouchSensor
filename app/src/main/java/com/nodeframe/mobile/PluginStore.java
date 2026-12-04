package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.util.AtomicFile;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Packages installed in the app's private plugins directory. */
public final class PluginStore {
    private static final Object FILE_LOCK = new Object();
    private static final int MANIFEST_BYTES = NodePlugin.MAX_MANIFEST_LENGTH;
    private static final int FRAGMENT_BYTES = NodePlugin.MAX_FRAGMENT_LENGTH * 4;
    private static final int MAX_TREE_ENTRIES = 512;
    private static final String[] DOCUMENT_COLUMNS = {
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
    };

    private final ContentResolver resolver;
    private final File directory;

    public PluginStore(Context context) {
        resolver = context.getContentResolver();
        directory = new File(context.getFilesDir(), "plugins");
    }

    public List<NodePlugin> plugins() {
        synchronized (FILE_LOCK) {
            return readPlugins();
        }
    }

    private List<NodePlugin> readPlugins() {
        Map<String, NodePlugin> installed = new LinkedHashMap<>();
        for (NodePlugin example : NodePlugin.examples()) {
            installed.put(example.id(), example);
            File file = location(example.id());
            if (!file.exists()) {
                try {
                    saveInstalled(example);
                } catch (IOException unavailable) {
                    // The bundled examples are available in memory even if storage is full.
                }
            }
        }
        File[] files = directory.listFiles((folder, name) -> name.endsWith(".json"));
        if (files != null) {
            for (File file : files) {
                try {
                    NodePlugin spec = readInstalled(file);
                    installed.put(spec.id(), spec);
                } catch (IOException invalidExistingFile) {
                    // One damaged file does not prevent access to the other packages.
                }
            }
        }
        List<NodePlugin> result = new ArrayList<>(installed.values());
        result.sort(Comparator.comparing(NodePlugin::name, String.CASE_INSENSITIVE_ORDER));
        return result;
    }

    public NodePlugin importSpec(Uri uri) throws IOException {
        JSONObject manifest = readManifest(uri);
        if (!manifest.has("fragment") && manifest.has("fragmentFile")) {
            throw new IOException(tr("Import the whole plugin folder when the GLSL file is separate",
                    "Для отдельного файла GLSL импортируйте всю папку плагина"));
        }
        NodePlugin spec = parse(manifest, null);
        save(spec);
        return spec;
    }

    public List<NodePlugin> importTree(Uri treeUri) throws IOException {
        String rootId;
        try {
            rootId = DocumentsContract.getTreeDocumentId(treeUri);
        } catch (IllegalArgumentException invalidUri) {
            throw new IOException(tr("Could not open the plugin folder", "Не удалось открыть папку плагинов"),
                    invalidUri);
        }
        Map<String, NodePlugin> packages = new LinkedHashMap<>();
        TreeBudget budget = new TreeBudget();
        Directory root = children(treeUri, rootId, budget);
        readPackages(root.files, packages);
        for (String child : root.folders) {
            readPackages(children(treeUri, child, budget).files, packages);
        }
        if (packages.isEmpty()) {
            throw new IOException(tr("No plugin JSON manifests were found in the folder",
                    "В папке нет JSON-описаний плагинов"));
        }
        for (NodePlugin spec : packages.values()) save(spec);
        return new ArrayList<>(packages.values());
    }

    public void save(NodePlugin spec) throws IOException {
        synchronized (FILE_LOCK) {
            saveInstalled(spec);
        }
    }

    public boolean isUserPlugin(String id) {
        return NodePlugin.isValidId(id) && !NodePlugin.isExampleId(id);
    }

    public NodePlugin rename(String id, String name) throws IOException {
        requireUserPlugin(id);
        synchronized (FILE_LOCK) {
            NodePlugin original = readInstalled(location(id));
            NodePlugin renamed = original.withName(name);
            if (renamed != original) saveInstalled(renamed);
            return renamed;
        }
    }

    public boolean delete(String id) throws IOException {
        requireUserPlugin(id);
        synchronized (FILE_LOCK) {
            File path = location(id);
            if (!hasInstallFiles(path)) return false;
            new AtomicFile(path).delete();
            if (hasInstallFiles(path)) throw new IOException(tr("Could not remove the plugin", "Не удалось удалить плагин"));
            return true;
        }
    }

    private NodePlugin readInstalled(File file) throws IOException {
        try (FileInputStream source = new AtomicFile(file).openRead()) {
            NodePlugin spec = NodePlugin.fromJson(read(source, MANIFEST_BYTES));
            if (!file.equals(location(spec.id()))) {
                throw new IOException(tr("The filename and plugin ID differ", "Имя файла и id плагина не совпадают"));
            }
            return spec;
        } catch (JSONException | IllegalArgumentException malformed) {
            throw new IOException(tr("Could not read the installed plugin", "Не удалось прочитать установленный плагин"),
                    malformed);
        }
    }

    private void requireUserPlugin(String id) {
        if (!isUserPlugin(id)) throw new IllegalArgumentException(tr("Choose a custom plugin",
                "Выберите пользовательский плагин"));
    }

    private static boolean hasInstallFiles(File path) {
        return path.exists() || new File(path.getPath() + ".bak").exists() || new File(path.getPath() + ".new").exists();
    }

    private void saveInstalled(NodePlugin spec) throws IOException {
        if (!directory.isDirectory() && !directory.mkdirs() && !directory.isDirectory()) {
            throw new IOException(tr("Could not open the plugin folder", "Не удалось открыть папку плагинов"));
        }
        byte[] data = spec.toJsonString().getBytes(StandardCharsets.UTF_8);
        if (data.length > MANIFEST_BYTES) throw new IOException(tr("Plugin file is too large",
                "Файл плагина слишком большой"));
        AtomicFile target = new AtomicFile(location(spec.id()));
        FileOutputStream outgoing = target.startWrite();
        try {
            outgoing.write(data);
            target.finishWrite(outgoing);
        } catch (IOException | RuntimeException failure) {
            target.failWrite(outgoing);
            throw failure;
        }
    }

    private void readPackages(Map<String, Uri> files, Map<String, NodePlugin> packages) throws IOException {
        for (Map.Entry<String, Uri> file : files.entrySet()) {
            if (!file.getKey().toLowerCase(Locale.ROOT).endsWith(".json")) continue;
            JSONObject manifest = readManifest(file.getValue());
            if (!manifest.has("fragment") && !manifest.has("fragmentFile")) continue;
            String shader = null;
            if (!manifest.has("fragment")) {
                Object filename = manifest.opt("fragmentFile");
                if (!(filename instanceof String) || !validSiblingName((String) filename)) {
                    throw new IOException(tr("fragmentFile must point to a file in the same folder",
                            "fragmentFile должен указывать на файл в той же папке"));
                }
                Uri shaderUri = files.get(filename);
                if (shaderUri == null) throw new IOException(tr("File not found: ", "Не найден файл ") + filename);
                shader = readUri(shaderUri, FRAGMENT_BYTES);
            }
            NodePlugin spec = parse(manifest, shader);
            if (packages.putIfAbsent(spec.id(), spec) != null) {
                throw new IOException(tr("Duplicate plugin ID ", "Повторяется id плагина ") + spec.id());
            }
        }
    }

    private Directory children(Uri tree, String parent, TreeBudget budget) throws IOException {
        Directory result = new Directory();
        try {
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent);
            try (Cursor entries = resolver.query(children, DOCUMENT_COLUMNS, null, null, null)) {
                if (entries == null) throw new IOException(tr("Could not read the plugin folder",
                        "Не удалось прочитать папку плагинов"));
                while (entries.moveToNext()) {
                    if (++budget.entries > MAX_TREE_ENTRIES) throw new IOException(tr("The folder contains too many files",
                            "В папке слишком много файлов"));
                    String id = entries.getString(0);
                    String name = entries.getString(1);
                    String type = entries.getString(2);
                    if (id == null || name == null) continue;
                    if (DocumentsContract.Document.MIME_TYPE_DIR.equals(type)) {
                        result.folders.add(id);
                    } else {
                        result.files.put(name, DocumentsContract.buildDocumentUriUsingTree(tree, id));
                    }
                }
            }
        } catch (IllegalArgumentException | SecurityException inaccessible) {
            throw new IOException(tr("Could not access the plugin folder", "Нет доступа к папке плагинов"), inaccessible);
        }
        return result;
    }

    private JSONObject readManifest(Uri uri) throws IOException {
        try {
            return new JSONObject(readUri(uri, MANIFEST_BYTES));
        } catch (JSONException malformed) {
            throw new IOException(tr("Invalid plugin JSON", "Неверный JSON плагина"), malformed);
        }
    }

    private static NodePlugin parse(JSONObject json, String shader) throws IOException {
        try {
            return NodePlugin.fromManifest(json, shader);
        } catch (JSONException | IllegalArgumentException malformed) {
            String message = malformed.getMessage();
            throw new IOException(message == null ? tr("Invalid plugin manifest", "Неверное описание плагина") : message,
                    malformed);
        }
    }

    private String readUri(Uri uri, int limit) throws IOException {
        try (InputStream input = resolver.openInputStream(uri)) {
            if (input == null) throw new IOException(tr("Could not open the plugin file", "Не удалось открыть файл плагина"));
            return read(input, limit);
        } catch (SecurityException inaccessible) {
            throw new IOException(tr("Could not access the plugin file", "Нет доступа к файлу плагина"), inaccessible);
        }
    }

    private static String read(InputStream source, int limit) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] block = new byte[8192];
        for (int count; (count = source.read(block)) != -1; ) {
            if (bytes.size() + count > limit) throw new IOException(tr("Plugin file is too large",
                    "Файл плагина слишком большой"));
            bytes.write(block, 0, count);
        }
        String data = new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        return data.startsWith("\ufeff") ? data.substring(1) : data;
    }

    private static boolean validSiblingName(String name) {
        return !name.isEmpty() && !name.equals(".") && !name.equals("..")
                && name.indexOf('/') < 0 && name.indexOf('\\') < 0 && name.indexOf('\0') < 0;
    }

    private File location(String id) { return new File(directory, id + ".json"); }

    private static final class Directory {
        final Map<String, Uri> files = new LinkedHashMap<>();
        final List<String> folders = new ArrayList<>();
    }

    private static final class TreeBudget {
        int entries;
    }
}
