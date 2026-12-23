#pragma once

// Uses the same bounded AVIO and packet reader as video. PCM is pulled by the
// Java cache writer in small blocks, so cancelling never leaves a native job.
namespace {
struct StereoReader : Reader {
    static constexpr int RATE=44100;
    static constexpr int MAX_BLOCK=1048576;
    SwrContext* convert=nullptr;
    AVChannelLayout layout{};
    int rate=0, format=-1;
    std::vector<uint8_t> block;
    int available=0, consumed=0;
    int64_t silence=0, delivered=0, limit=0;
    bool timed=false, eof=false;
    ~StereoReader() {
        swr_free(&convert);
        av_channel_layout_uninit(&layout);
    }
    bool open(int source,int64_t pos,int64_t bytes) {
        if (!openContainer(source,pos,bytes)) return false;
        const AVCodec* codec=nullptr;
        stream=av_find_best_stream(file,AVMEDIA_TYPE_AUDIO,-1,-1,&codec,0);
        if (stream<0 || !codec) return false;
        auto* audio=file->streams[stream];
        decoder=avcodec_alloc_context3(codec);
        if (!decoder || avcodec_parameters_to_context(decoder,audio->codecpar)<0) return false;
        decoder->pkt_timebase=audio->time_base;
        decoder->thread_count=1;
        if (avcodec_open2(decoder,codec,nullptr)<0) return false;
        duration=audio->duration>0?av_rescale_q(audio->duration,audio->time_base,{1,1000}):
                                   file->duration>0?file->duration/1000:0;
        if (audio->duration>0) limit=av_rescale_q(audio->duration,audio->time_base,{1,RATE});
        return true;
    }

    bool configure() {
        if (next->sample_rate<1000 || next->sample_rate>768000 ||
            next->ch_layout.nb_channels<1 || next->ch_layout.nb_channels>32) return false;
        if (convert) return next->format==format && next->sample_rate==rate
                && av_channel_layout_compare(&next->ch_layout,&layout)==0;
        if (av_channel_layout_copy(&layout,&next->ch_layout)<0) return false;
        rate=next->sample_rate;
        format=next->format;
        AVChannelLayout stereo=AV_CHANNEL_LAYOUT_STEREO;
        if (swr_alloc_set_opts2(&convert,&stereo,AV_SAMPLE_FMT_S16,RATE,&layout,
                                AVSampleFormat(format),rate,0,nullptr)<0) return false;
        if (layout.nb_channels==1) {
            // Keep a mono source at unity gain in both channels.
            const double mono[]={1.,1.};
            if (swr_set_matrix(convert,mono,1)<0) return false;
        }
        if (av_opt_set_int(convert,"filter_size",64,0)<0 || swr_init(convert)<0) return false;
        return true;
    }

    int fill() {
        while (true) {
            if (eof && !convert) return 0;
            if (!eof) {
                int status=decode();
                if (status==AVERROR_EOF) eof=true;
                else if (status<0 || next->nb_samples<=0 || next->nb_samples>MAX_BLOCK || !configure()) return -1;
            }
            if (!convert) return 0;
            // Match the beginning of the container when an audio track starts
            // after video. Packet skip samples and codec delay are applied by libavcodec.
            if (!timed && !eof) {
                timed=true;
                auto* audio=file->streams[stream];
                if (next->best_effort_timestamp!=AV_NOPTS_VALUE && file->start_time!=AV_NOPTS_VALUE) {
                    int64_t us=av_rescale_q(next->best_effort_timestamp,audio->time_base,AV_TIME_BASE_Q);
                    if (us>file->start_time && double(us)-double(file->start_time)<=3600000000.0) {
                        silence=av_rescale(us-file->start_time,RATE,1000000);
                        if (limit>0 && limit<=INT64_MAX-silence) limit+=silence;
                        duration+=silence*1000/RATE;
                    }
                }
            }
            int samples=eof?0:next->nb_samples;
            int bound=swr_get_out_samples(convert,samples);
            if (bound<0 || bound>MAX_BLOCK) return -1;
            int room=std::max(bound,256);
            block.resize(room*4);
            uint8_t* output[]={block.data()};
            const uint8_t* input[32]={};
            if (!eof) {
                int planes=av_sample_fmt_is_planar(AVSampleFormat(format))?layout.nb_channels:1;
                for(int i=0;i<planes;i++) input[i]=next->extended_data[i];
            }
            int result=swr_convert(convert,output,room,eof?nullptr:input,samples);
            av_frame_unref(next);
            if (result<0) return -1;
            if (!result && !eof) continue;
            consumed=0;
            available=result;
            return result;
        }
    }
    int take(uint8_t* dest,int frames) {
        if (limit>0) frames=int(std::min<int64_t>(frames,limit-delivered));
        if (frames<=0) return 0;
        if (consumed==available && !silence) {
            int n=fill();
            if (n<=0) return n;
        }
        int count;
        if (silence) {
            count=int(std::min<int64_t>(frames,silence));
            std::memset(dest,0,count*4);
            silence-=count;
        } else {
            count=std::min(frames,available-consumed);
            std::memcpy(dest,block.data()+4*consumed,count*4);
            consumed+=count;
        }
        delivered+=count;
        return count;
    }
};
}
#if defined(__ANDROID__) || defined(TS_HOST_JNI)
extern "C" JNIEXPORT jlong JNICALL
Java_com_nodeframe_mobile_SoftwareAudio_openNative(JNIEnv* e,jclass,jint fd,jlong base,jlong bytes,jlongArray info) {
    auto reader=std::unique_ptr<StereoReader>(new(std::nothrow) StereoReader());
    if (!reader || !reader->open(fd,base,bytes)) return 0;
    jlong duration=reader->duration;
    e->SetLongArrayRegion(info,0,1,&duration);
    return reinterpret_cast<jlong>(reader.release());
}
extern "C" JNIEXPORT jint JNICALL
Java_com_nodeframe_mobile_SoftwareAudio_readNative(JNIEnv* e,jclass,jlong ptr,jbyteArray bytes) {
    if (!ptr || !bytes || e->GetArrayLength(bytes)<4) return -1;
    auto* reader=reinterpret_cast<StereoReader*>(ptr);
    uint8_t temp[16384];
    try {
        int frames=reader->take(temp,std::min(4096,e->GetArrayLength(bytes)/4));
        if (frames>0) e->SetByteArrayRegion(bytes,0,4*frames,reinterpret_cast<const jbyte*>(temp));
        return frames<0?-1:frames*4;
    } catch (...) { return -1; }
}
extern "C" JNIEXPORT void JNICALL
Java_com_nodeframe_mobile_SoftwareAudio_closeNative(JNIEnv*,jclass,jlong ptr) {
    delete reinterpret_cast<StereoReader*>(ptr);
}
#endif
