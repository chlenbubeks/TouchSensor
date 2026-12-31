#pragma once
// Included by raster.cpp. Operates on the same straight ARGB arrays as the Java
// kernels. Keep the two byte-rounding stages of bilinear interpolation, the alpha
// weights and the original operation order (-ffp-contract=off).
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <jni.h>
#include <atomic>
#include <cstring>
#include <memory>
#if defined(__aarch64__)
#include <arm_neon.h>
#endif

namespace tsfx {
using Pixel = uint32_t;
inline int red(Pixel p) { return (p >> 16) & 255; }
inline int green(Pixel p) { return (p >> 8) & 255; }
inline int blue(Pixel p) { return p & 255; }
inline int alpha(Pixel p) { return p >> 24; }
inline int luma(Pixel p) { return (54 * red(p) + 183 * green(p) + 19 * blue(p) + 128) >> 8; }
inline float unit(float x) { return std::clamp(x, 0.f, 1.f); }
inline float wrap(float x) { return float(double(x) - std::floor(double(x))); }
inline int byte(float x) { return int(double(std::clamp(x, 0.f, 255.f)) + .5); }
inline Pixel pack(int a, int r, int g, int b) {
    return (Pixel(a) << 24) | Pixel((r << 16) | (g << 8) | b);
}
inline float lerp(float a, float b, float t) { return a + (b - a) * t; }
// Do the three channels in parallel on ARM64. Inputs and outputs are bytes.
// FCVTAU rounds non-negative ties up, just like Math.round(float).
inline Pixel opaqueBlend(Pixel p, Pixel q, float t) {
#if defined(__aarch64__)
    uint8x8_t pair=vreinterpret_u8_u32(vset_lane_u32(q,vdup_n_u32(p),1));
    uint16x8_t wide=vmovl_u8(pair);
    float32x4_t a=vcvtq_f32_u32(vmovl_u16(vget_low_u16(wide)));
    float32x4_t b=vcvtq_f32_u32(vmovl_u16(vget_high_u16(wide)));
    uint32x4_t rounded=vcvtaq_u32_f32(vaddq_f32(a,vmulq_n_f32(vsubq_f32(b,a),t)));
    uint16x4_t channels=vmovn_u32(rounded);
    return vget_lane_u32(vreinterpret_u32_u8(vmovn_u16(vcombine_u16(channels,channels))),0);
#else
    auto ch=[&](int a,int b){return int(double(lerp(a,b,t))+.5);};
    return pack(255,ch(red(p),red(q)),ch(green(p),green(q)),ch(blue(p),blue(q)));
#endif
}
inline Pixel mix(Pixel p, Pixel q, float t) {
    if (t <= 0 || p == q) return p;
    if (t >= 1) return q;
    if(alpha(p&q)==255) return opaqueBlend(p,q,t);
    int a = alpha(p), b = alpha(q), out = a;
    if (a != b) {
        float total = lerp(a, b, t);
        out = byte(total);
        if (out == 0) return 0;
        t = b * t / total;
    } else if (a == 0) return 0;
    return pack(out, byte(lerp(red(p), red(q), t)), byte(lerp(green(p), green(q), t)),
                byte(lerp(blue(p), blue(q), t)));
}

struct Plane {
    const Pixel* pixels;
    int w, h;
    Pixel sample(float x, float y, bool repeat=false) const {
        int i = int(std::floor(x)), j = int(std::floor(y));
        float fx = x - i, fy = y - j;
        auto at = [repeat](int k, int n) {
            return repeat ? (k < 0 ? n - 1 : k >= n ? 0 : k) : std::clamp(k, 0, n-1);
        };
        int a = at(i,w), b = at(i+1,w), c = at(j,h)*w, d = at(j+1,h)*w;
        if(fy==0 || c==d)return mix(pixels[c+a],pixels[c+b],fx);
        if(fx==0 || a==b)return mix(pixels[c+a],pixels[d+a],fy);
        return mix(mix(pixels[c+a], pixels[c+b], fx), mix(pixels[d+a], pixels[d+b], fx), fy);
    }
    Pixel clamped(float x, float y) const {
        return sample(std::clamp(x, 0.f, float(w-1)), std::clamp(y, 0.f, float(h-1)));
    }
    Pixel near(float x, float y) const {
        int i = int(double(std::clamp(x,0.f,float(w-1))) + .5);
        int j = int(double(std::clamp(y,0.f,float(h-1))) + .5);
        return pixels[j*w+i];
    }
};

struct Kernel {
    Plane src, soft;
    Pixel* out;
    const float* f;
    int w, h;
    void lens(int y) const {
        const float k1=f[0], k2=f[1], cx=f[2], cy=f[3], scale=f[4], k3=f[6], p1=f[7], p2=f[8];
        const float v=2.f*((y+.5f)/h-cy)/scale;
        for(int x=0; x<w; ++x) {
            float u=2.f*((x+.5f)/w-cx)/scale;
            float sx=u, sy=v;
            if (f[9]!=0) {
                for(int i=0; i<6; ++i) {
                    float xx=sx*sx, yy=sy*sy, xy=sx*sy, r=xx+yy;
                    float factor=1.f+r*(k1+r*(k2+r*k3));
                    if(std::abs(factor)<.0001f) break;
                    float nx=(u-2.f*p1*xy-p2*(r+2.f*xx))/factor;
                    float ny=(v-p1*(r+2.f*yy)-2.f*p2*xy)/factor;
                    if(!std::isfinite(nx) || !std::isfinite(ny)) break;
                    sx=lerp(sx,std::clamp(nx,-64.f,64.f),.7f);
                    sy=lerp(sy,std::clamp(ny,-64.f,64.f),.7f);
                }
            } else {
                float xx=u*u, yy=v*v, xy=u*v, r=xx+yy;
                float factor=1.f+r*(k1+r*(k2+r*k3));
                sx=u*factor+2.f*p1*xy+p2*(r+2.f*xx);
                sy=v*factor+p1*(r+2.f*yy)+2.f*p2*xy;
            }
            float tx=cx+sx/2.f, ty=cy+sy/2.f;
            if (f[5]==2 && (tx<0 || tx>1 || ty<0 || ty>1)) {
                out[y*w+x]=0;
                continue;
            }
            bool repeat=f[5]==1;
            tx=repeat?wrap(tx):unit(tx);
            ty=repeat?wrap(ty):unit(ty);
            out[y*w+x]=src.sample(tx*w-.5f,ty*h-.5f,repeat);
        }
    }

