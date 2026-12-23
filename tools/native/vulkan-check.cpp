#include "engine.cpp"
#include <iostream>
#include <cassert>
#include <cmath>

using Image = std::vector<uint32_t>;
using Commands = std::vector<float>;
static void add(Commands& v, std::initializer_list<float> args) {
    size_t len = v.size()+ts::STRIDE;
    v.insert(v.end(),args);
    v.resize(len);
}
static Image render(ts::Engine& engine, Image& pixels, int w, int h, Commands c,
                    bool exact=true, Image table={}) {
    assert(engine.upload(reinterpret_cast<uint8_t*>(pixels.data()),w*4,w,h,exact));
    engine.execute(c.data(),int(c.size()/ts::STRIDE),table.data(),int(table.size()),exact);
    Image out(w*h);
    engine.download(reinterpret_cast<uint8_t*>(out.data()),w*4);
    return out;
}
static int border(int x,int n,int mode) {
    if(mode==0) return std::clamp(x,0,n-1);
    int span=mode==2?n*2:n;
    x=(x%span+span)%span;
    return x<n?x:span-1-x;
}
int main() {
    ts::Engine engine(true);
    engine.init();
    std::cout<<"Device "<<engine.name()<<std::endl;
    for (auto dims:{std::pair<int,int>{17,9},{1,1},{307,149},{512,512},{53,193}}) {
        int w=dims.first,h=dims.second;
        Image input(w*h), table(256);
        for(int i=0;i<w*h;i++) input[i]=0xff000000u|((i*65423u)&0xffffff);
        for(int i=0;i<256;i++) table[i]=0xff000000u|((255-i)*0x010101);
        Commands pipeline;
        add(pipeline,{2,0});add(pipeline,{5,1,0});add(pipeline,{4,4,3,1});
        auto result=render(engine,input,w,h,pipeline,true,table);
        for(int y=0;y<h;y++) for(int x=0;x<w;x++) {
            int sx=w-1-std::min(w-1,x/4*4+2),sy=std::min(h-1,y/3*3+1);
            assert(result[y*w+x]==(input[sy*w+sx]^0xffffff));
        }
        for(int mode=0;mode<=2;mode++)for(int r:{1,4,7,130})for(int vertical=0;vertical<=1;vertical++) {
            Commands pass;
            add(pass,{3,float(r),0,float(mode),float(vertical)});
            auto out=render(engine,input,w,h,pass);
            int taps=std::min(r,4);
            for(int y=0;y<h;++y)for(int x=0;x<w;++x) {
                int sums[3]{};
                for(int j=-taps;j<=taps;j++) {
                    int d=r<=4?j:int(std::round(j*r*.25));
                    auto c=input[border(y+vertical*d,h,mode)*w+border(x+(1-vertical)*d,w,mode)];
                    for(int k=0;k<3;k++) sums[k]+=(c>>(k*8))&255;
                }
                for(int k=0;k<3;k++) assert(((out[y*w+x]>>(k*8))&255)==uint32_t((sums[k]+taps)/(2*taps+1)));
            }
        }
        std::cout<<"PASS "<<w<<"x"<<h<<" flip, pixelate, LUT and 24 blur cases"<<std::endl;
    }
    Image alpha={0,0x80000080,0xff0000ff};
    assert(!engine.upload(reinterpret_cast<uint8_t*>(alpha.data()),12,3,1,true));
    ts::Engine precision(false);
    precision.init();
    Commands c;
    add(c,{3,1,0,0,0});
    auto result=render(precision,alpha,3,1,c,false);
    assert(result[0]==0x2b00002b && result[1]==0x80000080 && result[2]==0xd50000d5);
    Commands fp;
    add(fp,{7,0,1,1,1,0,1,0,1,0});
    add(fp,{6,1,1,1,0});
    add(fp,{8,3,0,1});
    add(fp,{9,1,0,0,0});
    auto res=render(precision,alpha,3,1,fp,false);
    assert(res[0]==0 && res[1]==0x80808000 && res[2]==0xffffff00);
    // Two individually sub-byte offsets survive the intermediate image.
    Image gray={0xff404040};
    Commands high;
    for(int i=0;i<2;i++) add(high,{7,.00155f,1,1,1,0,1,0,1,0});
    auto round=render(precision,gray,1,1,high,false);
    assert(round[0]==0xff414141);
    std::cout<<"PASS premultiplied alpha, Level, Invert, Posterize, Alpha Levels, FP16 accumulation"<<std::endl;
    Image primary={0xff0000ff,0xff00ff00,0xffff0000};
    auto one=[&](std::initializer_list<float> op, const Image& want) {
        Commands a;
        add(a,op);
        auto got=render(precision,primary,3,1,a,false);
        if(got!=want) {
            std::cerr<<"unexpected op "<<a[0]<<std::hex;
            for(auto px:got) std::cerr<<" "<<px;
            std::cerr<<std::endl;
            std::exit(2);
        }
    };
    one({10,1,0,-1,0,0,1,0,0, 1,1,1,1}, {0xffffffff,primary[0],primary[1]});
    one({10,1,0,-1,0,0,1,0,1}, {primary[0],primary[0],primary[1]});
    one({10,1,0,-1,0,0,1,0,2}, {primary[2],primary[0],primary[1]});
    one({10,1,0,-2,0,0,1,0,3}, {primary[1],primary[0],primary[0]});
    one({10,1,0,-.5f,1,0,1,0,1}, {primary[0],0xff008080,0xff808000});
    one({11,1,1,1,0,1,1,1}, {0xffffffff,0xffffffff,0xff000000});
    one({12,1,1,0,0,1,1,1,0,1,1,1}, {0xffffffff,0xff000000,0xff000000});
    one({12,6,1,0,0,0,1,0,0,0,0,1}, {0xff000000,primary[2],0xff000000});
    one({13,.5f,0,0,0}, {0xff000000,0xffffffff,0xff000000});
    one({13,.5f,1,0,1}, {primary[0],0,0});
    one({14,1.f/3,1,1,0,0,.5f,0}, {primary[1],primary[2],primary[0]});
    one({14,1.f/3,1,1,0,0,.1f,0}, {primary[1],primary[1],primary[2]});
    one({15,0,1,0,.01f,0,0}, {primary[0],0,primary[2]});
    one({15,0,1,0,.01f,0,3,.2f,.2f,.3f,1,.2f,1}, {0xffffffff,0xff000000,0xffffffff});
    one({15,0,1,0,.01f,0,1,.95f,.1f,.3f,1,.2f,1}, {0,primary[1],primary[2]});
    std::cout<<"PASS transform, bilinear, four border modes, edge, monochrome, threshold, HSV, chroma key"<<std::endl;
}
