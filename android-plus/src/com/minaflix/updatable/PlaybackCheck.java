package com.minaflix.updatable;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import com.minaflix.updatable.PlaybackCapabilities.*;
import org.json.JSONException;

/** A local, user-initiated check of Android playback capabilities. */
public final class PlaybackCheck extends Kit {
    private static final int MINT=0xff78e5b7, AMBER=0xffffc078;
    private LinearLayout body,actions;
    private ScrollView scroll;
    private boolean busy;
    private Thread worker;
    private final Runnable timeout=()->{
        if(!busy||isDestroyed()||isFinishing())return;
        busy=false;
        body.removeAllViews();
        add(body,paragraph("الفحص أخد وقت طويل. ارجع للصفحة أو جرّب تاني بعد شوية."),W,H);
        gap(body,10);help();
    };

    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        medium=Typeface.createFromAsset(getAssets(),"fonts/Tajawal-Medium.ttf");
        boldFace=Typeface.createFromAsset(getAssets(),"fonts/Tajawal-Bold.ttf");
        heavy=Typeface.createFromAsset(getAssets(),"fonts/Tajawal-ExtraBold.ttf");
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout root=col();
        root.setBackgroundColor(BASE);root.setGravity(Gravity.CENTER_HORIZONTAL);
        if(Build.VERSION.SDK_INT>=30){
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((v,in)->{
                Insets b=in.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                v.setPadding(b.left,b.top,b.right,b.bottom);return WindowInsets.CONSUMED;
            });
        }
        LinearLayout main=add(root,col(),screen()>620?590:W,W);pad(main,17,0);
        LinearLayout head=add(main,row(),W,64);
        add(head,iconButton("back","رجوع",WHITE,PANEL,this::finish),44,44);gap(head,12);
        add(head,one("فحص التشغيل",22,WHITE,true),0,W,1);
        add(head,iconButton("info","مواصفات العرض على Netflix",MUTED,CLEAR,this::guide),44,44);
        scroll=add(main,new ScrollView(this),W,0,1);
        scroll.setVerticalScrollBarEnabled(false);
        body=col();pad(body,0,4,0,17);scroll.addView(body,new ScrollView.LayoutParams(W,H));
        actions=add(main,col(),W,H);pad(actions,0,10,0,14);
        setContentView(root);
        check();
    }

    private void check(){
        if(busy)return;
        busy=true;
        scroll.scrollTo(0,0);body.removeAllViews();actions.removeAllViews();
        add(body,paragraph("جاري فحص إمكانيات الجهاز…"),W,H);
        String id=getIntent().getStringExtra("titleId");
        worker=new Thread(()->{
            String[] entry=PlaybackCapabilities.lookup(getAssets(),id);
            PlaybackCapabilities results=new PlaybackCapabilities(new Device(),entry);
            runOnUiThread(()->{
                if(!busy||isDestroyed()||isFinishing())return;
                body.removeCallbacks(timeout);busy=false;
                render(results);
            });
        },"PlusPlaybackCheck");
        body.postDelayed(timeout,10000);
        worker.start();
    }
    @Override protected void onDestroy(){
        busy=false;body.removeCallbacks(timeout);
        if(worker!=null)worker.interrupt();
        super.onDestroy();
    }
    private TextView paragraph(String s){
        TextView t=text(s,15,MUTED,false);t.setLineSpacing(dp(2),1f);
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);return t;
    }
    private LinearLayout card(){
        LinearLayout c=add(body,col(),W,H);
        c.setBackground(shape(PANEL,18,LINE));pad(c,15,14);return c;
    }
    private int color(State s){return s==State.YES?MINT:s==State.NO?AMBER:MUTED;}
    private void render(PlaybackCapabilities result){
        body.removeAllViews();
        if(result.title!=null){
            String[] t=result.title;
            String kind="series".equals(t[3])?"مسلسل":"movie".equals(t[3])?"فيلم":"عنوان";
            add(body,text(kind+(t[4].isEmpty()?"":"  ·  "+t[4])+"  ·  "+t[0],14,MUTED,false),W,H);
            gap(body,4);
            TextView name=add(body,text(t[1],21,WHITE,true),W,H);
            name.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
            if(!t[2].isEmpty()&&!t[2].equals(t[1]))add(body,paragraph(t[2]),W,H);
            gap(body,14);
        }
        LinearLayout w=card();
        add(w,text("حماية التشغيل",14,MUTED,true),W,H);gap(w,6);
        LinearLayout title=add(w,row(),W,H);
        TextView scheme=add(title,text("Widevine",21,WHITE,true),0,H,1);
        scheme.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        String badge=result.level!=null?result.level:result.widevine.label;
        TextView state=add(title,text(badge,15,"L3".equals(badge)?AMBER:color(result.widevine),true),H,H);
        state.setBackground(shape(0xff282835,10,0));pad(state,10,5);gap(w,9);
        String detail;
        if("L1".equals(result.level))detail="الجهاز بيعلن دعم L1، وده شرط لجودة HD على Netflix. الجودة الفعلية بتعتمد كمان على الباقة والعنوان والاتصال.";
        else if("L3".equals(result.level))detail="الجهاز بيعلن L3. لو نفس المستوى ظاهر في Netflix، العرض هيكون بالدقة القياسية SD.";
        else if(result.level!=null)detail="الجهاز بيعلن L2. راجع مواصفات العرض في Netflix عشان تعرف الجودة المتاحة.";
        else if(result.widevine==State.YES)detail="أندرويد بيدعم Widevine، لكن ما أعلنش المستوى. تقدر تراجعه في تطبيق Netflix.";
        else if(result.widevine==State.NO)detail="أندرويد ما أعلنش دعم Widevine. تقدر تتأكد من مواصفات العرض داخل Netflix.";
        else detail="تعذّر تحديد دعم Widevine من أندرويد. راجع مواصفات العرض في Netflix.";
        add(w,paragraph(detail),W,H);
        gap(body,19);
        add(body,text("تشغيل ملفات الفيديو",19,WHITE,true),W,H);gap(body,9);
        LinearLayout formats=card();pad(formats,14,2);
        for(Format format:Format.values()){
            if(format.ordinal()!=0)add(formats,new View(this),W,1).setBackgroundColor(LINE);
            LinearLayout row=add(formats,row(),W,H);pad(row,0,12);
            TextView codec=add(row,text(format.label(),15,WHITE,true),0,H,1);
            codec.setTextDirection(View.TEXT_DIRECTION_LTR);codec.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
            State s=result.decoders[format.ordinal()];gap(row,8);
            add(row,text(s.label,14,color(s),true),H,H);
        }
        gap(body,10);
        add(body,paragraph("دي قدرات التشغيل اللي أندرويد بيعلنها. الجودة داخل Netflix وتنزيلات الاشتراك بيحددها تطبيق Netflix."),W,H);
        gap(body,12);help();
        gap(body,10);
        add(body,paragraph("الفحص على جهازك فقط. النسخ بياخد النتيجة وبيانات العنوان العامة لو اخترت فيلم، من غير أي بيانات حساب."),W,H);
        LinearLayout buttons=add(actions,row(),W,50);
        add(buttons,button("نسخ التقرير","archive",WHITE,0xffdf193e,14,17,()->copy(result)),0,W,1);
        gap(buttons,9);
        add(buttons,iconButton("refresh","إعادة الفحص",WHITE,PANEL,this::check),50,50);
    }
    private void help(){add(body,button("إزاي أتأكد من Netflix؟","info",WHITE,PANEL,12,15,this::guide),W,46);}
    private void guide(){
        new AlertDialog.Builder(this).setTitle("مواصفات العرض")
            .setMessage("من تطبيق Netflix افتح «مساحتي على Netflix»، وبعدها القائمة ثم «إعدادات التطبيق». انزل إلى «التشخيصات» وافتح «مواصفات العرض».\n\nراجع مستوى Widevine وأقصى دقة متاحة هناك. دعم الجودة العالية ما بيسمحش بنقل التنزيلات لتطبيق تاني.")
            .setPositiveButton("تمام",null).show();
    }
    private void copy(PlaybackCapabilities result){
        try{
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("MinaFlix Plus",result.json()));
            if(Build.VERSION.SDK_INT<33)toast("تم نسخ التقرير.");
        }catch(JSONException|RuntimeException ex){toast("تعذّر نسخ التقرير.");}
    }
}
