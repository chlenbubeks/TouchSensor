package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import org.json.JSONObject;

/** Immutable six-channel sample table. No interpreter or external file needed for playback. */
final class PythonTake {
    static final int MAX = 600000;
    final int first, frames;
    final float[] data;
    private String packed;
    PythonTake(int first, int length) {
        if(length<1 || length>MAX || first<0 || (long)first+length>Integer.MAX_VALUE)
            throw new IllegalArgumentException("Python Bake · 1–"+MAX);
        this.first=first;
        frames=length;
        data=new float[frames*6];
    }
    void set(int frame,float[] values){ System.arraycopy(values,0,data,6*(frame-first),6); }
    float[] at(long frame) {
        int index=(int)Math.max(0,Math.min(frame-first,frames-1))*6;
        return Arrays.copyOfRange(data,index,index+6);
    }
    // Hex permits API 24 and standalone desktop tools to read the same JSON without Android APIs.
    private static final String HEX="0123456789abcdef";
    JSONObject json() {
        if (packed==null) {
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            try(DataOutputStream out=new DataOutputStream(new DeflaterOutputStream(bytes))) {
                for(float value:data)out.writeFloat(value);
            } catch (IOException ex) { throw new IllegalStateException(ex); }
            StringBuilder code=new StringBuilder(bytes.size()*2);
            for(byte b:bytes.toByteArray())code.append(HEX.charAt((b>>4)&15)).append(HEX.charAt(b&15));
            packed=code.toString();
        }
        return obj("first",first,"frames",frames,"zFloat32",packed);
    }
    static PythonTake parse(JSONObject o) {
        String s=o.optString("zFloat32","");
        if(s.isEmpty() || (s.length()&1)!=0 || s.length()>32*1024*1024)throw invalid();
        PythonTake take=new PythonTake(o.optInt("first",-1),o.optInt("frames"));
        byte[] bytes=new byte[s.length()/2];
        for(int i=0;i<bytes.length;i++) {
            int a=HEX.indexOf(s.charAt(2*i)), b=HEX.indexOf(s.charAt(2*i+1));
            if(a<0 || b<0)throw invalid();
            bytes[i]=(byte)(a*16+b);
        }
        try(DataInputStream in=new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(bytes)))) {
            for(int i=0;i<take.data.length;i++)if(!Float.isFinite(take.data[i]=in.readFloat()))throw invalid();
            if(in.read()!=-1)throw invalid();
        }catch(IOException bad){throw invalid();}
        take.packed=s;
        return take;
    }
}
