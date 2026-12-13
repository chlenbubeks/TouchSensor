package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import android.app.AlertDialog;
import android.content.Context;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

final class BindingChannelMenu {
    private enum Channel {
        PRIMARY("chan1", "Primary channel", "Основной канал"),
        RMS("rms", "RMS level", "Средний уровень RMS"),
        PEAK("peak", "Peak level", "Пиковый уровень"),
        BASS("bass", "Low frequencies", "Низкие частоты"),
        MID("mid", "Mid frequencies", "Средние частоты"),
        TREBLE("treble", "High frequencies", "Высокие частоты"),
        SECOND("chan2", "Channel 2", "Канал 2"),
        THIRD("chan3", "Channel 3", "Канал 3"),
        FOURTH("chan4", "Channel 4", "Канал 4"),
        FIFTH("chan5", "Channel 5", "Канал 5"),
        SIXTH("chan6", "Channel 6", "Канал 6"),
        SECONDS("seconds", "Time in seconds", "Время в секундах"),
        FRAME("frame", "Frame number, starting at zero", "Номер кадра, начиная с нуля"),
        BEATS("beats", "Elapsed beats including fractions", "Доли с дробной частью"),
        BEAT_PHASE("phase", "Phase within this period", "Фаза текущего периода"),
        PULSE("pulse", "Pulse at the start of the period", "Импульс в начале периода"),
        COUNT("count", "Completed periods", "Полные периоды"),
        BAR("bar", "Phase within this bar", "Фаза текущего такта"),
        ACCENT("accent", "Decaying accent", "Затухающий акцент"),
        STEP_VALUE("value", "Interpolated value", "Значение с переходом"),
        INDEX("index", "Step number from zero", "Номер шага с нуля"),
        STEP_PHASE("phase", "Phase within this step", "Фаза текущего шага"),
        GATE("gate", "Impulse on active steps", "Импульс на активных шагах"),
        RAW("raw", "Value before interpolation", "Значение до перехода"),
        CYCLE("cycle", "Phase of the whole pattern", "Фаза всей последовательности"),
        PHASE("phase", "Fraction of the current second", "Доля текущей секунды"),
        MILLISECONDS("milliseconds", "Time in milliseconds", "Время в миллисекундах");

        final String name;
        final String english;
        final String russian;

        Channel(String name, String english, String russian) {
            this.name = name;
            this.english = english;
            this.russian = russian;
        }

        String description() {
            return tr(english, russian);
        }
    }

    private static final Channel[] AUDIO_CHANNELS = {Channel.RMS, Channel.PEAK, Channel.BASS, Channel.MID, Channel.TREBLE};
    private static final Channel[] SCALAR_CHANNELS = {Channel.SECOND, Channel.THIRD, Channel.FOURTH, Channel.FIFTH, Channel.SIXTH};
    private static final Channel[] TIMELINE_CHANNELS = {Channel.SECONDS, Channel.FRAME, Channel.PHASE, Channel.MILLISECONDS};
    private static final Channel[] BEAT_CHANNELS = {Channel.BEATS, Channel.BEAT_PHASE, Channel.PULSE,
            Channel.COUNT, Channel.BAR, Channel.ACCENT};
    private static final Channel[] STEP_CHANNELS = {Channel.STEP_VALUE, Channel.INDEX, Channel.STEP_PHASE,
            Channel.GATE, Channel.RAW, Channel.CYCLE};

    private BindingChannelMenu() {
    }

    static AlertDialog create(AlertDialog.Builder builder, GraphDocument document, String targetNodeId,
                              BiConsumer<GraphDocument.Node, String> listener) {
        List<Row> rows = collectRows(document, targetNodeId);
        builder.setTitle(tr("Choose a channel", "Выбрать канал"));
        if (rows.isEmpty()) {
            builder.setMessage(tr("Add a MATH or AUDIO node with a numeric output to use in this binding.",
                            "Добавьте ноду из MATH или AUDIO с числовым выходом для этой привязки."))
                    .setPositiveButton(tr("OK", "ОК"), null);
        } else {
            builder.setAdapter(new ChannelAdapter(builder.getContext(), rows), (dialog, position) -> {
                Row row = rows.get(position);
                if (row.channel != null && document.canBindFrom(targetNodeId, row.source.id)) {
                    listener.accept(document.find(row.source.id), row.channel.name);
                }
            }).setNegativeButton(tr("Cancel", "Отмена"), null);
        }
        AlertDialog dialog = builder.create();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
        return dialog;
    }

