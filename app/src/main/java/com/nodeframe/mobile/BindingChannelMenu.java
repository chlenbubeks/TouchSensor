package com.nodeframe.mobile;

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
        PRIMARY("chan1", "Основной канал"),
        RMS("rms", "Средний уровень RMS"),
        PEAK("peak", "Пиковый уровень"),
        BASS("bass", "Низкие частоты"),
        MID("mid", "Средние частоты"),
        TREBLE("treble", "Высокие частоты"),
        SECOND("chan2", "Канал 2"),
        THIRD("chan3", "Канал 3"),
        FOURTH("chan4", "Канал 4"),
        FIFTH("chan5", "Канал 5"),
        SIXTH("chan6", "Канал 6");

        final String name;
        final String description;

        Channel(String name, String description) {
            this.name = name;
            this.description = description;
        }
    }

    private static final Channel[] AUDIO_CHANNELS = {Channel.RMS, Channel.PEAK, Channel.BASS, Channel.MID, Channel.TREBLE};
    private static final Channel[] SCALAR_CHANNELS = {Channel.SECOND, Channel.THIRD, Channel.FOURTH, Channel.FIFTH, Channel.SIXTH};

    private BindingChannelMenu() {
    }

    static void show(Context context, GraphDocument document, String targetNodeId,
                     BiConsumer<GraphDocument.Node, String> listener) {
        List<Row> rows = collectRows(document, targetNodeId);
        AlertDialog.Builder builder = new AlertDialog.Builder(context).setTitle("Выбрать канал");
        if (rows.isEmpty()) {
            builder.setMessage("Добавьте ноду из MATH или AUDIO с числовым выходом для этой привязки.")
                    .setPositiveButton(android.R.string.ok, null);
        } else {
            builder.setAdapter(new ChannelAdapter(builder.getContext(), rows), (dialog, position) -> {
                Row row = rows.get(position);
                if (row.channel != null && document.canBindFrom(targetNodeId, row.source.id)) {
                    listener.accept(document.find(row.source.id), row.channel.name);
                }
            }).setNegativeButton(android.R.string.cancel, null);
        }
        AlertDialog dialog = builder.create();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
        dialog.show();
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
            ((TextView) view.findViewById(android.R.id.text1)).setText(item.channel.name);
            ((TextView) view.findViewById(android.R.id.text2)).setText(item.channel.description);
            view.setContentDescription(item.source.name() + ", " + item.channel.name + ", "
                    + item.channel.description);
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