    // Directional and zoom blur are separable in coordinates, not in color.
    // Keep every original tap, including the exact float rounding at half-pixels.
    const uint16_t *columns=nullptr;
    void motion(int y) const {
        int n=int(f[3]);
        const float *a=f+4, *b=a+n;
        const float cx=f[1], cy=f[2], dy=y-cy;
        if(columns) {
            const Pixel *rows[24];
            for(int i=0;i<n;++i) {
                float v=f[0]==0 ? y+b[i] : cy+a[i]*dy;
                rows[i]=src.pixels+w*int(double(std::clamp(v,0.f,float(h-1)))+.5);
            }
            const uint16_t *pos=columns;
            for(int x=0;x<w;++x) {
                int sum=0,r=0,g=0,bl=0;
                for(int i=0;i<n;++i) {
                    Pixel p=rows[i][*pos++];
                    int z=alpha(p);
                    sum+=z;
                    r+=red(p)*z; g+=green(p)*z; bl+=blue(p)*z;
                }
                int opacity=(sum+n/2)/n;
                out[y*w+x]=opacity==0?0:pack(opacity,(r+sum/2)/sum,(g+sum/2)/sum,(bl+sum/2)/sum);
            }
            return;
        }
        for(int x=0;x<w;++x) {
            const float dx=x-cx;
            int sum=0,r=0,g=0,bl=0;
            for(int i=0;i<n;++i) {
                Pixel p=f[0]==0 ? src.near(x+a[i],y+b[i]) :
                        src.near(cx+a[i]*dx-b[i]*dy,cy+b[i]*dx+a[i]*dy);
                int z=alpha(p);
                sum+=z;
                r+=red(p)*z; g+=green(p)*z; bl+=blue(p)*z;
            }
            int opacity=(sum+n/2)/n;
            out[y*w+x]=opacity==0 ? 0 : pack(opacity,(r+sum/2)/sum,(g+sum/2)/sum,(bl+sum/2)/sum);
        }
    }

    void camera(int y) const {
        const float cx=(w-1)*.5f, cy=(h-1)*.5f, cs=f[0], sn=f[1], scale=f[2];
        float u=cx+(f[3]-cs*cx-sn*(y-cy))/scale;
        float v=cy+(f[4]-sn*cx+cs*(y-cy))/scale;
        for(int x=0;x<w;++x) {
            float sx=u+x*cs/scale, sy=v+x*sn/scale;
            out[y*w+x]=f[5]==0 && (sx<-.5f || sy<-.5f || sx>w-.5f || sy>h-.5f)
                ? 0 : src.clamped(sx,sy);
        }
    }

    Pixel hsv(Pixel p) const {
        int a=alpha(p);
        if(a==0) return p;
        float r=red(p)/255.f, g=green(p)/255.f, b=blue(p)/255.f;
        float hi=std::max(r,std::max(g,b)), diff=hi-std::min(r,std::min(g,b));
        float hue=0;
        if(diff!=0) {
            float s=hi==r ? (g-b)/diff : hi==g ? 2.f+(b-r)/diff : 4.f+(r-g)/diff;
            hue=wrap(s/6.f);
        }
        float amount=1;
        if(f[4]<.5f) {
            float d=std::abs(wrap(hue-f[3]+.5f)-.5f)-f[4];
            float t=f[5]<=0 ? (d<=0?0.f:1.f) : unit(d/f[5]);
            amount=1.f-t*t*(3.f-2.f*t);
            if(amount==0) return p;
        }
        float sector=wrap(hue+f[0]/360.f)*6.f;
        float bright=unit(hi*f[2]);
        float chroma=hi==0 ? 0 : bright*unit(diff/hi*f[1]);
        auto channel=[&](float s){
            if(s>=6.f) s-=6.f;
            return byte(unit((bright-chroma)+chroma*unit(std::abs(s-3.f)-1.f))*255.f);
        };
        Pixel q=pack(a,channel(sector),channel(sector+4.f),channel(sector+2.f));
        if(amount>=1 || p==q) return q;
        float left=a*(1.f-amount), right=a*amount, total=left+right;
        auto blend=[&](int first,int second){return byte((first*left+second*right)/total);};
        return pack(byte(total),blend(red(p),red(q)),blend(green(p),green(q)),blend(blue(p),blue(q)));
    }

