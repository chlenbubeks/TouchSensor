// Host-only adapter for the JVM fixtures in tools/export-check.
// Android bitmaps use premultiplied RGBA and sometimes have padded scanlines.
#pragma once
#include <jni.h>
#include <cstdio>
#include <cstdint>
#include <cstdlib>
#include <vector>
#include <algorithm>
#define ANDROID_LOG_WARN 0
#define __android_log_print(priority,tag,...) std::fprintf(stderr,__VA_ARGS__)
static constexpr uint32_t ANDROID_BITMAP_FORMAT_RGBA_8888 = 1;
struct AndroidBitmapInfo { uint32_t width, height, stride, format; };
static int AndroidBitmap_getInfo(JNIEnv* e, jobject bitmap, AndroidBitmapInfo* b) {
    jclass c=e->GetObjectClass(bitmap);
    b->width=e->GetIntField(bitmap,e->GetFieldID(c,"width","I"));
    b->height=e->GetIntField(bitmap,e->GetFieldID(c,"height","I"));
    b->stride=4*b->width+16;
    b->format=ANDROID_BITMAP_FORMAT_RGBA_8888;
    e->DeleteLocalRef(c);
    return 0;
}
namespace host {
static thread_local std::vector<uint8_t> rgba, initial;
static thread_local std::vector<jint> javaPixels;
static thread_local jintArray backing;
static thread_local AndroidBitmapInfo info;
}
static int AndroidBitmap_lockPixels(JNIEnv* e,jobject bitmap,void** data) {
    using namespace host;
    if(backing) std::abort();
    AndroidBitmap_getInfo(e,bitmap,&info);
    auto w=info.width, h=info.height;
    jclass c=e->GetObjectClass(bitmap);
    backing=static_cast<jintArray>(e->GetObjectField(bitmap,e->GetFieldID(c,"pixels","[I")));
    e->DeleteLocalRef(c);
    javaPixels.resize(w*h);
    e->GetIntArrayRegion(backing,0,w*h,javaPixels.data());
    rgba.assign(h*info.stride,177);
    for(uint32_t y=0;y<h;y++) for(uint32_t x=0;x<w;x++) {
        uint32_t v=javaPixels[y*w+x], a=v>>24;
        uint8_t* out=&rgba[info.stride*y+4*x];
        for(int k=0;k<3;k++) out[k]=(((v>>(16-k*8))&255)*a+127)/255;
        out[3]=a;
    }
    initial=rgba;
    *data=rgba.data();
    return 0;
}
static int AndroidBitmap_unlockPixels(JNIEnv* e,jobject bitmap) {
    using namespace host;
    auto w=info.width,h=info.height;
    for(uint32_t y=0;y<h;y++) {
        for(uint32_t i=4*w;i<info.stride;i++) if(rgba[y*info.stride+i]!=177) std::abort();
        for(uint32_t x=0;x<w;x++) {
            const uint8_t* s=&rgba[y*info.stride+4*x];
            uint32_t a=s[3], v=a<<24;
            for(int k=0;k<3 && a;k++) v|=std::min(255u,(s[k]*255u+a/2)/a)<<(16-k*8);
            javaPixels[y*w+x]=static_cast<jint>(v);
        }
    }
    // Reading an Android bitmap never writes the (rounded) straight alpha
    // representation back to the source, including failed AUTO eligibility checks.
    if(initial!=rgba) e->SetIntArrayRegion(backing,0,w*h,javaPixels.data());
    e->DeleteLocalRef(backing);
    backing=nullptr;
    return 0;
}
