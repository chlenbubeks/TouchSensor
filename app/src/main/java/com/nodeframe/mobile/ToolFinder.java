package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.StudioIcon.Kind.*;
import static com.nodeframe.mobile.TimelineActivity.*;
import static com.nodeframe.mobile.TimelineUI.*;

import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;

import java.util.ArrayList;

/**
 * An alternate route to the actual dock buttons, including tools outside the visible scroll area.
 */
final class ToolFinder {
    private ToolFinder() {}

    static void open(TimelineActivity a, LinearLayout dock) {
        if (a.destroyed || a.isFinishing()) return;
        a.pause();
        TimelineUI.Sheet sheet = new TimelineUI.Sheet(a, tr("Tools", "Инструменты"), false);
        EditText search = new EditText(a);
        search.setTextColor(WHITE);
        search.setHintTextColor(MUTED);
        search.setHint(tr("Find a tool", "Найти инструмент"));
        search.setSingleLine();
        search.setTextSize(14);
        search.setImeOptions(
                EditorInfo.IME_ACTION_SEARCH
                        | EditorInfo.IME_FLAG_NO_EXTRACT_UI
                        | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        search.setBackground(a.rounded(BG, 10));
        search.setPadding(a.dp(10), 0, a.dp(9), 0);
        glyph(search, SEARCH, MUTED, 17);
        sheet.root.addView(search, 1, new LinearLayout.LayoutParams(-1, a.dp(40)));
        sheet.heading.setFocusableInTouchMode(true);
        sheet.heading.requestFocus();
        ArrayList<TextView> commands = new ArrayList<>();
        for (int i = 0; i < dock.getChildCount(); i++) {
            if (dock.getChildAt(i) instanceof TextView v && v.getTag() instanceof StudioIcon.Kind)
                commands.add(v);
        }
        TextView[] only = {null};
        Runnable refresh =
                () -> {
                    String[] words = StudioLayout.key(search.getText().toString()).split("\\s+");
                    sheet.list.removeAllViews();
                    only[0] = null;
                    for (int i = 0; i < commands.size() + 3; i++) {
                        TextView command = i < commands.size() ? commands.get(i) : null;
                        StudioIcon.Kind kind =
                                command != null
                                        ? (StudioIcon.Kind) command.getTag()
                                        : i == commands.size()
                                                ? SNAP
                                                : i == commands.size() + 1 ? HISTORY : SETTINGS;
                        String name =
                                command != null
                                        ? command.getText().toString()
                                        : kind == SNAP
                                                ? tr("Snapping", "Привязка")
                                                : kind == HISTORY
                                                        ? tr("History", "История")
                                                        : tr("Settings", "Настройки");
                        String terms = StudioLayout.key(name + " " + kind.name());
                        if (!StudioLayout.matches(terms, 0, 0, words)) continue;
                        TextView t =
                                TimelineUI.action(
                                        a,
                                        name,
                                        kind == SNAP && a.snap,
                                        () -> {
                                            sheet.dismiss();
                                            if (command != null) command.performClick();
                                            else if (kind == HISTORY) a.history();
                                            else if (kind == SETTINGS) a.settings();
                                            else a.snapButton.performClick();
                                        });
                        glyph(t, kind, kind == MOTION || kind == OVERLAY ? LILAC : MINT, 17);
                        sheet.add(t, -1);
                        only[0] = sheet.list.getChildCount() == 1 ? t : null;
                    }
                    if (sheet.list.getChildCount() == 0)
                        sheet.add(a.text(tr("No matches", "Ничего не найдено"), 13, MUTED), 40);
                    sheet.body.scrollTo(0, 0);
                };
        search.addTextChangedListener(
                new TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence s, int i, int count, int after) {}

                    @Override
                    public void onTextChanged(CharSequence s, int i, int before, int count) {}

                    @Override
                    public void afterTextChanged(Editable s) {
                        refresh.run();
                    }
                });
        search.setOnEditorActionListener(
                (v, action, e) -> {
                    if (action != EditorInfo.IME_ACTION_SEARCH) return false;
                    if (only[0] != null) only[0].performClick();
                    else
                        a.getSystemService(InputMethodManager.class)
                                .hideSoftInputFromWindow(v.getWindowToken(), 0);
                    return true;
                });
        refresh.run();
        sheet.show();
    }
}