    const uint8_t *lightness=nullptr;
    void cleanup(int y) const {
        const int step=int(f[3]);
        int rows[3]={std::max(0,y-step)*w,y*w,std::min(h-1,y+step)*w};
        for(int x=0;x<w;++x) {
            Pixel p=src.pixels[y*w+x];
            if(alpha(p)==0){out[y*w+x]=p; continue;}
            int light=luma(p);
            float r=red(p), g=green(p), b=blue(p);
            if(f[0]>0 || f[1]>0) {
                int total=0,sr=0,sg=0,sb=0;
                int cols[3]={std::max(0,x-step),x,std::min(w-1,x+step)};
                for(int row:rows) for(int col:cols) {
                    Pixel q=src.pixels[row+col];
                    int qLight=lightness?lightness[row+col]:luma(q);
                    int weight=int(f[6+std::abs(light-qLight)])*alpha(q);
                    total+=weight;
                    sr+=weight*red(q); sg+=weight*green(q); sb+=weight*blue(q);
                }
                float dr=sr/float(total)-r, dg=sg/float(total)-g, db=sb/float(total)-b;
                float shift=(54*dr+183*dg+19*db)/256*(f[0]-f[1]);
                r+=dr*f[1]+shift; g+=dg*f[1]+shift; b+=db*f[1]+shift;
            }
            if(f[2]!=0) {
                float mask=1-std::abs(light-127.5f)/127.5f;
                int low=luma(soft.clamped((x+.5f)*soft.w/w-.5f,(y+.5f)*soft.h/h-.5f));
                float shift=std::clamp(light-low,-46,46)*mask*f[2];
                r+=shift; g+=shift; b+=shift;
            }
            out[y*w+x]=pack(alpha(p),byte(r),byte(g),byte(b));
        }
    }

    void sharpen(int y) const {
        const int radius=int(f[1]);
        int row=y*w, up=std::max(0,y-radius)*w, down=std::min(h-1,y+radius)*w;
        for(int x=0;x<w;++x) {
            Pixel c=src.pixels[row+x];
            if(alpha(c)==0) {out[row+x]=0; continue;}
            Pixel neighbors[4]={src.pixels[row+std::max(0,x-radius)],src.pixels[row+std::min(w-1,x+radius)],
                                src.pixels[up+x],src.pixels[down+x]};
            int weight=4*alpha(c), dr=0,dg=0,db=0;
            for(Pixel q:neighbors) {
                int a=alpha(q); weight+=a;
                dr+=(red(c)-red(q))*a; dg+=(green(c)-green(q))*a; db+=(blue(c)-blue(q))*a;
            }
            float r=dr/float(weight),g=dg/float(weight),b=db/float(weight);
            out[row+x]=std::max(std::abs(r),std::max(std::abs(g),std::abs(b)))<=f[2] ? c :
                pack(alpha(c),byte(red(c)+r*f[0]),byte(green(c)+g*f[0]),byte(blue(c)+b*f[0]));
        }
    }

    // Logical width is line length and height is line count for either axis.
    void sweep(int line) const {
        int r=int(f[1]), span=2*r+1;
        int step=f[0]==0 ? 1 : h, base=f[0]==0 ? line*w : line;
        int sum=0, sr=0, sg=0, sb=0;
        auto add=[&](int x,int sign) {
            Pixel p=src.pixels[base+std::clamp(x,0,w-1)*step];
            int a=alpha(p)*sign;
            sum+=a; sr+=red(p)*a; sg+=green(p)*a; sb+=blue(p)*a;
        };
        for(int x=-r;x<=r;++x) add(x,1);
        for(int x=0;x<w;++x) {
            int a=(sum+r)/span;
            out[base+x*step]=a==0 ? 0 : pack(a,(sr+sum/2)/sum,(sg+sum/2)/sum,(sb+sum/2)/sum);
            add(x-r,-1);
            add(x+r+1,1);
        }
    }

