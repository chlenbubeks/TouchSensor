package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.GalleryIndex.*;
import static com.nodeframe.mobile.GalleryIndex.AUDIO;
import static com.nodeframe.mobile.StudioIcon.Kind.*;

import android.Manifest;
import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.*;
import android.widget.*;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.concurrent.*;

/** In-app, read-only media browser. The system document picker remains optional. */
public final class DeviceGallery extends Activity {
    private static final int REQUEST = 1, FILES = 2, TRIM = 3, SETTINGS_REQUEST = 4;
    private static final String MASK = "mediaMask",
            LIMIT = "maxItems",
            TITLE = "pickerTitle",
            BROWSE = "fallback";
    private int allowed, filter, limit;
    private String folder = "";
    private boolean asking, firstRequest, otherWindow;
    private int resumeIndex;
    private boolean loadedByPermission;
    private final ArrayList<Uri> selected = new ArrayList<>();
    private final ArrayList<Item> items = new ArrayList<>();
    private final ArrayList<TextView> tabs = new ArrayList<>();
    private final ExecutorService query = Executors.newSingleThreadExecutor();
    private final ThreadPoolExecutor thumbs =
            new ThreadPoolExecutor(
                    2,
                    2,
                    10,
                    TimeUnit.SECONDS,
                    new LinkedBlockingQueue<>(64),
                    new ThreadPoolExecutor.DiscardOldestPolicy());
    private CancellationSignal scan;
    private final CancellationSignal stop = new CancellationSignal();
    private final LruCache<String, Bitmap> images =
            new LruCache<>(12 * 1024 * 1024) {
                @Override
                protected int sizeOf(String key, Bitmap value) {
                    return value.getAllocationByteCount();
                }
            };
    private GridView grid;
    private Tiles adapter;
    private LinearLayout root;
    private TextView confirm, albums, message, access;
    private TouchSensorTheme.Palette colors;
    private int generation;

    static void launch(
            Activity host,
            int code,
            int mask,
            int max,
            String title,
            Intent files,
            boolean template,
            int fps,
            int frames) {
        Intent browse =
                new Intent(host, DeviceGallery.class)
                        .putExtra(MASK, mask)
                        .putExtra(LIMIT, max)
                        .putExtra(TITLE, title)
                        .putExtra(BROWSE, files)
                        .putExtra(TemplateTrim.TEMPLATE, template)
                        .putExtra(TemplateTrim.FPS, fps)
                        .putExtra(TemplateTrim.FRAMES, frames);
        if (host instanceof BenchmarkActivity) browse.putExtra("sessionOnly", true);
        host.startActivityForResult(browse, code);
    }

