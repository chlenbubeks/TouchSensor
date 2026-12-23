#include "decoder.cpp"
#include <fcntl.h>
#include <vector>
#include <iostream>
#include <cassert>
#include <fstream>
#include <iterator>

int main(int argc, char** argv) {
    av_log_set_level(AV_LOG_ERROR);
    for (int i=1;i<argc;i++) {
        int fd=open(argv[i],O_RDONLY);
        assert(fd>=0);
        Reader r;
        assert(r.openFile(fd,0,-1));
        close(fd);
        int fps=std::string(argv[i])=="sample.mxf"?24:12;
        assert(std::abs(r.fps-fps)<0.001 && std::abs(r.duration-24000/fps)<=1);
        const int w=160,h=96;
        std::vector<std::vector<unsigned char>> seq;
        for(int j=0;j<24;j++) {
            AVFrame* pic=r.closest((j*1000000LL+fps/2)/fps);
            assert(pic && r.convert(pic,w,h));
            seq.emplace_back(r.rgba,r.rgba+w*h*4);
            if(j) assert(seq[j]!=seq[j-1]);
        }
        std::vector<int> seeks{0,19,8,3,21,22,8,14,23,12,11,2};
        for(int j=23;j>=0;--j) seeks.push_back(j);
        for(int j:seeks) {
            AVFrame* pic=r.closest((j*1000000LL+fps/2)/fps);
            assert(pic && r.convert(pic,w,h));
            if (memcmp(seq[j].data(),r.rgba,w*h*4)) {
                std::cerr<<"before="<<r.before<<" after="<<r.after<<" pts="<<pic->best_effort_timestamp<<std::endl;
                for(int k=0;k<24;k++) if(!memcmp(seq[k].data(),r.rgba,w*h*4)) std::cerr<<"got "<<k<<std::endl;
                std::cerr<<"Seek mismatch at "<<j<<" in "<<argv[i]<<std::endl;
                return 1;
            }
        }
        std::cout<<"PASS "<<r.decoder->codec->name<<" 24 frames, reverse, random seek"<<std::endl;
    }
}