    static float coord(float t,int mode) {
        if(mode==1)return wrap(t);
        if(mode!=3)return unit(t);
        float p=wrap(t*.5f)*2.f;
        return p>1.f?2.f-p:p;
    }
    Pixel uv(float u,float v,int mode) const {
        if(mode==2 && (u<0 || u>1 || v<0 || v>1))return 0;
        return src.sample(coord(u,mode)*w-.5f,coord(v,mode)*h-.5f,mode==1);
    }
    void tile(int y) const {
        float v=lerp(f[2],f[3],(y+.5f)/h)+f[5];
        for(int x=0;x<w;++x)
            out[y*w+x]=uv(lerp(f[0],f[1],(x+.5f)/w)+f[4],v,int(f[6]));
    }
    static float channel(Pixel p,int index) {
        switch(index) {
            case 1:return red(p);
            case 2:return green(p);
            case 3:return blue(p);
            case 4:return alpha(p);
            default:return .2126f*red(p)+.7152f*green(p)+.0722f*blue(p);
        }
    }
    void displace(int y) const {
        constexpr float inv=1.f/255.f;
        float v=(y+.5f)/h+f[5];
        for(int x=0;x<w;++x) {
            int i=y*w+x;
            Pixel field=soft.pixels[i];
            float coverage=alpha(field)*inv;
            float dx=channel(field,int(f[6]))*inv-f[2],dy=channel(field,int(f[7]))*inv-f[3];
            if(std::abs(dx)<=.5f*inv+1e-6f)dx=0;
            if(std::abs(dy)<=.5f*inv+1e-6f)dy=0;
            out[i]=uv((x+.5f)/w+f[4]+dx*f[0]*coverage,v+dy*f[1]*coverage,int(f[8]));
        }
    }
    void lookup(int y) const {
        const Pixel* lut=soft.pixels;
        int ch=int(f[0]);
        for(int i=y*w;i<(y+1)*w;++i) {
            Pixel p=src.pixels[i],q;
            if(ch==5 || ch==6) {
                Pixel r=lut[red(p)],g=lut[green(p)],b=lut[blue(p)];
                int a=ch==6?alpha(lut[alpha(p)]):std::min(alpha(r),std::min(alpha(g),alpha(b)));
                q=pack(a,red(r),green(g),blue(b));
            } else q=lut[int(channel(p,ch))];
            if(ch<6 && f[2]==0)
                q=(q&0x00ffffffu)|(Pixel((alpha(p)*alpha(q)+127)/255)<<24);
            out[i]=mix(p,q,f[1]);
        }
    }
    void emboss(int y) const {
        auto light=[](Pixel p){return .2126*red(p)+.7152*green(p)+.0722*blue(p);};
        float v=(y+.5f)/h;
        for(int x=0;x<w;++x) {
            int i=y*w+x, a=alpha(src.pixels[i]);
            if(!a){out[i]=0;continue;}
            double base=light(src.pixels[i]);
            auto covered=[&](Pixel p){return base+(alpha(p)*(1./255.))*(light(p)-base);};
            float u=(x+.5f)/w;
            double diff=covered(uv(u+f[0],v+f[1],0))-covered(uv(u-f[0],v-f[1],0));
            int tone=int(std::clamp(127.5+diff*f[2]*.5,0.,255.)+.5);
            out[i]=pack(a,tone,tone,tone);
        }
    }
    void edge(int y) const {
        int ch=int(f[1]), dist=int(f[2]);
        int up=std::max(0,y-dist)*w, row=y*w, down=std::min(h-1,y+dist)*w;
        auto signal=[&](int i) {
            Pixel p=src.pixels[i];
            return (channel(p,ch)/255.f)*(ch==4?1.f:alpha(p)/255.f);
        };
        for(int x=0;x<w;++x) {
            int l=std::max(0,x-dist),r=std::min(w-1,x+dist);
            float nw=signal(up+l),ne=signal(up+r),sw=signal(down+l),se=signal(down+r);
            float dx=ne+2.f*signal(row+r)+se-nw-2.f*signal(row+l)-sw;
            float dy=sw+2.f*signal(down+x)+se-nw-2.f*signal(up+x)-ne;
            float e=unit(float(std::sqrt(double(dx*dx+dy*dy)))*f[0]);
            out[row+x]=pack(alpha(src.pixels[row+x]),byte(f[3]*e*255),byte(f[4]*e*255),byte(f[5]*e*255));
        }
    }
    // Match Java wrapping int arithmetic with unsigned operations, including negative seeds.
    static uint32_t hash(int x,int y,int z,uint32_t seed) {
        uint32_t v=seed^(uint32_t(x)*374761393u)^(uint32_t(y)*668265263u)^(uint32_t(z)*1442695041u);
        v=(v^(v>>13))*1274126177u;
        return v^(v>>16);
    }
    static float randomCell(int x,int y,int z,uint32_t seed) {
        return (hash(x,y,z,seed)&0x00ffffffu)/16777215.f;
    }
    static float gradientNoise(float u,float v,float t,uint32_t seed) {
        int x=int(std::floor(u)),y=int(std::floor(v)),z=int(std::floor(t));
        float dx=u-x,dy=v-y,dz=t-z;
        auto fade=[](float k){return k*k*k*(k*(k*6.f-15.f)+10.f);};
        float fx=fade(dx),fy=fade(dy);
        auto gradient=[&](int i,int j,int k) {
            int choice=hash(x+i,y+j,z+k,seed)&15;
            float a=choice<8?dx-i:dy-j;
            float b=choice<4?dy-j:choice==12 || choice==14?dx-i:dz-k;
            return ((choice&1)?-a:a)+((choice&2)?-b:b);
        };
        auto slice=[&](int k) {
            return lerp(lerp(gradient(0,0,k),gradient(1,0,k),fx),
                        lerp(gradient(0,1,k),gradient(1,1,k),fx),fy);
        };
        return unit(.5f+lerp(slice(0),slice(1),fade(dz))*.5f);
    }
    static float valueNoise(float u,float v,float t,uint32_t seed) {
        int x=int(std::floor(u)),y=int(std::floor(v)),z=int(std::floor(t));
        auto smooth=[](float k){return k*k*(3.f-2.f*k);};
        float tx=smooth(u-x),ty=smooth(v-y);
        auto slice=[&](int k) {
            return lerp(lerp(randomCell(x,y,k,seed),randomCell(x+1,y,k,seed),tx),
                        lerp(randomCell(x,y+1,k,seed),randomCell(x+1,y+1,k,seed),tx),ty);
        };
        return lerp(slice(z),slice(z+1),smooth(t-z));
    }
    int noiseChannel(float x,float y,uint32_t seed) const {
        float sum=0,total=0,amp=1,t=f[2];
        for(int j=0;j<int(f[4]);++j) {
            uint32_t s=seed+1013u*j;
            float sample=f[10]==0 ? valueNoise(x,y,t,s) :
                    f[10]==1 ? gradientNoise(x,y,t,s) :
                    randomCell(int(std::floor(x)),int(std::floor(y)),int(std::floor(f[10]==2?t*30.f:t)),s);
            sum+=sample*amp;
            total+=amp;
            amp*=f[9];
            if(amp==0)break;
            x*=2; y*=2; t*=2;
        }
        return byte(unit(((sum/total-.5f)*f[6]+.5f)*f[5])*255.f);
    }
    void noise(int y) const {
        uint32_t seed=uint32_t(int(f[3]));
        float v=f[10]==2?y+f[8]:(y+.5f)*f[1]/h+f[8];
        for(int x=0;x<w;++x) {
            float u=f[10]==2?x+f[7]:(x+.5f)*f[0]/w+f[7];
            int r=noiseChannel(u,v,seed),g=r,b=r;
            if(f[11]!=0){g=noiseChannel(u,v,seed+15731);b=noiseChannel(u,v,seed+789221);}
            out[y*w+x]=pack(255,r,g,b);
        }
    }

