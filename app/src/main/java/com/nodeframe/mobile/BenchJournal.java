package com.nodeframe.mobile;

import java.io.*;
import java.nio.charset.StandardCharsets;

/** Append before every case so an interrupted process leaves the last active test on disk.
 * Keep the previous finished report until a complete replacement is ready. */
final class BenchJournal implements AutoCloseable {
    private final File last, working, next;
    private FileOutputStream stream;
    private boolean writable;

    BenchJournal(File dir) {
        last=new File(dir,"benchmark.txt");
        working=new File(dir,"benchmark.running");
        next=new File(dir,"benchmark.tmp");
    }

    boolean interrupted(){ return working.isFile(); }
    boolean exists(){ return interrupted() || last.isFile(); }

    String previous() throws IOException {
        boolean partial=interrupted();
        try (InputStream input=new FileInputStream(partial?working:last);
             ByteArrayOutputStream bytes=new ByteArrayOutputStream()) {
            byte[] buf=new byte[8192];
            for (int n; (n=input.read(buf))!=-1; ) {
                if (bytes.size()+n>1024*1024) throw new IOException("Large log");
                bytes.write(buf,0,n);
            }
            return (partial?"INCOMPLETE · last started scene is marked with >\n":"")+
                    new String(bytes.toByteArray(),StandardCharsets.UTF_8);
        }
    }

    void start(String header) {
        try {
            stream=new FileOutputStream(working);
            writable=true;
            append(header);
        } catch (IOException e) { writable=false; }
    }

    void append(String text) {
        if (!writable || stream==null) return;
        try { stream.write((text+"\n").getBytes(StandardCharsets.UTF_8)); }
        catch (IOException e) { writable=false; }
    }

    boolean finish(String report) {
        close();
        try (FileOutputStream out=new FileOutputStream(next)) {
            out.write(report.getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        } catch (IOException ignored) { return false; }
        if (!next.renameTo(last)) return false;
        return !working.exists() || working.delete();
    }

    @Override public void close() {
        if (stream!=null) try { stream.close(); } catch (IOException ignored) { }
        stream=null;
    }
}
