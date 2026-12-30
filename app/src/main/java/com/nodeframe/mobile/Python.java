package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.Timeline.*;

import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** Protocol shared by the isolated interpreter, editors, graph workers and host checks. */
final class Python {
    static final int MAX_CODE = 65536, MAX_PACKET = 256 * 1024;
    static final String DEFAULT =
            "# @param gain 1 0 4\n" +
            "def process(ctx):\n" +
            "    phase = 2 * math.pi * ctx.time\n" +
            "    return [math.sin(phase) * params['gain'], ctx.inputs[0]['chan1']]\n";
    interface Runner { byte[] run(byte[] script, byte[] data, int timeout) throws Exception; }
    static volatile Runner runner;
    static final ThreadLocal<Task> executing = new ThreadLocal<>();
    static final class Task {
        volatile boolean cancelled;
        volatile Runnable stop;
        void cancel() {
            cancelled = true;
            Runnable action = stop;
            if (action != null) action.run();
        }
        void check() {
            if (cancelled || Thread.currentThread().isInterrupted())
                throw new IllegalStateException(tr("Cancelled","Отменено"));
        }
    }

    record Param(String key, float value, float min, float max) {}
    record Reply(JSONObject json, String log, double millis) {}
    private static final Set<String> trusted = Collections.synchronizedSet(new HashSet<>());
    private static final Map<String, String> failures = Collections.synchronizedMap(new HashMap<>());
    private static final Map<String, List<Param>> names = new LinkedHashMap<>();
    static final class Trace {
        final float[][] samples = new float[72][6];
        int cursor, count;
        String message = "";
        double ms;
        synchronized void add(float[] values, String text, double elapsed) {
            System.arraycopy(values,0,samples[cursor],0,6);
            cursor = (cursor + 1) % samples.length;
            count = Math.min(samples.length, count + 1);
            message = text;
            ms = elapsed;
        }
    }
    private static final Map<String,Trace> traces = new LinkedHashMap<>();
    static synchronized Trace trace(String id) {
        if (traces.size() >= 256 && !traces.containsKey(id))
            traces.remove(traces.keySet().iterator().next());
        return traces.computeIfAbsent(id, k -> new Trace());
    }

    // Permission belongs to this running app, never to JSON or an imported file.
    static boolean allowed(String code) { return DEFAULT.equals(code) || trusted.contains(code); }
    static void trust(String code) { params(code); trusted.add(code); failures.remove(code); }
    static void revoke(String code) { trusted.remove(code); failures.remove(code); }
    static synchronized List<Param> params(String code) {
        if (code == null || code.isEmpty() || code.length() > MAX_CODE || code.indexOf(0) >= 0)
            throw new IllegalArgumentException("Python · 1–65536 bytes");
        List<Param> cached = names.get(code);
        if (cached != null) return cached;
        if (code.getBytes(StandardCharsets.UTF_8).length > MAX_CODE) throw new IllegalArgumentException("Python · 64 KiB");
        ArrayList<Param> result=new ArrayList<>();
        Set<String> used = new HashSet<>();
        for (String line:code.split("\n")) {
            if (!line.startsWith("# @param ")) continue;
            String[] s=line.trim().split("\\s+");
            if (s.length!=6 || !s[2].matches("[A-Za-z_][A-Za-z_0-9]{0,31}")
                    || !used.add(s[2]) || used.size()>6)
                throw new IllegalArgumentException("# @param name default min max  ·  1–6");
            float v=Float.parseFloat(s[3]), lo=Float.parseFloat(s[4]), hi=Float.parseFloat(s[5]);
            if (!Float.isFinite(lo) || !Float.isFinite(hi) || !(lo<hi && v>=lo && v<=hi))
                throw new IllegalArgumentException("Invalid range · "+s[2]);
            result.add(new Param(s[2],v,lo,hi));
        }
        if (names.size()>=64) names.remove(names.keySet().iterator().next());
        names.put(code, Collections.unmodifiableList(result));
        return names.get(code);
    }

    static float[] defaults(String code) {
        float[] values=new float[6];
        int i=0;
        for (Param p:params(code)) values[i++]=p.value;
        return values;
    }

