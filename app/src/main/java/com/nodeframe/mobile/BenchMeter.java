package com.nodeframe.mobile;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Time of the latest rendered frame in each live sample, with a target-frame budget line. */
final class BenchMeter extends View {
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] history=new float[64];
    private int accent,hot,muted;
    private int count;

    public BenchMeter(Context app) {
        super(app);
        line.setStrokeCap(Paint.Cap.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void colors(int accent,int hot,int muted) {
        this.accent=accent;
        this.hot=hot;
        this.muted=muted;
    }

    void push(long nanos,int target) {
        history[count++%history.length]=Math.min(3f,nanos*target/1_000_000_000f);
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float step=(float)getWidth()/history.length;
        float h=getHeight()-step;
        float bottom=h+step/2;
        line.setStrokeWidth(1);
        line.setColor(muted);
        canvas.drawLine(0,bottom-h/3,getWidth(),bottom-h/3,line);
        line.setStrokeWidth(Math.max(1f,step*.60f));
        for (int k=0;k<Math.min(count,history.length);k++) {
            float value=history[(count-1-k)%history.length];
            float x=getWidth()-(k+.5f)*step;
            line.setColor(value>1?hot:accent);
            canvas.drawLine(x,bottom,x,bottom-value*h/3,line);
        }
    }
}
