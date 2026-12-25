package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.GraphDocument.Type.*;
import static com.nodeframe.mobile.Timeline.*;

import android.app.*;
import android.graphics.*;
import android.view.*;
import android.widget.*;

import org.json.JSONObject;

import java.util.*;

/** Graph editing is transactional. The clip is only replaced after its output compiles. */
final class TimelineNodes implements GraphEditor.Listener {
    final TimelineActivity a;
    final TimelineTools tools;
    final JSONObject target, draft;
    final boolean transition;
    final Runnable back;
    final GraphDocument g;
    final Dialog dialog;
    final GraphEditor graph;
    final Map<String, NodePreviews.Frame> thumbs = new HashMap<>();
    float progress = .5f;
    volatile int generation;

    TimelineNodes(TimelineTools tools, JSONObject fx, boolean transition, Runnable back) {
        this.tools = tools;
        a = tools.a;
        this.target = fx;
        this.transition = transition;
        this.back = back;
        draft = parse(fx.toString());
        g = GraphDocument.fromJson(draft.optString("graph"));
        graph = new GraphEditor(a, g, this);
        graph.setPreviewProvider(thumbs::get);
        dialog = new Dialog(a, android.R.style.Theme_Material_NoActionBar_Fullscreen);
    }

    void show() {
        LinearLayout root = a.layout(false), bar = a.layout(true);
        root.setBackgroundColor(TimelineActivity.BG);
        bar.setPadding(a.dp(6), 0, 0, 0);
        a.item(bar, "×", false, dialog::dismiss);
        a.item(bar, "＋ TOP", false, this::add);
        a.item(bar, tr("Fit", "Всё"), false, graph::fitGraph);
        if (!transition)
            a.item(
                    bar,
                    tr("Preset", "Пресет"),
                    false,
                    () -> {
                        if (valid()) tools.savePreset(draft);
                    });
        if (transition) {
            TextView lbl = a.text("A  →  B", 12, TimelineActivity.MINT);
            bar.addView(lbl);
            SeekBar control = new SeekBar(a);
            control.setMax(100);
            control.setProgress(50);
            a.weight(bar, control);
            control.setOnSeekBarChangeListener(
                    new SeekBar.OnSeekBarChangeListener() {
                        public void onStartTrackingTouch(SeekBar b) {}

                        public void onProgressChanged(SeekBar b, int p, boolean user) {
                            progress = p / 100f;
                            lbl.setText(String.format(java.util.Locale.ROOT, "%d %%", p));
                            if (user) preview();
                        }

                        public void onStopTrackingTouch(SeekBar b) {}
                    });
        } else a.weight(bar, a.text("  " + a.clip().optString("name"), 13, TimelineActivity.MUTED));
        a.item(bar, tr("Apply", "Применить"), true, () -> apply(null));
        root.addView(bar, -1, a.dp(46));
        root.addView(graph, new LinearLayout.LayoutParams(-1, 0, 1));
        dialog.setContentView(root);
        dialog.setOnDismissListener(d -> generation++);
        dialog.show();
        dialog.getWindow()
                .getDecorView()
                .setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_FULLSCREEN
                                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION);
        graph.post(
                () -> {
                    graph.fitGraph();
                    preview();
                });
    }

    boolean valid() {
        if (TopProgram.compile(g, g.outputId()) == null) {
            a.message(tr("Connect a picture to Output", "Подключи изображение к Output"));
            return false;
        }
        put(draft, "graph", parse(g.toJson()));
        return true;
    }

    void apply(GraphDocument.Node parameters) {
        if (!valid()) return;
        for (Iterator<String> keys = draft.keys(); keys.hasNext(); ) {
            String k = keys.next();
            put(target, k, draft.opt(k));
        }
        dialog.dismiss();
        a.changed();
        if (parameters == null) back.run();
        else tools.controls(target, parameters, () -> tools.graph(target, transition, back));
    }

    void add() {
        List<GraphDocument.Type> menu = new ArrayList<>(Arrays.asList(TimelineGraph.LIBRARY));
        menu.addAll(Arrays.asList(TimelineGraph.EXTRA));
        String[] names = new String[menu.size()];
        for (int i = 0; i < names.length; i++)
            names[i] = menu.get(i).title() + "  ·  " + TimelineGraph.load(menu.get(i));
        a.choices(
                tr("Add after selected node", "Добавить после выбранной ноды"),
                names,
                i -> {
                    GraphDocument.Node prev = g.find(graph.getSelectedNodeId()),
                            out = g.find(g.outputId());
                    if (prev == null || prev.type == OUTPUT || prev.type == MATH_CONSTANT)
                        prev = g.find(out.inputId);
                    if(menu.get(i)==TOP_TABLE&&prev!=null&&prev.type.category()==GraphDocument.Category.TOP){
                        GraphDocument.Node overlay=TimelineGraph.tableOverlay(g,prev);
                        graph.selectNode(overlay.id);
                        graph.fitGraph();
                        preview();
                        return;
                    }
                    GraphDocument.Node n =
                            g.add(menu.get(i), graph.centerWorldX(), graph.centerWorldY());
                    if (n.hasInput() && prev != null) {
                        ArrayList<GraphDocument.Node> others = new ArrayList<>(g.nodes());
                        if (g.connect(prev.id, n.id)) {
                            for (GraphDocument.Node t : others)
                                if (t != n)
                                    for (int p = 0; p < t.inputCount(); p++)
                                        if (prev.id.equals(t.input(p))) g.connect(n.id, t.id, p);
                            n.x = prev.x + 235;
                            n.y = prev.y;
                            for (GraphDocument.Node t : others)
                                if (t != prev && t.x >= n.x - 30) t.x += 235;
                        }
                    }
                    graph.selectNode(n.id);
                    graph.fitGraph();
                    preview();
                });
    }

    @Override
    public void onSelectionChanged(String id) {}

    @Override
    public void onGraphChanged() {
        preview();
    }

    @Override
    public void onConnectionRejected(String reason) {
        a.message(reason);
    }

    @Override
    public void onNodeTapped(String id) {
        GraphDocument.Node node = g.find(id);
        if (node == null) return;
        if (node.type == IMAGE || node.type == OUTPUT || node.type == MATH_CONSTANT) {
            a.message(
                    node.type == MATH_CONSTANT
                            ? tr("Progress runs from 0 to 1", "Progress меняется от 0 до 1")
                            : node.name());
            return;
        }
        List<String> opts = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        opts.add(tr("Remove", "Удалить"));
        actions.add(
                () -> {
                    String source = node.inputId;
                    if (source != null)
                        for (GraphDocument.Node t : g.nodes())
                            if (t != node)
                                for (int p = 0; p < t.inputCount(); p++)
                                    if (node.id.equals(t.input(p))) g.connect(source, t.id, p);
                    g.remove(node.id);
                    graph.refresh();
                    preview();
                });
        if(node.type==MATH_TABLE||node.type==TOP_TABLE){
            GraphDocument.Node input=g.find(node.inputId);
            GraphDocument.Node table=node.type==TOP_TABLE&&input!=null&&input.type==MATH_TABLE?input:node;
            opts.add(tr("Open CSV / JSON","Открыть CSV / JSON")+" · "+table.name());
            actions.add(()->a.pickGraphTable(raw->{
                if(!dialog.isShowing()||g.find(table.id)!=table)return;
                table.text=raw;
                graph.refresh();
                preview();
                chooseColumn(node,table);
            }));
            opts.add(tr("Column","Столбец"));
            actions.add(()->chooseColumn(node,table));
        }
        if (node.type == TEXT) {
            opts.add(tr("Text", "Текст"));
            actions.add(
                    () ->
                            a.input(
                                    "Text",
                                    node.text,
                                    false,
                                    s -> {
                                        node.text = s;
                                        preview();
                                    }));
        }
        if (node.type == TRANSFORM || !node.parameters().isEmpty()) {
            opts.add(tr("Apply & edit parameters", "Применить и настроить"));
            actions.add(() -> apply(node));
            if (transition || g.nodes().stream().anyMatch(n->n.type==MATH_TABLE||n.type==MATH_TIMELINE)) {
                opts.add(transition?tr("Bind to Progress", "Привязка к Progress"):tr("Bind expression","Привязать выражение"));
                actions.add(() -> bind(node));
            }
        }
        opts.add(tr("Connect to Output", "На выход"));
        actions.add(
                () -> {
                    g.connect(id, g.outputId());
                    graph.refresh();
                    preview();
                });
        for (int port = 0; port < node.inputCount(); port++)
            if (node.input(port) != null) {
                int index = port;
                opts.add(tr("Disconnect ", "Отключить ") + node.inputLabel(index));
                actions.add(
                        () -> {
                            g.disconnect(id, index);
                            graph.refresh();
                            preview();
                        });
            }
        a.choices(node.name(), opts.toArray(new String[0]), i -> actions.get(i).run());
    }

    private void chooseColumn(GraphDocument.Node node,GraphDocument.Node table){
        DataTable data=DataTable.of(table.text);
        String key=node.id+".0";
        if(node.binding(0)!=null){a.message(node.binding(0));return;}
        a.choices(tr("Column","Столбец")+" · "+node.name(),data.headers,i->{
            node.setValue(0,i);
            if(draft.has(key)||draft.optJSONObject("curves")!=null&&draft.optJSONObject("curves").has(key)){
                JSONObject c=a.clip();
                int clock=transition?Math.round(progress*Math.max(1,draft.optInt("frames")-1)):local(c,a.frame)+c.optInt("timeOffset");
                writeValue(draft,key,clock,i,false);
            }
            graph.refresh();preview();
        });
    }

    void bind(GraphDocument.Node n) {
        String[] names =
                n.type == TRANSFORM
                        ? new String[] {
                            "Zoom", "°", "X", "Y", "Scale X", "Scale Y", "Pivot X", "Pivot Y"
                        }
                        : n.parameters().stream()
                                .map(GraphDocument.Parameter::label)
                                .toArray(String[]::new);
        for (int i = 0; i < names.length; i++) if (n.binding(i) != null) names[i] += " ✓";
        a.choices(
                transition?"Progress":tr("Expression","Выражение"),
                names,
                i -> {
                    String init=n.binding(i);
                    if(init==null&&transition)init="op('Progress')['chan1']";
                    if(init==null)for(GraphDocument.Node source:g.nodes()){
                        if(source!=n&&(source.type==MATH_TABLE||source.type==MATH_TIMELINE)
                                &&g.canBindFrom(n.id,source.id)){
                            init=source.name()+(source.type==MATH_TABLE?".chan1":".seconds");
                            break;
                        }
                    }
                    if(init==null)init="";
                    a.input(
                            tr("Expression · empty to unbind", "Выражение · очисти для отвязки"),
                            init,
                            false,
                            text -> {
                                if (!g.setBinding(n.id, i, text))
                                    a.message(tr("Invalid expression", "Ошибка в выражении"));
                                graph.refresh();
                                preview();
                            });
                });
    }

    void preview() {
        int version = ++generation;
        a.main.postDelayed(
                () -> {
                    if (a.destroyed || version != generation || !dialog.isShowing()) return;
                    JSONObject snapshot = put(parse(draft.toString()), "graph", parse(g.toJson()));
                    Timeline project = new Timeline(a.project.data.toString());
                    JSONObject clip = project.byId(a.selected);
                    int at = a.frame;
                    float phase = progress;
                    a.worker.execute(
                            () -> {
                                if (version != generation || a.destroyed) return;
                                try (TimelineGraph program = new TimelineGraph(a, snapshot)) {
                                    int[] dim = project.settings().previewSize(178);
                                    TimelineRenderer r = a.renderer;
                                    if (r == null) return;
                                    Bitmap l = null, right = null;
                                    if (transition) {
                                        JSONObject prev = project.before(clip);
                                        if (prev == null) return;
                                        int pos =
                                                start(clip)
                                                        + Math.round(
                                                                (phase - .5f)
                                                                        * snapshot.optInt(
                                                                                "frames", 10));
                                        l =
                                                r.clip(
                                                        project,
                                                        prev,
                                                        pos,
                                                        TimelineRenderer.blank(dim[0], dim[1]),
                                                        dim[0],
                                                        dim[1],
                                                        a.sound.bands(project, pos));
                                        right =
                                                r.clip(
                                                        project,
                                                        clip,
                                                        pos,
                                                        TimelineRenderer.blank(dim[0], dim[1]),
                                                        dim[0],
                                                        dim[1],
                                                        a.sound.bands(project, pos));
                                    } else if ("adjust".equals(clip.optString("kind"))) {
                                        project.clips.remove(project.index(clip));
                                        l = r.render(project, at, dim[0], dim[1]);
                                    } else
                                        l = r.sourceFrame(clip, at, project.fps, dim[0], dim[1], 0);
                                    Map<String, NodePreviews.Frame> results = new HashMap<>();
                                    for (GraphDocument.Node node : program.doc.nodes()) {
                                        if (version != generation || a.destroyed) return;
                                        Bitmap result =
                                                program.render(
                                                        l,
                                                        right,
                                                        phase,
                                                        transition?Math.round(phase*Math.max(1,snapshot.optInt("frames")-1))
                                                                :local(clip,at)+clip.optInt("timeOffset"),
                                                        project.fps,
                                                        a.sound.bands(project, at),
                                                        node.id);
                                        if (result != null)
                                            results.put(
                                                    node.id,
                                                    new NodePreviews.Frame(
                                                            result, null, true, dim[0], dim[1],
                                                            -1));
                                    }
                                    a.main.post(
                                            () -> {
                                                if (generation == version) {
                                                    thumbs.clear();
                                                    thumbs.putAll(results);
                                                    graph.refresh();
                                                }
                                            });
                                } catch (Exception ignored) {
                                    a.main.post(
                                            () -> {
                                                if (generation == version) {
                                                    thumbs.clear();
                                                    graph.refresh();
                                                }
                                            });
                                }
                            });
                },
                65);
    }
}
