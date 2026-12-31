package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.*;

import android.graphics.*;
import android.view.*;

import org.json.*;

import java.util.*;

/** Pinch around a frame, scroll in two axes, drag the body or either edge of a clip. */
final class TimelineStrip extends View {
    final TimelineActivity host;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final float gutter, ruler, dp;
    float row;
    float zoom, scroll, top, downX, downY, originY, originX;
    int action, from, to, oldIn, oldOffset, oldTrack;
    JSONObject hit;
    private JSONObject grabbed;
    private int markerFrame;
    boolean moved, consumed, dragging, hadOffset;
    int originFrame;
    final ScaleGestureDetector scale;
    final Runnable hold = () -> held();

    TimelineStrip(TimelineActivity host) {
        super(host);
        this.host = host;
        dp = getResources().getDisplayMetrics().density;
        gutter = 51 * dp;
        film = new TimelineFilm(host, this);
        eye = new StudioIcon(StudioIcon.Kind.EYE, 0xffb8c4dc, host.dp(15));
        sound = new StudioIcon(StudioIcon.Kind.AUDIO, TimelineUI.TEAL, host.dp(15));
        joinIcon = new StudioIcon(StudioIcon.Kind.TRANSITION, 0xff261d47, host.dp(15));
        fitIcon = new StudioIcon(StudioIcon.Kind.FIT, 0xffbac5da, host.dp(16));
        p.setTypeface(TimelineUI.MEDIUM);
        setContentDescription(
                tr(
                        "Timeline. Tap a track icon to hide it or mute audio.",
                        "Таймлайн. Значок дорожки отключает видео или звук."));
        row = 39 * dp;
        ruler = 23 * dp;
        zoom = 60 * dp / host.project.fps;
        scale =
                new ScaleGestureDetector(
                        host,
                        new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                            @Override
                            public boolean onScale(ScaleGestureDetector s) {
                                float center = Math.max(0, s.getFocusX() - gutter);
                                float anchor = (scroll + center) / zoom;
                                zoom =
                                        Math.max(
                                                .06f * dp / host.project.fps,
                                                Math.min(60 * dp, zoom * s.getScaleFactor()));
                                scroll = anchor * zoom - center;
                                clampView();
                                if(host.cut.active)host.cut.deck.rhythm.invalidate();
                                invalidate();
                                return true;
                            }
                        });
    }

    void clampView() {
        Timeline t = host.project;
        if (host.cut.active)
            scroll = CutLayout.scroll(host.frame, zoom, getWidth() - gutter);
        else scroll =
                Math.max(
                        0,
                        Math.min(
                                scroll,
                                Math.max(
                                        0,
                                        (host.previewLength() + t.fps * 4f) * zoom
                                                - (getWidth() - gutter) * .6f)));
        top =
                Math.max(
                        0,
                        Math.min(
                                top,
                                Math.max(0, (t.video() + t.audio()) * row + ruler - getHeight())));
    }

    int lane(float y) {
        return Math.max(
                -host.project.audio(),
                Math.min(
                        host.project.video() - 1,
                        host.project.video() - 1 - (int) Math.floor((y + top - ruler) / row)));
    }

    float y(int lane) {
        return ruler + (host.project.video() - 1 - lane) * row - top;
    }

    float x(int frame) {
        return gutter + frame * zoom - scroll;
    }

    int at(float x) {
        return Math.min(MAX - 1, Math.max(0, Math.round((x - gutter + scroll) / zoom)));
    }

    void show(int lane) {
        float y = y(lane);
        if (y < ruler) top += y - ruler;
        else if (y + row > getHeight()) top += y + row - getHeight();
        clampView();
        invalidate();
    }

    void follow() {
        if (host.cut.active) {
            scroll = CutLayout.scroll(host.frame, zoom, getWidth() - gutter);
        } else if (x(host.frame) > getWidth() - 12 * dp || x(host.frame) < gutter)
            scroll = host.frame * zoom - (getWidth() - gutter) * .22f;
        clampView();
        invalidate();
    }

    void fit() {
        zoom =
                Math.max(
                        .00001f,
                        Math.min(
                                40 * dp,
                                (getWidth() - gutter - 18 * dp)
                                        * (host.cut.active ? .5f : 1f)
                                        / (float) Math.max(1, host.project.duration())));
        scroll = 0;
        clampView();
        invalidate();
    }

    void text(Canvas cv, String str, float x, float y, int color, float size) {
        p.setTextSize(size * dp);
        p.setColor(color);
        cv.drawText(str, x, y, p);
    }

    private final Paint imagePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF cell = new RectF();
    private final Path path = new Path();
    private final StudioIcon eye, sound, fitIcon, joinIcon;
    final TimelineFilm film;
    final WavePeaks peaks = new WavePeaks();
    private float[] lines = new float[0];

    @Override
    protected void onSizeChanged(int w, int h, int oldWidth, int oldHeight) {
        super.onSizeChanged(w, h, oldWidth, oldHeight);
        float available = Math.max(0, h - ruler);
        int visibleRows = Math.max(1, Math.min(3, (int) (available / (30 * dp))));
        row = Math.min(51 * dp, Math.max(30 * dp, available / visibleRows));
        show(host.lane);
        follow();
    }

    void drawIcon(Canvas cv, StudioIcon icon, float cx, float cy, float size, int alpha) {
        float r = dp * size * .5f;
        icon.setBounds(
                Math.round(cx - r), Math.round(cy - r), Math.round(cx + r), Math.round(cy + r));
        icon.setAlpha(alpha);
        icon.draw(cv);
    }

    private void filmstrip(
            Canvas cv, JSONObject c, float left, float right, float py, float bottom) {
        if (c.optString("kind").equals("adjust")) {
            p.setColor(0x348d79da);
            p.setStrokeWidth(dp * 2);
            for (float k = Math.max(left, gutter) - row;
                    k < Math.min(right, getWidth());
                    k += 10 * dp) cv.drawLine(k, py, k + row, bottom, p);
            return;
        }
        float height = bottom - py, width = height * 16 / 9f;
        if (width < dp * 5) return;
        float first = left + Math.max(0, (int) ((gutter - left) / width)) * width;
        boolean movie = c.optString("kind").equals("video");
        Bitmap same = movie ? null : film.get(c, start(c));
        for (float x = first; x < Math.min(right, getWidth()); x += width) {
            Bitmap thumb =
                    movie
                            ? film.get(
                                    c,
                                    Math.min(end(c) - 1, Math.max(start(c), at(x + width * .5f))))
                            : same;
            if (thumb != null) {
                cell.set(x, py, x + width + .5f, bottom);
                cv.drawBitmap(thumb, null, cell, imagePaint);
            }
        }
    }

    private void waveform(
            Canvas cv, JSONObject c, float left, float right, float py, float bottom) {
        TimelineAudio.Sound snd = host.sound.get(c);
        if (snd == null) return;
        float mid = py + (bottom - py) * .63f;
        p.setColor(TimelineUI.TEAL);
        p.setStrokeWidth(dp);
        peaks.bind(snd,c,host.project.fps,host.revision,host.playing);
        int count = 4 * (2 + (int)(getWidth() / dp));
        if (lines.length < count) lines = new float[count];
        int used = 0;
        float gain = f(c, "gain", 1);
        int span = Math.max(1, Math.min(64, (int) Math.ceil(1.5f * dp / zoom)));
        for (float col = Math.max(gutter, left);
                col < Math.min(getWidth(), right);
                col += dp * 1.5f) {
            int frame = Math.max(start(c), Math.min(end(c) - 1, at(col)));
            float level = 0;
            for (int s = 0; s < span && frame + s < end(c); s++)
                level = Math.max(level, peaks.at(frame + s));
            float h = dp * .5f + (bottom - mid - 2 * dp) * Math.min(1, level * gain);
            lines[used++]=col;
            lines[used++]=mid-h;
            lines[used++]=col;
            lines[used++]=mid+h;
        }
        if (used > 0) cv.drawLines(lines,0,used,p);
    }

    private void clip(Canvas cv, JSONObject c, boolean selected) {
        float left = x(start(c)),
                right = x(end(c)),
                py = y(track(c)) + 2 * dp,
                bottom = py + row - 4 * dp;
        if (right < gutter || left > getWidth() || bottom < ruler || py > getHeight()) return;
        boolean audio = track(c) < 0, adjust = "adjust".equals(c.optString("kind"));
        int tint =
                audio
                        ? 0xff10473d
                        : adjust ? 0xff443464 : MotionClip.graphic(c) ? 0xff532e50 : 0xff294873;
        float l = Math.max(-80 * dp, left),
                r = Math.min(getWidth() + 80 * dp, Math.max(left + dp, right));
        float radius = dp * 5;
        cell.set(l, py, r - 1, bottom);
        path.rewind();
        path.addRoundRect(cell, radius, radius, Path.Direction.CW);
        cv.save();
        cv.clipPath(path);
        cv.drawColor(c.optString("kind").equals("solid") ? c.optInt("color", tint) : tint);
        boolean vacant=ProjectMedia.vacant(c);
        if(vacant){
            cv.drawColor(0xff1a2e36);
            p.setColor(0x4467c0c5);p.setStrokeWidth(dp);
            float step=10*dp;
            for(float q=l-row;q<r;q+=step)cv.drawLine(q,bottom,q+row,py,p);
            if(r-l>52*dp)text(cv,tr("+ Fill","+ Вставить"),Math.max(l,gutter)+9*dp,bottom-5*dp,TimelineUI.TEAL,10);
        } else if (audio) waveform(cv, c, left, right, py, bottom);
        else {
            filmstrip(cv, c, left, right, py, bottom);
            p.setColor(selected ? 0x204c82ec : 0x180c1424);
            cv.drawRect(l, py, r, bottom, p);
            p.setColor(0xb60b1020);
            cv.drawRect(l, py, r, py + 14 * dp, p);
        }
        boolean fx = c.optJSONArray("fx").length() > 0 || c.has("nodes") || c.has("colorGrade");
        double rate = c.has(Retime.FIELD) && !c.has("freeze") ? ClipSpeed.rate(c) : 1;
        String title =
                (c.optBoolean("reverse") ? "← " : c.has("freeze") ? "Ⅱ " : "")
                        + (rate == 1 ? "" : ClipSpeedPanel.label(rate) + "  ")
                        + c.optString("name");
        float xx = Math.max(l, gutter) + (selected ? 9 : 5) * dp;
        if (fx && r - xx > 56 * dp) {
            text(cv, "FX", xx, py + 11 * dp, 0xffd0c2ff, 9);
            xx += 17 * dp;
        }
        p.setTextSize(9.5f * dp);
        int count = p.breakText(title, true, Math.max(0, r - xx - 9 * dp), null);
        if (count > 0)
            text(
                    cv,
                    count < title.length()
                            ? title.substring(0, Math.max(0, count - 1)) + "…"
                            : title,
                    xx,
                    py + 10.7f * dp,
                    0xfff4f6ff,
                    9.5f);
        if (host.cut.active && !audio) {
            JSONArray effects=c.optJSONArray("fx");
            int placed=0;
            for(int i=effects.length()-1;i>=0 && placed<3;i--){
                JSONObject fxSpec=effects.optJSONObject(i);
                JSONArray hits=fxSpec.optJSONArray("cutHits");
                if(hits==null || hits.length()==0 || fxSpec.optBoolean("off"))continue;
                int color=switch(CutCue.style(fxSpec).ordinal()/6){
                    case 0 -> TimelineActivity.MINT;
                    case 1 -> TimelineUI.LILAC;
                    case 2 -> TimelineUI.TEAL;
                    default -> TimelineUI.ORANGE;
                };
                p.setColor(color);
                float y=bottom-(5+placed*4)*dp;
                int length=Math.max(1,fxSpec.optInt("cutFrames",1));
                for(int j=0;j<Math.min(CutOps.CUE_LIMIT,hits.length());j++){
                    float begin=x(start(c)+hits.optInt(j)-c.optInt("timeOffset"));
                    float finish=begin+Math.max(3*dp,length*zoom);
                    if(finish<gutter||begin>getWidth()) continue;
                    cv.drawRoundRect(Math.max(gutter,begin),y,Math.min(getWidth(),finish),y+3*dp,dp,dp,p);
                }
                placed++;
            }
        }
        if (!host.project.enabled(track(c))) cv.drawColor(0xa411141d);
        cv.restore();
        p.setColor(selected ? (TimelineUI.TEAL) : 0x447b92b4);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth((selected ? 1.7f : .7f) * dp);
        cv.drawRoundRect(l + dp, py + dp, r - dp, bottom - dp, radius, radius, p);
        p.setStyle(Paint.Style.FILL);
        if (selected && right - left > 36 * dp) {
            float cy = (py + bottom) * .5f;
            for (int i = 0; i < 2; i++) {
                float x = (i == 0 ? l + 4 * dp : r - 4 * dp);
                p.setColor(TimelineUI.TEAL);
                cv.drawRoundRect(
                        x - 3.5f * dp,
                        py + 2 * dp,
                        x + 3.5f * dp,
                        bottom - 2 * dp,
                        dp * 2,
                        dp * 2,
                        p);
                p.setColor(0xff1b2a49);
                cv.drawRoundRect(x - dp, cy - 5 * dp, x + dp, cy + 5 * dp, dp, dp, p);
            }
        }
    }

    @Override
    protected void onDraw(Canvas cv) {
        Timeline t = host.project;
        cv.drawColor(0xff090c12);
        clampView();
        int first = lane(ruler + 1), last = lane(getHeight());
        for (int i = first; i >= last; i--) {
            float py = y(i);
            p.setColor(i == host.lane ? 0xff1b2532 : 0xff121720);
            cv.drawRect(0, py, getWidth(), py + row - 1 * dp, p);
            boolean enabled = t.enabled(i);
            p.setColor(0xff181f2b);
            cv.drawRect(0, py, gutter - dp, py + row - dp, p);
            if (i==host.lane) {
                p.setColor(TimelineUI.TEAL);
                cv.drawRoundRect(0,py+4*dp,2*dp,py+row-4*dp,dp,dp,p);
            }
            text(
                    cv,
                    i < 0 ? "A" + (-i) : "V" + (i + 1),
                    6 * dp,
                    py + row / 2 + 3.6f * dp,
                    enabled ? (i < 0 ? TimelineUI.TEAL : 0xffb8cdff) : 0xff707686,
                    10);
            drawIcon(
                    cv,
                    i < 0 ? sound : eye,
                    gutter - 13 * dp,
                    py + row / 2,
                    15,
                    enabled ? 230 : 80);
            if (!enabled) {
                p.setColor(0xffa2a9b9);
                p.setStrokeWidth(dp);
                cv.drawLine(
                        gutter - 20 * dp,
                        py + row / 2 - 7 * dp,
                        gutter - 6 * dp,
                        py + row / 2 + 7 * dp,
                        p);
            }
        }
        long unit = 1;
        if (t.fps * zoom > 56 * dp) {
            while (unit * zoom < 64 * dp && unit < t.fps) unit *= 2;
            unit = Math.min(unit, t.fps);
        } else {
            unit = t.fps;
            while (unit * zoom < 60 * dp && unit < MAX) unit *= 2;
        }
        cv.save();
        cv.clipRect(gutter, ruler, getWidth(), getHeight());
        p.setStrokeWidth(1);
        p.setColor(0x1d99a7c8);
        for (long f = at(gutter) / unit * unit; f <= at(getWidth()); f += unit)
            cv.drawLine(x((int) f), ruler, x((int) f), getHeight(), p);
        JSONObject selected = host.clip();
        for (int j = 0; j < t.clips.length(); j++) {
            JSONObject c = t.clips.optJSONObject(j);
            if (c != selected) clip(cv, c, false);
        }
        if (selected != null) clip(cv, selected, true);
        for (int j = 0; j < t.clips.length(); j++) {
            JSONObject c = t.clips.optJSONObject(j);
            if (!c.has("transition") || track(c) < 0) continue;
            float x = x(start(c)), mid = y(track(c)) + row * .5f;
            if (x < gutter
                    || x > getWidth()
                    || mid < ruler
                    || mid > getHeight()
                    || t.before(c) == null) continue;
            p.setColor(0xffded3ff);
            cv.drawRoundRect(x - 9 * dp, mid - 9 * dp, x + 9 * dp, mid + 9 * dp, 5 * dp, 5 * dp, p);
            drawIcon(cv, joinIcon, x, mid, 15, 255);
        }
        cv.restore();
        p.setColor(0xff151a23);
        cv.drawRect(0, 0, getWidth(), ruler, p);
        drawIcon(cv, fitIcon, gutter / 2, ruler / 2, 15, 220);
        cv.save();
        cv.clipRect(gutter, 0, getWidth(), getHeight());
        for (long f = at(gutter) / unit * unit; f <= at(getWidth()); f += unit) {
            float pos = x((int) f);
            text(cv, t.time((int) f), pos + 5 * dp, 13 * dp, 0xffabb3c6, 9);
            p.setColor(0xff656e80);
            p.setStrokeWidth(1);
            cv.drawLine(pos, 6 * dp, pos, ruler, p);
            for (int j = 1; j < 5; j++) {
                float tick = pos + j * unit * zoom / 5;
                cv.drawLine(tick, ruler - 3 * dp, tick, ruler, p);
            }
        }
        if(host.cut.active && host.cut.loop!=null){
            float a=x(host.cut.loop.first()),b=x(host.cut.loop.end());
            p.setColor(0x243bffc5);
            cv.drawRect(a,0,b,ruler,p);
            p.setStrokeWidth(1.6f*dp);
            p.setColor(0xb678e5c4);
            cv.drawLine(a,0,a,getHeight(),p);
            cv.drawLine(b,0,b,getHeight(),p);
            p.setStrokeWidth(1);
        }
        if(t.data.has("beatGrid")){
            host.displayBeats().visit(at(gutter),at(getWidth()),dp*6/zoom,(frame,weight)->{
                float xx=x(frame);
                p.setColor(weight==2?0x9989f6cc:weight==1?0x6089f6cc:0x3689f6cc);
                p.setStrokeWidth(weight==2?dp*1.5f:1);
                cv.drawLine(xx,ruler-(weight+1)*dp*2,xx,getHeight(),p);
            });
            p.setStrokeWidth(1);
        }
        for (int i = 0; i < t.markers.length(); i++) {
            JSONObject m = t.markers.optJSONObject(i);
            float xx = x(grabbed == m && dragging ? markerFrame : m.optInt("at"));
            if (xx < gutter - 60 * dp || xx > getWidth()) continue;
            int color = m.optInt("color");
            p.setColor(color);
            if(host.cut.active && m.optBoolean("beat")){
                p.setColor(color);
                cv.save();cv.rotate(45,xx,ruler-5*dp);
                cv.drawRoundRect(xx-3.1f*dp,ruler-8.1f*dp,xx+3.1f*dp,ruler-1.9f*dp,dp,dp,p);
                cv.restore();
            }else cv.drawCircle(xx, ruler - 4 * dp, m.optBoolean("beat") ? 2.6f * dp : 4 * dp, p);
            p.setColor((color & 0xffffff) | 0x66000000);
            cv.drawLine(xx, ruler, xx, getHeight(), p);
            if (!m.optBoolean("beat"))
                text(cv, m.optString("name"), xx + 5 * dp, ruler - dp, color, 9);
        }
        int[] ranges = host.preview.status.ranges();
        p.setColor(TimelineUI.TEAL);
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < ranges.length; i += 2) {
            float from = x(ranges[i]), to = x(ranges[i + 1]);
            if (from > getWidth()) break;
            if (to > gutter) cv.drawRect(from, 0, Math.max(from + 1, to), 2.5f * dp, p);
        }
        float line = x(host.frame);
        p.setColor(0x77000000);
        p.setStrokeWidth(dp * 3);
        cv.drawLine(line, 0, line, getHeight(), p);
        p.setColor(0xffa1ffdc);
        p.setStrokeWidth(dp * 1.4f);
        cv.drawLine(line, 0, line, getHeight(), p);
        path.rewind();
        path.moveTo(line - 5 * dp, 0);
        path.lineTo(line + 5 * dp, 0);
        path.lineTo(line + 5 * dp, 7 * dp);
        path.lineTo(line, 12 * dp);
        path.lineTo(line - 5 * dp, 7 * dp);
        path.close();
        cv.drawPath(path, p);
        if (dragging && (hit != null || grabbed != null)) {
            int frame = grabbed != null ? markerFrame : action == 3 ? end(hit) : start(hit);
            String hint = grabbed != null ? t.time(frame) + "   ·   " + frame
                    : t.time(frame) + "   ·   " + len(hit) + " " + tr("fr", "кадр.");
            p.setTextSize(10 * dp);
            float w = p.measureText(hint) + 16 * dp;
            float l = Math.max(gutter, Math.min(getWidth() - w, x(frame) - w / 2));
            p.setColor(0xffd7e5ff);
            cv.drawRoundRect(l, dp, l + w, ruler - dp, 6 * dp, 6 * dp, p);
            text(cv, hint, l + 8 * dp, 15 * dp, 0xff172343, 10);
        }
        cv.restore();
    }

    private JSONObject markerUnder(float x) {
        float radius=9*dp;
        JSONObject result=null;
        for(int i=0;i<host.project.markers.length();i++){
            JSONObject m=host.project.markers.optJSONObject(i);
            float distance=Math.abs(x(m.optInt("at"))-x);
            if(distance<=radius){result=m;radius=distance;}
        }
        return result;
    }

    void held() {
        if (moved || consumed) return;
        consumed = true;
        if (downY < ruler) {
            JSONObject mark=markerUnder(downX);
            if(mark!=null){
                host.seek(mark.optInt("at"));
                host.marker(mark);
            } else {
                host.seek(at(downX));
                host.markerAt(host.frame);
            }
            return;
        }
        if (hit != null) {
            host.seek(Math.max(start(hit), Math.min(end(hit) - 1, at(downX))));
            host.select(hit);
            host.contextMenu();
        } else host.addMedia();
    }

    void cancelDrag() {
        if (hit == null || !moved || action==5) return;
        put(hit, "start", from);
        put(hit, "in", oldIn);
        if (hadOffset) put(hit, "timeOffset", oldOffset);
        else hit.remove("timeOffset");
        put(hit, "frames", to - from);
        put(hit, "track", oldTrack);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        scale.onTouchEvent(e);
        float px = e.getX(), py = e.getY();
        int what = e.getActionMasked();
        if (e.getPointerCount() > 1 || what == MotionEvent.ACTION_POINTER_DOWN) {
            if (!consumed) cancelDrag();
            dragging = false;
            removeCallbacks(hold);
            consumed = true;
            invalidate();
            return true;
        }
        if (what == MotionEvent.ACTION_DOWN) {
            host.pause();
            consumed = moved = dragging = false;
            downX = px;
            downY = py;
            originX = scroll;
            originY = top;
            originFrame = host.frame;
            action = py < ruler ? 1 : 0;
            hit = null;
            // The top of the ruler stays free for seeking through dense music.
            grabbed = action==1 && px>=gutter && py>=ruler-13*dp ? markerUnder(px) : null;
            if (grabbed!=null) markerFrame=grabbed.optInt("at");
            if (action == 0) {
                host.lane = lane(py);
                if (px >= gutter)
                    for (int j = host.project.clips.length() - 1; j >= 0; j--) {
                        JSONObject c = host.project.clips.optJSONObject(j);
                        if (host.lane == track(c) && px >= x(start(c)) && px <= x(end(c))) {
                            hit = c;
                            from = start(c);
                            to = end(c);
                            oldIn = c.optInt("in");
                            oldTrack = track(c);
                            oldOffset = c.optInt("timeOffset");
                            hadOffset = c.has("timeOffset");
                            action =
                                    len(c) * zoom > 36 * dp && px - x(from) < 12 * dp
                                            ? 2
                                            : len(c) * zoom > 36 * dp && x(to) - px < 12 * dp
                                                    ? 3
                                                    : 4;
                            break;
                        }
                    }
            }
            if(host.cut.active && hit!=null && host.cut.deck.moving) action=4;
            else if (host.cut.active && (action==4 || hit!=null && hit!=host.clip()))
                action=5; // Swipe through footage. Only the selected trim handles change the cut.
            if (px>=gutter) postDelayed(hold, 480);
        } else if (!consumed && what == MotionEvent.ACTION_MOVE) {
            float dx = px - downX, dy = py - downY;
            if (!moved && Math.hypot(dx, dy) < 5 * dp) return true;
            removeCallbacks(hold);
            moved = true;
            if (grabbed != null) {
                dragging=true;
                int candidate=grabbed.optInt("at")+Math.round(dx/zoom);
                JSONObject music=host.project.byId(grabbed.optString("source"));
                int lo=music==null?0:start(music);
                int hi=music==null?host.project.duration():end(music);
                markerFrame=Math.max(lo,Math.min(hi-1,candidate));
                invalidate();
                return true;
            }
            if (host.cut.active && (action==5 || action==1 || action==0)) {
                if (action!=1) top=originY-dy;
                int at=CutLayout.drag(originFrame,dx,zoom,host.project.duration());
                if (downX<gutter) at=originFrame;
                if (at!=host.frame) host.seek(at);
                clampView();
            } else if (action == 1) {
                int next = Math.max(0, Math.min(at(px), host.previewLength() - 1));
                if (host.frame != next) host.seek(next);
            } else if (action == 0) {
                scroll = originX - dx;
                top = originY - dy;
                clampView();
            } else {
                dragging = true;
                int delta = Math.round(dx / zoom);
                cancelDrag();
                if (action == 4) {
                    int target = lane(py);
                    if ((oldTrack >= 0) != (target >= 0)) target = oldTrack;
                    int pos = Math.max(0, Math.min(MAX - len(hit), from + delta));
                    if (host.snap) pos = snap(pos, target);
                    put(hit, "track", target);
                    put(hit, "start", pos);
                } else {
                    int edge = (action == 2 ? from : to) + delta;
                    host.project.edge(hit, action == 2, host.snap ? snap(edge, oldTrack) : edge);
                }
            }
        } else if (what == MotionEvent.ACTION_UP || what == MotionEvent.ACTION_CANCEL) {
            removeCallbacks(hold);
            dragging = false;
            if (consumed) return true;
            if (what == MotionEvent.ACTION_CANCEL) {
                cancelDrag();
                invalidate();
                return true;
            }
            if(grabbed!=null && moved){
                host.moveMarker(grabbed,markerFrame);
                grabbed=null;
                invalidate();
                return true;
            }
            if (host.cut.active && moved && (action==5 || action==1 || action==0)) {
                if(downX>=gutter && Math.abs(px-downX)>Math.abs(py-downY) && host.sidebar.getVisibility()!=View.VISIBLE){
                    JSONObject at=CutOps.under(host.project,host.lane,host.frame);
                    if(at!=null && at!=host.clip()){
                        host.selected=at.optString("id");
                        host.cut.selected();
                    }
                }
            } else if (moved && hit != null) {
                if (host.project.free(hit, track(hit), start(hit), len(hit)) != start(hit)){
                    cancelDrag();
                    if(host.cut.active)host.message(tr("This space is occupied","Здесь уже есть клип"));
                }
                if(host.cut.active&&action==4)host.cut.deck.endMove();
                host.select(hit);
                host.changed();
            } else if (!moved) {
                if (px < gutter && action == 1) fit();
                else if (px < gutter) {
                    if (px > gutter - 27 * dp) {
                        host.project.toggleTrack(host.lane);
                        host.changed();
                    } else host.deselect();
                } else if (action == 1) {
                    JSONObject mark=markerUnder(px);
                    if(mark!=null){
                        host.seek(mark.optInt("at"));
                        if(!host.cut.active)host.marker(mark);
                        return true;
                    }
                    host.seek(at(px));
                } else if (hit != null) {
                    if(ProjectMedia.vacant(hit)){
                        host.fillSlot(hit);
                        return true;
                    }
                    JSONObject joint = null;
                    if (track(hit) >= 0 && Math.abs(py - y(track(hit)) - row / 2) < 13 * dp) {
                        for (int k = 0; k < host.project.clips.length(); k++) {
                            JSONObject c = host.project.clips.optJSONObject(k);
                            if (track(c) == track(hit)
                                    && c.has("transition")
                                    && Math.abs(px - x(start(c))) < 12 * dp
                                    && host.project.before(c) != null) {
                                joint = c;
                                break;
                            }
                        }
                    }
                    if (joint != null) {
                        host.selected = joint.optString("id");
                        host.seek(start(joint));
                        if(host.cut.active)host.cut.panels.joint(joint);
                        else host.tools.transitions();
                        return true;
                    }
                    JSONObject effect=host.cut.active && hit==host.clip() ? hitBar(hit,px,py):null;
                    host.seek(Math.min(end(hit) - 1, at(px)));
                    host.select(hit);
                    if(effect!=null)host.cut.panels.fx.edit(effect);
                    else if(host.cut.active&&track(hit)<0&&!host.cut.deck.moving) {
                        if(host.cut.deck.index==2 && host.sidebar.getVisibility()!=View.VISIBLE){
                            JSONObject beat=CutBeats.nearest(host.project,hit,host.frame,(int)(8*dp/zoom));
                            if(beat!=null)host.seek(beat.optInt("at"));
                            else host.cut.tap(this,host.frame);
                        }else if(host.cut.deck.index!=0 || !host.cut.deck.keepClip)
                            host.cut.deck.openMusic(hit);
                    }
                } else {
                    host.deselect();
                    if (px > gutter) host.seek(at(px));
                }
                performClick();
            }
        }
        invalidate();
        return true;
    }

    // Only the colored strips on a selected clip open an effect. A drag always scrubs.
    private JSONObject hitBar(JSONObject c,float px,float py){
        if(track(c)<0||host.cut.deck.moving)return null;
        float bottom=y(track(c))+row-2*dp;
        int visible=0;
        JSONArray effects=c.optJSONArray("fx");
        for(int i=effects.length()-1;i>=0&&visible<3;i--){
            JSONObject fx=effects.optJSONObject(i);
            JSONArray hits=fx.optJSONArray("cutHits");
            if(hits==null||hits.length()==0||fx.optBoolean("off"))continue;
            float center=bottom-(3.5f+visible++*4)*dp;
            if(Math.abs(center-py)>2.25f*dp||!CutCue.editable(fx))continue;
            int length=Math.max(1,fx.optInt("cutFrames",1));
            for(int j=0;j<Math.min(CutOps.CUE_LIMIT,hits.length());j++){
                float begin=x(start(c)+hits.optInt(j)-c.optInt("timeOffset"));
                if(px>=begin-dp&&px<=begin+Math.max(3*dp,length*zoom)+dp)return fx;
            }
        }
        return null;
    }

    private int snap(int pos, int target) {
        int best = pos;
        float d = 9 * dp / zoom;
        int extent = action == 4 ? len(hit) : 0;
        if(host.project.data.has("beatGrid")){
            BeatGrid g=host.displayBeats();
            if(g.snap)for(int side=0;side<2;side++){
                int val=g.nearest(pos+side*extent)-side*extent;
                if(val>=0&&Math.abs(val-pos)<d){best=val;d=Math.abs(val-pos);}
            }
        }
        for (int i = 0; i < host.project.markers.length(); i++) {
            int marker = host.project.markers.optJSONObject(i).optInt("at");
            for (int side = 0; side < 2; side++) {
                int value = marker - extent * side;
                if (value >= 0 && Math.abs(value - pos) < d) {
                    d = Math.abs(value - pos);
                    best = value;
                }
            }
        }
        for (JSONObject c : host.project.ordered())
            if (c != hit && track(c) == target) {
                for (int a : new int[] {end(c), start(c) - extent})
                    if (a >= 0 && Math.abs(a - pos) < d) {
                        d = Math.abs(a - pos);
                        best = a;
                    }
            }
        return Math.min(MAX - extent, best);
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }
}
