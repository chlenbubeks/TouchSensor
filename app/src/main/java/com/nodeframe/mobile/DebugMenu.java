package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import android.app.Activity;
import android.app.Dialog;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.*;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/** A single diagnostics sheet for the launcher, graph, Timeline and Cut Edit. */
final class DebugMenu extends Dialog {
    private static final int SAVE_REPORT=17011;
    private final Activity host;
    private final Context app;
    private final int bg,surface,ink,muted,accent,onAccent,red;
    private final LinearLayout root;
    private final ScrollView scroll;
    private final TextView status,body,record,copy,clear;
    private final TextView[] tabs=new TextView[5];
    private int page,revision;
    private boolean confirm;
    private final Runnable resetClear=()->resetLabel();
    private final Runnable pulse=new Runnable(){
        public void run(){
            if(!isShowing())return;
            updateCounts();
            status.postDelayed(this,1000);
        }
    };
    private int dp(int amount){return Math.round(amount*host.getResources().getDisplayMetrics().density);}
    private TextView label(String caption,int size,int color) {
        TextView v=new TextView(host);
        v.setText(caption); v.setTextSize(size); v.setTextColor(color);
        v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }
    private LinearLayout strip(boolean horizontalScroll){
        LinearLayout row=new LinearLayout(host);
        row.setGravity(Gravity.CENTER_VERTICAL);
        if(horizontalScroll){
            HorizontalScrollView rail=new HorizontalScrollView(host);
            rail.setHorizontalScrollBarEnabled(false);
            rail.addView(row);
            root.addView(rail,-1,dp(44));
        } else root.addView(row,-1,dp(42));
        return row;
    }
    private TextView button(LinearLayout row,String text,Runnable action){
        TextView v=label(text,13,ink);
        v.setSingleLine(true); v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setPadding(dp(12),0,dp(12),0);
        v.setGravity(Gravity.CENTER);
        v.setMinWidth(dp(42));
        v.setOnClickListener(t->action.run());
        style(v,surface,ink);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,dp(40));
        p.setMarginEnd(dp(5));
        row.addView(v,p);
        return v;
    }
    private void style(TextView v,int fill,int color){
        v.setTextColor(color);
        v.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x336ca7cd),
                StudioSurfaces.plate(fill,dp(16),0,0),null));
    }
    static String title(){
        return tr("Debug menu","Дебаг-меню");
    }
    static void open(Activity activity,boolean light) {
        if(!activity.isFinishing()&&!activity.isDestroyed())new DebugMenu(activity,light).show();
    }
    private DebugMenu(Activity activity,boolean light) {
        super(activity);
        host=activity; app=host.getApplicationContext();
        bg=light?0xfff4f7fb:0xff10151e;
        surface=light?0xffe4eaf2:0xff222c3b;
        ink=light?0xff142438:0xffedf4ff;
        muted=light?0xff40546c:0xffafc0d6;
        accent=light?0xff006852:0xff84edcb;
        onAccent=light?Color.WHITE:0xff0c2723;
        red=light?0xff9e2733:0xffffacac;
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window window=getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setDimAmount(.56f);
        root=new LinearLayout(host);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(StudioSurfaces.plate(bg,dp(22),0,0));
        root.setPadding(dp(12),dp(7),dp(8),dp(9));
        LinearLayout head=strip(false);
        TextView title=label(tr("Debug menu","Дебаг-меню"),16,ink);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(dp(5),0,dp(10),0);
        head.addView(title,-2,-1);
        status=label("",11,muted);
        status.setMaxLines(2);
        head.addView(status,new LinearLayout.LayoutParams(0,-1,1));
        button(head,"×",this::dismiss).setContentDescription(tr("Close","Закрыть"));
        LinearLayout controls=strip(true);
        style(button(controls,tr("Benchmark","Стресс-тест"),()->host.startActivity(
                new Intent(host,BenchmarkActivity.class).putExtra("light",light))),accent,onAccent);
        record=button(controls,"",this::toggle);
        copy=button(controls,tr("Copy report","Копировать отчёт"),()->copy(false));
        button(controls,tr("Save .txt","Сохранить .txt"),this::save);
        button(controls,tr("Refresh","Обновить"),this::refresh);
        button(controls,tr("Copy for chat","Кратко для чата"),()->copy(true));
        button(controls,tr("Mark","Метка"),()->{
            if(!RenderTrace.recording()){toast(tr("Start recording first","Сначала включи запись"));return;}
            RenderTrace.event("--- user marker ---"); select(3);
        });
        clear=button(controls,"",this::clearLog);
        resetLabel();
        LinearLayout pages=strip(true);
        String[] names={tr("Summary","Сводка"),tr("FX & stages","Эффекты и этапы"),tr("Frames","Кадры"),
                tr("Actions","Действия"),tr("Device","Устройство")};
        for(int i=0;i<tabs.length;i++){
            int at=i;
            tabs[i]=button(pages,names[i],()->select(at));
        }
        scroll=new ScrollView(host);
        body=label("",12,ink);
        body.setPadding(dp(6),dp(8),dp(8),dp(20));
        body.setLineSpacing(dp(3),1.04f);
        body.setTextIsSelectable(true);
        scroll.addView(body,-1,-2);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(root);
        setOnDismissListener(d->{ revision++; status.removeCallbacks(pulse); clear.removeCallbacks(resetClear); });
    }
    @Override protected void onStart(){
        super.onStart();
        android.util.DisplayMetrics m=host.getResources().getDisplayMetrics();
        getWindow().setLayout(Math.min(dp(840),m.widthPixels-dp(14)),Math.min(dp(680),m.heightPixels-dp(18)));
        select(0);
        status.postDelayed(pulse,1000);
    }
    private void updateCounts(){
        boolean run=RenderTrace.recording();
        RenderTrace.Session current=RenderTrace.session();
        status.setTextColor(run?accent:muted);
        String counts=current==null?tr("Off","Выкл."):current.counts()
                .replace("frames",tr("frames","кадр.")).replace("events",tr("events","соб."));
        status.setText(run?String.format(java.util.Locale.ROOT,"● REC  %s",counts):counts);
        record.setText(run?tr("Stop","Стоп"):current==null?tr("Start log","Записать"):tr("Resume","Продолжить"));
        style(record,run?red:accent,run?bg:onAccent);
    }
    private void toggle(){
        if(RenderTrace.recording())DebugTools.stop(app,true);
        else DebugTools.start(app);
        resetLabel();
        select(0);
    }
    private void resetLabel(){
        confirm=false; clear.setText(tr("Clear","Очистить")); clear.setTextColor(red);
    }
    private void clearLog(){
        if(!confirm){
            confirm=true;
            clear.setText(tr("Confirm clear","Точно очистить?"));
            clear.postDelayed(resetClear,4000);
            return;
        }
        clear.removeCallbacks(resetClear);
        DebugTools.clear(app);resetLabel();select(0);
    }
    private void select(int index) {
        page=index;
        for(int i=0;i<tabs.length;i++){
            style(tabs[i],i==page?surface:bg,i==page?accent:muted);
            tabs[i].setSelected(i==page);
        }
        refresh();
    }
    private String help(){
        return tr("Start a log, close this panel and play the slow section with and without the effect. Return here, stop and copy the report. Recording continues across editors. Refresh for a new snapshot.",
                "Нажми «Записать», закрой меню и проиграй медленный участок без эффекта и с ним. Вернись, нажми «Стоп» и скопируй отчёт. Запись идёт во всех редакторах. «Обновить» покажет свежие данные.")+
                "\n\n"+tr("Only TouchSensor actions, device details and timings. The last compact report stays on this device until cleared or replaced. No media, file paths, typed text or automatic uploads.",
                "Только действия в TouchSensor, сведения о телефоне и замеры. Последний краткий отчёт хранится на телефоне до очистки или новой записи. Без медиа, путей, введённого текста и автоотправки.");
    }
    private String summary(RenderTrace.Snapshot data) {
        StringBuilder b=new StringBuilder();
        if(data.groups.isEmpty())b.append(help()).append("\n\n");
        b.append(tr("Per frame · ms   |   average / p95 / max",
                    "Время кадра, мс   ·   среднее / p95 / максимум")).append("\n");
        for (RenderTrace.Summary s:data.groups) {
            String name=s.name();
            if(AppLanguage.isRussian()) name=name.replace("play/","Просмотр / ").replace("seek/","Позиционирование / ")
                    .replace("export/","Экспорт / ").replace("precompute/","Предрендер / ").replace("no-FX","без эффектов")
                    .replace("cached ","кэш ").replace("direct ","напрямую ").replace("card/","Нода / ");
            b.append('\n').append(name).append("\n").append(RenderTrace.ms(s.total()/s.count()))
                    .append("  /  ").append(RenderTrace.ms(s.p95())).append("  /  ").append(RenderTrace.ms(s.max()))
                    .append("    #").append(s.at()).append("   n=").append(s.count());
            if(s.over()>0)b.append(tr("   over budget ","   сверх бюджета ")).append(s.over());
            b.append('\n');
        }
        String details=data.overview;
        if(AppLanguage.isRussian())details=details.replace("frames","кадр.").replace("events","соб.")
                .replace("Over budget","Сверх бюджета").replace("UI accepted","Передано интерфейсу")
                .replace("stale","устарело").replace("play frame gaps","пропуски по таймлайну")
                .replace("Timeline UI cadence","Темп обновления интерфейса")
                .replace("Play ","Запуск ").replace("accepted=","принято=").replace("direct=","напрямую=")
                .replace("cached=","из кэша=").replace("gaps=","пропусков=").replace("pending","нет интервалов");
        return b+"\n"+details+"\n\n"+tr(
                "Budget at 30 fps is 33.33 ms, at 60 fps 16.67 ms. p95 is the 95th percentile of up to 256 recent samples per row. Compare matching resolution, fps and route. Frame gaps are changes in project frame numbers at UI handoff.",
                "При 30 FPS бюджет 33,33 мс, при 60 FPS — 16,67 мс. p95 — время, в которое укладываются 95 % последних замеров строки (до 256). Сравнивай одинаковые разрешение, FPS и режим. Пропуски считаются по номерам кадров, дошедших до интерфейса.")+
                "\n\n"+tr("Slowest sample","Самый долгий замер")+"\n"+data.worst;
    }
    private String content(int index) {
        if(index==4)return DebugTools.device(app)+"\n\n"+help();
        RenderTrace.Session session=RenderTrace.session();
        if(session==null){
            String prior=DebugTools.previous(app);
            return help()+(prior.isEmpty()?"":"\n\n"+tr("Last saved snapshot","Последний сохранённый отчёт")+"\n"+prior);
        }
        RenderTrace.Snapshot data=session.snapshot();
        if(index==0)return summary(data);
        if(index==1)return tr("Milliseconds per frame with this operation. fx = effect, node = own node time, GPU = batch. Stages can overlap. Queue and UI are outside render time.",
                "Миллисекунды за кадр с этой операцией. fx — эффект, node — собственное время ноды, GPU — группа. Этапы могут перекрываться. Очередь и передача в интерфейс идут сверх рендера.")+
                "\n\n"+data.breakdown(true);
        if(index==2)return tr("Newest first. +ms from start · # frame · ! over budget. Full retained detail is in .txt.",
                "Сначала новые. +мс от начала · # кадр · ! сверх бюджета. Все сохранённые строки доступны в .txt.")+
                "\n\n"+data.frameLog(32000);
        return tr("Latest actions · time in ms from start","Последние действия · время в мс от начала")+
                "\n\n"+data.actionLog(32000);
    }
    private void refresh(){
        updateCounts();
        int rev=++revision, index=page;
        DebugTools.async(()->{
            String result=content(index);
            host.runOnUiThread(()->{
                if(rev!=revision || !isShowing())return;
                body.setTypeface(index==0?Typeface.DEFAULT:Typeface.MONOSPACE);
                body.setText(result);
                scroll.scrollTo(0,0);
                boolean ready=RenderTrace.session()!=null || !result.equals(help());
                if(index==0)copy.setAlpha(ready?1f:.7f);
            });
        });
    }
    private void toast(String message){Toast.makeText(app,message,Toast.LENGTH_SHORT).show();}
    private static String text(Context app,boolean compact){
        RenderTrace.Session s=RenderTrace.session();
        return s==null?DebugTools.previous(app):s.snapshot().report(DebugTools.device(app),compact);
    }
    private void copy(boolean shortForm){
        copy.setEnabled(false);
        DebugTools.async(()->{
            String raw=text(app,true);
            String report=shortForm?RenderTrace.forChat(raw):raw;
            host.runOnUiThread(()->{
                copy.setEnabled(true);
                if(!isShowing())return;
                if(report.isEmpty()){toast(tr("Record a session first","Сначала запиши сеанс"));return;}
                try{
                    ClipboardManager manager=host.getSystemService(ClipboardManager.class);
                    ClipData data=ClipData.newPlainText("TouchSensor debug",report);
                    PersistableBundle flags=new PersistableBundle();
                    flags.putBoolean("android.content.extra.IS_SENSITIVE",true);
                    data.getDescription().setExtras(flags);
                    manager.setPrimaryClip(data);
                    toast(tr("Report copied","Отчёт скопирован"));
                }catch(RuntimeException failure){
                    toast(tr("Copy failed. Save the .txt file.","Копирование не удалось. Сохрани .txt."));
                }
            });
        });
    }
    private void save(){
        try {
            Intent out=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("text/plain").putExtra(Intent.EXTRA_TITLE,"TouchSensor-debug.txt");
            host.startActivityForResult(out,SAVE_REPORT);
        }catch(RuntimeException e){toast(tr("File picker unavailable","Выбор файла недоступен"));}
    }
    static boolean result(Activity host,int code,int result,Intent data){
        if(code!=SAVE_REPORT)return false;
        if(result!=Activity.RESULT_OK || data==null || data.getData()==null)return true;
        Context app=host.getApplicationContext();
        Uri uri=data.getData();
        DebugTools.async(()->{
            boolean ok=false;
            try{
                String report=text(app,false);
                if(!report.isEmpty() && "content".equals(uri.getScheme())) {
                    try(OutputStream out=app.getContentResolver().openOutputStream(uri,"wt")){
                        if(out!=null){out.write(report.getBytes(StandardCharsets.UTF_8));ok=true;}
                    }
                }
            }catch(Exception e){ok=false;RenderTrace.error("diagnostic.save",e);}
            String msg=ok?tr("Report saved","Отчёт сохранён"):tr("No report or file unavailable","Нет отчёта или файл недоступен");
            new Handler(Looper.getMainLooper()).post(()->Toast.makeText(app,msg,Toast.LENGTH_SHORT).show());
        });
        return true;
    }
}
