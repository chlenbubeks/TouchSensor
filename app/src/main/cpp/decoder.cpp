#define _FILE_OFFSET_BITS 64
#ifdef TS_HOST_JNI
#include "host-bitmap.h"
#elif defined(__ANDROID__)
#include <android/bitmap.h>
#include <jni.h>
#endif
#include <unistd.h>
#include <sys/stat.h>
#include <algorithm>
#include <cmath>
#include <memory>
#include <new>
#include <limits>
#include <vector>
extern "C" {
#include <libavformat/avformat.h>
#include <libavcodec/avcodec.h>
#include <libavutil/display.h>
#include <libavutil/imgutils.h>
#include <libavutil/pixdesc.h>
#include <cstring>
#include <libswscale/swscale.h>
#include <libavutil/opt.h>
#include <libswresample/swresample.h>
}

// A reader owns one seekable slice. No file names, network protocols or external
// URLs are ever passed to the demuxer. pread keeps the provider's cursor intact.
namespace {
struct Reader {
    int fd = -1, stream = -1, turns = 0;
    int64_t base = 0, length = 0, offset = 0, start = 0, duration = 0;
    double fps = 30;
    AVIOContext* io = nullptr;
    AVFormatContext* file = nullptr;
    AVCodecContext* decoder = nullptr;
    AVPacket* packet = av_packet_alloc();
    AVFrame *lo = av_frame_alloc(), *hi = av_frame_alloc(), *next = av_frame_alloc();
    SwsContext* sws = nullptr;
    uint8_t* rgba = nullptr;
    unsigned capacity = 0;
    int64_t before = AV_NOPTS_VALUE, after = AV_NOPTS_VALUE;
    bool draining = false;
    // IDs describe actual decoded pictures, independent of requested playhead
    // time or nominal frame rate. A seek never reuses an old picture ID.
    uint64_t sequence=0, loId=0, hiId=0;

    ~Reader() {
        av_free(rgba);
        sws_freeContext(sws);
        av_frame_free(&lo); av_frame_free(&hi); av_frame_free(&next);
        av_packet_free(&packet);
        avcodec_free_context(&decoder);
        avformat_close_input(&file);
        if (io) av_freep(&io->buffer);
        avio_context_free(&io);
        if (fd >= 0) close(fd);
    }
    static int read(void* opaque, uint8_t* dst, int size) {
        auto& r = *static_cast<Reader*>(opaque);
        if (r.offset >= r.length) return AVERROR_EOF;
        ssize_t n;
        do {
            n = pread64(r.fd, dst, std::min<int64_t>(size, r.length - r.offset), r.base + r.offset);
        } while (n < 0 && errno == EINTR);
        if (n <= 0) return n ? AVERROR(errno) : AVERROR_EOF;
        r.offset += n;
        return int(n);
    }
    static int64_t seek(void* opaque, int64_t pos, int whence) {
        auto& r = *static_cast<Reader*>(opaque);
        whence &= ~AVSEEK_FORCE;
        if (whence == AVSEEK_SIZE) return r.length;
        int64_t origin = whence == SEEK_SET ? 0 : whence == SEEK_CUR ? r.offset :
                         whence == SEEK_END ? r.length : -1;
        if (origin < 0 || pos < -origin || pos > r.length - origin) return AVERROR(EINVAL);
        return r.offset = origin + pos;
    }
    bool openContainer(int source, int64_t pos, int64_t bytes) {
        fd = dup(source);
        if (fd < 0 || pos < 0 || !packet || !lo || !hi || !next) return false;
        struct stat64 st{};
        if (fstat64(fd, &st) || !S_ISREG(st.st_mode) || pos >= st.st_size) return false;
        base = pos;
        length = bytes < 0 ? st.st_size - pos : std::min<int64_t>(bytes, st.st_size - pos);
        auto buffer = static_cast<uint8_t*>(av_malloc(65536));
        if (!buffer) return false;
        io = avio_alloc_context(buffer, 65536, 0, this, read, nullptr, seek);
        if (!io) { av_free(buffer); return false; }
        file = avformat_alloc_context();
        if (!file) return false;
        file->pb = io;
        file->flags |= AVFMT_FLAG_CUSTOM_IO;
        file->max_streams = 128;
        file->max_analyze_duration = 5000000;
        file->probesize = 8 << 20;
        if (avformat_open_input(&file, nullptr, nullptr, nullptr) < 0 ||
            avformat_find_stream_info(file, nullptr) < 0) return false;
        return true;
    }
    bool openFile(int source, int64_t pos, int64_t bytes) {
        if (!openContainer(source,pos,bytes)) return false;
        const AVCodec* codec = nullptr;
        stream = av_find_best_stream(file, AVMEDIA_TYPE_VIDEO, -1, -1, &codec, 0);
        if (stream < 0 || !codec) return false;
        AVStream* stv = file->streams[stream];
        auto* p = stv->codecpar;
        if (p->width < 1 || p->height < 1 || p->width > 8192 || p->height > 8192 ||
            int64_t(p->width) * p->height > 33554432) return false;
        decoder = avcodec_alloc_context3(codec);
        if (!decoder || avcodec_parameters_to_context(decoder, p) < 0) return false;
        decoder->thread_count = 2;
        decoder->max_pixels = 33554432;
        if (avcodec_open2(decoder, codec, nullptr) < 0) return false;
        start = stv->start_time == AV_NOPTS_VALUE ? 0 : stv->start_time;
        duration = stv->duration > 0 ? av_rescale_q(stv->duration, stv->time_base, {1,1000})
                                      : file->duration > 0 ? file->duration / 1000 : 0;
        double rate = av_q2d(av_guess_frame_rate(file, stv, nullptr));
        if (std::isfinite(rate) && rate > 0 && rate <= 1000) fps = rate;
        auto* display = av_packet_side_data_get(p->coded_side_data, p->nb_coded_side_data,
                                               AV_PKT_DATA_DISPLAYMATRIX);
        if (display && display->size >= 9 * sizeof(int32_t)) {
            double degrees = -av_display_rotation_get(reinterpret_cast<int32_t*>(display->data));
            if (std::isfinite(degrees)) turns = (int(std::round(degrees / 90)) + 4) % 4;
        }
        return true;
    }

