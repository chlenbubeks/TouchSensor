"""Exercise the production DeliveryMux with encoded samples and inspect the finished MP4."""
import json, os, re, struct, subprocess, sys
from pathlib import Path
root = Path(sys.argv[1])
def run(*cmd):
    return subprocess.check_output([str(a) for a in cmd])
def ff(*cmd):
    return run("ffmpeg","-nostdin","-loglevel","error","-threads","1","-y",*cmd)
def probe(f):
    return json.loads(run("ffprobe","-loglevel","error","-show_packets","-show_streams","-of","json",f))
def blob(b):
    return struct.pack(">i",len(b)) + b
def write(f,source,codec,rate):
    data=source.read_bytes()
    video=codec!="audio"
    if video:
        hevc=codec=="hevc"
        mime=b"video/hevc" if hevc else b"video/avc"
        bitstream=ff("-i",source,"-c:v","copy","-bsf:v",codec+"_mp4toannexb","-f",codec,"pipe:1")
        headers=[]
        for piece in re.split(b"\x00\x00\x00?\x01",bitstream):
            if not piece: continue
            is_init=(piece[0]>>1)&63 in (32,33,34) if hevc else piece[0]&31 in (7,8)
            if is_init: headers.append(b"\0\0\0\1"+piece)
        assert len(headers)==(3 if hevc else 2)
        if hevc: headers=[b"".join(headers)]
    else:
        mime=b"audio/mp4a-latm"
        headers=[b"\x12\x10"]
    samples=[]
    for p in probe(source)["packets"]:
        time=round(float(p["pts_time"])*1e6)
        if time<0: continue
        start=int(p["pos"])
        packet=data[start:start+int(p["size"])]
        if video:
            result=[]
            while packet:
                n=struct.unpack(">I",packet[:4])[0]
                result.extend((b"\0\0\0\1",packet[4:4+n]))
                packet=packet[4+n:]
            packet=b"".join(result)
        samples.append(struct.pack(">qi",time,int("K" in p["flags"]))+blob(packet))
    f.write_bytes(struct.pack(">H",len(mime))+mime+struct.pack(">iiii",160,96,rate,len(headers))
                  +b"".join(map(blob,headers))+struct.pack(">i",len(samples))+b"".join(samples))
def frames(video):
    return ff("-i",video,"-map","0:v","-pix_fmt","yuv420p","-f","rawvideo","pipe:1")
def check(codec,rate):
    reference=bytearray()
    enc=["-c:v","libx264","-x264-params","threads=1:keyint=250:bframes=0:scenecut=0"] if codec=="h264" else [
        "-c:v","libx265","-x265-params","pools=none:frame-threads=1:bframes=0:keyint=250:scenecut=0:log-level=error"]
    for i in range(3):
        path=root/"part.mp4"
        ff("-f","lavfi","-i",f"testsrc2=size=160x96:rate={rate},hue=h={i*90}","-frames:v",1 if i==2 else rate*4,
           *enc,"-preset","ultrafast",path)
        reference.extend(frames(path))
        write(root/f"segment{i}.pack",path,codec,rate)
    audio=root/"sound.m4a"
    ff("-f","lavfi","-i",f"sine=frequency=523:sample_rate=44100:duration={8+1/rate}","-ac","2","-c:a","aac","-b:a","192k",audio)
    write(root/"audio.pack",audio,"audio",rate)
    run("java","-Xmx256m","com.nodeframe.mobile.SpliceCheck",root,codec,rate)
    movie=root/"mix.mp4"
    streams=probe(movie)
    pic=[p for p in streams["packets"] if p["codec_type"]=="video"]
    sound=[p for p in streams["packets"] if p["codec_type"]=="audio"]
    assert len(pic)==8*rate+1,len(pic)
    assert len(sound)==len([s for s in probe(audio)["packets"] if int(s["pts"])>=0])
    assert all(abs(float(p["pts_time"])-i/rate)<0.0001 for i,p in enumerate(pic))
    assert all(abs(float(p["pts_time"])-i*1024/44100)<0.0001 for i,p in enumerate(sound))
    assert all("K" in pic[i]["flags"] for i in [0,4*rate,8*rate])
    assert frames(movie)==reference,"decoded pictures differ"
    def packets(f):
        data=f.read_bytes()
        return [data[int(p["pos"]):int(p["pos"])+int(p["size"])] for p in probe(f)["packets"]
                if p["codec_type"]=="audio" and float(p["pts_time"])>=0]
    assert packets(movie)==packets(audio),"AAC contents changed"
    print("PASS MP4",codec,rate,"fps ·",len(pic),"decoded frames match ·",len(sound),"AAC packets match · two joins, interrupted/resumed, final one-frame part")
for codec,rate in [("h264",30),("hevc",24)]:check(codec,rate)