    private static List<Row> collectRows(GraphDocument document, String targetNodeId) {
        List<Row> rows = new ArrayList<>();
        for (GraphDocument.Node source : document.nodes()) {
            GraphDocument.Category category = source.type.category();
            if ((category != GraphDocument.Category.MATH && category != GraphDocument.Category.AUDIO)
                    || !document.canBindFrom(targetNodeId, source.id)) {
                continue;
            }
            rows.add(new Row(source, null));
            Channel[] named = switch (source.type) {
                case MATH_TIMELINE -> TIMELINE_CHANNELS;
                case MATH_BEAT -> BEAT_CHANNELS;
                case MATH_SEQUENCER -> STEP_CHANNELS;
                default -> null;
            };
            if (named != null) {
                for (Channel channel : named) rows.add(new Row(source, channel));
                continue;
            }
            rows.add(new Row(source, Channel.PRIMARY));
            if (source.type.hasSpectrumChannels()) {
                for (Channel channel : AUDIO_CHANNELS) rows.add(new Row(source, channel));
            } else if (source.type.hasExtraScalarChannels()) {
                for (Channel channel : SCALAR_CHANNELS) rows.add(new Row(source, channel));
            }
        }
        return rows;
    }

    private static final class Row {
        final GraphDocument.Node source;
        final Channel channel;

        Row(GraphDocument.Node source, Channel channel) {
            this.source = source;
            this.channel = channel;
        }
    }

    private static final class ChannelAdapter extends BaseAdapter {
        private final Context context;
        private final List<Row> rows;

        ChannelAdapter(Context context, List<Row> rows) {
            this.context = context;
            this.rows = rows;
        }

        @Override public int getCount() { return rows.size(); }
        @Override public Row getItem(int position) { return rows.get(position); }
        @Override public long getItemId(int position) { return position; }
        @Override public int getViewTypeCount() { return 2; }
        @Override public int getItemViewType(int position) { return isEnabled(position) ? 1 : 0; }
        @Override public boolean areAllItemsEnabled() { return false; }
        @Override public boolean isEnabled(int position) { return getItem(position).channel != null; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            Row item = getItem(position);
            if (item.channel == null) {
                TextView header = convertView == null ? headerView() : (TextView) convertView;
                header.setText(item.source.name());
                return header;
            }
            LinearLayout view = convertView == null ? channelView() : (LinearLayout) convertView;
            String description = item.channel.description();
            ((TextView) view.findViewById(android.R.id.text1)).setText(item.channel.name);
            ((TextView) view.findViewById(android.R.id.text2)).setText(description);
            view.setContentDescription(item.source.name() + ", " + item.channel.name + ", " + description);
            return view;
        }

        private TextView headerView() {
            TextView header = new TextView(context);
            header.setTextAppearance(android.R.style.TextAppearance_Material_Body2);
            header.setPadding(dp(24), dp(9), dp(24), dp(3));
            header.setMinHeight(dp(33));
            header.setGravity(Gravity.CENTER_VERTICAL);
            header.setSingleLine(true);
            header.setEllipsize(TextUtils.TruncateAt.END);
            header.setLayoutParams(new AbsListView.LayoutParams(-1, -2));
            if (Build.VERSION.SDK_INT >= 28) {
                header.setAccessibilityHeading(true);
            }
            return header;
        }

        private LinearLayout channelView() {
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(32), dp(5), dp(24), dp(5));
            row.setMinimumHeight(dp(48));
            row.setLayoutParams(new AbsListView.LayoutParams(-1, -2));

            TextView name = new TextView(context);
            name.setId(android.R.id.text1);
            name.setTextAppearance(android.R.style.TextAppearance_Material_Body1);
            row.addView(name, new LinearLayout.LayoutParams(-2, -2));

            TextView description = new TextView(context);
            description.setId(android.R.id.text2);
            description.setTextAppearance(android.R.style.TextAppearance_Material_Caption);
            description.setPadding(dp(13), 0, 0, 0);
            row.addView(description, new LinearLayout.LayoutParams(0, -2, 1f));
            return row;
        }

        private int dp(int size) {
            return Math.round(size * context.getResources().getDisplayMetrics().density);
        }
    }
}