    // Two horizontal tiles and two shuffles on the same opaque source. Keep the
    // half-texel convention and byte rounding, including odd output dimensions.
    void split(int y) const {
        float v=((y+.5f)/h)*h-.5f;
        int top=int(std::floor(v));
        float fy=v-top;
        int a=std::clamp(top,0,h-1)*w, b=std::clamp(top+1,0,h-1)*w;
        auto component=[&](float u,int shift) {
            float x=unit(u)*w-.5f;
            int left=int(std::floor(x));
            float fx=x-left;
            int l=std::clamp(left,0,w-1),r=std::clamp(left+1,0,w-1);
            auto row=[&](int base) {
                return byte(lerp((src.pixels[base+l]>>shift)&255u,(src.pixels[base+r]>>shift)&255u,fx));
            };
            int first=row(a);
            return fy==0 || a==b ? first : byte(lerp(first,row(b),fy));
        };
        for(int x=0;x<w;++x) {
            int i=y*w+x;
            float u=(x+.5f)/w;
            out[i]=pack(255,component(u+f[0],16),green(src.pixels[i]),component(u+f[1],0));
        }
    }

    // Keep straight-alpha color math and byte rounding identical to TopRaster and EditColor.
    void balance(int y) const {
        for(int i=y*w;i<(y+1)*w;++i) {
            Pixel p=src.pixels[i];
            if(!alpha(p)) continue;
            const float shift=f[luma(p)];
            float r=red(p)*f[256]*f[259]+shift;
            float g=green(p)*f[257]*f[259]+shift;
            float b=blue(p)*f[258]*f[259]+shift;
            if(f[260]!=0) {
                float chroma=unit((std::max(r,std::max(g,b))-std::min(r,std::min(g,b)))/255);
                float mid=(54*r+183*g+19*b)/256;
                float lift=f[260]*(1-.82f*chroma);
                r+=(r-mid)*lift; g+=(g-mid)*lift; b+=(b-mid)*lift;
            }
            out[i]=pack(alpha(p),byte(r),byte(g),byte(b));
        }
    }

    void bloom(int y) const {
        constexpr float inv=1.f/255.f;
        int mode=int(f[0]);
        for(int i=y*w;i<(y+1)*w;++i) {
            Pixel p=src.pixels[i], q=soft.pixels?soft.pixels[i]:p;
            float t=alpha(q)*inv;
            float amount=unit(lerp(t,t*t*(3-2*t),f[2])*f[1]);
            if(mode==5) {
                out[i]=pack(255,byte(red(q)*amount),byte(green(q)*amount),byte(blue(q)*amount));
                continue;
            }
            const int emit=byte(amount*255);
            if(mode==2) { out[i]=(q&0x00ffffffu)|(Pixel(emit)<<24); continue; }
            if(f[3]!=1) {
                auto gain=[&](int c){ return byte(unit(c*inv*f[3])*255.f); };
                p=pack(alpha(p),gain(red(p)),gain(green(p)),gain(blue(p)));
            }
            if(!emit) { out[i]=p; continue; }
            const float a=emit*inv, back=alpha(p)*inv, left=back*(1-a), total=a+left;
            auto composite=[&](int base,int top){
                int mixed=mode==0?std::min(255,base+top):255-((255-base)*(255-top)+127)/255;
                return byte((lerp(top,mixed,back)*a+base*left)/total);
            };
            out[i]=pack(byte(total*255),composite(red(p),red(q)),composite(green(p),green(q)),
                        composite(blue(p),blue(q)));
        }
    }

