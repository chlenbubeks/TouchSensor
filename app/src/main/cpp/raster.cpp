#include <cstdint>
#include <algorithm>
#include <vector>
#include <cmath>
#if defined(__ANDROID__) || defined(TS_HOST_JNI)
#include <jni.h>
#endif

namespace {
int edge(int i,int n,int mode) {
    if(mode==0) return std::clamp(i,0,n-1);
    if(mode==3) return i<0 || i>=n ? -1:i;
    int span=mode==2 ? n*2:n;
    i%=span;
    if(i<0) i+=span;
    return i>=n?span-i-1:i;
}
uint32_t nearest(float value) {
    // Math.round(float) rounds ties toward positive infinity without a
    // preliminary rounded float addition.
    return uint32_t(std::min(255.0, std::floor(double(value)+.5)));
}
void axis(const uint32_t* src, uint32_t* dst, int w, int h, bool vertical,
          const int* offset,const float* wt,float total,int mode) {
    const int n=vertical?h:w;
    std::vector<int> positions(n*9);
    for(int i=0;i<n;i++) for(int k=0;k<9;k++) {
        int j=edge(i+offset[k],n,mode);
        positions[9*i+k]=j<0?-1:j*(vertical?w:1);
    }
    // Row-major writes on both axes, with no divisions or border branches
    // in the tap loop for non-transparent edge modes.
    for(int y=0;y<h;y++) {
        for(int x=0;x<w;x++) {
            const uint32_t* line=src+(vertical?x:y*w);
            const int* idx=&positions[(vertical?y:x)*9];
            float a=0,r=0,g=0,b=0;
            for(int k=0;k<9;k++) {
                if(mode==3 && idx[k]<0) continue;
                uint32_t c=line[idx[k]];
                float weight=float(c>>24)*wt[k];
                a+=weight;
                r+=float((c>>16)&255)*weight;
                g+=float((c>>8)&255)*weight;
                b+=float(c&255)*weight;
            }
            *dst++ = a==0 ? 0 : (nearest(a/total)<<24)|(nearest(r/a)<<16)|(nearest(g/a)<<8)|nearest(b/a);
        }
    }
}
}
#if defined(__ANDROID__) || defined(TS_HOST_JNI)
extern "C" JNIEXPORT jboolean JNICALL
Java_com_nodeframe_mobile_NativeRaster_axisNative(JNIEnv* e,jclass,jintArray src,jintArray dst,
                 jint w,jint h,jboolean vertical,jintArray offsets,jfloatArray weights,jfloat total,jint mode) {
    if(w<=0 || h<=0 || w>32768 || h>32768 || mode<0 || mode>3 || total<=0 ||
       e->GetArrayLength(src)<w*h || e->GetArrayLength(dst)<w*h ||
       e->GetArrayLength(offsets)!=9 || e->GetArrayLength(weights)!=9) return false;
    int off[9]; float wt[9];
    e->GetIntArrayRegion(offsets,0,9,off);
    e->GetFloatArrayRegion(weights,0,9,wt);
    jint* input=e->GetIntArrayElements(src,nullptr);
    if(!input) return false;
    jint* output=e->GetIntArrayElements(dst,nullptr);
    bool ok=output!=nullptr;
    if(output) {
        try {
            axis(reinterpret_cast<const uint32_t*>(input),reinterpret_cast<uint32_t*>(output),w,h,
                 vertical,off,wt,total,mode);
        } catch(...) {ok=false;}
        e->ReleaseIntArrayElements(dst,output,ok?0:JNI_ABORT);
    }
    e->ReleaseIntArrayElements(src,input,JNI_ABORT);
    return ok;
}
#endif
#if defined(__ANDROID__) || defined(TS_HOST_JNI)
namespace {
inline float interpolate(float a,float b,float x) { return a+(b-a)*x; }
inline uint32_t colorCode(float v) {
    if (!(v > 0.f)) return 0;
    return v>=1.f ? 255u : nearest(255.f*v);
}
inline uint32_t gradeCube(const float* data, int size, const float* axes, int r, int g, int b, float amount) {
    float x=axes[r], y=axes[256+g], z=axes[512+b];
    int ix=std::min(size-2,int(x)), iy=std::min(size-2,int(y)), iz=std::min(size-2,int(z));
    x-=ix; y-=iy; z-=iz;
    const int dy=size*3, dz=size*dy;
    const float* p=data+3*(ix+size*(iy+size*iz));
    uint32_t color=0;
    for(int c=0;c<3;c++,p++) {
        const float* q=p+dz;
        float lo=interpolate(interpolate(p[0],p[3],x),interpolate(p[dy],p[dy+3],x),y);
        float hi=interpolate(interpolate(q[0],q[3],x),interpolate(q[dy],q[dy+3],x),y);
        float raw=float(c==0?r:c==1?g:b);
        color=(color<<8)|colorCode(interpolate(raw/255.f,interpolate(lo,hi,z),amount));
    }
    return color;
}
}
extern "C" JNIEXPORT jboolean JNICALL
Java_com_nodeframe_mobile_NativeRaster_gradeNative(JNIEnv* e,jclass,jintArray target,jint count,
                         jintArray table,jfloatArray axes,jfloatArray lut,jint size,jfloat mix) {
    if (count<1 || e->GetArrayLength(target)<count || e->GetArrayLength(table)!=768) return false;
    if (size && (size<2 || size>65 || !axes || !lut || e->GetArrayLength(axes)!=768 ||
                 e->GetArrayLength(lut)!=3*size*size*size)) return false;
    int curves[768];
    float domain[768];
    e->GetIntArrayRegion(table,0,768,curves);
    for (int c:curves) if(c<0 || c>255) return false;
    if(size) {
        e->GetFloatArrayRegion(axes,0,768,domain);
        for (float v:domain) if(!(v>=0 && v<=size-1)) return false;
    }
    jfloat* data=size?e->GetFloatArrayElements(lut,nullptr):nullptr;
    if (size && !data) return false;
    jint* pixels=e->GetIntArrayElements(target,nullptr);
    if(pixels) {
        for (int i=0;i<count;i++) {
            uint32_t p=uint32_t(pixels[i]);
            int r=curves[(p>>16)&255],g=curves[256+((p>>8)&255)],b=curves[512+(p&255)];
            uint32_t rgb=size?gradeCube(data,size,domain,r,g,b,mix):uint32_t((r<<16)|(g<<8)|b);
            pixels[i]=jint((p&0xff000000u)|rgb);
        }
        e->ReleaseIntArrayElements(target,pixels,0);
    }
    if(data) e->ReleaseFloatArrayElements(lut,data,JNI_ABORT);
    return pixels!=nullptr;
}
#endif

#if defined(__ANDROID__) || defined(TS_HOST_JNI)
#include "raster_effects.h"
#endif
