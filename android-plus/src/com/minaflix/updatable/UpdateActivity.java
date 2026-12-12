package com.minaflix.updatable;

import android.app.AlertDialog;
import android.content.*;
import android.graphics.Insets;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.io.IOException;
import java.util.Locale;
import java.util.concurrent.*;

/** Foreground-only, user-initiated check and consent flow. */
public final class UpdateActivity extends Kit {
    private final ExecutorService pool=Executors.newSingleThreadExecutor();
    private LinearLayout body;
    private boolean visible,settingsRequested,installRequested;
    private UpdateManifest found;
    private Releases source;
    private ProgressBar progress;
    private TextView step;
    private int task=0;
    private String installed="…";
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        display=android.graphics.Typeface.createFromAsset(getAssets(),"fonts/display.ttf");
        medium=android.graphics.Typeface.createFromAsset(getAssets(),"fonts/Tajawal-Medium.ttf");
        boldFace=android.graphics.Typeface.createFromAsset(getAssets(),"fonts/Tajawal-Bold.ttf");
        heavy=android.graphics.Typeface.createFromAsset(getAssets(),"fonts/Tajawal-ExtraBold.ttf");
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout page=col();page.setBackgroundColor(BASE);page.setGravity(Gravity.CENTER_HORIZONTAL);
        if(Build.VERSION.SDK_INT>=30){
            getWindow().setDecorFitsSystemWindows(false);
            page.setOnApplyWindowInsetsListener((v,in)->{
                Insets b=in.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                v.setPadding(b.left,b.top,b.right,b.bottom);return WindowInsets.CONSUMED;
            });
        }
        ScrollView sv=new ScrollView(this);add(page,sv,screen()>560?520:W,W);
        body=col();pad(body,19,8,19,25);sv.addView(body,new ScrollView.LayoutParams(W,H));
        setContentView(page);
        try{installed=getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(Exception ignored){}
        check();
    }
    private TextView paragraph(String value,int size,int colour,boolean bold){
        TextView t=text(value,size,colour,bold);t.setLineSpacing(dp(3),1.06f);t.setGravity(CENTER);return t;
    }
    private void view(String symbol,int colour,String title,String msg,String action,Runnable run){
        body.removeAllViews();
        LinearLayout header=row();
        add(header,iconButton("back","رجوع",WHITE,PANEL,this::finish),44,44);gap(header,12);
        add(header,text("تحديث التطبيق",22,WHITE,true),0,50,1);add(body,header,W,57);gap(body,25);
        LinearLayout card=col();card.setBackground(shape(0xff181822,23,LINE));pad(card,19,24,19,20);card.setGravity(CENTER);
        FrameLayout medallion=frame();medallion.setBackground(shape((colour&0xffffff)|0x27000000,40,0));
        put(medallion,glyph(symbol,colour),38,38,CENTER);add(card,medallion,76,76);gap(card,17);
        TextView brand=brand("MINAFLIX PLUS    "+installed,22,MUTED);add(card,brand,W,32);gap(card,6);
        add(card,paragraph(title,24,WHITE,true),W,H);gap(card,9);
        step=paragraph(msg,16,MUTED,false);add(card,step,W,H);gap(card,15);
        if(action==null){
            progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
            progress.setMax(100);progress.setIndeterminate(true);add(card,progress,W,10);gap(card,8);
        }else add(card,button(action,null,WHITE,0xffde183f,13,16,run),W,51);
        add(body,card,W,H);gap(body,20);
        LinearLayout note=row();add(note,glyph("info",MUTED),20,20);gap(note,10);
        TextView hint=text("التحديثات من GitHub. التطبيق بيتحقق من التوقيع قبل التثبيت وبيحتفظ بقوائمك على الجهاز.",15,MUTED,false);
        hint.setLineSpacing(dp(4),1.05f);add(note,hint,0,H,1);add(body,note,W,H);
        if(action!=null&&found!=null){
            gap(body,14);add(body,button("التحقق مرة تانية","refresh",WHITE,PANEL,13,15,this::check),W,49);
        }
    }
    private boolean valid(int ticket){return !isFinishing()&&!isDestroyed()&&ticket==task;}
    private void check(){
        found=null;
        final int ticket=++task;
        view("refresh",RED,"بندور على تحديث","جاري التحقق من آخر إصدار موقّع…",null,null);
        pool.execute(()->{
            try{
                Releases manager=new Releases(getApplicationContext());manager.expire();
                UpdateManifest latest=manager.latest();
                runOnUiThread(()->{
                    if(!valid(ticket))return;
                    source=manager;
                    if(!latest.newerThan(source.code)){
                        view("check",0xff62dda1,"نسختك محدّثة","مفيش إصدار أحدث متاح دلوقتي.","رجوع لقوائمي",this::finish);
                    }else{
                        found=latest;
                        view("offline",RED,"تحديث "+latest.versionName+" متاح",latest.notes+"\n\n"+String.format(Locale.US,"%.1f MB",latest.size/1048576d),"تنزيل التحديث",this::download);
                    }
                });
            }catch(Exception ex){failure(ticket,ex);}
        });
    }
    private void failure(int ticket,Exception ex){
        runOnUiThread(()->{
            if(!valid(ticket))return;
            boolean io=ex instanceof IOException;
            view("info",RED,io?"تعذّر الاتصال أو التنزيل":"التحديث ما اتوثّقش",
                io?"راجع الإنترنت ومساحة الجهاز وحاول تاني. نسختك الحالية لسه شغّالة.":"ما ثبتناش أي حاجة. تعذّر التحقق من بيانات الإصدار أو التوقيع.",
                "حاول تاني",found==null?this::check:this::download);
        });
    }
    private void download(){
        final int ticket=++task;
        final Releases manager=source;final UpdateManifest update=found;
        if(update==null||manager==null){check();return;}
        view("offline",RED,"جاري تنزيل "+update.versionName,"جاري التحقق من الملف…",null,null);
        progress.setIndeterminate(false);
        pool.execute(()->{
            try{
                manager.obtain(update,percent->runOnUiThread(()->{
                    if(!valid(ticket))return;
                    progress.setProgress(percent);
                    step.setText(percent==100?"جاري التحقق من توقيع التطبيق…":percent+"%");
                }));
                runOnUiThread(()->{
                    if(!valid(ticket))return;
                    if(!visible){ready();return;}
                    if(getPackageManager().canRequestPackageInstalls())install();
                    else permission();
                });
            }catch(Exception ex){failure(ticket,ex);}
        });
    }
    private void ready(){
        view("check",0xff62dda1,"التحديث جاهز","افتح شاشة أندرويد ووافق على تثبيت الإصدار "+found.versionName+".","تثبيت التحديث",this::download);
    }
    private void permission(){
        view("settings",RED,"موافقة التثبيت","أندرويد محتاج إذن تثبيت التطبيقات من MinaFlix Plus. بعد السماح ارجع هنا ووافق على التحديث.","فتح إعدادات التثبيت",()->{
            try{
                settingsRequested=true;
                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())));
            }catch(RuntimeException denied){settingsRequested=false;toast("تعذّر فتح إعدادات التثبيت على الجهاز.");}
        });
    }
    private void install(){
        Uri uri=UpdateFile.uri(found.sha256);
        Intent i=new Intent(Intent.ACTION_VIEW).setDataAndType(uri,UpdateFile.TYPE)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        i.setClipData(ClipData.newRawUri("MinaFlix Plus",uri));
        try{installRequested=true;startActivity(i);}
        catch(RuntimeException failure){
            installRequested=false;
            view("info",RED,"تعذّر فتح شاشة التثبيت","راجع إعدادات الجهاز. الإصدار الحالي وقوائمك لسه موجودين.","جرّب تاني",this::download);
        }
    }
    @Override protected void onResume(){
        super.onResume();visible=true;
        if(found==null)return;
        if(settingsRequested){
            settingsRequested=false;
            if(getPackageManager().canRequestPackageInstalls())download();else permission();
        }else if(installRequested){
            installRequested=false;
            if(found!=null&&source!=null)ready();else check();
        }
    }
    @Override protected void onPause(){visible=false;super.onPause();}
    @Override protected void onDestroy(){task++;pool.shutdownNow();super.onDestroy();}
}
