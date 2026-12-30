package com.nodeframe.mobile;

import android.content.Context;
import android.graphics.*;
import android.text.*;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import java.util.*;
import java.util.regex.*;

/** A small multiline editor. Only decoration spans are replaced, never the IME's composing spans. */
final class PythonPad extends EditText {
    private static final Pattern TOKENS = Pattern.compile(
            "#[^\\n]*|'(?:\\\\.|[^'\\n\\\\])*+'|\"(?:\\\\.|[^\"\\n\\\\])*+\"|\\b(?:def|for|while|in|if|else|elif|and|or|not|is|try|except|raise|import|from|return|as|class|True|False|None|pass|break|continue|yield|lambda)\\b"+
            "|\\b(?:ctx|math|params|process|graph|op|timeline|print|range|len|int|float)\\b|\\b[0-9]+(?:\\.[0-9]*)?");
    static final String[] WORDS={"ctx.frame","ctx.time","ctx.fps","ctx.width","ctx.height","ctx.inputs[0]['chan1']",
            "ctx.audio['bass']","ctx.params","math.sin(","math.cos(","math.pi","params['","print(",
            "graph.create(\"","graph.connect(","graph.selected","graph.nodes","graph.output(","op(\"",
            "timeline.beats","timeline.clips","timeline.markers","timeline.start","timeline.end","timeline.tracks",
            "timeline.select(","timeline.track(","timeline.split(","timeline.key(","timeline.marker(",
            "timeline.transition(","timeline.add_effect(","return ","range(","def process(ctx):\n    "};
    private final Paint gutter=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int inset;
    Runnable changed,selection;
    boolean loading;
    private final Runnable highlight=()->{
        Editable s=getText();
        if(s==null)return;
        for(Tint span:s.getSpans(0,s.length(),Tint.class))s.removeSpan(span);
        // Limit per-token work even on pasted, untrusted files.
        if(s.length()>20000)return;
        Matcher m=TOKENS.matcher(s);
        int count=0;
        while(count++<1600 && m.find()){
            char ch=s.charAt(m.start());
            int color=ch=='#'?0xff799293:ch=='\''||ch=='"'?0xffa7e9b7:Character.isDigit(ch)?
                    0xffffc688:m.group().matches("ctx|math|params|graph|process|op|print|range|timeline|len|int|float")?
                    0xff8acfef:0xffc6a8ff;
            s.setSpan(new Tint(color),m.start(),m.end(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    };
    private static final class Tint extends ForegroundColorSpan {Tint(int c){super(c);}}
    PythonPad(Context ctx) {
        super(ctx);
        inset=Math.round(getResources().getDisplayMetrics().density*42);
        setBackgroundColor(0xff10151f);
        setGravity(Gravity.TOP|Gravity.START);
        setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        setHorizontallyScrolling(true);
        setVerticalScrollBarEnabled(true);
        setHorizontalScrollBarEnabled(true);
        setTextSize(13);
        setTypeface(Typeface.MONOSPACE);
        setLineSpacing(2,1.12f);
        setTextColor(0xffe1ebf4);
        setHintTextColor(0xff8992aa);
        setPadding(inset, inset/5, inset/3, inset/3);
        gutter.setTypeface(Typeface.MONOSPACE);
        gutter.setTextAlign(Paint.Align.RIGHT);
        addTextChangedListener(new TextWatcher(){
            int indentAt=-1;
            @Override public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            @Override public void onTextChanged(CharSequence s,int start,int before,int count) {
                indentAt=!loading&&count==1&&s.charAt(start)=='\n'?start:-1;
            }
            @Override public void afterTextChanged(Editable s) {
                if(indentAt>=0){
                    int at=indentAt; indentAt=-1;
                    int i=at;
                    while(i>0&&s.charAt(i-1)!='\n')i--;
                    int start=i;
                    while(i<at&&s.charAt(i)==' ')i++;
                    String indent=s.subSequence(start,Math.min(start+96,i)).toString();
                    if(at>0&&s.charAt(at-1)==':')indent+="    ";
                    if(!indent.isEmpty())s.insert(at+1,indent);
                }
                removeCallbacks(highlight);
                postDelayed(highlight,120);
                if(!loading&&changed!=null)changed.run();
            }
        });
    }
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);
        Layout layout=getLayout();
        if(layout==null)return;
        int x=getScrollX();
        gutter.setColor(0xff10151f);
        canvas.drawRect(x,getScrollY(),x+inset-4,getScrollY()+getHeight(),gutter);
        gutter.setTextSize(getTextSize()*.78f);
        int top=getTotalPaddingTop();
        for(int i=layout.getLineForVertical(getScrollY());i<layout.getLineCount();i++){
            int baseline=top+layout.getLineBaseline(i);
            if(baseline>getScrollY()+getHeight()+getLineHeight())break;
            gutter.setColor(i==layout.getLineForOffset(Math.max(0,getSelectionStart()))?0xff80f2ce:0xff718298);
            canvas.drawText(Integer.toString(i+1),x+inset*.74f,baseline,gutter);
        }
    }
    @Override protected void onSelectionChanged(int a,int b) {
        super.onSelectionChanged(a,b);
        if(selection!=null)selection.run();
    }
    void source(String s) {
        loading=true;setText(s);setSelection(0);scrollTo(0,0);loading=false;
    }
    String code(){return getText().toString();}
    void insert(String s){
        int a=Math.max(0,getSelectionStart()),b=Math.max(0,getSelectionEnd());
        getText().replace(Math.min(a,b),Math.max(a,b),s);
        requestFocus();
    }
    String prefix(){
        int end=getSelectionStart(),start=end;
        if(end<=0||end!=getSelectionEnd()||end>length())return "";
        while(start>0 && end-start<32){
            char ch=getText().charAt(start-1);
            if(!Character.isLetterOrDigit(ch)&&ch!='_'&&ch!='.')break;
            start--;
        }
        return getText().subSequence(start,end).toString();
    }
    void jump(int line){
        if(line<1)return;
        String code=code();
        int offset=0;
        for(int i=1;i<line;i++){
            offset=code.indexOf('\n',offset)+1;
            if(offset==0)return;
        }
        setSelection(offset);
        requestFocus();
    }
}