    static float mirror(float v,int n) {
        if(n<=1) return 0;
        float limit=n-1;
        if(v>=0 && v<=limit) return v;
        float m=std::fmod(std::abs(v),2*limit);
        return m>limit ? limit*2-m : m;
    }
    Pixel mirrored(float x,float y) const {
        return src.sample(mirror(x,w),mirror(y,h));
    }
    void slits(int y) const {
        const float ry=y-f[1];
        const int center=int(f[5]);
        if(f[3]==0) {
            int band=int(std::floor(std::clamp(ry*f[2]*f[4],-f[5],f[5])));
            float delta;
            std::memcpy(&delta,soft.pixels+center+band,sizeof(delta));
            const Pixel *line=src.pixels+y*w;
            for(int x=0;x<w;++x) {
                float u=mirror(x+f[2]*delta,w);
                int left=int(u);
                out[y*w+x]=u==left?line[left]:mix(line[left],line[left+1],u-left);
            }
            return;
        }
        for(int x=0;x<w;++x) {
            float v=ry*f[2]-(x-f[0])*f[3];
            int band=int(std::floor(std::clamp(v*f[4],-f[5],f[5])));
            float delta;
            std::memcpy(&delta,soft.pixels+center+band,sizeof(delta));
            out[y*w+x]=delta==0?src.pixels[y*w+x]:mirrored(x+f[2]*delta,y+f[3]*delta);
        }
    }
    void shake(int y) const {
        float tx=f[0]+(y-f[3])*f[5],ty=f[1]+(y-f[3])*f[7];
        for(int x=0;x<w;++x) {
            out[y*w+x]=mirrored(tx+(x-f[2])*f[4],ty+(x-f[2])*f[6]);
        }
    }
    int tap(float x,float y,int shift,int base) const {
        x=mirror(x,w); y=mirror(y,h);
        int a=int(x),b=int(y),i=b*w+a,j=a+1==w?i:i+1,k=b+1==h?0:w;
        float fx=x-a,fy=y-b;
        Pixel l=src.pixels[i],r=src.pixels[j],u=src.pixels[i+k],v=src.pixels[j+k];
        if(alpha(l&r&u&v)==255) {
            auto line=[&](Pixel p,Pixel q) {
                return byte(lerp((p>>shift)&255,(q>>shift)&255,fx));
            };
            return fy==0?line(l,r):byte(lerp(line(l,r),line(u,v),fy));
        }
        Pixel p=mix(mix(l,r,fx),mix(u,v,fx),fy);
        return byte(base+(int((p>>shift)&255)-base)*alpha(p)/255.f);
    }
    void rgbChannels(int y) const {
        for(int x=0;x<w;++x) {
            int i=y*w+x;
            Pixel p=src.pixels[i];
            out[i]=pack(alpha(p),tap(x-f[0],y-f[1],16,red(p)),green(p),tap(x+f[0],y+f[1],0,blue(p)));
        }
    }
    void exposure(int y) const {
        const Pixel *lut=soft.pixels;
        for(int i=y*w;i<(y+1)*w;++i) {
            Pixel p=src.pixels[i];
            out[i]=(p&0xff000000u)|(lut[red(p)]&0xff0000u)|(lut[green(p)]&0xff00u)|(lut[blue(p)]&255u);
        }
    }

    bool opaqueBox=false;
    template<int TAPS> void boxRgb(int y,const int *offset,bool vertical,int radius) const {
        // Packed red/blue sums fit in two independent 16-bit lanes (9 * 255).
        // Clamp just the border. Interior taps have constant offsets within a row.
        auto pixel=[&](int x,bool border) {
            unsigned rb=0, g=0;
            for(int j=0;j<TAPS;++j) {
                Pixel p=border?src.pixels[y*w+std::clamp(x+offset[j],0,w-1)]:
                               src.pixels[x+offset[j]];
                rb+=p&0xff00ff; g+=green(p);
            }
            out[y*w+x]=pack(255,((rb>>16)+TAPS/2)/TAPS,(g+TAPS/2)/TAPS,((rb&65535)+TAPS/2)/TAPS);
        };
        int start=vertical?0:std::min(radius,w);
        int end=vertical?w:std::max(start,w-radius);
        for(int x=0;x<start;++x) pixel(x,true);
        int positions[TAPS];
        for(int t=0;t<TAPS;++t) positions[t]=offset[t]+(vertical?0:y*w);
        const int* original=offset;
        offset=positions;
        for(int x=start;x<end;++x) pixel(x,false);
        offset=original;
        for(int x=end;x<w;++x) pixel(x,true);
    }

    void box(int y) const {
        // TopEffects uses all taps for radii up to 4, then nine uniformly spaced taps.
        // An odd tap count and integral alpha weights preserve every rounding decision.
        const bool vertical=f[0]!=0;
        const int radius=int(f[1]), n=radius<=4?radius*2+1:9;
        int offset[9];
        for(int i=0;i<n;++i) {
            int d=i-n/2;
            int delta=radius<=4 ? d : ((std::abs(d)*radius+2)/4)*(d<0?-1:1);
            offset[i]=vertical ? std::clamp(y+delta,0,h-1)*w : delta;
        }
        if(opaqueBox) {
            switch(n) {
                case 3: return boxRgb<3>(y,offset,vertical,radius);
                case 5: return boxRgb<5>(y,offset,vertical,radius);
                case 7: return boxRgb<7>(y,offset,vertical,radius);
                default: return boxRgb<9>(y,offset,vertical,radius);
            }
        }
        for(int x=0;x<w;++x) {
            int sum=0,r=0,g=0,b=0;
            for(int j=0;j<n;++j) {
                Pixel p=src.pixels[vertical ? offset[j]+x : y*w+std::clamp(x+offset[j],0,w-1)];
                int a=alpha(p);
                sum+=a; r+=a*red(p); g+=a*green(p); b+=a*blue(p);
            }
            out[y*w+x]=sum==0 ? 0 : pack((sum+n/2)/n,(r+sum/2)/sum,(g+sum/2)/sum,(b+sum/2)/sum);
        }
    }

    void threshold(int y) const {
        const float span=(f[0]+f[1])-f[0];
        for(int i=y*w;i<(y+1)*w;++i) {
            Pixel p=src.pixels[i];
            float t=(.2126f*red(p)+.7152f*green(p)+.0722f*blue(p))*(1.f/255.f);
            float a=span<=0 ? (t>f[0]?1.f:0.f) : unit((t-f[0])/span);
            out[i]=(p&0x00ffffffu)|(Pixel(byte(alpha(p)*(a*a*(3.f-2.f*a))))<<24);
        }
    }