    int decode() {
        for (int tries = 0; tries < 32768; ++tries) {
            int status = avcodec_receive_frame(decoder, next);
            if (status != AVERROR(EAGAIN)) return status;
            if (draining) return AVERROR_EOF;
            status = av_read_frame(file, packet);
            if (status == AVERROR_EOF) {
                draining = true;
                if ((status = avcodec_send_packet(decoder, nullptr)) < 0) return status;
                continue;
            }
            if (status < 0) return status;
            if (packet->stream_index == stream) status = avcodec_send_packet(decoder, packet);
            av_packet_unref(packet);
            if (status < 0) return status;
        }
        return AVERROR_INVALIDDATA;
    }

    bool seekTo(int64_t us) {
        auto timeBase = file->streams[stream]->time_base;
        int64_t delta = av_rescale_q_rnd(us, {1,1000000}, timeBase, AV_ROUND_DOWN);
        if (delta < 0 || start > INT64_MAX - delta ||
            av_seek_frame(file, stream, start + delta, AVSEEK_FLAG_BACKWARD) < 0) return false;
        avcodec_flush_buffers(decoder);
        av_frame_unref(lo); av_frame_unref(hi);
        before = after = AV_NOPTS_VALUE;
        loId=hiId=0;
        draining = false;
        return true;
    }

    // A MOV/MP4 index can be ordered by decode time. A backward seek then
    // starts at an open GOP whose first displayable picture is too late.
    // Require a bracket in presentation time and back up further if needed.
    AVFrame* closest(int64_t us) {
        if (us < 0 || us > 1000000000000000LL) return nullptr;
        bool reposition=(after != AV_NOPTS_VALUE && us < (before == AV_NOPTS_VALUE ? after : before))
                || us - (after == AV_NOPTS_VALUE ? 0 : after) > 1000000;
        int64_t anchor=us;
        for (int attempt=0; attempt<4; ++attempt) {
            if (reposition && !seekTo(anchor)) return nullptr;
            AVFrame* selected=readThrough(us);
            if (!selected || !reposition || anchor==0 || before!=AV_NOPTS_VALUE || after<=us)
                return selected;
            int64_t back = std::max<int64_t>(int64_t(1000000) << (2*attempt), after-us);
            anchor=std::max<int64_t>(0,anchor-back);
        }
        // Never return an unbracketed frame from a later GOP.
        return nullptr;
    }

    AVFrame* readThrough(int64_t us) {
        auto timeBase = file->streams[stream]->time_base;
        while (after == AV_NOPTS_VALUE || after < us) {
            int err = decode();
            if (err == AVERROR_EOF) break;
            if (err < 0) return nullptr;
            int64_t pts = next->best_effort_timestamp;
            int64_t stamp = pts == AV_NOPTS_VALUE ?
                (after == AV_NOPTS_VALUE ? 0 : after + int64_t(1e6 / fps)) :
                av_rescale_q(av_sat_sub64(pts, start), timeBase, {1,1000000});
            if (stamp < -1000000000000LL || stamp > 1000000000000000LL) return nullptr;
            av_frame_unref(lo);
            av_frame_move_ref(lo, hi);
            before = after;
            loId=hiId;
            av_frame_move_ref(hi, next);
            hiId=++sequence;
            after = stamp;
        }
        if (after == AV_NOPTS_VALUE) return nullptr;
        return before != AV_NOPTS_VALUE && us - before < after - us ? lo : hi;
    }
    bool convert(AVFrame* src, int w, int h) {
        if (!src || src->width <= 0 || src->height <= 0 || src->width > 8192 || src->height > 8192) return false;
        sws = sws_getCachedContext(sws, src->width, src->height, AVPixelFormat(src->format),
              w, h, AV_PIX_FMT_RGBA, SWS_LANCZOS | SWS_ACCURATE_RND | SWS_FULL_CHR_H_INT, nullptr, nullptr, nullptr);
        if (!sws) return false;
        int space = src->colorspace == AVCOL_SPC_BT709 ? SWS_CS_ITU709 :
                    src->colorspace == AVCOL_SPC_BT2020_NCL ? SWS_CS_BT2020 :
                    src->colorspace == AVCOL_SPC_UNSPECIFIED && src->height >= 720 ? SWS_CS_ITU709 : SWS_CS_DEFAULT;
        const int* table = sws_getCoefficients(space);
        sws_setColorspaceDetails(sws, table, src->color_range == AVCOL_RANGE_JPEG, table, 1, 0, 65536, 65536);
        int stride = (w * 4 + 63) & ~63;
        av_fast_malloc(&rgba, &capacity, size_t(stride) * h + 64);
        if (!rgba) return false;
        uint8_t* dst[4] = {rgba};
        int lines[4] = {stride};
        return sws_scale(sws, src->data, src->linesize, 0, src->height, dst, lines) == h;
    }
};
}

