package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.ScriptWork.Mode.*;

import android.app.*;
import android.content.*;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;
import org.json.*;

/** Shared studio for action scripts and frame operators. Only Apply/Bake/Attach change a project. */
final class ScriptWindow extends Dialog {
    private static final int OPEN=17961, WRITE=17962;
    private static final int BG=0xff0b1018, SURFACE=0xff151d28, CHIP=0xff243142, INK=0xffe6eef9,
            MUTED=0xffa2b2c6, MINT=0xff82eed1, LILAC=0xffcfb2ff, ERROR=0xffffa7a2;
    private final Activity a;
    private final ScriptWork work;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final SharedPreferences store;
    private final PythonPad pad;
    private final LinearLayout page, library, entries, workspace, side, knobs, words, bar;
    private final EditText title, search;
    private final ImageView photo;
    private final TextView console, accept, bake, toggle, test, stop, favorites;
    private final ScrollView report;
    private final Map<String,String> examples=new LinkedHashMap<>();
    private final Map<String,Float> values=new HashMap<>();
    private final boolean portrait;
    private boolean stars, dirty;
    private int font, split;
    private String writeText;
    private Python.Task running;
    private final Runnable updateControls=()->controls();

    ScriptWindow(Activity a,ScriptWork work) {
        super(a, android.R.style.Theme_Material_NoActionBar);
        this.a=a;
        setOwnerActivity(a);
        this.work=work;
        store=a.getSharedPreferences("python.studio",Context.MODE_PRIVATE);
        portrait=a.getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_PORTRAIT;
        page=box(false);
        page.setBackgroundColor(BG);
        page.setPadding(dp(5),dp(3),dp(5),dp(3));
        LinearLayout header=box(true);
        header.setGravity(Gravity.CENTER_VERTICAL);
        key(header,"‹",CHIP,this::onBackPressed).setContentDescription(tr("Back","Назад"));
        toggle=key(header,tr("Library","Скрипты"),CHIP,()->shelf(!libraryOpen()));
        bar=box(true);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        test=key(bar,"▷ "+tr("Test","Тест"),CHIP,()->execute(TEST));
        accept=key(bar,tr("Apply","Применить"),MINT,()->execute(APPLY));
        bake=key(bar,"Bake",LILAC,()->execute(BAKE));
        stop=key(bar,"■ "+tr("Stop","Стоп"),ERROR,this::halt);
        stop.setVisibility(View.GONE);
        key(bar,tr("Save","Сохранить"),CHIP,()->save());
        if(work.draft==null)key(bar,tr("Attach","В проект"),CHIP,()->execute(ATTACH));
        key(bar,"↓ .py",CHIP,()->file(false)).setContentDescription(tr("Import Python file","Импорт файла Python"));
        key(bar,"↑ .py",CHIP,()->file(true)).setContentDescription(tr("Export Python file","Экспорт файла Python"));
        key(bar,"A−",CHIP,()->size(-1));
        key(bar,"A+",CHIP,()->size(1));
        key(bar,tr("View","Вид"),CHIP,()->resize());
        key(bar,tr("Revoke","Отозвать"),CHIP,()->revoke());
        LinearLayout.LayoutParams flex=new LinearLayout.LayoutParams(0,-1,1);
        header.addView(strip(bar),flex);
        page.addView(header,-1,dp(42));

        library=box(false);
        LinearLayout filter=box(true);
        filter.setGravity(Gravity.CENTER_VERTICAL);
        search=field(tr("Find a script","Поиск скриптов"));
        filter.addView(search,new LinearLayout.LayoutParams(0,-1,1));
        favorites=key(filter,"☆ "+tr("Favorites","Избранное"),CHIP,()->filterStars());
        library.addView(filter,-1,dp(42));
        entries=box(false);
        library.addView(scroll(entries),new LinearLayout.LayoutParams(-1,0,1));
        page.addView(library,new LinearLayout.LayoutParams(-1,0,1));
        search.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int st,int n,int m){}
            public void onTextChanged(CharSequence s,int st,int n,int m){refresh();}
            public void afterTextChanged(Editable s){}
        });
        workspace=box(!portrait);
        LinearLayout editor=box(false);
        title=field(tr("Script name","Имя скрипта"));
        title.setTextColor(MINT);
        editor.addView(title,-1,dp(35));
        pad=new PythonPad(a);
        font=store.getInt("font",13);
        pad.setTextSize(font);
        editor.addView(pad,new LinearLayout.LayoutParams(-1,0,1));
        words=box(true);
        editor.addView(strip(words),-1,dp(36));
        workspace.addView(editor);
        side=box(false);
        side.setBackgroundColor(SURFACE);
        photo=new ImageView(a);
        photo.setBackgroundColor(0xff070a0e);
        photo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        photo.setImageBitmap(work.preview);
        photo.setContentDescription(tr("Test preview","Предпросмотр теста"));
        side.addView(photo,new LinearLayout.LayoutParams(-1,0,1.15f));
        knobs=box(false);
        console=label("",12,MUTED);
        console.setTypeface(Typeface.MONOSPACE);
        console.setTextIsSelectable(true);
        LinearLayout panel=box(false);
        panel.addView(knobs,-1,-2);
        panel.addView(console,-1,-2);
        report=scroll(panel);
        side.addView(report,new LinearLayout.LayoutParams(-1,0,1.7f));
        workspace.addView(side);
        page.addView(workspace,new LinearLayout.LayoutParams(-1,0,1));
        split=store.getInt("view",1);
        layoutSplit();
        pad.changed=()->{
            dirty=true;
            main.removeCallbacks(updateControls);
            main.postDelayed(updateControls,240);
        };
        pad.selection=this::complete;
        setContentView(page);
        Window window=getWindow();
        if(window!=null){
            window.setLayout(-1,-1);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE |
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
            window.setNavigationBarColor(BG);
            window.setStatusBarColor(BG);
        }
        for(String id:(work.nodeId!=null? "wave_generator audio_reactive random_animation":
                work.graph!=null?"wave_generator audio_reactive random_animation procedural_graph geo_array parameter_linker":
                "auto_beat_cut beat_shake flash_on_beat auto_zoom motion_keyframes transition_builder").split(" ")){
            try{examples.put(id,read(a.getAssets().open("python/templates/"+id+".py")));}
            catch(IOException ex){message(ex.toString(),true);}
        }
        GraphDocument.Node node=work.nodeId==null?null:GraphDocument.fromJson(work.graph).find(work.nodeId);
        if(node!=null){
            load(node.name(),node.text);
            int i=0;
            JSONObject fx=work.draft==null?null:Timeline.parse(work.draft);
            for(var p:Python.params(node.text)){
                float value=node.value(i);
                if(fx!=null)value=(float)fx.optDouble(node.id+"."+i,value);
                values.put(p.key(),value);
                i++;
            }
            controls();
            if(node.take!=null)message(tr("Baked · Live replaces the saved samples",
                    "Bake · Live заменит сохранённые значения"),false);
        }else if(!examples.isEmpty()){
            String first=examples.keySet().iterator().next();
            load(first,examples.get(first));
        }
        shelf(node==null);
    }
    private int dp(int v){return Math.round(v*a.getResources().getDisplayMetrics().density);}
    private LinearLayout box(boolean row){
        LinearLayout l=new LinearLayout(a);
        l.setOrientation(row?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        return l;
    }
    private ScrollView scroll(View child){
        ScrollView s=new ScrollView(a);
        s.addView(child,-1,-2);
        return s;
    }
    private HorizontalScrollView strip(View child){
        HorizontalScrollView s=new HorizontalScrollView(a);
        s.setHorizontalScrollBarEnabled(false);
        s.addView(child,-2,-1);
        return s;
    }
    private EditText field(String hint){
        EditText t=new EditText(a);
        t.setHint(hint);t.setSingleLine(true);t.setTextSize(14);
        t.setBackgroundColor(SURFACE);t.setTextColor(INK);t.setHintTextColor(MUTED);
        t.setPadding(dp(10),0,dp(6),0);
        t.setFilters(new InputFilter[]{new InputFilter.LengthFilter(80)});
        return t;
    }
    private TextView label(String text,int size,int color){
        TextView t=new TextView(a);
        t.setText(text);t.setTextSize(size);t.setTextColor(color);t.setPadding(dp(10),dp(6),dp(8),dp(6));
        return t;
    }
    private TextView key(LinearLayout parent,String text,int color,Runnable run){
        TextView t=label(text,13,color==CHIP?INK:BG);
        t.setGravity(Gravity.CENTER);
        t.setMinWidth(dp(36));
        t.setSingleLine();
        t.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable shape=new GradientDrawable();
        shape.setColor(color);shape.setCornerRadius(dp(12));
        t.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x44ffffff),shape,null));
        t.setOnClickListener(v->run.run());
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,-1);
        p.setMargins(dp(2),dp(3),dp(2),dp(3));
        parent.addView(t,p);
        return t;
    }
    private void size(int delta){
        font=Math.max(10,Math.min(23,font+delta));
        pad.setTextSize(font);
        store.edit().putInt("font",font).apply();
    }
    private void layoutSplit(){
        float ratio=new float[]{0,.35f,.52f}[split];
        for(int i=0;i<2;i++){
            View child=workspace.getChildAt(i);
            child.setLayoutParams(new LinearLayout.LayoutParams(portrait?-1:0,portrait?0:-1,i==0?1-ratio:ratio));
        }
        side.setVisibility(split==0?View.GONE:View.VISIBLE);
    }
    private void resize(){
        split=(split+1)%3;
        layoutSplit();store.edit().putInt("view",split).apply();
    }
    private void complete(){
        if(words==null||pad.loading)return;
        String prefix=pad.prefix();
        if(prefix.equals(words.getTag()))return;
        words.setTag(prefix);words.removeAllViews();
        int count=0;
        if(!prefix.isEmpty())for(String s:PythonPad.WORDS){
            if(count>=5)break;
            if(s.startsWith(prefix)&&s.length()>prefix.length()){
                key(words,s.replace("\n"," "),LILAC,()->pad.insert(s.substring(prefix.length())));
                count++;
            }
        }
        for(String s:new String[]{"    ",":","(",")","[","]","'","\"","_","=","+","-","*","/","#","."})
            key(words,s.startsWith(" ")?"⇥":s,CHIP,()->pad.insert(s));
    }
    private boolean libraryOpen(){return library.getVisibility()==View.VISIBLE;}
    private void shelf(boolean show){
        if(running!=null)return;
        if(show)refresh();
        library.setVisibility(show?View.VISIBLE:View.GONE);
        workspace.setVisibility(show?View.GONE:View.VISIBLE);
        bar.setVisibility(show?View.GONE:View.VISIBLE);
        toggle.setText(show?tr("‹ Editor","‹ Код"):tr("Library","Скрипты"));
        if(show)hideKeyboard();
    }
    private void filterStars(){
        stars=!stars;
        favorites.setText(stars?tr("★ Favorites","★ Избранное"):tr("☆ Favorites","☆ Избранное"));
        favorites.setTextColor(stars?MINT:INK);
        refresh();
    }
    private void refresh(){
        entries.removeAllViews();
        if(!stars){
            LinearLayout row=box(true);
            key(row,tr("＋ New","＋ Новый"),MINT,()->replace(()->load("script",work.nodeId==null?
                    "print(ctx.frame, ctx.time)\n":Python.DEFAULT)));
            key(row,tr("Import .py","Импорт .py"),CHIP,()->file(false));
            entries.addView(row,-1,dp(42));
        }
        group(tr("Templates","Шаблоны"),"example",examples);
        Map<String,String> files=new LinkedHashMap<>();
        JSONArray list=work.attached();
        for(int i=0;i<list.length();i++){
            JSONObject o=list.optJSONObject(i);
            if(o!=null)files.put(o.optString("name"),o.optString("code"));
        }
        group(tr("This project","В проекте"),"project",files);
        files=new TreeMap<>();
        for(var entry:store.getAll().entrySet())if(entry.getKey().startsWith("code."))
            files.put(entry.getKey().substring(5),String.valueOf(entry.getValue()));
        group(tr("My scripts","Мои скрипты"),"local",files);
        if(entries.getChildCount()<=(stars?0:1)) entries.addView(label(tr("No scripts found","Скриптов нет"),14,MUTED));
    }
    private static String exampleHint(String key){
        return switch(key){
            case "wave_generator" -> tr("Six sine waves with phase shifts","Шесть синусоид со сдвигом фаз");
            case "audio_reactive" -> tr("Bass drives zoom, treble drives blur","Зум от баса, размытие от высоких частот");
            case "random_animation" -> tr("Repeatable stepped motion","Случайные движения с повторяемым ритмом");
            case "procedural_graph" -> tr("Build Noise → Blur → Output","Собрать Noise → Blur → Output");
            case "geo_array" -> tr("Place and rotate copies of a cube","Копии куба с поворотом");
            case "parameter_linker" -> tr("Bind zoom and rotation to an LFO","Привязать масштаб и поворот к LFO");
            case "auto_beat_cut" -> tr("Split the selected clip on beats","Разрезать клип по битам");
            case "beat_shake" -> tr("Shake on each beat","Добавить тряску на каждом бите");
            case "flash_on_beat" -> tr("Flash on selected beats","Вспышки с заданным интервалом");
            case "auto_zoom" -> tr("Zoom in and settle back","Наезд и возврат к исходному масштабу");
            case "motion_keyframes" -> tr("Animate tilt and horizontal drift","Анимировать наклон и сдвиг по X");
            case "transition_builder" -> tr("Dissolve into the second clip","Растворение перед вторым клипом");
            default -> "";
        };
    }
    private void group(String heading,String group,Map<String,String> files){
        boolean first=true;
        String query=search.getText().toString().toLowerCase(Locale.ROOT).trim().replace(' ','_');
        for(var entry:files.entrySet()){
            String name=entry.getKey(), code=entry.getValue();
            if(code.length()>Python.MAX_CODE||!name.toLowerCase(Locale.ROOT).contains(query))continue;
            boolean signal=ScriptWork.signal(code);
            if((work.nodeId!=null&&!signal)||(work.graph==null&&signal))continue;
            String star="star."+group+"."+name;
            boolean on=store.getBoolean(star,false);
            if(stars&&!on)continue;
            if(first){entries.addView(label(heading,13,MINT));first=false;}
            LinearLayout row=box(true);row.setBackgroundColor(SURFACE);row.setGravity(Gravity.CENTER_VERTICAL);
            key(row,on?"★":"☆",CHIP,()->{store.edit().putBoolean(star,!on).apply();refresh();})
                    .setTextColor(on?MINT:MUTED);
            TextView item=label(name.replace('_',' '),15,INK);
            item.setSingleLine();item.setEllipsize(TextUtils.TruncateAt.END);
            item.setGravity(Gravity.CENTER_VERTICAL);
            boolean builtIn=group.equals("example");
            LinearLayout description=box(false);
            description.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(10),0,dp(5),0);
            item.setTextSize(14);
            description.addView(item);
            if(builtIn){
                TextView hint=label(exampleHint(name),11,MUTED);
                hint.setPadding(dp(10),0,dp(4),0);
                hint.setSingleLine();hint.setEllipsize(TextUtils.TruncateAt.END);
                description.addView(hint);
            }
            description.setOnClickListener(v->replace(()->load(name,code)));
            row.addView(description,new LinearLayout.LayoutParams(0,-1,1));
            row.addView(label(signal?"Live":tr("Action","Макрос"),12,signal?LILAC:MUTED));
            if(group.equals("local"))key(row,"×",CHIP,()->confirm(tr("Delete","Удалить")+" · "+name,
                    tr("Remove the local copy?","Удалить локальную копию?"),()->{
                        store.edit().remove("code."+name).remove(star).apply();refresh();
                    }));
            key(row,"▷",CHIP,()->replace(()->{load(name,code);execute(TEST);})).setContentDescription(tr("Test","Тест")+" "+name);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(builtIn?55:47));
            lp.bottomMargin=dp(2);
            entries.addView(row,lp);
        }
    }
    private void load(String name,String code){
        values.clear();
        title.setText(name);
        pad.source(code);
        complete();
        dirty=false;
        photo.setImageBitmap(work.preview);
        shelf(false);
        message(Python.allowed(code)||examples.containsValue(code)?
                tr("Test on a copy first","Тест на копии проекта"):
                tr("Read the code before allowing it","Проверь код перед запуском"),false);
        controls();
    }
    private void controls(){
        knobs.removeAllViews();
        String code=pad.code();
        boolean signal=work.graph!=null&&(work.nodeId!=null||ScriptWork.signal(code));
        accept.setText(signal?"Live":tr("Apply","Применить"));
        bake.setVisibility(signal?View.VISIBLE:View.GONE);
        try{
            for(var p:Python.params(code)){
                float current=values.getOrDefault(p.key(),p.value());
                TextView name=label(p.key()+"  "+number(current),12,MINT);
                knobs.addView(name);
                SeekBar s=new SeekBar(a);
                s.setMax(1000);
                s.setProgress(Math.round((current-p.min())/(p.max()-p.min())*1000));
                s.setProgressTintList(android.content.res.ColorStateList.valueOf(MINT));
                s.setThumbTintList(android.content.res.ColorStateList.valueOf(MINT));
                s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                    @Override public void onProgressChanged(SeekBar seekBar,int k,boolean user){
                        if(!user||running!=null)return;
                        float v=p.min()+(p.max()-p.min())*(k/1000f);
                        values.put(p.key(),v);name.setText(String.format(Locale.ROOT,"%s  %s",p.key(),number(v)));
                    }
                    @Override public void onStartTrackingTouch(SeekBar s){}
                    @Override public void onStopTrackingTouch(SeekBar s){}
                });
                knobs.addView(s,-1,dp(33));
            }
        }catch(IllegalArgumentException error){knobs.addView(label(error.getMessage(),12,ERROR));}
    }
    private static String number(float v){return String.format(Locale.ROOT,"%.4g",v);}
    private void hideKeyboard(){
        InputMethodManager manager=(InputMethodManager)a.getSystemService(Context.INPUT_METHOD_SERVICE);
        if(manager!=null)manager.hideSoftInputFromWindow(page.getWindowToken(),0);
    }
    private void confirm(String name,String detail,Runnable then){
        new AlertDialog.Builder(getContext()).setTitle(name).setMessage(detail)
                .setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(android.R.string.ok,(d,i)->then.run()).show();
    }
    private void replace(Runnable open){
        if(dirty) confirm(tr("Unsaved changes","Есть изменения"),tr("Discard this draft?","Закрыть без сохранения?"),open);
        else open.run();
    }
    @Override public void onBackPressed(){
        if(running!=null){halt();return;}
        replace(this::dismiss);
    }
    @Override public void dismiss(){
        main.removeCallbacksAndMessages(null);
        if(running!=null){running.cancel();running=null;}
        super.dismiss();
    }
    private String name(){
        String n=title.getText().toString().trim();
        return n.isEmpty()?"script":n;
    }
    private void save(){
        if(running!=null)return;
        String code=pad.code(),name=name();
        if(code.getBytes(StandardCharsets.UTF_8).length>Python.MAX_CODE){message("64 KiB",true);return;}
        Runnable write=()->{
            store.edit().putString("code."+name,code).apply();
            dirty=false;
            toast(tr("Saved","Сохранено")+" · "+name);
        };
        if(store.contains("code."+name)&&!code.equals(store.getString("code."+name,"")))
            confirm(name,tr("Replace your saved script?","Заменить сохранённый скрипт?"),write);
        else write.run();
    }
    private void toast(String text){Toast.makeText(a,text,Toast.LENGTH_SHORT).show();}
    private void file(boolean export){
        if(running!=null)return;
        Intent intent=new Intent(export?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT);
        intent.setType(export?"text/plain":"*/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        if(export){
            writeText=pad.code();
            intent.putExtra(Intent.EXTRA_TITLE,name()+".py");
        }
        try{a.startActivityForResult(intent,export?WRITE:OPEN);}
        catch(ActivityNotFoundException e){toast(tr("No file picker","Нет доступа к выбору файлов"));}
    }
    private static String read(InputStream stream)throws IOException{
        if(stream==null)throw new FileNotFoundException();
        String text=StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(
                ScriptService.read(stream,Python.MAX_CODE))).toString();
        if(text.indexOf(0)>=0)throw new IOException("UTF-8");
        return (text.startsWith("\ufeff")?text.substring(1):text).replace("\r\n","\n").replace('\r','\n');
    }
    boolean result(int request,int result,Intent data){
        if(request!=WRITE && request!=OPEN)return false;
        Uri uri=data==null?null:data.getData();
        if(result!=Activity.RESULT_OK||uri==null||!isShowing())return true;
        String text=writeText;
        new Thread(()->{
            try{
                if(request==WRITE){
                    if(text==null)throw new IOException();
                    try(OutputStream out=a.getContentResolver().openOutputStream(uri,"wt")){
                        if(out==null)throw new FileNotFoundException();
                        out.write(text.getBytes(StandardCharsets.UTF_8));
                    }
                    main.post(()->toast(tr("Exported .py","Файл .py сохранён")));
                }else{
                    String code=read(a.getContentResolver().openInputStream(uri));
                    String filename="imported";
                    try(android.database.Cursor c=a.getContentResolver().query(uri,
                            new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)){
                        if(c!=null&&c.moveToFirst()&&!c.isNull(0))filename=c.getString(0).replaceFirst("(?i)\\.py$","");
                    }catch(RuntimeException ignored){}
                    String id=filename;
                    main.post(()->{if(isShowing()&&running==null)replace(()->load(id,code));});
                }
            }catch(Exception e){main.post(()->toast(e.toString()));}
        },"Python file").start();
        return true;
    }
    private void message(String text,boolean error){
        console.setTextColor(error?ERROR:INK);
        console.setText(text);
        if(error){
            Matcher m=Pattern.compile("line (\\d{1,6})").matcher(text);
            int line=-1;
            while(m.find())line=Integer.parseInt(m.group(1));
            pad.jump(line);
        }
        if(report!=null)report.post(()->report.scrollTo(0,error||running!=null||text.contains(" ms")?
                Math.max(0,console.getTop()-dp(3)):0));
    }
    private void revoke(){
        if(running!=null)return;
        String code=pad.code();
        Python.revoke(code);
        message(Python.allowed(code)?tr("Built-in","Встроенный"):tr("Access revoked","Доступ отозван"),false);
    }
    private void execute(ScriptWork.Mode mode){
        if(RenderTrace.recording()) RenderTrace.event("python."+mode.name());
        if(running!=null)return;
        String code=pad.code();
        if(mode==ATTACH){
            JSONArray items=work.attached();
            for(int i=0;i<items.length();i++){
                JSONObject item=items.optJSONObject(i);
                if(item!=null&&name().equals(item.optString("name"))&&!code.equals(item.optString("code"))){
                    confirm(name(),tr("Replace the project copy?","Заменить скрипт в проекте?"),()->start(mode,code));
                    return;
                }
            }
        }
        if(mode!=ATTACH && !Python.allowed(code)&&!examples.containsValue(code)){
            confirm(tr("Allow this script?","Разрешить этот скрипт?"),tr(
                    "Review the code first. This exact text can run in any project until the app process ends. Test edits a copy. Apply changes your project.",
                    "Сначала проверь код. Этот текст сможет выполняться в любом проекте до остановки приложения. Тест изменяет копию. Применение изменяет проект."),
                    ()->start(mode,code));
        }else start(mode,code);
    }
    private void busy(boolean active){
        pad.setEnabled(!active);title.setEnabled(!active);
        toggle.setEnabled(!active);
        test.setVisibility(active?View.GONE:View.VISIBLE);
        accept.setVisibility(active?View.GONE:View.VISIBLE);
        stop.setVisibility(active?View.VISIBLE:View.GONE);
        for(int k=0;k<knobs.getChildCount();k++)knobs.getChildAt(k).setEnabled(!active);
        if(active)bake.setVisibility(View.GONE);else controls();
    }
    private void halt(){
        if(running==null)return;
        running.cancel();running=null;
        busy(false);message(tr("Stopped","Остановлено"),false);
    }
    private void start(ScriptWork.Mode mode,String code){
        if(!isShowing()||running!=null)return;
        if(split==0)resize();
        hideKeyboard();
        String id=name();
        float[] params;
        main.removeCallbacks(updateControls);
        try{
            params=Python.defaults(code);
            int i=0;
            for(var p:Python.params(code))params[i++]=values.getOrDefault(p.key(),p.value());
            if(mode!=ATTACH)Python.trust(code);
        }catch(RuntimeException e){message(e.getMessage(),true);return;}
        Python.Task task=new Python.Task();
        running=task;busy(true);
        message(tr("Running…","Запуск…"),false);
        new Thread(()->{
            Python.executing.set(task);
            try{
                long[] last={0};
                var out=work.run(id,code,params,mode,task,(label,done,total)->{
                    long now=SystemClock.elapsedRealtime();
                    if(done!=total&&now-last[0]<100)return;
                    last[0]=now;
                    main.post(()->{if(running==task)message(label+"   "+done+" / "+total,false);});
                });
                task.check();
                main.post(()->{
                    if(!isShowing()||running!=task||task.cancelled)return;
                    running=null;busy(false);
                    if(mode==TEST){
                        photo.setImageBitmap(out.preview()!=null?out.preview():work.preview);
                        message(out.text(),false);
                    }else{
                        work.commit.apply(out.graph(),out.timeline(),out.selected());
                        dismiss();
                    }
                });
            }catch(Exception|OutOfMemoryError e){
                String text=e.getMessage()==null?e.toString():e.getMessage();
                main.post(()->{
                    if(running!=task||!isShowing())return;
                    running=null;busy(false);message(text,true);
                });
            }finally{Python.executing.remove();}
        },"Python studio").start();
    }
}