    static JSONObject controls(String code,float[] values) {
        JSONObject o=new JSONObject();
        int i=0;
        for (Param p:params(code)) put(o,p.key,values[i++]);
        return o;
    }
    static Reply run(String code,JSONObject packet,boolean signal) {
        if (!allowed(code)) throw new IllegalStateException(tr("Allow Python in the editor first", "Разреши Python в редакторе"));
        Task t=executing.get();
        if(t!=null)t.check();
        put(packet,"mode",signal?"signal":"action");
        byte[] data=packet.toString().getBytes(StandardCharsets.UTF_8);
        if(data.length>MAX_PACKET) throw new IllegalArgumentException(tr("Select a smaller range","Выбери меньший отрезок"));
        try {
            long start=System.nanoTime();
            if (runner==null) throw new IllegalStateException("Python offline");
            byte[] bytes=runner.run(code.getBytes(StandardCharsets.UTF_8),data,signal?120:2200);
            if(t!=null)t.check();
            double elapsed=(System.nanoTime()-start)/1e6;
            if(bytes==null || bytes.length<3)throw new IllegalArgumentException("Python protocol");
            int n=((bytes[1]&255)<<8)|(bytes[2]&255);
            String log=new String(bytes,3,n,StandardCharsets.UTF_8);
            if(bytes[0]!=0)throw new IllegalArgumentException(log.trim());
            String value=new String(bytes,n+3,bytes.length-n-3,StandardCharsets.UTF_8);
            return new Reply(new JSONObject(value),log,elapsed);
        } catch (Exception ex) {
            throw new IllegalArgumentException(ex.getMessage()==null?ex.toString():ex.getMessage(),ex);
        }
    }

    static JSONObject input(float[] v) {
        JSONObject o=new JSONObject();
        for(int j=0;j<6;j++)put(o,"chan"+(j+1),v!=null&&j<v.length&&Float.isFinite(v[j])?v[j]:0);
        String[] alias={"value","rms","peak","bass","mid","treble"};
        for(int j=0;j<6;j++)put(o,alias[j],o.optDouble("chan"+(j+1)));
        return o;
    }
    static JSONObject audio(float[] bands) {
        JSONObject result = new JSONObject();
        String[] keys={"bass","mid","treble","band1","band2","band3","band4"};
        for(int i=0;i<keys.length;i++)put(result,keys[i],bands!=null&&bands.length>i ? bands[i]:0);
        return result;
    }

    static float[] channels(Reply reply) {
        JSONArray raw=reply.json.optJSONArray("channels");
        if (raw==null || raw.length()<1 || raw.length()>6)throw new IllegalArgumentException("1–6 channels");
        float[] result=new float[6];
        for(int i=0;i<raw.length();i++) {
            result[i]=(float)raw.optDouble(i);
            if(!Float.isFinite(result[i]) || !(raw.opt(i) instanceof Number))
                throw new IllegalArgumentException("Non-finite channel "+(i+1));
        }
        return result;
    }
    static float[] signal(TopProgram.Operation op,long frame,double fps,int width,int height,
                          GraphDocument.Step step,float[] a,float[] b,float[] c,float[] bands) {
        String code=op.text;
        Trace trace=trace(op.id);
        String problem=failures.get(code);
        if(problem!=null || !allowed(code)) {
            String message=problem!=null?problem:tr("Python locked · open this node","Python выключен · открой ноду");
            if(executing.get()!=null)throw new IllegalStateException(message);
            float[] zero=new float[6];
            trace.add(zero,message,0);
            return zero;
        }
        try {
            float[] params=new float[6];
            for(int i=0;i<6;i++)params[i]=step.value(i);
            JSONObject data=obj("frame",frame,"fps",fps,"width",width,"height",height,
                    "params",controls(code,params),"audio",audio(bands),"inputs",
                    new JSONArray().put(input(a)).put(input(b)).put(input(c)));
            Reply reply=run(code,data,true);
            float[] values=channels(reply);
            trace.add(values,reply.log,reply.millis);
            return values;
        } catch(RuntimeException e) {
            if(executing.get()!=null)throw e;
            String error=String.valueOf(e.getMessage());
            if (!error.equals(tr("Waiting for preview","Ожидание предпросмотра"))) failures.put(code,error);
            float[] zero=new float[6];
            trace.add(zero,error,0);
            return zero;
        }
    }
    static boolean live(GraphDocument.Node n) {
        return n.type==GraphDocument.Type.MATH_PYTHON && n.take==null && n.common(0)<.5f;
    }
}