    static boolean storeUri(Uri uri) {
        return "content".equals(uri.getScheme()) && "media".equals(uri.getAuthority());
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private LinearLayout row(boolean horizontal) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(horizontal ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        if (horizontal) l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    private TextView text(String s, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(sp);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setIncludeFontPadding(false);
        return t;
    }

    private Drawable touch(int fill) {
        return new RippleDrawable(
                ColorStateList.valueOf(colors.ripple()),
                StudioSurfaces.plate(fill, dp(10), 0, 0),
                StudioSurfaces.plate(Color.WHITE, dp(10), 0, 0));
    }

    private TextView key(String name, StudioIcon.Kind icon, Runnable run) {
        TextView t = text(name, 13, colors.onSurface());
        t.setBackground(touch(colors.surfaceContainer()));
        t.setSingleLine();
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setPadding(dp(10), 0, dp(10), 0);
        if (icon != null) {
            t.setCompoundDrawablesRelative(
                    new StudioIcon(icon, colors.primary(), dp(18)), null, null, null);
            t.setCompoundDrawablePadding(dp(6));
        }
        t.setFocusable(true);
        t.setOnClickListener(v -> run.run());
        return t;
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Intent args = getIntent();
        allowed = args.getIntExtra(MASK, VISUAL);
        limit = args.getIntExtra(LIMIT, 1);
        filter = allowed;
        firstRequest = state == null;
        if (state != null) {
            asking = state.getBoolean("asking");
            otherWindow = state.getBoolean("other");
            filter = state.getInt("filter", allowed);
            folder = state.getString("folder", "");
            resumeIndex = state.getInt("scroll");
            ArrayList<String> stored = state.getStringArrayList("selection");
            if (stored != null) for (String path : stored) selected.add(Uri.parse(path));
        }
        colors =
                TouchSensorTheme.palette(
                        getSharedPreferences("projects", MODE_PRIVATE)
                                .getBoolean(MainActivity.LIGHT, false));
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        root = row(false);
        root.setBackgroundColor(colors.background());
        root.setPadding(dp(10), dp(5), dp(10), dp(5));
        if (Build.VERSION.SDK_INT >= 30)
            root.setOnApplyWindowInsetsListener(
                    (v, i) -> {
                        android.graphics.Insets in =
                                i.getInsets(
                                        WindowInsets.Type.systemBars()
                                                | WindowInsets.Type.displayCutout());
                        v.setPadding(
                                in.left + dp(10),
                                in.top + dp(4),
                                in.right + dp(10),
                                in.bottom + dp(4));
                        return i;
                    });
        else root.setFitsSystemWindows(true);
        LinearLayout top = row(true);
        ImageButton back = new ImageButton(this);
        back.setBackground(touch(0));
        back.setImageDrawable(new StudioIcon(BACK, colors.onSurface(), dp(21)));
        StudioSurfaces.describe(back, tr("Back", "Назад"));
        back.setOnClickListener(v -> finish());
        top.addView(back, dp(40), dp(42));
        TextView title = text(args.getStringExtra(TITLE), 16, colors.onSurface());
        title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        title.setSingleLine();
        title.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(title, new LinearLayout.LayoutParams(0, -1, 1));
        TextView files = key(tr("Files", "Файлы"), FOLDER, this::files);
        top.addView(files, -2, dp(38));
        confirm = key("", null, () -> complete(null));
        confirm.setTextColor(colors.onPrimary());
        confirm.setBackground(touch(colors.primary()));
        LinearLayout.LayoutParams c = new LinearLayout.LayoutParams(-2, dp(38));
        c.leftMargin = dp(6);
        top.addView(confirm, c);
        root.addView(top, -1, dp(46));
        HorizontalScrollView bar = new HorizontalScrollView(this);
        bar.setHorizontalScrollBarEnabled(false);
        LinearLayout tools = row(true);
        albums = key("", null, this::folders);
        albums.setCompoundDrawablesRelative(
                null, null, new StudioIcon(DOWN, colors.primary(), dp(14)), null);
        albums.setCompoundDrawablePadding(dp(5));
        albums.setMaxWidth(dp(156));
        tools.addView(albums, -2, dp(38));
        if (Integer.bitCount(allowed) > 1) {
            tab(tools, tr("All", "Все"), allowed);
            if ((allowed & PHOTO) != 0) tab(tools, tr("Photos", "Фото"), PHOTO);
            if ((allowed & VIDEO) != 0) tab(tools, tr("Video", "Видео"), VIDEO);
            if ((allowed & AUDIO) != 0) tab(tools, tr("Audio", "Аудио"), AUDIO);
        }
        access = key(tr("Access", "Доступ"), SLIDERS, this::requestAccess);
        tools.addView(access, -2, dp(38));
        bar.addView(tools, -2, dp(44));
        root.addView(bar, -1, dp(44));
        FrameLayout body = new FrameLayout(this);
        grid = new GridView(this);
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(dp(94));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setHorizontalSpacing(dp(4));
        grid.setVerticalSpacing(dp(4));
        grid.setSelector(new ColorDrawable(0));
        grid.setPadding(0, dp(4), 0, dp(4));
        grid.setClipToPadding(false);
        grid.setVerticalScrollBarEnabled(false);
        adapter = new Tiles();
        grid.setAdapter(adapter);
        grid.setOnItemClickListener(
                (parent, v, position, id) -> choose(adapter.rows.get(position)));
        body.addView(grid, -1, -1);
        message = text(tr("Loading…", "Загрузка…"), 14, colors.onSurfaceVariant());
        message.setPadding(dp(14), dp(6), dp(14), dp(6));
        message.setOnClickListener(
                v -> {
                    if (!fullAccess()) requestAccess();
                    else load();
                });
        body.addView(message, -1, -1);
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        controls();
    }

    private void tab(LinearLayout bar, String title, int type) {
        TextView t =
                key(
                        title,
                        null,
                        () -> {
                            filter = type;
                            applyFilter();
                        });
        t.setTag(type);
        tabs.add(t);
        bar.addView(t, -2, dp(38));
    }

    @Override
    protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putInt("filter", filter);
        b.putString("folder", folder);
        b.putInt("scroll", grid.getFirstVisiblePosition());
        b.putBoolean("asking", asking);
        b.putBoolean("other", otherWindow);
        ArrayList<String> saved = new ArrayList<>();
        for (Uri u : selected) saved.add(u.toString());
        b.putStringArrayList("selection", saved);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (asking || otherWindow || isFinishing()) return;
        if (loadedByPermission) {
            loadedByPermission = false;
            return;
        }
        if (firstRequest) {
            firstRequest = false;
            if (!fullAccess() && !askedBefore()) {
                requestAccess();
                return;
            }
        }
        load();
    }

    @Override
    protected void onDestroy() {
        generation++;
        if (scan != null) scan.cancel();
        stop.cancel();
        thumbs.shutdownNow();
        query.shutdownNow();
        images.evictAll();
        super.onDestroy();
    }

    private List<String> needed() {
        List<String> p = new ArrayList<>();
        if (Build.VERSION.SDK_INT < 33) p.add(Manifest.permission.READ_EXTERNAL_STORAGE);
        else {
            if ((allowed & PHOTO) != 0) p.add(Manifest.permission.READ_MEDIA_IMAGES);
            if ((allowed & VIDEO) != 0) p.add(Manifest.permission.READ_MEDIA_VIDEO);
            if ((allowed & AUDIO) != 0) p.add(Manifest.permission.READ_MEDIA_AUDIO);
        }
        return p;
    }

    private boolean fullAccess() {
        for (String p : needed())
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) return false;
        return true;
    }

