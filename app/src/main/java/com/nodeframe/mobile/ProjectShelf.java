package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.StudioIcon.Kind.*;

import android.content.Context;
import android.graphics.Color;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;

import java.util.ArrayList;

/** Keeps existing project actions alive while filters change. No project I/O on a keystroke. */
@android.annotation.SuppressLint(
        "ViewConstructor") // Created only with an activity and a library mode.
final class ProjectShelf extends LinearLayout {
    static final int ALL = 0, NODE = 1, FILM = 2;
    private final MainActivity ui;
    private final Grid grid;
    private final TextView empty;
    private final ImageButton clear;
    private final EditText search;
    private final ArrayList<Entry> entries = new ArrayList<>();
    private final TextView[] types;
    private int selected;

    private record Entry(View item, int type, String words, Runnable open) {}

    ProjectShelf(MainActivity ui, boolean projects, boolean searchable) {
        super(ui);
        this.ui = ui;
        setOrientation(VERTICAL);
        LinearLayout filters = ui.row();
        filters.setGravity(Gravity.CENTER_VERTICAL);
        types = new TextView[projects ? 3 : 0];
        String[] labels = {tr("All", "Все"), "Nodes", "Timeline"};
        for (int i = 0; i < types.length; i++) {
            int type = i;
            TextView t =
                    ui.button(
                            labels[i],
                            false,
                            false,
                            () -> {
                                selected = type;
                                refresh();
                            });
            types[i] = t;
            t.setTextSize(12 * scale());
            t.setSingleLine();
            t.setPadding(ui.dp(8), 0, ui.dp(8), 0);
            t.setMinWidth(ui.dp(41));
            filters.addView(t, -2, ui.dp(38));
        }
        String placeholder =
                projects
                        ? tr("Search projects", "Поиск проектов")
                        : tr("Search examples", "Поиск примеров");
        search = ui.input(placeholder, "", false);
        search.setHint(placeholder);
        search.setSingleLine();
        search.setTextSize(13 * scale());
        search.setCompoundDrawablePadding(ui.dp(6));
        search.setCompoundDrawablesRelative(
                new StudioIcon(SEARCH, ui.palette().onSurfaceVariant(), ui.dp(16)),
                null,
                null,
                null);
        search.setImeOptions(
                EditorInfo.IME_ACTION_SEARCH
                        | EditorInfo.IME_FLAG_NO_EXTRACT_UI
                        | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        clear =
                ui.iconButton(
                        CLOSE, tr("Clear search", "Очистить поиск"), () -> search.setText(""));
        clear.setVisibility(GONE);
        clear.setBackground(ui.ripple(0, 0, 10));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, ui.dp(38), 1);
        sp.leftMargin = projects ? ui.dp(8) : 0;
        filters.addView(search, sp);
        filters.addView(clear, ui.dp(36), ui.dp(38));
        if (searchable) {
            if (projects && ui.getResources().getConfiguration().screenWidthDp < 360 * scale()) {
                filters.removeView(search);
                filters.removeView(clear);
                addView(filters, -1, -2);
                filters = ui.row();
                sp.leftMargin = 0;
                filters.addView(search, sp);
                filters.addView(clear, ui.dp(36), ui.dp(38));
            }
            ui.addRow(this, filters, projects ? 4 : 0, -2);
        }
        grid = new Grid(ui, ui.dp(projects ? 254 : 292), ui.dp(6));
        ui.addRow(this, grid, searchable ? 6 : 0, -2);
        empty = ui.label("", 13, false);
        empty.setTextColor(ui.palette().onSurfaceVariant());
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(0, ui.dp(17), 0, ui.dp(17));
        if (searchable) addView(empty, -1, -2);
        setFocusableInTouchMode(true);
        requestFocus();
        search.addTextChangedListener(
                new TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence s, int i, int count, int after) {}

                    @Override
                    public void onTextChanged(CharSequence s, int i, int before, int count) {}

                    @Override
                    public void afterTextChanged(Editable s) {
                        refresh();
                    }
                });
        search.setOnEditorActionListener(
                (v, action, e) -> {
                    if (action != EditorInfo.IME_ACTION_SEARCH) return false;
                    ((InputMethodManager) ui.getSystemService(Context.INPUT_METHOD_SERVICE))
                            .hideSoftInputFromWindow(v.getWindowToken(), 0);
                    Entry match = null;
                    for (Entry entry : entries)
                        if (entry.item.getVisibility() == VISIBLE) {
                            if (match != null) return true;
                            match = entry;
                        }
                    if (match != null) match.open.run();
                    return true;
                });
        refresh();
    }

    private float scale() {
        return ui.dp(100) / (100 * getResources().getDisplayMetrics().density);
    }

    void addItem(View item, int type, String words, Runnable open) {
        grid.addView(item);
        entries.add(new Entry(item, type, StudioLayout.key(words), open));
        empty.setVisibility(GONE);
    }

    private void refresh() {
        var palette = ui.palette();
        for (int i = 0; i < types.length; i++) {
            boolean active = i == selected;
            TextView t = types[i];
            t.setBackground(
                    ui.ripple(active ? palette.surfaceContainer() : Color.TRANSPARENT, 0, 9));
            t.setTextColor(active ? palette.primary() : palette.onSurfaceVariant());
            t.setSelected(active);
        }
        clear.setVisibility(search.length() == 0 ? GONE : VISIBLE);
        int n = 0;
        String[] words = StudioLayout.key(search.getText().toString()).split("\\s+");
        for (Entry row : entries) {
            boolean show = StudioLayout.matches(row.words, row.type, selected, words);
            row.item.setVisibility(show ? VISIBLE : GONE);
            if (show) n++;
        }
        empty.setText(
                search.length() == 0
                        ? tr("No projects in this section", "В этом разделе пока нет проектов")
                        : tr("No matches", "Ничего не найдено"));
        empty.setVisibility(n == 0 ? VISIBLE : GONE);
    }

    /** Adapt to measured safe width, including split windows and camera cutouts. */
    private static final class Grid extends ViewGroup {
        private final int minimum, gap;
        private int columns, cell;

        Grid(Context c, int min, int gap) {
            super(c);
            minimum = min;
            this.gap = gap;
        }

        @Override
        protected void onMeasure(int ws, int hs) {
            int width = MeasureSpec.getSize(ws);
            columns = StudioLayout.columns(width, gap, minimum);
            cell = Math.max(0, (width - (columns - 1) * gap) / columns);
            int i = 0, top = 0, tall = 0;
            for (int j = 0; j < getChildCount(); j++) {
                View v = getChildAt(j);
                if (v.getVisibility() == GONE) continue;
                if (i > 0 && i % columns == 0) {
                    top += tall + gap;
                    tall = 0;
                }
                v.measure(
                        MeasureSpec.makeMeasureSpec(cell, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                tall = Math.max(tall, v.getMeasuredHeight());
                i++;
            }
            setMeasuredDimension(width, resolveSize(top + tall, hs));
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int i = 0, top = 0, tall = 0;
            for (int j = 0; j < getChildCount(); j++) {
                View v = getChildAt(j);
                if (v.getVisibility() == GONE) continue;
                if (i > 0 && i % columns == 0) {
                    top += tall + gap;
                    tall = 0;
                }
                int x = (i % columns) * (cell + gap);
                v.layout(x, top, x + cell, top + v.getMeasuredHeight());
                tall = Math.max(tall, v.getMeasuredHeight());
                i++;
            }
        }
    }
}
