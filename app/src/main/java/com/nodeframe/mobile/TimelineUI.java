package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.StudioIcon.Kind.*;
import static com.nodeframe.mobile.TimelineActivity.*;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;

import java.util.*;
import java.util.function.*;

final class TimelineUI {
    private TimelineUI() {}

    static final int LINE = 0xff303948,
            SURFACE = 0xff1d2330,
            TINT = 0xff143b35,
            LILAC = 0xffcdb3ff,
            TEAL = 0xff7ceac5,
            ORANGE = 0xffffb681;
    static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    static boolean motion(Context c) {
        return c.getSharedPreferences("projects", 0).getBoolean("motion", true)
                && (Build.VERSION.SDK_INT < 26
                        || android.animation.ValueAnimator.areAnimatorsEnabled());
    }

    static void arrive(View v, float dx, float dy) {
        if (!motion(v.getContext())) return;
        v.animate().cancel();
        v.setAlpha(.15f);
        v.setTranslationX(dx);
        v.setTranslationY(dy);
        v.animate()
                .alpha(1)
                .translationX(0)
                .translationY(0)
                .setDuration(155)
                .setInterpolator(new android.view.animation.PathInterpolator(.22f, .82f, .2f, 1))
                .start();
    }

    static Drawable ripple(TimelineActivity a, int base, int radius) {
        return new RippleDrawable(
                ColorStateList.valueOf(0x2d98e5d7),
                a.rounded(base, radius),
                a.rounded(Color.WHITE, radius));
    }

    static void glyph(TextView v, StudioIcon.Kind k, int color, int dp) {
        TimelineActivity a = (TimelineActivity) v.getContext();
        v.setCompoundDrawables(new StudioIcon(k, color, a.dp(dp)), null, null, null);
        v.setCompoundDrawablePadding(a.dp(8));
    }

    static TextView icon(
            TimelineActivity a,
            StudioIcon.Kind k,
            String name,
            int color,
            int bg,
            int size,
            Runnable run) {
        TextView v = a.text("", 12, color);
        v.setGravity(Gravity.CENTER);
        v.setContentDescription(name);
        if (Build.VERSION.SDK_INT >= 26) v.setTooltipText(name);
        drawIcon(a, v, k, color, bg, size);
        v.setOnClickListener(q -> { if(RenderTrace.recording())RenderTrace.event("timeline.icon "+k.name()); run.run(); });
        return v;
    }

    static void drawIcon(
            TimelineActivity a, TextView widget, StudioIcon.Kind k, int color, int base, int size) {
        LayerDrawable d =
                new LayerDrawable(
                        new Drawable[] {ripple(a, base, 11), new StudioIcon(k, color, a.dp(size))});
        d.setLayerSize(1, a.dp(size), a.dp(size));
        d.setLayerGravity(1, Gravity.CENTER);
        widget.setBackground(d);
    }

    static TextView tool(
            TimelineActivity a,
            LinearLayout line,
            StudioIcon.Kind icon,
            String name,
            int color,
            Runnable r) {
        TextView t = a.text(name, 10, color);
        t.setSingleLine(true);
        t.setIncludeFontPadding(false);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(MEDIUM);
        t.setPadding(a.dp(6), 0, a.dp(6), 0);
        t.setCompoundDrawables(null, new StudioIcon(icon, color, a.dp(18)), null, null);
        t.setCompoundDrawablePadding(a.dp(2));
        t.setMinWidth(a.dp(47));
        t.setTag(icon);
        StudioSurfaces.describe(t,name);
        t.setBackground(ripple(a, 0, 10));
        t.setOnClickListener(v -> { if(RenderTrace.recording())RenderTrace.event("timeline.tool "+icon.name()); r.run(); });
        line.addView(t, -2, a.dp(41));
        return t;
    }

    static LinearLayout tile(
            TimelineActivity a, StudioIcon.Kind icon, String name, int color, Runnable r) {
        LinearLayout l = a.layout(false);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setBackground(ripple(a, SURFACE, 11));
        l.setPadding(a.dp(11), a.dp(6), a.dp(8), a.dp(5));
        TextView pic = a.text("", 12, color);
        glyph(pic, icon, color, 21);
        l.addView(pic, -1, a.dp(24));
        TextView label = a.text(name, 12, WHITE);
        label.setTypeface(MEDIUM);
        label.setMaxLines(2);
        label.setEllipsize(TextUtils.TruncateAt.END);
        l.addView(label, new LinearLayout.LayoutParams(-1, 0, 1));
        l.setContentDescription(name);
        l.setOnClickListener(v -> r.run());
        l.setFocusable(true);
        return l;
    }

