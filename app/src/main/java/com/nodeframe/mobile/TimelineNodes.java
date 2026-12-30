package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.GraphDocument.Type.*;
import static com.nodeframe.mobile.Timeline.*;

import android.app.*;
import android.graphics.*;
import android.view.*;
import android.widget.*;

import org.json.JSONArray;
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
    private int transitionFrame;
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

    private static String frameCounter(int index, int total) {
        return String.format(AppLanguage.locale(), "%d / %d", index + 1, total);
    }

    void show() {
        LinearLayout root = a.layout(false), bar = a.layout(true);
        root.setBackgroundColor(TimelineActivity.BG);
        bar.setPadding(a.dp(6), 0, 0, 0);
        boolean narrow=a.cut.active&&a.column.getWidth()<a.dp(524);
        if(narrow) {
            bar.addView(TimelineUI.icon(a,StudioIcon.Kind.CLOSE,tr("Close","Закрыть"),
                    TimelineActivity.WHITE,0,20,dialog::dismiss),a.dp(38),a.dp(40));
            bar.addView(TimelineUI.icon(a,StudioIcon.Kind.PLUS,tr("Add TOP","Добавить TOP"),
                    TimelineUI.TEAL,0,21,this::add),a.dp(39),a.dp(40));
            bar.addView(TimelineUI.icon(a,StudioIcon.Kind.FIT,tr("Fit graph","Граф целиком"),
                    TimelineActivity.WHITE,0,19,graph::fitGraph),a.dp(38),a.dp(40));
        } else {
            a.item(bar, "×", false, dialog::dismiss);
            a.item(bar, "＋ TOP", false, this::add);
            a.item(bar, tr("Fit", "Всё"), false, graph::fitGraph);
        }
        LinearLayout progressBar=narrow&&transition?a.layout(true):bar;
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
            progressBar.addView(lbl);
            if(narrow){
                progressBar.setPadding(a.dp(14),0,a.dp(6),0);
                a.weight(bar,new Space(a));
            }
            SeekBar control = new SeekBar(a);
            JSONObject incoming = a.clip();
            JSONObject previous = a.project.before(incoming);
            int span = previous == null ? 2 : Math.max(2, TimelineRenderer.span(previous, incoming));
            transitionFrame = span / 2;
            lbl.setMinWidth((int) Math.ceil(lbl.getPaint().measureText(frameCounter(span - 1, span))));
            lbl.setText(frameCounter(transitionFrame, span));
            control.setContentDescription("A → B");
            control.setMax(span - 1);
            control.setProgress(transitionFrame);
            a.weight(progressBar, control);
            control.setOnSeekBarChangeListener(
                    new SeekBar.OnSeekBarChangeListener() {
                        public void onStartTrackingTouch(SeekBar b) {}

                        public void onProgressChanged(SeekBar b, int p, boolean user) {
                            transitionFrame = p;
                            lbl.setText(frameCounter(p, span));
                            if (user) preview();
                        }

                        public void onStopTrackingTouch(SeekBar b) {}
                    });
        } else {
            TextView title=a.text("  " + a.clip().optString("name"), 13, TimelineActivity.MUTED);
            title.setSingleLine();
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            a.weight(bar,narrow?new Space(a):title);
        }
        a.item(bar, tr("Apply", "Применить"), true, () -> apply(null));
        root.addView(bar, -1, a.dp(46));
        if(progressBar!=bar)root.addView(progressBar,-1,a.dp(38));
        if(narrow)root.setPadding(a.column.getPaddingLeft(),a.column.getPaddingTop(),
                a.column.getPaddingRight(),a.column.getPaddingBottom());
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
                    if(n.type==MATH_PYTHON){
                        if(prev!=null && prev.type.category().isNumeric())g.connect(prev.id,n.id);
                        else if(prev!=null){n.x=prev.x;n.y=prev.y+175;}
                    }else if (n.hasInput() && prev != null) {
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
        if(node.type==MATH_PYTHON){
            opts.add("Python   /   "+(node.take!=null?"Bake · "+node.take.frames:
                    Python.allowed(node.text)?"Live":tr("Locked","Выключено"))+"    ›");
            actions.add(()->{
                a.scripts=new ScriptWindow(a,new ScriptWork(a,g,a.project,a.project.settings(),
                        a.frame,node.id,node.id,a.selected,draft,transition,0,0,a.monitor.picture,(updated,t,selected)->{
                    if(!dialog.isShowing()||g.find(node.id)!=node)return;
                    GraphDocument.Node next=updated.find(node.id);
                    node.text=next.text;
                    node.take=next.take;
                    for(int i=0;i<6;i++){
                        node.setValue(i,next.value(i));
                        if(draft.has(node.id+"."+i))put(draft,node.id+"."+i,next.value(i));
                    }
                    graph.refresh();
                    preview();
                }));
                a.scripts.setOnDismissListener(d->a.scripts=null);
                a.scripts.show();
            });
        }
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
        if ((node.type == TRANSFORM || !node.parameters().isEmpty())
                && (node.type!=MATH_PYTHON || (node.take==null && !Python.params(node.text).isEmpty()))) {
            opts.add(tr("Apply & edit parameters", "Применить и настроить"));
            actions.add(() -> apply(node));
            if (transition || g.nodes().stream().anyMatch(n->n.type==MATH_PYTHON||n.type==MATH_TABLE||n.type==MATH_TIMELINE)) {
                opts.add(transition?tr("Bind to Progress", "Привязка к Progress"):tr("Bind expression","Привязать выражение"));
                actions.add(() -> bind(node));
            }
        }
        if(!node.type.category().isNumeric()){
        opts.add(tr("Connect to Output", "На выход"));
        actions.add(
                () -> {
                    g.connect(id, g.outputId());
                    graph.refresh();
                    preview();
                });
        }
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
                int clock = transition ? transitionFrame : local(c, a.frame) + c.optInt("timeOffset");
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
                        : n.type==MATH_PYTHON?Python.params(n.text).stream().map(Python.Param::key).toArray(String[]::new)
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
                        if(source!=n&&(source.type==MATH_PYTHON||source.type==MATH_TABLE||source.type==MATH_TIMELINE)
                                &&g.canBindFrom(n.id,source.id)){
                            init=source.name()+(source.type==MATH_TIMELINE?".seconds":".chan1");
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

    private int effectIndex(JSONObject clip) {
        // Resolve by identity before copying the project. Two effects can have identical graphs.
        JSONArray effects = clip.optJSONArray("fx");
        for (int i = 0; effects != null && i < effects.length(); i++)
            if (effects.optJSONObject(i) == target) return i;
        return -1; // the clip graph itself
    }

    void preview() {
        int version = ++generation;
        a.main.postDelayed(
                () -> {
                    if (a.destroyed || version != generation || !dialog.isShowing()) return;
                    JSONObject live = a.clip();
                    if (live == null) return;
                    int stage = effectIndex(live);
                    JSONObject snapshot = put(parse(draft.toString()), "graph", parse(g.toJson()));
                    Timeline project = new Timeline(a.project.data.toString());
                    JSONObject clip = project.byId(live.optString("id"));
                    int at = start(clip) + local(clip, a.frame);
                    int sample = transitionFrame;
                    a.worker.execute(
                            () -> {
                                if (version != generation || a.destroyed) return;
                                try (TimelineGraph program = new TimelineGraph(a, snapshot)) {
                                    program.session.scriptCanvas(project.data.optInt("width"),project.data.optInt("height"));
                                    int[] dim = project.settings().previewSize(178);
                                    TimelineRenderer r = a.renderer;
                                    if (r == null) return;
                                    Bitmap l, right = null;
                                    int clock;
                                    float phase = 0;
                                    float[] bands;
                                    if (transition) {
                                        JSONObject prev = project.before(clip);
                                        if (prev == null) return;
                                        int n = TimelineRenderer.span(prev, clip);
                                        if (n < 2) return;
                                        clock = Math.min(sample, n - 1);
                                        phase = clock / (float) (n - 1);
                                        int pos = start(clip) - n / 2 + clock;
                                        bands = a.sound.bands(project, pos);
                                        r.beginPicture(project);
                                        Bitmap back = TimelineRenderer.blank(dim[0], dim[1]);
                                        l = r.clip(project, prev, pos, back, dim[0], dim[1], bands);
                                        right = r.clip(project, clip, pos, back, dim[0], dim[1], bands);
                                    } else {
                                        clock = local(clip, at) + clip.optInt("timeOffset");
                                        bands = a.sound.bands(project, at);
                                        l = r.effectInput(project, clip, at, stage, dim[0], dim[1]);
                                    }
                                    Map<String, NodePreviews.Frame> results = new HashMap<>();
                                    for (GraphDocument.Node node : program.doc.nodes()) {
                                        if (version != generation || a.destroyed) return;
                                        Bitmap result =
                                                program.render(
                                                        l,
                                                        right,
                                                        phase,
                                                        clock,
                                                        project.fps,
                                                        bands,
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
