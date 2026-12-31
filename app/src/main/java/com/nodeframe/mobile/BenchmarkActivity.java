package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;
import static com.nodeframe.mobile.BenchReport.clock;
import static com.nodeframe.mobile.BenchReport.ms;
import static com.nodeframe.mobile.BenchReport.one;

import android.app.Activity;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.*;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Local, user-initiated performance lab. No project or recording session is replaced. */
public final class BenchmarkActivity extends Activity {
    private static final AtomicBoolean BUSY=new AtomicBoolean();
    private static final int SAVE=174, PICK=175;
    private String selected;
    private TemplateRange range;
    private int storage, codec;
    private volatile long copied=-1;
    private static final int[][] SIZES={{320,180},{640,360},{640,640},{1280,720}};
    private static final int[] RATES={14,30,60};
    private final Handler main=new Handler(Looper.getMainLooper());
    private final AtomicBoolean stop=new AtomicBoolean();
    private record Display(BenchRunner.Progress progress, Bitmap preview) {}
    private final AtomicReference<Display> latest=new AtomicReference<>();
    private int bg,surface,card,ink,muted,accent,onAccent,hot;
    private LinearLayout panel,footer;
    private ScrollView scroll,details;
    private FrameLayout stage;
    private ImageView image;
    private ProgressBar progress;
    private TextView caption,sub,elapsed,badge,headline,timing,technical,counts,eta,stopButton;
    private BenchMeter meter;
    private BenchJournal journal;
    private BenchPlan plan;
    private long began;
    private int mode=1,size=1,rate=1;
    private int lastNumber;
    private boolean running,live=true;
    private String all="",shortReport="",toSave;
    private Bitmap cover;

    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}

    private LinearLayout box(boolean vertical){
        LinearLayout v=new LinearLayout(this);
        v.setOrientation(vertical?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        if(!vertical)v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }

    private static LinearLayout.LayoutParams fill(int h){return new LinearLayout.LayoutParams(0,h,1);}
    private static LinearLayout.LayoutParams remaining(){return new LinearLayout.LayoutParams(-1,0,1);}

    private TextView text(String msg,int sp,int color,boolean bold){
        TextView v=new TextView(this);
        v.setText(msg);
        v.setTextSize(sp);
        v.setTextColor(color);
        if(bold)v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }

    private TextView single(String msg,int sp,int color){
        TextView v=text(msg,sp,color,true);
        v.setSingleLine();
        v.setEllipsize(TextUtils.TruncateAt.END);
        return v;
    }

    private void color(TextView v,int fill,int foreground){
        v.setTextColor(foreground);
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x448797ac),
                StudioSurfaces.plate(fill,dp(13),0,0),null));
    }

    private TextView button(String label,Runnable job){
        TextView v=single(label,13,ink);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(5),0,dp(5),0);
        v.setOnClickListener(ignored->job.run());
        v.setFocusable(true);
        color(v,card,ink);
        return v;
    }

    private TextView action(String label,boolean primary,Runnable job){
        TextView v=button(label,job);
        if(primary)color(v,accent,onAccent);
        LinearLayout.LayoutParams params=fill(dp(44));
        if(footer.getChildCount()!=0)params.setMarginStart(dp(6));
        footer.addView(v,params);
        return v;
    }

    private TextView line(String msg,int sp,int color,boolean bold){
        TextView v=text(msg,sp,color,bold);
        v.setPadding(0,dp(5),0,dp(4));
        panel.addView(v,-1,-2);
        return v;
    }

    @Override protected void onCreate(Bundle saved){
        super.onCreate(saved);
        if(saved!=null){
            mode=saved.getInt("mode",1); size=saved.getInt("size",1); rate=saved.getInt("rate",1);
            live=saved.getBoolean("live",true);
            selected=saved.getString("video");
            storage=saved.getInt("storage",0);
            codec=saved.getInt("codec",0);
            if(saved.containsKey("to"))range=new TemplateRange(saved.getLong("from"),saved.getLong("to"));
        }
        boolean light=getIntent().getBooleanExtra("light",false);
        bg=light?0xfff2f5fa:0xff0b1018;
        surface=light?0xffffffff:0xff141d29;
        card=light?0xffe5ecf3:0xff222f41;
        ink=light?0xff122535:0xfff2f6fd;
        muted=light?0xff465e72:0xffa5b8cf;
        accent=light?0xff006b59:0xff77f0cb;
        onAccent=light?0xffffffff:0xff062920;
        hot=light?0xffac3d21:0xffffab83;
        journal=new BenchJournal(getNoBackupFilesDir());
        build();
        setup();
        DebugTools.async(()->{
            Bitmap poster=BenchPattern.draw(480,270,0);
            main.post(()->{
                cover=poster;
                if(!isDestroyed() && !running && details.getVisibility()!=View.VISIBLE && lastNumber==0)
                    image.setImageBitmap(cover);
            });
        });
    }

    private void build(){
        LinearLayout root=box(true);
        root.setBackgroundColor(bg);
        root.setPadding(dp(12),dp(4),dp(12),dp(10));
        if(Build.VERSION.SDK_INT>=30)root.setOnApplyWindowInsetsListener((v,insets)->{
            android.graphics.Insets i=insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(i.left+dp(12),i.top+dp(4),i.right+dp(12),i.bottom+dp(10));
            return insets;
        });
        LinearLayout header=box(false);
        root.addView(header,-1,dp(48));
        header.addView(button(tr("‹  Debug","‹  Дебаг"),this::back),dp(86),dp(40));
        TextView title=single(tr("Render benchmark","Стресс-тест рендера"),17,ink);
        title.setPadding(dp(12),0,dp(6),0);
        header.addView(title,fill(-1));
        elapsed=single("",14,accent);
        elapsed.setTypeface(Typeface.MONOSPACE);
        header.addView(elapsed,-2,-1);

        LinearLayout content=box(false);
        root.addView(content,remaining());
        LinearLayout left=box(true);
        content.addView(left,fill(-1));
        stage=new FrameLayout(this);
        stage.setBackground(StudioSurfaces.plate(0xff050911,dp(18),0,0));
        stage.setClipToOutline(true);
        left.addView(stage,remaining());
        image=new ImageView(this);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setContentDescription(tr("Current rendered frame","Текущий кадр рендера"));
        stage.addView(image,-1,-1);
        badge=single("",11,0xffd1ffed);
        badge.setBackground(StudioSurfaces.plate(0xd5152531,dp(10),0,0));
        badge.setPadding(dp(9),0,dp(9),0);
        FrameLayout.LayoutParams chip=new FrameLayout.LayoutParams(-2,dp(27),Gravity.TOP|Gravity.START);
        chip.setMargins(dp(10),dp(9),dp(10),0);
        stage.addView(badge,chip);
        details=new ScrollView(this);
        details.setBackgroundColor(surface);
        details.setVisibility(View.GONE);
        stage.addView(details,-1,-1);
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        progress.setMax(1000);
        progress.setProgressTintList(ColorStateList.valueOf(accent));
        progress.setProgressBackgroundTintList(ColorStateList.valueOf(card));
        left.addView(progress,-1,dp(11));
        caption=single("",16,ink);
        sub=single("",12,muted);
        left.addView(caption,-1,dp(23));
        left.addView(sub,-1,dp(21));

        LinearLayout rail=box(true);
        rail.setBackground(StudioSurfaces.plate(surface,dp(18),0,0));
        rail.setPadding(dp(12),dp(6),dp(12),dp(10));
        int dpWidth=getResources().getConfiguration().screenWidthDp;
        LinearLayout.LayoutParams side=new LinearLayout.LayoutParams(dp(Math.max(254,Math.min(372,dpWidth*42/100))),-1);
        side.setMarginStart(dp(12));
        content.addView(rail,side);
        scroll=new ScrollView(this);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        panel=box(true);
        scroll.addView(panel,-1,-2);
        rail.addView(scroll,remaining());
        footer=box(false);
        rail.addView(footer,-1,dp(50));
        setContentView(root);
    }

    private void reset(){
        panel.removeAllViews(); footer.removeAllViews();
        scroll.scrollTo(0,0);
        details.setVisibility(View.GONE); details.removeAllViews();
        progress.setProgress(0);
    }

    private void choices(String[] labels,int selected,java.util.function.IntConsumer onSelect) {
        LinearLayout row=box(false);
        panel.addView(row,-1,dp(43));
        for(int i=0;i<labels.length;i++) {
            int index=i;
            TextView v=button(labels[i],()->{
                onSelect.accept(index);
                for(int k=0;k<row.getChildCount();k++){
                    TextView other=(TextView)row.getChildAt(k);
                    other.setSelected(k==index);
                    color(other,k==index?accent:card,k==index?onAccent:ink);
                }
                describe();
            });
            v.setTextSize(labels.length==4?11:12);
            if(Build.VERSION.SDK_INT>=26)v.setAutoSizeTextTypeUniformWithConfiguration(
                    9,12,1,android.util.TypedValue.COMPLEX_UNIT_SP);
            v.setSelected(i==selected);
            if(i==selected)color(v,accent,onAccent);
            LinearLayout.LayoutParams lp=fill(dp(38));
            if(i>0)lp.setMarginStart(dp(4));
            row.addView(v,lp);
        }
    }

    private void pickVideo(){
        Intent files=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).setType("video/*");
        DeviceGallery.launch(this,PICK,GalleryIndex.VIDEO,1,tr("Test video","Видео для теста"),
                files,true,BenchScene.FPS,0);
    }

    private BenchInput input(){
        return selected==null?null:new BenchInput(selected,range,BenchInput.Storage.values()[storage],
                codec==0?null:ExportSettings.Codec.values()[codec-1]);
    }

    private void setup(){
        reset();
        lastNumber=0; elapsed.setText("");
        image.setImageBitmap(cover);
        LinearLayout source=box(false);
        panel.addView(source,-1,dp(46));
        source.addView(button(selected==null?tr("+ Choose video","+ Своё видео"):
                tr("Replace video","Сменить видео"),this::pickVideo),fill(dp(41)));
        if(selected!=null){
            LinearLayout.LayoutParams clear=fill(dp(41)); clear.setMarginStart(dp(5));
            source.addView(button(tr("Built-in clips","Встроенные"),()->{
                selected=null;range=null;storage=codec=0;setup();
            }),clear);
            line(input().range()+"   ·   "+tr("up to 4 s","до 4 с"),13,accent,true);
            choices(new String[]{tr("Original","Оригинал"),tr("Copy","Копия"),tr("Compare","Сравнить")},storage,x->storage=x);
            line(tr("Copy and Compare temporarily store the entire file in the app cache. No changes to your video.",
                    "«Копия» и «Сравнить» временно сохранят весь файл в кэше приложения. Оригинал останется без изменений."),12,muted,false);
            line(tr("Also encode a temporary MP4","Записать тестовый MP4"),13,ink,true);
            choices(new String[]{tr("Off","Выкл."),"H.264","H.265"},codec,x->codec=x);
            line(tr("Silent, 30 fps. Deleted after checking.","Без звука, 30 кадров/с. Удаляется после проверки."),12,muted,false);
        }
        line(tr("Test suite","Программа теста"),13,ink,true);
        choices(new String[]{tr("Quick","Быстро"),tr("All FX","Все FX"),tr("Stress","Нагрузка"),tr("Video","Видео")},mode,x->mode=x);
        line(tr("Frame size","Размер кадра"),13,ink,true);
        choices(new String[]{"180p","360p","640²","720p"},size,x->size=x);
        line(tr("Target FPS  ·  comparison only","Цель FPS  ·  для сравнения"),13,ink,true);
        choices(new String[]{"14","30","60"},rate,x->rate=x);
        line(tr("Moving previews","Показ кадров"),13,ink,true);
        choices(new String[]{tr("Live","Включён"),tr("Hidden","Скрыт")},live?0:1,x->live=x==0);
        line(tr("Flashes possible. Leaving stops the test. Only MP4 tests include encoding.",
                "Возможны вспышки. Выход остановит тест. Кодирование входит только в замер MP4."),12,muted,false);
        if(journal.exists()) action(journal.interrupted()?tr("Interrupted","Прервано"):tr("Last report","Отчёт"),false,this::loadPrevious);
        action(tr("Run test","Запустить"),true,this::startRun);
        describe();
    }

    private static String fmt(String format,Object... args){
        return String.format(AppLanguage.locale(),format,args);
    }

    private String resolution(){
        return fmt("%d × %d   ·   %d FPS",plan.width,plan.height,plan.target);
    }

    private void describe(){
        plan=new BenchPlan(BenchPlan.Mode.values()[mode],SIZES[size][0],SIZES[size][1],RATES[rate],input());
        badge.setText(resolution());
        caption.setText(switch(plan.mode){
            case VIDEO -> tr("Video only","Только видео");
            case ALL -> tr("All effects","Все эффекты")+"   ·   "+plan.cases.size()+tr(" tests"," проверок");
            case QUICK -> tr("Quick check","Быстрый прогон")+"   ·   "+plan.cases.size();
            case STRESS -> tr("Continuous load  ·  90 s","Непрерывная нагрузка  ·  90 с");
        });
        sub.setText(plan.input!=null?plan.input.range()+"   ·   "+tr("Your video","Своё видео"):switch(plan.mode){
            case VIDEO -> tr("Built-in AVC and HEVC","Встроенные AVC и HEVC");
            case STRESS -> tr("Repeated video, 3D, GLSL and multi-layer scenes","По кругу идут видео, 3D, GLSL и слои");
            case QUICK -> tr("Two codecs, 3D and demanding effects","Два кодека, 3D и тяжёлые эффекты");
            case ALL -> tr("Built-in scenes · several minutes · flashes","Встроенные сцены · несколько минут · вспышки");
        });
    }

    private void startRun(){
        if(running)return;
        if(!BUSY.compareAndSet(false,true)){
            toast(tr("The previous run is finishing","Завершается прошлый прогон"));
            return;
        }
        describe();
        copied=-1;
        running=true;
        stop.set(false);
        began=System.nanoTime();
        reset();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        image.setImageDrawable(null);
        headline=line(tr("Preparing scenes…","Подготовка сцен…"),16,ink,true);
        timing=line("—",24,accent,true);
        technical=line("",13,muted,false);
        meter=new BenchMeter(this);
        meter.colors(accent,hot,muted);
        panel.addView(meter,-1,dp(52));
        counts=line("",13,ink,false);
        eta=line("",12,muted,false);
        line(tr("Orange bars exceed the frame budget. Timings exclude display.",
                "Оранжевые столбики выше бюджета кадра. Время вывода на экран исключено."),12,muted,false);
        stopButton=action(tr("Stop and show results","Стоп и результаты"),false,this::cancel);
        color(stopButton,card,hot);
        caption.setText(tr("Preparing inputs…","Подготовка исходников…"));
        badge.setText(live?tr("LIVE","РЕНДЕР"):tr("PREVIEW OFF","ПОКАЗ ВЫКЛ."));
        sub.setText(resolution());
        main.post(pulse);
        new Thread(this::work,"TouchSensor-benchmark").start();
    }

    private final Runnable pulse=new Runnable(){
        @Override public void run(){
            if(!running || isDestroyed())return;
            long now=System.nanoTime()-began;
            elapsed.setText(clock(now));
            Display update=latest.getAndSet(null);
            if(update!=null)showProgress(update,now);
            long bytes=copied;
            if(bytes>=0){
                headline.setText(tr("Copying into cache…","Копирование в кэш…"));
                timing.setText(fmt("%.1f MiB",bytes/1048576.));
            }
            if(plan.mode==BenchPlan.Mode.STRESS)
                progress.setProgress((int)Math.min(1000,now/(1_000_000L*BenchPlan.STRESS_SECONDS)));
            main.postDelayed(this,50);
        }
    };

    private void showProgress(Display update,long now){
        BenchRunner.Progress p=update.progress();
        boolean stress=plan.mode==BenchPlan.Mode.STRESS;
        if(update.preview()!=null)image.setImageBitmap(update.preview());
        if(!stress)progress.setProgress((int)(1000.*(p.number()-1+p.frame()/(double)p.total())/plan.cases.size()));
        if(lastNumber!=p.number()){
            lastNumber=p.number();
            if(update.preview()==null)image.setImageDrawable(null);
            badge.setText((live?"":"◌   ")+p.test().group().name()+"   /   "+p.number()+(stress?"":" · "+plan.cases.size()));
            caption.setText(p.test().label());
            headline.setText(tr("Preparing…","Подготовка…"));
            timing.setText("—");
            technical.setText("");
        }
        sub.setText(fmt("%s   ·   %s", resolution(), p.test().key()));
        if(p.last()>0){
            meter.push(p.last(),plan.target);
            headline.setText(p.frame()==0?tr("First frame","Первый кадр"):
                    tr("Measured frames","Замер кадров")+"   "+p.frame()+" / "+p.total());
            timing.setText(fmt(tr("%s ms","%s мс"),ms(p.last())));
            timing.setTextColor(p.last()*plan.target>1_000_000_000L?hot:accent);
            if(p.frame()>0)technical.setText(fmt(tr("Mean %s ms   ·   %s FPS","Среднее %s мс   ·   %s FPS"),
                    ms(p.mean()),one(1e9/Math.max(1,p.mean()))));
        }
        counts.setText(tr("Over budget  ","Сверх бюджета  ")+p.over()+"   ·   "+tr("Errors  ","Ошибок  ")+p.failures());
        String left=stress?clock(Math.max(0,BenchPlan.STRESS_SECONDS*1_000_000_000L-now)):
                p.number()<5?"…":"≈ "+clock(now*(plan.cases.size()-p.number()+1)/(p.number()-1));
        String heat=switch(p.thermal()){
            case 0 -> tr("normal","норма");
            case 1 -> tr("light","слабый");
            case 2 -> tr("moderate","средний");
            default -> p.thermal()<0?"—":tr("high","сильный");
        };
        eta.setText(fmt(tr("Remaining %s   ·   Heat %s","Осталось %s   ·   Нагрев %s"),left,heat));
    }

    private void work(){
        Context app=getApplicationContext();
        BenchReport result=null;
        String full="",compact="";
        boolean saved=false;
        try(BenchJournal log=journal) {
            result=new BenchReport(plan,DebugTools.device(app)+"\n"+new Date());
            log.start(result.header);
            PowerManager power=app.getSystemService(PowerManager.class);
            BenchRunner.Monitor monitor=new BenchRunner.Monitor(){
                @Override public int thermal(){
                    if(Build.VERSION.SDK_INT>=29 && power!=null)try{
                        return power.getCurrentThermalStatus();
                    }catch(RuntimeException ignored){ }
                    return -1;
                }
                @Override public void checkpoint(String line){ log.append(line); }
                @Override public void copying(long bytes){ copied=bytes; }
                @Override public void update(BenchRunner.Progress p,Bitmap frame){
                    copied=-1;
                    if(stop.get())return;
                    Bitmap copy=null;
                    if(live && frame!=null){
                        // The renderer may reuse a surface or release the source immediately after return.
                        int w=frame.getWidth(), h=frame.getHeight(), edge=Math.max(w,h);
                        copy=edge>720?Bitmap.createScaledBitmap(frame,Math.max(1,w*720/edge),Math.max(1,h*720/edge),true)
                                :frame.copy(Bitmap.Config.ARGB_8888,false);
                    }
                    latest.set(new Display(p,copy));
                }
            };
            new BenchRunner(app,result,monitor,stop::get).run();
            compact=result.summary();
            full=result.full();
            saved=log.finish(full);
        }catch(OutOfMemoryError | RuntimeException | LinkageError error){
            RenderTrace.error("benchmark.abort",error);
            result=null;
        }finally{
            try {BenchMedia.clean(app);}catch(RuntimeException ignored){ }
            BUSY.set(false);
            BenchReport done=result;
            boolean persisted=saved;
            String report=full,summary=compact;
            main.post(()->finishRun(done,report,summary,persisted));
        }
    }

    private void finishRun(BenchReport result,String report,String summary,boolean persisted){
        running=false;
        main.removeCallbacks(pulse);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Display update=latest.getAndSet(null);
        if(isDestroyed() || isFinishing())return;
        if(update!=null && update.preview()!=null)image.setImageBitmap(update.preview());
        if(result==null){
            setup();
            toast(tr("Test interrupted. Check the last report.","Прогон прерван. Открой последний отчёт."));
            return;
        }
        all=report; shortReport=summary;
        showResult(result);
        if(!persisted)toast(tr("Could not save locally. Copy this report.","Не удалось сохранить. Скопируй отчёт."));
    }

    private void cancel(){
        if(!running)return;
        stop.set(true);
        stopButton.setText(tr("Finishing this frame…","Завершаю кадр…"));
        stopButton.setEnabled(false);
    }

    private void back(){
        if(running)cancel();
        finish();
    }

    @Override protected void onPause(){
        cancel();
        super.onPause();
    }

    @Override protected void onDestroy(){
        main.removeCallbacks(pulse);
        super.onDestroy();
    }

    @Override protected void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);
        out.putInt("mode",mode); out.putString("video",selected); out.putInt("storage",storage); out.putInt("codec",codec);
        if(range!=null){out.putLong("from",range.from());out.putLong("to",range.to());}
        out.putInt("rate",rate); out.putInt("size",size); out.putBoolean("live",live);
    }

    private void loadPrevious(){
        if(BUSY.get()){
            toast(tr("Finishing the previous run…","Завершается прошлый прогон…")); return;
        }
        try{
            all=journal.previous();
            int beginDetails=all.indexOf("\n-- All results in order --");
            if(beginDetails>0)shortReport=all.substring(0,beginDetails);
            else if(all.length()>7200)shortReport=all.substring(0,850)+"\n…\n"+all.substring(all.length()-6000);
            else shortReport=all;
            showResult(null);
        }catch(IOException e){toast(tr("Report unavailable","Отчёт недоступен"));}
    }

    private void showResult(BenchReport report){
        reset();
        action(tr("New run","Новый тест"),false,this::setup);
        action(tr("Copy for chat","Для чата"),true,()->copy(shortReport));
        boolean interrupted=report==null && journal.interrupted();
        if(report!=null){
            boolean stress=report.plan.mode==BenchPlan.Mode.STRESS;
            String title=switch(report.reason){
                case "COMPLETE" -> tr("Run complete","Прогон завершён");
                case "THERMAL" -> tr("Stopped due to heat","Остановлено из-за нагрева");
                case "MEMORY" -> tr("Memory limit reached","Не хватило памяти");
                case "TIME_LIMIT" -> stress?tr("Load complete","Нагрузка завершена"):tr("Time limit reached","Лимит времени");
                case "SOURCE_FAILED" -> tr("Cannot read selected video","Не удалось прочитать видео");
                case "STOPPED" -> tr("Stopped","Остановлено");
                default -> tr("Interrupted","Прервано");
            };
            elapsed.setText(clock(report.elapsed));
            badge.setText(fmt(tr("%s   ·   Frames %d","%s   ·   Кадров %d"),
                    report.rows.size()+(stress?"":" / "+plan.cases.size()),report.frames));
            caption.setText(title);
            sub.setText(fmt(tr("Over budget %d / %d   ·   Errors %d","Сверх бюджета %d / %d   ·   Ошибок %d"),
                    report.over,report.frames,report.failures));
            progress.setProgress(stress?(int)Math.min(1000,report.elapsed/(1_000_000L*BenchPlan.STRESS_SECONDS))
                    :1000*report.rows.size()/report.plan.cases.size());
            if(report.plan.input!=null){
                line(tr("Video · mean / p95, ms","Видео · среднее / p95, мс"),13,accent,true);
                for(BenchReport.Row r:report.rows){
                    if(r.scene.group()!=BenchPlan.Group.SOURCE || r.number>plan.cases.size())break;
                    boolean ok=r.status.equals("OK");
                    line(r.scene.label()+"   "+(ok?"":r.status.split(" ")[0]),13,ok?ink:hot,true);
                    if(r.count>0)line(ms(r.mean())+" / "+ms(r.percentile(95))+
                            (r.mp4Wall>0?"   ·   MP4 "+one(r.mp4Wall/1e9)+tr(" s"," с"):
                            tr("   ·   First ","   ·   Первый ")+ms(r.first)),13,muted,false);
                }
                BenchInput input=report.plan.input;
                if(!input.copySummary().isEmpty())line(input.copySummary(),12,input.localReady()?muted:hot,false);
            }
            line(tr("Measured render time","Чистое время рендера"),13,muted,true);
            line(one(report.measured/1e9)+tr(" s"," с")+"   ·   "+
                    one(report.frames*1e9/Math.max(1,report.measured))+" FPS",21,ink,true);
            line(tr("Errors ","Ошибок ")+report.failures+"   ·   "+tr("Slow caps ","Сокращено ")+report.limited,
                    13,report.failures+report.limited>0?hot:muted,false);
        }else{
            caption.setText(interrupted?tr("Interrupted run","Прерванный прогон"):tr("Last report","Последний отчёт"));
            sub.setText(tr("Scroll the report for per-scene details","Листай отчёт, чтобы увидеть все замеры"));
            line(caption.getText().toString(),17,ink,true);
            if(interrupted){
                int last=all.lastIndexOf("\n> ");
                String name=last<0?"—":all.substring(last+3).split("\n",2)[0];
                line(tr("Last started  ","Последняя сцена  ")+name,14,hot,true);
            }
        }
        LinearLayout buttons=box(false);
        panel.addView(buttons,-1,dp(46));
        TextView copy=button(tr("Copy all","Копировать всё"),()->copy(all));
        buttons.addView(copy,fill(dp(40)));
        TextView save=button(tr("Save .txt","Сохранить .txt"),this::save);
        LinearLayout.LayoutParams right=fill(dp(40)); right.setMarginStart(dp(6));
        buttons.addView(save,right);
        if(report!=null){
            panel.addView(button(tr("All frame timings","Все замеры"),()->showLog(false)),-1,dp(40));
            line(tr("Slowest  ·  mean / p95, ms","Тяжёлые сцены  ·  среднее / p95, мс"),13,ink,true);
            int rank=0;
            for(BenchReport.Row row:report.worst()){
                if(++rank>8)break;
                line(rank+"   "+row.scene.label(),13,ink,true);
                line(ms(row.mean())+"  /  "+ms(row.percentile(95))+"   ·   "+one(row.fps())+" FPS",13,muted,false);
            }
            if(report.failures>0)for(BenchReport.Row row:report.rows)if(row.status.startsWith("ERROR"))
                line(row.scene.key()+"   "+row.status,12,hot,false);
        }else showLog(interrupted);
    }

    private void showLog(boolean end){
        details.removeAllViews();
        details.setVisibility(View.VISIBLE);
        TextView text=text(all,12,ink,false);
        text.setTextIsSelectable(true);
        text.setTypeface(Typeface.MONOSPACE);
        text.setPadding(dp(12),dp(10),dp(12),dp(10));
        details.addView(text,-1,-2);
        details.post(()->details.fullScroll(end?View.FOCUS_DOWN:View.FOCUS_UP));
    }

    private void copy(String report){
        try {
            ClipData data=ClipData.newPlainText("TouchSensor benchmark",report);
            PersistableBundle extras=new PersistableBundle();
            extras.putBoolean("android.content.extra.IS_SENSITIVE",true);
            data.getDescription().setExtras(extras);
            getSystemService(ClipboardManager.class).setPrimaryClip(data);
            toast(tr("Report copied","Отчёт скопирован"));
        }catch(RuntimeException error){toast(tr("Copy failed. Save .txt instead.","Не удалось скопировать. Сохрани .txt."));}
    }

    private void save(){
        toSave=all;
        try {
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("text/plain").putExtra(Intent.EXTRA_TITLE,"TouchSensor-benchmark.txt"),SAVE);
        }catch(RuntimeException unavailable){toast(tr("File picker unavailable","Не удалось выбрать файл"));}
    }

    @Override protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);
        if(code==PICK && result==RESULT_OK && data!=null && data.getData()!=null && !running){
            try{
                TemplateRange bounds=TemplateTrim.selection(data);
                String uri=data.getData().toString();
                new BenchInput(uri,bounds,BenchInput.Storage.ORIGINAL);
                selected=uri;
                range=bounds;
                setup();
            }catch(IllegalArgumentException e){
                toast(tr("Choose a video range of at least two frames","Выдели в видео хотя бы два кадра"));
            }
            return;
        }
        if(code!=SAVE || result!=RESULT_OK || data==null || data.getData()==null)return;
        Uri uri=data.getData();
        String pending=toSave;
        DebugTools.async(()->{
            try {
                String output=pending==null?journal.previous():pending;
                if(!"content".equals(uri.getScheme()))throw new IOException();
                try(OutputStream out=getContentResolver().openOutputStream(uri,"wt")){
                    if(out==null)throw new IOException();
                    out.write(output.getBytes(StandardCharsets.UTF_8));
                }
                main.post(()->toast(tr("Report saved","Отчёт сохранён")));
            }catch(IOException | RuntimeException e){main.post(()->toast(tr("Save failed","Ошибка сохранения")));}
        });
    }

    private void toast(String message){Toast.makeText(getApplicationContext(),message,Toast.LENGTH_SHORT).show();}
}