    static void cell(TimelineActivity a, LinearLayout row, View v, int height, int gap) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, a.dp(height), 1);
        if (row.getChildCount() > 0) p.leftMargin = a.dp(gap);
        row.addView(v, p);
    }

    static void rule(TimelineActivity a, LinearLayout row) {
        View v = new View(a);
        v.setBackgroundColor(LINE);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(a.dp(1), a.dp(22));
        p.setMargins(a.dp(5), 0, a.dp(5), 0);
        row.addView(v, p);
    }

    static TextView action(TimelineActivity a, String s, boolean selected, Runnable r) {
        TextView v = a.text(s, 13, selected ? MINT : WHITE);
        v.setTypeface(MEDIUM);
        v.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        v.setPadding(a.dp(10), a.dp(6), a.dp(8), a.dp(6));
        v.setMinHeight(a.dp(40));
        v.setMaxLines(2);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setBackground(ripple(a, selected ? TINT : SURFACE, 11));
        v.setCompoundDrawablePadding(a.dp(5));
        boolean back = s.startsWith("‹ ");
        boolean remove =
                s.equals(tr("Remove", "Удалить"))
                        || s.equals(tr("Delete", "Удалить"))
                        || s.equals(tr("Cancel export", "Отменить экспорт"));
        v.setCompoundDrawables(
                remove || back
                        ? new StudioIcon(back ? BACK : TRASH, remove ? RED : MINT, a.dp(17))
                        : null,
                null,
                remove || back
                        ? null
                        : new StudioIcon(NEXT, selected ? MINT : 0xff8991a3, a.dp(15)),
                null);
        if (remove) v.setTextColor(RED);
        if (back) {
            v.setText(s.substring(2));
            v.setTextColor(MINT);
            v.setBackground(ripple(a, 0, 10));
        }
        v.setOnClickListener(q -> r.run());
        return v;
    }

    static class Sheet extends Dialog {
        final TimelineActivity a;
        final LinearLayout root, list, heading;
        final ScrollView body;
        final TextView caption;
        final boolean center, bottom;

        Sheet(TimelineActivity a, String title, boolean compact) {
            super(a, android.R.style.Theme_Material_Dialog_NoActionBar);
            this.a = a;
            center = compact;
            bottom = a.cut.active && a.column.getWidth() < a.column.getHeight();
            root = a.layout(false);
            root.setPadding(a.dp(10), a.dp(4), a.dp(10), a.dp(10));
            GradientDrawable d = a.rounded(PANEL, 17);
            d.setStroke(Math.max(1, a.dp(.8f)), LINE);
            root.setBackground(d);
            root.setClipToOutline(true);
            heading = a.layout(true);
            heading.setPadding(a.dp(6), 0, 0, 0);
            caption = a.text(title, 16, WHITE);
            caption.setTypeface(MEDIUM);
            caption.setMaxLines(2);
            caption.setEllipsize(TextUtils.TruncateAt.END);
            a.weight(heading, caption);
            heading.addView(
                    icon(a, CLOSE, tr("Close", "Закрыть"), MUTED, SOFT, 17, this::dismiss),
                    a.dp(36),
                    a.dp(36));
            root.addView(heading, -1, a.dp(44));
            list = a.layout(false);
            body = new ScrollView(a);
            body.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
            body.setVerticalScrollBarEnabled(false);
            body.addView(list);
            root.addView(body, new LinearLayout.LayoutParams(-1, compact ? -2 : 0, 1));
            setContentView(root);
            setCanceledOnTouchOutside(true);
            Window w = getWindow();
            w.setBackgroundDrawable(new ColorDrawable(0));
            w.setDimAmount(compact ? .36f : .21f);
            w.setGravity(
                    compact
                            ? Gravity.CENTER
                            : bottom
                                    ? Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL
                                    : Gravity.END | Gravity.CENTER_VERTICAL);
            w.setWindowAnimations(
                    motion(a)
                            ? (compact
                                    ? R.style.PromptMotion
                                    : bottom ? R.style.CutMotion : R.style.PanelMotion)
                            : 0);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            w.getDecorView()
                    .setSystemUiVisibility(a.getWindow().getDecorView().getSystemUiVisibility());
        }

        @Override
        public void show() {
            if (a.destroyed || a.isFinishing()) return;
            super.show();
            Window w = getWindow();
            int usable =
                    a.column.getWidth() - a.column.getPaddingLeft() - a.column.getPaddingRight();
            if (bottom) {
                int width =
                        Math.min(a.dp(center ? 418 : 518), Math.max(a.dp(160), usable - a.dp(16)));
                int height =
                        a.column.getHeight()
                                - a.column.getPaddingTop()
                                - a.column.getPaddingBottom();
                if (center) w.setLayout(width, -2);
                else {
                    int wanted = 0;
                    for (int i = 0; i < root.getChildCount(); i++) {
                        View child = root.getChildAt(i);
                        if (child == body || child.getVisibility() == View.GONE) continue;
                        wanted += Math.max(0, child.getLayoutParams().height);
                    }
                    list.measure(
                            View.MeasureSpec.makeMeasureSpec(
                                    Math.max(1, width - a.dp(20)), View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                    int cap = Math.max(a.dp(162), Math.round(height * .81f));
                    wanted +=
                            list.getMeasuredHeight()
                                    + root.getPaddingTop()
                                    + root.getPaddingBottom()
                                    + a.dp(3);
                    w.setLayout(width, Math.min(cap, Math.max(a.dp(150), wanted)));
                    WindowManager.LayoutParams p = w.getAttributes();
                    p.y = a.dp(8) + a.column.getPaddingBottom();
                    w.setAttributes(p);
                }
                return;
            }
            int width =
                    Math.min(
                            a.dp(center ? 384 : 352),
                            Math.max(a.dp(272), Math.round(usable * (center ? .72f : .46f))));
            w.setLayout(
                    Math.min(width, Math.max(a.dp(180), usable - a.dp(18))),
                    center ? -2 : Math.max(a.dp(145), a.column.getHeight() - a.dp(16)));
            if (!center) {
                WindowManager.LayoutParams p = w.getAttributes();
                p.x = a.dp(9);
                w.setAttributes(p);
            }
        }

        void add(View child, int height) {
            LinearLayout.LayoutParams p =
                    new LinearLayout.LayoutParams(-1, height < 0 ? -2 : a.dp(height));
            p.topMargin = a.dp(4);
            list.addView(child, p);
        }

        void setMessage(String msg) {
            caption.setText(msg);
        }

        void choose(IntConsumer select, int i) {
            dismiss();
            try {
                if(RenderTrace.recording())RenderTrace.event("timeline.option "+i);
                select.accept(i);
            } catch (RuntimeException e) {
                a.fail(e);
            }
        }

        void choices(String[] items, IntConsumer select, StudioIcon.Kind[] icons) {
            LinearLayout row = null;
            for (int i = 0; i < items.length; i++) {
                int j = i;
                String name = items[i];
                Runnable click = () -> choose(select, j);
                if (icons != null) {
                    if (i % 2 == 0) {
                        row = a.layout(true);
                        add(row, 68);
                    }
                    int shade =
                            switch (i) {
                                case 1, 5 -> TEAL;
                                case 2 -> LILAC;
                                case 3 -> ORANGE;
                                default -> MINT;
                            };
                    cell(a, row, tile(a, icons[i], name, shade, click), 68, 5);
                } else {
                    boolean active = name.endsWith("✓");
                    TextView v = action(a, name, active, click);
                    if (active)
                        v.setCompoundDrawables(
                                null, null, new StudioIcon(CHECK, MINT, a.dp(17)), null);
                    add(v, -1);
                }
            }
            if (icons != null && items.length % 2 != 0) cell(a, row, new Space(a), 68, 5);
            if (items.length == 0) add(a.text(tr("Nothing here yet", "Пока пусто"), 13, MUTED), 42);
            if (icons == null && items.length >= 10) {
                EditText query = new EditText(a);
                query.setHint(tr("Search", "Поиск"));
                query.setTextSize(13);
                query.setSingleLine(true);
                query.setTextColor(WHITE);
                query.setHintTextColor(MUTED);
                query.setPadding(a.dp(12), 0, a.dp(10), 0);
                query.setBackground(a.rounded(SOFT, 11));
                query.setImeOptions(
                        EditorInfo.IME_ACTION_SEARCH
                                | EditorInfo.IME_FLAG_NO_EXTRACT_UI
                                | EditorInfo.IME_FLAG_NO_FULLSCREEN);
                root.addView(query, 1, new LinearLayout.LayoutParams(-1, a.dp(39)));
                TextView empty = a.text(tr("No matches", "Совпадений нет"), 13, MUTED);
                add(empty, 44);
                empty.setVisibility(View.GONE);
                query.addTextChangedListener(
                        new TextWatcher() {
                            public void beforeTextChanged(
                                    CharSequence s, int start, int len, int after) {}

                            public void onTextChanged(
                                    CharSequence text, int start, int before, int count) {}

                            public void afterTextChanged(Editable e) {
                                String key = e.toString().toLowerCase(Locale.ROOT).trim();
                                int n = 0;
                                for (int i = 0; i < items.length; i++) {
                                    boolean visible =
                                            items[i].toLowerCase(Locale.ROOT).contains(key);
                                    list.getChildAt(i)
                                            .setVisibility(visible ? View.VISIBLE : View.GONE);
                                    if (visible) n++;
                                }
                                empty.setVisibility(n == 0 ? View.VISIBLE : View.GONE);
                                body.scrollTo(0, 0);
                            }
                        });
            }
            show();
        }
    }

    static void input(
            TimelineActivity a,
            String label,
            String initial,
            boolean numeric,
            Consumer<String> apply) {
        input(a, label, initial, numeric, apply, false);
    }

    static void input(
            TimelineActivity a,
            String label,
            String initial,
            boolean numeric,
            Consumer<String> apply,
            boolean rate) {
        if (a.destroyed || a.isFinishing()) return;
        Sheet d = new Sheet(a, label, true);
        EditText field = new EditText(a);
        field.setTextColor(WHITE);
        field.setSingleLine(true);
        field.setContentDescription(label);
        if (numeric)
            field.setInputType(
                    InputType.TYPE_CLASS_NUMBER
                            | InputType.TYPE_NUMBER_FLAG_DECIMAL
                            | InputType.TYPE_NUMBER_FLAG_SIGNED);
        if (rate) {
            // Android's localized numeric default can strip a pasted comma or decimal point.
            field.setKeyListener(
                    android.text.method.DigitsKeyListener.getInstance("0123456789.,-+xXхХ×"));
            field.setRawInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        }
        field.setImeOptions(
                EditorInfo.IME_ACTION_DONE
                        | EditorInfo.IME_FLAG_NO_EXTRACT_UI
                        | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        field.setTextSize(16);
        field.setTypeface(numeric ? Typeface.MONOSPACE : MEDIUM);
        field.setPadding(a.dp(14), 0, a.dp(14), 0);
        GradientDrawable bg = a.rounded(0xff10131b, 12);
        bg.setStroke(a.dp(1), MINT);
        field.setBackground(bg);
        field.setText(initial);
        field.setSelectAllOnFocus(true);
        LinearLayout line = a.layout(true);
        a.weight(line, field);
        Runnable commit =
                () -> {
                    try {
                        apply.accept(field.getText().toString().trim());
                        d.dismiss();
                    } catch (RuntimeException e) {
                        field.setError(tr("Check the value", "Проверь значение"));
                    }
                };
        field.setOnEditorActionListener(
                (v, action, e) -> {
                    if (action == EditorInfo.IME_ACTION_DONE
                            || action == EditorInfo.IME_ACTION_GO) {
                        commit.run();
                        return true;
                    }
                    return false;
                });
        line.addView(new Space(a), a.dp(8), 1);
        line.addView(
                icon(a, CHECK, tr("Apply", "Применить"), INK, MINT, 21, commit),
                a.dp(46),
                a.dp(46));
        d.add(line, 46);
        d.show();
        field.requestFocus();
        field.post(
                () -> {
                    if (d.isShowing())
                        a.getSystemService(InputMethodManager.class).showSoftInput(field, 0);
                });
    }

    static void palette(TimelineActivity a, IntConsumer use) {
        int[] colors = {
            0xfff4f7ff,
            0xff9399ac,
            0xff343949,
            0xff000000,
            0xffff677f,
            0xffffb367,
            0xffffdb71,
            0xffbcf781,
            0xff68ddbf,
            0xff65dbff,
            0xff81a8ff,
            0xffa299ff,
            0xffe190ff,
            0xffff82c2,
            0xff965e50,
            0xff225375
        };
        Sheet d = new Sheet(a, tr("Color", "Цвет"), false);
        for (int i = 0; i < colors.length; i += 4) {
            LinearLayout line = a.layout(true);
            d.add(line, 43);
            for (int j = i; j < i + 4; j++) {
                int c = colors[j];
                View tile = new View(a);
                tile.setBackground(ripple(a, c, 12));
                tile.setContentDescription(String.format(Locale.ROOT, "#%06X", c & 0xffffff));
                tile.setOnClickListener(v -> d.choose(use, c));
                cell(a, line, tile, 43, 6);
            }
        }
        d.add(
                action(
                        a,
                        tr("Custom HEX color", "Свой цвет HEX"),
                        true,
                        () -> {
                            d.dismiss();
                            input(
                                    a,
                                    "HEX",
                                    "#91B6FF",
                                    false,
                                    v ->
                                            use.accept(
                                                    Color.parseColor(
                                                            v.startsWith("#") ? v : "#" + v)));
                        }),
                -1);
        d.show();
    }
}
