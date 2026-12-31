package com.nodeframe.mobile;

import android.graphics.Bitmap;

/** Repeatable moving inputs. Bright highlights, fine lines, black, key green and an alpha ramp. */
final class BenchPattern {
    final Bitmap[] frames = new Bitmap[6];
    Bitmap other;
    private int captured;

    BenchPattern() {}

    void capture(Bitmap frame) {
        if(captured>frames.length)return;
        Bitmap copy=frame.copy(Bitmap.Config.ARGB_8888,false);
        if(copy==null)throw new OutOfMemoryError();
        if(captured<frames.length)frames[captured]=copy;
        else other=copy;
        captured++;
    }

    boolean ready() {
        if(captured==0)return false;
        for(int i=captured;i<frames.length;i++)frames[i]=frames[i%captured];
        if(other==null)other=frames[Math.min(captured,frames.length)-1];
        return true;
    }

    BenchPattern(int w, int h) {
        for (int i = 0; i < frames.length; i++) frames[i] = draw(w, h, i);
        other = draw(w, h, -1);
    }

    private static final int[] BARS = {0xfffafaff,0xffffe468,0xff40e9ed,0xff00ff00,
            0xffec3cb9,0xffff5538,0xff272bc8,0xff02030a};

    static Bitmap draw(int w, int h, int frame) {
        int[] pixels = new int[w*h];
        boolean reverse = frame < 0;
        double phase = frame * Math.PI / 3;
        double cx = w * (reverse ? .35 : .6) + Math.cos(phase)*h*.075;
        double cy = h * (.48 + Math.sin(phase)*.055);
        for (int y=0; y<h; y++) {
            double v=(y-cy)/h, fy=(double)y/h;
            for (int x=0; x<w; x++) {
                double fx=(double)x/w, u=(x-cx)/h, d=Math.sqrt(u*u+v*v);
                int rgb=mix(0x080f22, reverse ? 0xa63d16 : 0x4727a6, .68*fx+.25*fy);
                boolean grid=x % Math.max(2,h/12)==0 || y % Math.max(2,h/12)==0;
                if (grid) rgb=mix(rgb,0xa1aacc,.16);
                if (d < .426 && d > .422) rgb=0xa897ef;
                if (d < .369) {
                    double z=Math.sqrt(.369*.369-d*d)/.369;
                    double uv = (u*1.55+v*2.45+z*.51+.14*frame);
                    double stripe = uv - Math.floor(uv);
                    rgb=mix(reverse?0xff692c:0x00c5ac, reverse?0xffdc3d:0xc1ffdc,z-.8*v);
                    if (stripe < .30) rgb=mix(0x27234b,0x8361ef,z);
                    if (stripe > .90) rgb=0xff9877;
                    rgb=mix(0x140635,rgb,.12+.88*z);
                    rgb=mix(rgb,0xffffff,Math.max(0,1-48*((u+.13)*(u+.13)+(v+.19)*(v+.19))));
                }
                if (Math.abs(v+u*.21)>.371 && Math.abs(v+u*.21)<.383) rgb=0xffc578;
                if (fx>.046 && fx<.234 && fy>.14 && fy<.37)
                    rgb= ((int)(fx*52)+(int)(fy*33))%2==0 ? 0x00ff00 : 0x0c1950;
                if (fx>.046 && fx<.29 && fy>.68 && fy<.84)
                    rgb=mix(0,0xffffff,(fx-.046)/.244);
                if (fy>.935) rgb=BARS[Math.min(7,(int)(8*fx))]&0xffffff;
                if (Math.abs(fy-.06)<.005 && fx>.046 && fx<.32) rgb=0x8affcf;
                int alpha=reverse && fy>.68 && fy<.84 ? (int)(255*fx) : 255;
                pixels[y*w+x]=alpha<<24|rgb;
            }
        }
        return TopRaster.bitmap(pixels,w,h);
    }

    private static int mix(int a,int b,double t) {
        t=Math.min(1,Math.max(0,t));
        return (int)((a>>16)*(1-t)+(b>>16)*t)<<16 |
                (int)(((a>>8)&255)*(1-t)+((b>>8)&255)*t)<<8 |
                (int)((a&255)*(1-t)+(b&255)*t);
    }
}
