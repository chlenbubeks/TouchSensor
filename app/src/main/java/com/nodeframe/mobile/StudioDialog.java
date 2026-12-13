package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import android.app.Dialog;
import android.content.DialogInterface;
import android.graphics.Color;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ListAdapter;
import android.widget.ListView;
import android.widget.TextView;

/** TouchSensor's own picker, confirmation and detail surfaces. */
final class StudioDialog extends Dialog {
    private final TextView[] actions = new TextView[3];

    private StudioDialog(MainActivity host) {
        super(host, host.dialogTheme());
        requestWindowFeature(Window.FEATURE_NO_TITLE);
    }

    TextView getButton(int which) { return actions[-which - 1]; }

    static final class Builder {
        private final MainActivity ui;
        private final String[] captions = new String[3];
        private final DialogInterface.OnClickListener[] handlers = new DialogInterface.OnClickListener[3];
        private String title, message;
        private String[] options;
        private ListAdapter adapter;
        private View custom;
        private int selected = -1;
        private DialogInterface.OnCancelListener cancel;
        private DialogInterface.OnClickListener choose;
        private StudioIcon.Kind icon = StudioIcon.Kind.INFO;
        private boolean destructive;

        Builder(MainActivity activity) { ui = activity; }
        MainActivity getContext() { return ui; }
        Builder setTitle(String value) { title = value; return this; }
        Builder setMessage(String value) { message = value; return this; }
        Builder setView(View value) { custom = value; return this; }
        Builder icon(StudioIcon.Kind value) { icon = value; return this; }
        Builder destructive() { destructive = true; return icon(StudioIcon.Kind.TRASH); }
        Builder setOnCancelListener(DialogInterface.OnCancelListener listener) { cancel = listener; return this; }
        Builder setItems(String[] values, DialogInterface.OnClickListener listener) {
            options = values;
            choose = listener;
            return icon(StudioIcon.Kind.GRID);
        }
        Builder setSingleChoiceItems(String[] values, int current, DialogInterface.OnClickListener listener) {
            selected = current;
            return setItems(values, listener).icon(StudioIcon.Kind.SLIDERS);
        }
        Builder setAdapter(ListAdapter values, DialogInterface.OnClickListener listener) {
            adapter = values;
            choose = listener;
            return icon(StudioIcon.Kind.MATH);
        }
        Builder setPositiveButton(String text, DialogInterface.OnClickListener listener) {
            captions[0] = text; handlers[0] = listener; return this;
        }
        Builder setNegativeButton(String text, DialogInterface.OnClickListener listener) {
            captions[1] = text; handlers[1] = listener; return this;
        }
        Builder setNeutralButton(String text, DialogInterface.OnClickListener listener) {
            captions[2] = text; handlers[2] = listener; return this;
        }

        private void pick(StudioDialog dialog, int index) {
            dialog.dismiss();
            if (choose != null) choose.onClick(dialog, index);
        }

        private View content(StudioDialog dialog) {
            if (adapter != null) {
                ListView list = new ListView(ui);
                list.setDivider(null);
                list.setSelector(ui.ripple(Color.TRANSPARENT, 0, 12));
                list.setAdapter(adapter);
                list.setOnItemClickListener((parent, view, position, id) -> pick(dialog, position));
                return list;
            }
            LinearLayout items = ui.column();
            int pad = ui.dp(3);
            items.setPadding(pad, pad, pad, pad);
            if (custom != null) items.addView(custom, new LinearLayout.LayoutParams(-1, -2));
            if (message != null) {
                TextView body = ui.label(message, 14, false);
                body.setTextColor(ui.palette().onSurfaceVariant());
                body.setLineSpacing(ui.dp(3), 1);
                body.setPadding(ui.dp(3), pad, ui.dp(3), ui.dp(5));
                ui.addRow(items, body, 0, -2);
            }
            if (options != null) {
                for (int i = 0; i < options.length; i++) {
                    int index = i;
                    boolean checked = i == selected;
                    TextView option = ui.button(options[i], false, false, () -> pick(dialog, index));
                    option.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
                    option.setPadding(ui.dp(14), ui.dp(9), ui.dp(12), ui.dp(9));
                    option.setMinHeight(ui.dp(45));
                    option.setSelected(checked);
                    if (checked) {
                        option.setTextColor(ui.palette().onPrimaryContainer());
                        option.setBackground(ui.ripple(ui.palette().primaryContainer(), 0, 13));
                        option.setCompoundDrawablesRelative(null, null, new StudioIcon(StudioIcon.Kind.CHECK,
                                ui.palette().onPrimaryContainer(), ui.dp(19)), null);
                    }
                    ui.addRow(items, option, i == 0 ? 0 : 4, -2);
                }
            }
            var scroll = ui.dialogScroll(items);
            if (selected > 0) scroll.post(() -> {
                View active = items.getChildAt(selected);
                if (active != null) scroll.scrollTo(0, Math.max(0, active.getTop() - scroll.getHeight() / 3));
            });
            return scroll;
        }

        StudioDialog create() {
            StudioDialog dialog = new StudioDialog(ui);
            if (cancel != null) dialog.setOnCancelListener(cancel);
            LinearLayout sheet = ui.column();
            int pad = ui.dp(15);
            sheet.setPadding(pad, ui.dp(12), pad, pad);
            LinearLayout top = ui.row();
            top.setGravity(Gravity.CENTER_VERTICAL);
            TextView heading = ui.label(title, 18, true);
            heading.setMaxLines(2);
            heading.setEllipsize(TextUtils.TruncateAt.END);
            heading.setCompoundDrawablePadding(ui.dp(10));
            heading.setCompoundDrawablesRelative(new StudioIcon(icon, destructive ?
                    ui.palette().onErrorContainer() : ui.palette().primary(), ui.dp(23)), null, null, null);
            if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
            top.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
            top.addView(ui.iconButton(StudioIcon.Kind.CLOSE, tr("Close", "Закрыть"), dialog::cancel),
                    new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)));
            ui.addRow(sheet, top, 0, -2);
            LinearLayout.LayoutParams body = new LinearLayout.LayoutParams(-1, -2, 1);
            body.topMargin = ui.dp(7);
            sheet.addView(content(dialog), body);
            LinearLayout footer = ui.row();
            footer.setGravity(Gravity.CENTER_VERTICAL);
            for (int slot : new int[]{1, 2, 0}) {
                if (captions[slot] == null) continue;
                TextView action = ui.button(captions[slot], slot == 0 && !destructive, slot == 0 && destructive, () -> {
                    dialog.dismiss();
                    if (handlers[slot] != null) handlers[slot].onClick(dialog, -slot - 1);
                });
                action.setPadding(ui.dp(6), ui.dp(8), ui.dp(6), ui.dp(8));
                action.setMinHeight(ui.dp(43));
                dialog.actions[slot] = action;
                ui.addWeighted(footer, action, -2, footer.getChildCount() == 0 ? 0 : 7);
            }
            if (footer.getChildCount() > 0) ui.addRow(sheet, footer, 9, -2);
            ui.arrangeDialog(dialog, sheet, false, false, true);
            return dialog;
        }
    }
}