    private boolean partial() {
        return Build.VERSION.SDK_INT >= 34
                && (allowed & VISUAL) != 0
                && checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                        == PackageManager.PERMISSION_GRANTED;
    }

    private boolean askedBefore() {
        for (String p : needed())
            if (!getPreferences(0).getBoolean(p, false)
                    && checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) return false;
        return true;
    }

    private void requestAccess() {
        if (asking || isFinishing()) return;
        List<String> perms = needed();
        boolean show = partial() || !askedBefore();
        for (String p : perms) show |= shouldShowRequestPermissionRationale(p);
        if (!show) {
            try {
                otherWindow = true;
                startActivityForResult(
                        new Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:" + getPackageName())),
                        SETTINGS_REQUEST);
            } catch (RuntimeException e) {
                otherWindow = false;
                load();
            }
            return;
        }
        if (Build.VERSION.SDK_INT >= 34 && (allowed & VISUAL) != 0)
            perms.add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED);
        SharedPreferences.Editor edit = getPreferences(0).edit();
        for (String p : perms) edit.putBoolean(p, true);
        edit.apply();
        asking = true;
        requestPermissions(perms.toArray(new String[0]), REQUEST);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] names, int[] grants) {
        super.onRequestPermissionsResult(code, names, grants);
        if (code == REQUEST) {
            asking = false;
            loadedByPermission = !hasWindowFocus();
            load();
        }
    }

    private void load() {
        if (isFinishing() || isDestroyed()) return;
        if (!adapter.rows.isEmpty()) resumeIndex = grid.getFirstVisiblePosition();
        if (scan != null) scan.cancel();
        CancellationSignal signal = scan = new CancellationSignal();
        int job = ++generation;
        images.evictAll();
        adapter.rows = java.util.Collections.emptyList();
        adapter.notifyDataSetChanged();
        items.clear();
        access.setVisibility(fullAccess() ? View.GONE : View.VISIBLE);
        access.setText(partial() ? tr("Select more", "Ещё файлы") : tr("Access", "Доступ"));
        message.setText(tr("Loading…", "Загрузка…"));
        message.setVisibility(View.VISIBLE);
        query.execute(
                () -> {
                    try {
                        List<Item> result = new ArrayList<>();
                        boolean readable = false;
                        for (int type : new int[] {PHOTO, VIDEO, AUDIO})
                            if ((allowed & type) != 0)
                                readable |=
                                        GallerySource.scan(
                                                getContentResolver(), type, result, signal);
                        result.sort(NEWEST);
                        signal.throwIfCanceled();
                        boolean ok = readable;
                        runOnUiThread(
                                () -> {
                                    if (job != generation || isFinishing()) return;
                                    items.addAll(result);
                                    java.util.HashSet<String> seen = new java.util.HashSet<>();
                                    boolean found = folder.isEmpty();
                                    for (Item i : items) {
                                        if (!selected.isEmpty()) seen.add(i.uri());
                                        if (folder.equals(i.folder())) found = true;
                                    }
                                    if (!found) folder = "";
                                    selected.removeIf(u -> !seen.contains(u.toString()));
                                    applyFilter();
                                    if (resumeIndex > 0 && resumeIndex < adapter.rows.size())
                                        grid.setSelection(resumeIndex);
                                    resumeIndex = 0;
                                    if (!ok)
                                        message.setText(
                                                tr(
                                                        "Cannot read the gallery. Use Access or"
                                                            + " Files.",
                                                        "Галерея недоступна. Выбери «Доступ» или"
                                                            + " «Файлы»."));
                                });
                    } catch (OperationCanceledException ignored) {
                    }
                });
    }

    private void folders() {
        TreeSet<String> all =
                new TreeSet<>(
                        String.CASE_INSENSITIVE_ORDER.thenComparing(
                                java.util.Comparator.naturalOrder()));
        for (Item i : items) if (!i.folder().isEmpty()) all.add(i.folder());
        ArrayList<String> list = new ArrayList<>(all);
        list.add(0, tr("Recent", "Недавние"));
        ListPopupWindow menu = new ListPopupWindow(this);
        menu.setModal(true);
        menu.setAnchorView(albums);
        menu.setWidth(Math.min(dp(310), Math.max(dp(160), root.getWidth() - dp(48))));
        menu.setBackgroundDrawable(
                StudioSurfaces.plate(colors.surface(), dp(12), colors.outline(), 1));
        menu.setAdapter(
                new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, list) {
                    @Override
                    public View getView(int i, View recycled, ViewGroup p) {
                        TextView v = text(list.get(i), 13, colors.onSurface());
                        v.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                        v.setPadding(dp(12), dp(9), dp(12), dp(9));
                        v.setMinHeight(dp(43));
                        v.setMaxLines(2);
                        v.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                        if (i == 0 ? folder.isEmpty() : folder.equals(list.get(i)))
                            v.setTextColor(colors.primary());
                        return v;
                    }
                });
        menu.setOnItemClickListener(
                (p, v, i, id) -> {
                    folder = i == 0 ? "" : list.get(i);
                    menu.dismiss();
                    applyFilter();
                });
        menu.show();
    }

    private void applyFilter() {
        albums.setText(folder.isEmpty() ? tr("Recent", "Недавние") : folder);
        for (TextView t : tabs) {
            boolean checked = (Integer) t.getTag() == filter;
            t.setSelected(checked);
            t.setTextColor(checked ? colors.primary() : colors.onSurfaceVariant());
            t.setBackground(touch(checked ? colors.primaryContainer() : 0));
        }
        adapter.rows = GalleryIndex.filter(items, filter, folder);
        grid.setSelection(0);
        message.setText(
                !fullAccess()
                        ? tr(
                                "Allow access to media, or choose Files.",
                                "Разреши доступ к медиа или выбери «Файлы».")
                        : tr(
                                "Nothing here. Choose a different folder or filter.",
                                "Здесь пусто. Выбери другую папку или фильтр."));
        message.setVisibility(adapter.rows.isEmpty() ? View.VISIBLE : View.GONE);
        controls();
    }

    private void controls() {
        confirm.setVisibility(limit != 1 && !selected.isEmpty() ? View.VISIBLE : View.GONE);
        confirm.setText(
                String.format(AppLanguage.locale(), tr("Add %d", "Добавить %d"), selected.size()));
        adapter.notifyDataSetChanged();
    }

    private void choose(Item item) {
        Uri u = Uri.parse(item.uri());
        if (limit == 1) {
            complete(new Intent().setData(u));
            return;
        }
        if (!selected.remove(u)) {
            if (limit > 0 && selected.size() >= limit) {
                Toast.makeText(
                                this,
                                tr("Maximum files · ", "Не больше файлов · ") + limit,
                                Toast.LENGTH_SHORT)
                        .show();
                return;
            }
            selected.add(u);
        }
        controls();
    }

    @SuppressWarnings("deprecation")
    private void files() {
        Intent i = getIntent().getParcelableExtra(BROWSE);
        if (i == null) return;
        try {
            otherWindow = true;
            startActivityForResult(i, FILES);
        } catch (ActivityNotFoundException e) {
            otherWindow = false;
            Toast.makeText(
                            this,
                            tr("File picker unavailable", "Выбор файлов недоступен"),
                            Toast.LENGTH_SHORT)
                    .show();
        }
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        otherWindow = false;
        if (result != RESULT_OK || data == null) return;
        if (code == FILES) {
            Intent picked = new Intent();
            picked.setData(data.getData());
            picked.setClipData(data.getClipData());
            complete(picked);
        }
        if (code == TRIM) deliver(data);
    }

    private void complete(Intent result) {
        if (result == null) {
            if (selected.isEmpty()) return;
            result = new Intent().setData(selected.get(0));
            if (selected.size() > 1) {
                ClipData list = ClipData.newRawUri("TouchSensor", selected.get(0));
                for (int j = 1; j < selected.size(); j++)
                    list.addItem(new ClipData.Item(selected.get(j)));
                result.setClipData(list);
            }
        }
        Uri uri = result.getData();
        if (uri == null && result.getClipData() != null && result.getClipData().getItemCount() > 0)
            uri = result.getClipData().getItemAt(0).getUri();
        if (limit == 1) {
            if (uri == null || !"content".equals(uri.getScheme())) {
                Toast.makeText(
                                this,
                                tr("Cannot read this file", "Не удаётся открыть файл"),
                                Toast.LENGTH_SHORT)
                        .show();
                return;
            }
            result = new Intent().setData(uri);
        }
        if (limit == 1
                && getIntent().getBooleanExtra(TemplateTrim.TEMPLATE, false)
                && uri != null) {
            String mime = null;
            try {
                mime = getContentResolver().getType(uri);
            } catch (RuntimeException ignored) {
            }
            if (allowed != PHOTO && !(mime != null && mime.startsWith("image/"))) {
                Intent preview =
                        new Intent(this, TemplateTrim.class)
                                .setData(uri)
                                .putExtra(TemplateTrim.AUDIO_ONLY, allowed == SOUND)
                                .putExtra(
                                        TemplateTrim.FPS,
                                        getIntent().getIntExtra(TemplateTrim.FPS, 30))
                                .putExtra(
                                        TemplateTrim.FRAMES,
                                        getIntent().getIntExtra(TemplateTrim.FRAMES, 0))
                                .putExtra(TITLE, getIntent().getStringExtra(TITLE));
                otherWindow = true;
                startActivityForResult(preview, TRIM);
                return;
            }
            result = new Intent().setData(uri);
        }
        result.putExtra(
                TemplateTrim.TEMPLATE, getIntent().getBooleanExtra(TemplateTrim.TEMPLATE, false));
        deliver(result);
    }

    private void deliver(Intent result) {
        if (getIntent().getBooleanExtra("sessionOnly", false)) {
            result.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            setResult(RESULT_OK, result);
            finish();
            return;
        }
        // ACTION_OPEN_DOCUMENT grants initially belong to this activity. Keep accepted
        // documents before it closes. Never request a document grant for a gallery row.
        ClipData clips = result.getClipData();
        if (clips == null) persist(result.getData());
        else for (int i = 0; i < clips.getItemCount(); i++) persist(clips.getItemAt(i).getUri());
        setResult(RESULT_OK, result);
        finish();
    }

    private void persist(Uri uri) {
        if (uri == null || storeUri(uri) || !"content".equals(uri.getScheme())) return;
        try {
            getContentResolver()
                    .takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException ignored) {
            /* The parent reports temporary access. */
        }
    }

    private final class Tiles extends BaseAdapter {
        List<Item> rows = java.util.Collections.emptyList();

        @Override
        public int getCount() {
            return rows.size();
        }

        @Override
        public Item getItem(int i) {
            return rows.get(i);
        }

        @Override
        public long getItemId(int i) {
            return i;
        }

        @Override
        public View getView(int pos, View recycled, ViewGroup parent) {
            Cell tile = recycled instanceof Cell cell ? cell : new Cell();
            tile.bind(rows.get(pos));
            return tile;
        }
    }

    private final class Cell extends FrameLayout {
        final ImageView picture;
        final TextView label, badge;
        Item bound;
        Future<?> pending;

        Cell() {
            super(DeviceGallery.this);
            picture = new ImageView(getContext());
            picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
            addView(picture, -1, -1);
            label = text("", 11, Color.WHITE);
            label.setPadding(dp(5), dp(8), dp(5), dp(5));
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setGravity(Gravity.BOTTOM | Gravity.START);
            label.setBackground(
                    new GradientDrawable(
                            GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0, 0xd9000000}));
            addView(label, new LayoutParams(-1, -2, Gravity.BOTTOM));
            badge = text("", 12, colors.onPrimary());
            LayoutParams bp = new LayoutParams(dp(24), dp(24), Gravity.END | Gravity.TOP);
            bp.setMargins(0, dp(5), dp(5), 0);
            addView(badge, bp);
            setClipToOutline(true);
        }

        @Override
        protected void onMeasure(int ws, int hs) {
            super.onMeasure(ws, ws);
        }

        void bind(Item item) {
            if (pending != null) pending.cancel(false);
            bound = item;
            int order = selected.indexOf(Uri.parse(item.uri()));
            boolean marked = order >= 0;
            setBackground(StudioSurfaces.plate(colors.surfaceContainer(), dp(9), 0, 0));
            setForeground(
                    marked
                            ? StudioSurfaces.plate(0x19000000, dp(9), colors.primary(), dp(2))
                            : null);
            badge.setVisibility(marked ? VISIBLE : GONE);
            badge.setText(String.valueOf(order + 1));
            badge.setBackground(StudioSurfaces.plate(colors.primary(), dp(14), 0, 0));
            label.setMaxLines(item.kind() == AUDIO ? 3 : 1);
            label.setText(
                    item.kind() == AUDIO
                            ? item.name() + "\n" + GalleryIndex.duration(item.duration())
                            : item.kind() == VIDEO
                                    ? "▶  " + GalleryIndex.duration(item.duration())
                                    : "");
            label.setVisibility(item.kind() == PHOTO ? GONE : VISIBLE);
            setContentDescription(item.name() + (marked ? " · " + (order + 1) : ""));
            Bitmap cached = images.get(item.uri());
            if (cached != null) {
                picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
                picture.setImageBitmap(cached);
                return;
            }
            picture.setScaleType(ImageView.ScaleType.CENTER);
            picture.setImageDrawable(
                    new StudioIcon(
                            item.kind() == AUDIO ? MUSIC : item.kind() == VIDEO ? CLIP : PREVIEW,
                            colors.primary(),
                            dp(26)));
            if (item.kind() == AUDIO) return;
            int job = generation;
            int edge = Math.max(112, Math.min(384, grid.getColumnWidth()));
            pending =
                    thumbs.submit(
                            () -> {
                                try {
                                    Bitmap b =
                                            GallerySource.thumbnail(
                                                    getContentResolver(), item, edge, stop);
                                    if (b == null || stop.isCanceled()) return;
                                    images.put(item.uri(), b);
                                    runOnUiThread(
                                            () -> {
                                                if (job != generation
                                                        || bound != item
                                                        || stop.isCanceled()) return;
                                                picture.setScaleType(
                                                        ImageView.ScaleType.CENTER_CROP);
                                                picture.setImageBitmap(b);
                                            });
                                } catch (Exception | OutOfMemoryError ignored) {
                                }
                            });
        }
    }
}