    void rows(int op,int start,int end) const {
        for(int y=start;y<end;++y) switch(op) {
            case 1: lens(y); break;
            case 2: motion(y); break;
            case 3: camera(y); break;
            case 4: for(int i=y*w;i<(y+1)*w;++i) out[i]=hsv(src.pixels[i]); break;
            case 5: cleanup(y); break;
            case 6: sharpen(y); break;
            case 7: sweep(y); break;
            case 8: tile(y); break;
            case 9: displace(y); break;
            case 10: lookup(y); break;
            case 11: emboss(y); break;
            case 12: edge(y); break;
            case 13: noise(y); break;
            case 14: split(y); break;
            case 15: balance(y); break;
            case 16: bloom(y); break;
            case 17: slits(y); break;
            case 18: shake(y); break;
            case 19: rgbChannels(y); break;
            case 20: exposure(y); break;
            case 21: box(y); break;
            case 22: for(int i=y*w;i<(y+1)*w;++i) out[i]=mix(src.pixels[i],soft.pixels[i],f[0]); break;
            case 23: threshold(y); break;
        }
    }
};
} // namespace tsfx

#include <condition_variable>
#include <mutex>
#include <thread>

namespace tsfx {
// Split heavy frames into small strips. Fast and efficiency cores claim work at
// their own rate, so a slow core no longer sets the time for a fixed third of a frame.
struct Slices {
    const Kernel& kernel;
    int op, stride;
    std::atomic<int> next{0};
    void draw() {
        for(;;) {
            int y=next.fetch_add(stride,std::memory_order_relaxed);
            if(y>=kernel.h) break;
            kernel.rows(op,y,std::min(kernel.h,y+stride));
        }
    }
};

// Sleeping helpers shared by all preview and export jobs. Workers only touch
// disjoint rows of native memory. No JNI calls, Java references or per-frame thread
// creation. If another job owns the helpers, the calling thread proceeds on its own.
class Helper {
    std::mutex lock;
    std::condition_variable wake;
    Slices* job=nullptr;
    bool stop=false;
    std::thread worker;
    void run() {
        std::unique_lock<std::mutex> guard(lock);
        for (;;) {
            wake.wait(guard,[this]{return job || stop;});
            if (stop) return;
            job->draw();
            job=nullptr;
            wake.notify_one();
        }
    }
public:
    Helper() : worker(&Helper::run,this) {}
    ~Helper() {
        {
            std::lock_guard<std::mutex> guard(lock);
            stop=true;
            wake.notify_one();
        }
        worker.join();
    }
    void submit(Slices& slices) {
        std::lock_guard<std::mutex> guard(lock);
        job=&slices;
        wake.notify_one();
    }
    void finish() {
        std::unique_lock<std::mutex> guard(lock);
        wake.wait(guard,[this]{return !job;});
    }
};

inline void render(const Kernel& k,int op) {
    static const unsigned cores=std::thread::hardware_concurrency();
    static std::mutex pool;
    if (cores>=3 && k.h>=12 && k.w*k.h>=65536) {
        std::unique_lock<std::mutex> owner(pool,std::try_to_lock);
        if (owner) {
            Helper *helpers=nullptr;
            try {
                static std::unique_ptr<Helper[]> team(new Helper[cores>=8 ? 4 : cores>=4 ? 2 : 1]);
                helpers=team.get();
            } catch (...) {
                // Low process/thread limit. Single-threaded rendering remains valid.
            }
            if (helpers) {
                const int count=cores>=8 && k.w*k.h>=230400 ? 4 : cores>=4 ? 2 : 1;
                Slices slices{k,op,std::max(1,std::min(k.h/12,16384/k.w))};
                for(int i=0;i<count;++i) helpers[i].submit(slices);
                slices.draw();
                for(int i=0;i<count;++i) helpers[i].finish();
                return;
            }
        }
    }
    k.rows(op,0,k.h);
}

// Validate every dimension, offset and variable-sized coefficient list before
// acquiring array elements. Only single-pixel operations and generators may be in place.
inline bool valid(int op, const float* f, int n) {
    for(int i=0;i<n;++i) if(!std::isfinite(f[i]) || std::abs(f[i])>1e7f) return false;
    switch(op) {
        case 1: return n==10 && f[4]>0 &&
                2.f*(1.f+std::max(std::abs(f[2]),std::abs(f[3])))/f[4]<=4096.f;
        case 2: return n>=8 && f[3]>=2 && f[3]<=24 && n==4+2*int(f[3]);
        case 3: return n==6 && f[2]>=1.f;
        case 4: return n==6;
        case 5:
            if(n!=262 || f[3]<1 || f[3]>32768 || f[6]!=128) return false;
            for(int i=6;i<n;++i) if(f[i]<0 || f[i]>128) return false;
            return true;
        case 6: return n==3 && f[1]>=1 && f[1]<=32768;
        case 7: return n==2 && f[1]>=0 && f[1]<=4096;
        case 8: return n==7;
        case 9: return n==9;
        case 10: return n==3 && f[0]>=1 && f[0]<=6;
        case 11: return n==3;
        case 12: return n==6 && f[2]>=1 && f[2]<=128;
        case 13: return n==12 && f[4]>=1 && f[4]<=8 && f[9]>=0 && f[9]<=4 &&
                std::abs(f[7])<=1e4f && std::abs(f[8])<=1e4f &&
                (f[10]==0 || f[10]==1 || f[10]==3 || (f[10]==2 && std::abs(f[2])<=500000.f));
        case 14: return n==2;
        case 15: return n==261;
        case 16: return n==4 && (f[0]==0 || f[0]==1 || f[0]==2 || f[0]==5);
        case 17: return n==6 && f[5]>=1 && f[5]<=4096 && f[5]==int(f[5]);
        case 18: return n==8;
        case 19: return n==2;
        case 20: return n==0;
        case 21: return n==2 && f[1]>=1 && f[1]<=32768;
        case 22: return n==1;
        case 23: return n==2;
        default: return false;
    }
}
} // namespace tsfx