#include "stereo.h"

#if defined(__ANDROID__) || defined(TS_HOST_JNI)
extern "C" JNIEXPORT jlong JNICALL
Java_com_nodeframe_mobile_SoftwareVideo_openNative(JNIEnv* e, jclass, jint fd, jlong pos, jlong bytes, jlongArray meta) {
    std::unique_ptr<Reader> r(new(std::nothrow) Reader());
    if (!r || !r->openFile(fd, pos, bytes)) return 0;
    const auto* p = r->decoder;
    jlong info[] = {r->duration, int64_t(std::round(r->fps * 1000)), p->width, p->height, r->turns};
    e->SetLongArrayRegion(meta, 0, 5, info);
    return reinterpret_cast<jlong>(r.release());
}
extern "C" JNIEXPORT void JNICALL
Java_com_nodeframe_mobile_SoftwareVideo_closeNative(JNIEnv*, jclass, jlong ptr) {
    delete reinterpret_cast<Reader*>(ptr);
}
extern "C" JNIEXPORT jlong JNICALL
Java_com_nodeframe_mobile_SoftwareVideo_selectNative(JNIEnv*, jclass, jlong ptr, jlong us) {
    auto* r = reinterpret_cast<Reader*>(ptr);
    if (!r || us < 0 || us > 1000000000000000LL) return 0;
    AVFrame* selected = r->closest(us);
    if (!selected) return 0;
    return selected == r->lo ? r->loId : r->hiId;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_nodeframe_mobile_SoftwareVideo_copyNative(JNIEnv* e, jclass, jlong ptr, jlong id, jobject bitmap) {
    auto* r = reinterpret_cast<Reader*>(ptr);
    AndroidBitmapInfo b{};
    if (!r || id <= 0 || AndroidBitmap_getInfo(e, bitmap, &b) ||
        b.format != ANDROID_BITMAP_FORMAT_RGBA_8888 || !b.width || !b.height ||
        b.width > 8192 || b.height > 8192 || b.stride < b.width*4) return 0;
    AVFrame* picture = uint64_t(id)==r->hiId ? r->hi : uint64_t(id)==r->loId ? r->lo : nullptr;
    int w = r->turns % 2 ? b.height : b.width, h = r->turns % 2 ? b.width : b.height;
    if (!r->convert(picture, w, h)) return 0;
    const auto* desc=av_pix_fmt_desc_get(AVPixelFormat(picture->format));
    const bool alpha=!desc || (desc->flags & (AV_PIX_FMT_FLAG_ALPHA | AV_PIX_FMT_FLAG_PAL));
    void* dest;
    if (AndroidBitmap_lockPixels(e, bitmap, &dest)) return 0;
    int stride = (w * 4 + 63) & ~63;
    for (int y = 0; y < h; ++y) {
        auto* line = r->rgba + y * stride;
        if (!alpha && !r->turns) {
            std::memcpy(static_cast<uint8_t*>(dest)+y*b.stride, line, size_t(w)*4);
            continue;
        }
        for (int x = 0; x < w; ++x) {
            int dx = x, dy = y;
            if (r->turns == 1) { dx = h - 1 - y; dy = x; }
            if (r->turns == 2) { dx = w - 1 - x; dy = h - 1 - y; }
            if (r->turns == 3) { dx = y; dy = w - 1 - x; }
            auto* out = static_cast<uint8_t*>(dest) + dy * b.stride + dx * 4;
            auto* px = line + x * 4;
            for (int k = 0; k < 3; k++) out[k] = (px[k] * px[3] + 127) / 255;
            out[3] = px[3];
        }
    }
    AndroidBitmap_unlockPixels(e, bitmap);
    return alpha ? 1 : 2;
}
#endif