extern "C" JNIEXPORT jboolean JNICALL
Java_com_nodeframe_mobile_NativeRaster_filterNative(JNIEnv* env, jclass, jint op, jintArray src,
        jintArray dst, jint w, jint h, jintArray extra, jfloatArray parameters) {
    const bool inPlace=op==4 || op==10 || op==13
            || op==15 || op==16 || op==20 || op==22 || op==23;
    if (!src || !dst || !parameters || w<1 || h<1 || w>32768 || h>32768 ||
            env->GetArrayLength(src)!=w*h || env->GetArrayLength(dst)!=w*h ||
            (env->IsSameObject(src,dst)==JNI_TRUE)!=inPlace) return false;
    float f[262];
    int n=env->GetArrayLength(parameters);
    if (n>262) return false;
    if(n) env->GetFloatArrayRegion(parameters,0,n,f);
    if (env->ExceptionCheck() || !tsfx::valid(op,f,n)) return false;
    int sw=0,sh=0;
    if(op==17 || op==20 || op==22 || (op==16 && f[0]!=2 && f[0]!=5)) {
        sw=op==17?2*int(f[5])+1:op==20?256:w;
        sh=(op==16 || op==22)?h:1;
        if(!extra || env->GetArrayLength(extra)!=sw*sh || env->IsSameObject(extra,dst))return false;
    } else if (op==9 || op==10) {
        sw=op==9?w:256; sh=op==9?h:1;
        if(!extra || env->GetArrayLength(extra)!=sw*sh || env->IsSameObject(extra,dst))return false;
    } else if (op==5 && f[2]!=0) {
        sw=int(f[4]); sh=int(f[5]);
        if (!extra || sw<1 || sh<1 || sw>640 || sh>640 || env->GetArrayLength(extra)!=sw*sh)
            return false;
    }
    jint *input=env->GetIntArrayElements(src,nullptr);
    if(!input) return false;
    // On Android, intermediate bitmap writes round through premultiplied alpha.
    // Skip fusion if any pixel could be affected by that conversion.
    if(op==14 && std::any_of(input,input+w*h,[](jint p){return (uint32_t(p)>>24)!=255;})) {
        env->ReleaseIntArrayElements(src,input,JNI_ABORT);
        return false;
    }
    jint *target=inPlace ? input : env->GetIntArrayElements(dst,nullptr);
    jint *soft=target && sw ? env->GetIntArrayElements(extra,nullptr) : nullptr;
    bool ok=target && (!sw || soft);
    if (ok) {
        using namespace tsfx;
        Kernel kernel{{reinterpret_cast<const Pixel*>(input),w,h},
                      {reinterpret_cast<const Pixel*>(soft),sw,sh},
                      reinterpret_cast<Pixel*>(target),f,w,h};
        // A 3x3 cleanup filter reuses the same luminance up to nine times.
        std::unique_ptr<uint8_t[]> lightness;
        if(op==5 && (f[0]>0 || f[1]>0)) {
            lightness.reset(new(std::nothrow) uint8_t[w*h]);
            if(lightness) {
                for(int i=0;i<w*h;++i) lightness[i]=uint8_t(luma(input[i]));
                kernel.lightness=lightness.get();
            }
        }
        std::unique_ptr<uint16_t[]> table;
        if(op==2 && (f[0]==0 || f[0]==1)) {
            int taps=int(f[3]);
            const float *a=f+4,*b=a+taps;
            // A zoom has no rotation. Reject any other matrix layout here.
            if(f[0]==0 || std::all_of(b,b+taps,[](float z){return z==0;})) {
                table.reset(new(std::nothrow) uint16_t[w*taps]);
                if(table) {
                    for(int x=0;x<w;++x) for(int i=0;i<taps;++i) {
                        float u=f[0]==0 ? x+a[i] : f[1]+a[i]*(x-f[1]);
                        table[x*taps+i]=uint16_t(double(std::clamp(u,0.f,float(w-1)))+.5);
                    }
                    kernel.columns=table.get();
                }
            }
        }
        if(op==17) {
            for(int i=0;i<sw;++i) {
                float v;
                std::memcpy(&v,soft+i,sizeof(v));
                if(!std::isfinite(v) || std::abs(v)>1e7f) {ok=false; break;}
            }
        }
        if(op==21)
            kernel.opaqueBox=std::all_of(input,input+w*h,[](jint p){return alpha(p)==255;});
        if(ok) render(kernel,op);
    }
    if (soft) env->ReleaseIntArrayElements(extra,soft,JNI_ABORT);
    if (target && !inPlace) env->ReleaseIntArrayElements(dst,target,ok ? 0 : JNI_ABORT);
    env->ReleaseIntArrayElements(src,input,inPlace && ok ? 0 : JNI_ABORT);
    return ok;
}
