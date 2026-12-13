package com.minaflix.updatable;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

public final class MainActivity extends Kit implements VideoImport.Listener {
    private static final int ACCENT=0xffe61940, CARD=0xff171721, GREEN=0xff64ddac, CREATE_ZIP=2201;
    private static final String STORE="https://play.google.com/store/apps/details?id="+Routes.APP;
    private static final AtomicBoolean writing=new AtomicBoolean();
    private final LinkedHashMap<String,String> names=new LinkedHashMap<>();
    private Watchlists lists;
    private final Set<String> series=new HashSet<>();
    private final Playback playback=new Playback(this);
    private final HashMap<String,String> keywords=new HashMap<>(),year=new HashMap<>(),english=new HashMap<>();

    private final Set<String> movies=new LinkedHashSet<>(),fresh=new LinkedHashSet<>(),exclusive=new LinkedHashSet<>();
    private int category;
    private boolean selecting,unseenOnly,inspectPicker,awaitingOverlay;
    private final Runnable overlayObserver=()->{
        if(!isDestroyed()&&!isFinishing()&&this.tab==2&&this.detail==null)keepPosition();
    };
    private String query="";
    private SharedPreferences prefs;
    private static final int PICK_VIDEO=2202;
    private static final int SHELF=3;
    private LinearLayout root,bar,body,wide;
    private String detailId,pickingId;
    private LinearLayout detail,detailHead,importBox;
    private FrameLayout media;
    private ScrollView below;
    private LocalPlayer player;
    private boolean expanded;
    private TextView importLabel;
    private ProgressBar importProgress;
    private boolean samePage(){return prefs.getBoolean("same_page",true);}
    private FrameLayout stage;
    private ScrollView scroll;
    private int tab;
    private boolean live;
    private TextView clock;
    private String installed;
    private final Handler timer=new Handler(Looper.getMainLooper());
    private final Runnable pulse=new Runnable(){
        @Override public void run(){
            if(tab!=1||clock==null||!live)return;
            if(!SleepTimer.active(MainActivity.this)){render();return;}
            long sec=(SleepTimer.remaining(MainActivity.this)+999)/1000;
            clock.setText(sec==0?"00:00":format(sec));
            timer.postDelayed(this,1000);
        }
    };
    private static String format(long sec){return String.format(Locale.US,"%02d:%02d",sec/60,sec%60);}
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        display=Typeface.createFromAsset(getAssets(),"fonts/display.ttf");
        medium=Typeface.createFromAsset(getAssets(),"fonts/Tajawal-Medium.ttf");
        boldFace=Typeface.createFromAsset(getAssets(),"fonts/Tajawal-Bold.ttf");
        heavy=Typeface.createFromAsset(getAssets(),"fonts/Tajawal-ExtraBold.ttf");
        prefs=getSharedPreferences("local_plus",MODE_PRIVATE);
        prefs.registerOnSharedPreferenceChangeListener(noteChanged);
        lists=new Watchlists(this);
        try(BufferedReader r=new BufferedReader(new InputStreamReader(getAssets().open("titles.tsv"),"UTF-8"))){
            String line;
            while((line=r.readLine())!=null){String[] f=line.split("\t",-1);if(f.length>=6){
                names.put(f[0],f[2].isEmpty()?f[1]:f[2]);english.put(f[0],f[1]);
                keywords.put(f[0],Routes.normalize(f[1]+" "+f[2]+" "+f[0]));
                year.put(f[0],f[4]);
                if("series".equals(f[3]))series.add(f[0]);
            }}
        }catch(IOException ignored){}
        try(BufferedReader r=new BufferedReader(new InputStreamReader(getAssets().open("collections.tsv"),"UTF-8"))){
            String line;
            while((line=r.readLine())!=null){
                String[] f=line.split("\t",-1);
                if(f.length!=4||!names.containsKey(f[0]))continue;
                movies.add(f[0]);
                if("1".equals(f[1]))fresh.add(f[0]);
                if("1".equals(f[2]))exclusive.add(f[0]);
                if(!f[3].isEmpty())keywords.put(f[0],keywords.get(f[0])+" "+Routes.normalize(f[3]));
            }
        }catch(IOException ignored){}
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root=col();root.setBackgroundColor(BASE);
        if(Build.VERSION.SDK_INT>=30){
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((v,in)->{
                Insets b=in.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                v.setPadding(b.left,b.top,b.right,b.bottom);return WindowInsets.CONSUMED;
            });
        }
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        wide=col();add(root,wide,screen()>600?546:W,W);
        stage=add(wide,frame(),W,0,1);
        add(wide,new View(this),W,1).setBackgroundColor(0xff252530);
        bar=add(wide,row(),W,66);bar.setBackgroundColor(0xff101018);
        setContentView(root);
        if(state!=null){category=clamp(0,state.getInt("category",0),3);tab=state.getInt("tab",0);selecting=state.getBoolean("selecting");query=state.getString("query","");unseenOnly=state.getBoolean("unseen");}
        if(state!=null){
            awaitingOverlay=state.getBoolean("awaitingOverlay");
            inspectPicker=selecting&&state.getBoolean("inspectPicker");
        }
        installed=PackageArchive.version(this);
        render();
        if(state==null)receive(getIntent());
        else{
            pickingId=state.getString("pending_document");
            String selected=state.getString("detail");
            if(selected!=null&&selected.matches("[0-9]{6,11}")){
                showMovie(selected,false);
                if(state.getBoolean("expanded")&&player!=null)togglePlayer();
            }
        }
    }
    @Override protected void onResume(){
        super.onResume();
        VideoImport.attach(this);
        PlusOverlay.observe(overlayObserver);
        if(awaitingOverlay){
            awaitingOverlay=false;
            if(PlusOverlay.allowed(this))startBubble();
            else toast("الزر مقفول. تقدر تفعّله في أي وقت من تبويب التطبيق.");
        }
        String v=PackageArchive.version(this);
        if(detail!=null){
            installed=v;
            if(VideoImport.current!=null&&VideoImport.current.id.equals(detailId)){
                if(VideoImport.current.finished&&VideoImport.current.success&&player==null)showMovie(detailId,false);
                else if(player==null)refreshImport();
            }
            return;
        }
        if(tab==SHELF){keepPosition();return;}
        int top=scroll==null?0:scroll.getScrollY();
        if(!Objects.equals(v,installed)||tab==1||tab==2){
            installed=v;render();
            ScrollView old=scroll;
            if(top>0)old.post(()->old.scrollTo(0,top));
        }
    }
    private final SharedPreferences.OnSharedPreferenceChangeListener noteChanged=(store,key)->{
        if("status".equals(key)&&tab==2&&!isDestroyed()&&!writing.get())render();
    };
    @Override protected void onDestroy(){
        VideoImport.detach(this);releasePlayer();
        prefs.unregisterOnSharedPreferenceChangeListener(noteChanged);
        timer.removeCallbacks(pulse);super.onDestroy();
    }
    @Override protected void onPause(){PlusOverlay.forget(overlayObserver);VideoImport.detach(this);if(player!=null)player.pause();timer.removeCallbacks(pulse);super.onPause();}
    @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putInt("tab",tab);b.putInt("category",category);b.putBoolean("selecting",selecting);b.putString("query",query);b.putBoolean("unseen",unseenOnly);
        b.putBoolean("awaitingOverlay",awaitingOverlay);b.putBoolean("inspectPicker",inspectPicker);
        b.putString("pending_document",pickingId);b.putString("detail",detailId);b.putBoolean("expanded",expanded);}
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);receive(i);}
    @Override public void onBackPressed(){if(expanded){togglePlayer();}else if(detail!=null){leaveMovie();}else if(selecting){finishSearch();}else if(tab!=0){tab=0;render();}else super.onBackPressed();}
    private void receive(Intent i){
        if(i==null)return;
        String action=i.getAction();
        if(action!=null&&action.startsWith(PlusOverlay.PREFIX)){
            // The launcher is exported. These shortcuts only navigate; never start the service.
            String page=action.substring(PlusOverlay.PREFIX.length());
            if(!Arrays.asList("timer","lists","search","downloads","controls").contains(page))return;
            setIntent(new Intent(this,MainActivity.class));
            tab=page.equals("timer")?1:page.equals("downloads")?SHELF:page.equals("controls")?2:0;
            selecting=inspectPicker=page.equals("search");
            category=0;query="";unseenOnly=false;hideKeyboard();render();
            if(page.equals("downloads"))downloadGuide();
            return;
        }
        if(!Intent.ACTION_SEND.equals(action))return;
        inspectPicker=false;
        CharSequence content;
        try{content=i.getCharSequenceExtra(Intent.EXTRA_TEXT);}catch(RuntimeException ex){content=null;}
        String id=content==null||content.length()>8192?null:Routes.sharedId(content.toString());
        tab=0;selecting=false;query="";render();
        if(id!=null)addToList(id);
        else if(content!=null&&content.length()<=64000&&parseLinks(content.toString()).size()>1)importList(content.toString());
        else toast("شارك رابط فيلم أو مسلسل من Netflix.");
    }
    private void render(){
        closeMovie();timer.removeCallbacks(pulse);bar.removeAllViews();stage.removeAllViews();
        clock=null;live=false;
        String[] labels={"قوائمي","مؤقت النوم","التطبيق","أوفلاين"};
        String[] icons={"save","clock","archive","offline"};
        for(int i:new int[]{0,SHELF,1,2}){
            final int n=i;
            boolean selected=i==tab;
            int color=selected?0xffff4867:MUTED;
            LinearLayout item=col();item.setGravity(CENTER);
            add(item,glyph(icons[i],color),23,23);gap(item,4);
            TextView caption=one(labels[i],14,color,true);caption.setGravity(CENTER);
            add(item,caption,W,21);item.setSelected(selected);
            act(item,labels[i],()->{hideKeyboard();selecting=false;tab=n;render();});
            add(bar,item,0,W,1);
        }
        scroll=new ScrollView(this);scroll.setVerticalScrollBarEnabled(false);
        body=col();pad(body,17,0,17,24);scroll.addView(body,new ScrollView.LayoutParams(W,H));
        put(stage,scroll,W,W,Gravity.TOP);
        LinearLayout head=row();
        TextView mark=brand("MINAFLIX",30,WHITE);
        LinearLayout lockup=row();lockup.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        add(lockup,mark,H,44);gap(lockup,3);add(lockup,glyph("plus",RED),23,23);
        add(head,lockup,H,42);flex(head);
        if(tab==0&&!selecting){
            LinearLayout quick=button("قائمة جديدة","plus",WHITE,0xff262431,12,14,()->nameList(false));add(head,quick,122,40);gap(head,4);
        }
        if(tab==0)add(head,iconButton("refresh","تحديث التطبيق",WHITE,CLEAR,this::updates),45,46);
        else add(head,iconButton("info","عن Plus",MUTED,CLEAR,this::about),45,46);
        add(body,head,W,65);
        if(!selecting){adapter=null;pickerCount=null;}
        if(tab==1)watch();
        else if(tab==0){if(selecting)picker();else library();}
        else if(tab==SHELF)offlineShelf();
        else archive();
    }
    private TextView copy(String msg){
        TextView v=text(msg,15,MUTED,false);v.setLineSpacing(dp(3),1.07f);
        v.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);return v;
    }
    private void about(){
        new AlertDialog.Builder(this).setTitle("MinaFlix Plus")
            .setMessage("ملفاتك وفيلم Meridian بيشتغلوا داخل Plus. مشاهدة وتنزيل أفلام الاشتراك في Netflix. كل القوائم على جهازك. التطبيق ما بيطلبش كلمة السر وما بيقرأش الإشعارات. مؤقت النوم يرسل أمر إيقاف مؤقت للوسائط النشطة، حتى لو كانت في تطبيق تاني.")
            .setPositiveButton("تمام",null).show();
    }
    private void rowAction(String title,String hint,String icon,Runnable r){
        LinearLayout line=row();
        FrameLayout emblem=frame();emblem.setBackground(shape(0xff232330,12,0));put(emblem,glyph(icon,0xffe2dff1),23,23,CENTER);
        add(line,emblem,42,42);gap(line,12);
        LinearLayout caption=col();add(caption,text(title,17,WHITE,true),W,H);gap(caption,4);
        if(!hint.isEmpty())add(caption,copy(hint),W,H);
        add(line,caption,0,H,1);gap(line,6);add(line,glyph("left",MUTED),19,19);
        pad(line,1,14);act(line,title,r);add(body,line,W,H);
    }
    private void line(){add(body,new View(this),W,1).setBackgroundColor(0xff262635);}
    private boolean send(Intent intent){
        if(intent==null)return false;
        try{startActivity(intent);return true;}catch(RuntimeException e){return false;}
    }
    private void openStore(){
        Uri uri=Uri.parse(STORE);
        if(!send(new Intent(Intent.ACTION_VIEW,uri).setPackage("com.android.vending"))&&!send(new Intent(Intent.ACTION_VIEW,uri)))
            toast("افتح Google Play وابحث عن Netflix.");
    }
    private void netflix(){
        if(installed==null){openStore();return;}
        if(!send(getPackageManager().getLaunchIntentForPackage(Routes.APP)))
            new AlertDialog.Builder(this).setMessage("تعذّر فتح Netflix. افتحه مباشرة من قائمة التطبيقات أو راجع تحديثه في المتجر.")
                .setPositiveButton("المتجر",(d,w)->openStore()).setNegativeButton("إغلاق",null).show();
    }
    private void watch(){
        int duration=SleepTimer.preset(this);
        live=SleepTimer.active(this);
        boolean precise=SleepTimer.precise(this);
        LinearLayout card=col();card.setBackground(shape(CARD,24,0));card.setClipToOutline(true);
        FrameLayout sky=frame();
        put(sky,new Twilight(this,live),W,W,CENTER);
        LinearLayout words=col();pad(words,21,23,21,0);
        TextView name=text(live?"المتبقّي":"مؤقت النوم",21,WHITE,true);
        name.setShadowLayer(5,0,1,0x80000000);add(words,name,H,31);
        long seconds=live?(SleepTimer.remaining(this)+999)/1000:duration*60L;
        clock=brand(format(seconds),73,WHITE);clock.setLetterSpacing(.01f);
        clock.setShadowLayer(8,0,2,0x33000000);add(words,clock,H,88);
        put(sky,words,W,H,Gravity.TOP);
        add(card,sky,W,screen()<344?191:212);
        LinearLayout controls=col();pad(controls,15,1,15,16);
        if(!live){
            LinearLayout chips=row();
            for(int n:new int[]{15,30,45,60,90}){
                if(n!=15)gap(chips,6);
                boolean chosen=n==duration;
                TextView c=one(n+" د",15,WHITE,true);c.setGravity(CENTER);
                c.setAutoSizeTextTypeUniformWithConfiguration(11,15,1,android.util.TypedValue.COMPLEX_UNIT_SP);
                c.setBackground(shape(chosen?0xff582035:0xff262633,12,chosen?RED:0xff373746));c.setSelected(chosen);
                act(c,n+" دقيقة",()->{SleepTimer.setPreset(this,n);render();});add(chips,c,0,44,1);
            }
            add(controls,chips,W,H);
        }else{
            TextView status=text(seconds==0?"في انتظار أندرويد":(precise?"المؤقت شغّال":"وقت الإيقاف تقريبي"),16,GREEN,true);
            status.setGravity(CENTER);add(controls,status,W,44);
        }
        gap(controls,13);
        add(controls,button(live?"إلغاء المؤقت":"ابدأ المؤقت",live?"close":"clock",WHITE,live?0xff383848:ACCENT,13,17,()->{
            if(SleepTimer.active(this))SleepTimer.cancel(this);
            else if(!SleepTimer.start(this,SleepTimer.preset(this)))toast("تعذّر بدء المؤقت.");
            render();
        }),W,51);
        add(card,controls,W,H);add(body,card,W,H);gap(body,14);
        add(body,copy("لما الوقت يخلص، هنطلب إيقاف الوسائط مؤقتًا. ده ممكن يوقف تطبيق تاني لو هو اللي شغّال."),W,H);
        gap(body,16);
        add(body,button(installed==null?"Netflix على Google Play":"افتح Netflix",installed==null?"arrow":"play",BASE,WHITE,13,17,this::netflix),W,50);
        gap(body,13);
        if(!precise&&Build.VERSION.SDK_INT>=31){
            rowAction("التوقيت تقريبي","السماح بالتوقيت الدقيق اختياري. فعّله قبل بدء المؤقت.","clock",()->{
                if(!send(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+getPackageName()))))
                    toast("افتح صلاحية المنبّهات والتذكيرات من إعدادات أندرويد.");
            });line();
        }
        rowAction("زر في الإعدادات السريعة","شغّل المؤقت أو الغيه من غير ما تسيب الفيلم.","tiles",this::tile);
        line();rowAction("جرّب الإيقاف دلوقتي","يرسل أمر إيقاف مؤقت للمشغّل النشط.","pause",()->toast(SleepTimer.pauseNow(this)?"تم إرسال الطلب للمشغّل.":"تعذّر إرسال الطلب."));
        if(live)timer.postDelayed(pulse,1000);
    }
    private void tile(){
        if(Build.VERSION.SDK_INT>=33)try{
            getSystemService(StatusBarManager.class).requestAddTileService(new ComponentName(this,SleepTile.class),"مؤقت النوم",Icon.createWithResource(this,R.drawable.timer),getMainExecutor(),r->{
                if(r==StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED||r==StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED)
                    toast("الزر موجود في الإعدادات السريعة.");
                else if(r!=StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED)tileHelp();
            });return;
        }catch(RuntimeException ignored){}
        tileHelp();
    }
    private void tileHelp(){
        new AlertDialog.Builder(this).setTitle("إضافة زر المؤقت")
            .setMessage("اسحب لوحة الإعدادات السريعة من أعلى الشاشة. افتح تعديل الأزرار، ودور على «مؤقت مينا» أو «مؤقت النوم» واسحبه للأزرار الظاهرة.")
            .setPositiveButton("تمام",null).show();
    }
    private void updates(){startActivity(new Intent(this,UpdateActivity.class));}
    private void playbackCheck(String id){
        Intent check=new Intent(this,PlaybackCheck.class);
        if(id!=null)check.putExtra("titleId",id);
        startActivity(check);
    }
    private void inspectTitle(LinearLayout info,String id){
        if(!names.containsKey(id))return;
        gap(info,10);
        add(info,button("بيانات العنوان وفحص التشغيل","info",WHITE,PANEL,12,15,()->playbackCheck(id)),W,48);
    }
    private void downloadGuide(){
        new AlertDialog.Builder(this).setTitle("تنزيلات Netflix")
            .setMessage("افتح Netflix واضغط «التنزيلات» على نفس الموبايل. لو عايز تنزّل فيلم، افتح صفحته في Netflix واضغط سهم التنزيل لو متاح.")
            .setPositiveButton(installed==null?"Netflix على Google Play":"افتح Netflix",(d,w)->netflix())
            .setNegativeButton("رجوع",null).show();
    }
    private void overlayOptions(){
        if(PlusOverlay.active()){
            AlertDialog.Builder menu=new AlertDialog.Builder(this).setTitle("زر Plus العائم")
                .setMessage("اسحب الزر عشان تغيّر مكانه. لو قفلت الزر، مؤقت النوم هيفضل شغّال لحد معاده.")
                .setPositiveButton("إيقاف الزر",(d,w)->stopService(new Intent(this,PlusOverlay.class)))
                .setNegativeButton("رجوع",null);
            if(installed!=null)menu.setNeutralButton("افتح Netflix",(d,w)->netflix());
            menu.show();return;
        }
        boolean granted=PlusOverlay.allowed(this);
        String message="اسحب الزر على طرف الشاشة واضغط عليه للقوائم والمؤقت. الزر ممكن يظهر فوق تطبيقات تانية لحد ما تقفله أو تطفّي الشاشة. بعض الشاشات بتخفيه. Plus ما بيقراش محتوى الشاشة.";
        if(!granted)message+="\n\nمن «الظهور فوق التطبيقات الأخرى» اختار MinaFlix Plus وفعّل السماح. ارجع هنا عشان الزر يشتغل.";
        new AlertDialog.Builder(this).setTitle("زر Plus العائم").setMessage(message)
            .setPositiveButton(granted?"تشغيل الزر":"فتح الإعدادات",(d,w)->{
                if(PlusOverlay.allowed(this)){startBubble();return;}
                awaitingOverlay=true;
                if(!send(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())))
                        &&!send(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))){
                    awaitingOverlay=false;
                    toast("افتح إعدادات أندرويد واسمح بالظهور فوق التطبيقات الأخرى من الوصول الخاص.");
                }
            }).setNegativeButton("إلغاء",null).show();
    }
    private void startBubble(){
        if(!PlusOverlay.allowed(this)||PlusOverlay.active())return;
        try{
            if(startForegroundService(new Intent(this,PlusOverlay.class))==null)toast("تعذّر تشغيل الزر العائم.");
        }catch(RuntimeException denied){toast("تعذّر تشغيل الزر. راجع إذن الظهور وجرّب تاني.");}
    }
    private void archive(){
        add(body,text("تحديث التطبيق",26,WHITE,true),W,H);gap(body,10);
        String build="";
        try{build=getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(Exception ignored){}
        add(body,copy("MinaFlix Plus  ·  "+build),W,H);gap(body,13);
        add(body,button("التحقق من التحديثات","refresh",WHITE,ACCENT,13,17,this::updates),W,51);gap(body,11);
        add(body,copy("هنراجع آخر إصدار موقّع على GitHub. قوائمك بتفضل على الجهاز بعد التحديث."),W,H);
        gap(body,14);line();
        rowAction("زر Plus العائم",PlusOverlay.active()?"شغّال  ·  اضغط هنا لإيقافه":"افتح القوائم والمؤقت فوق Netflix.","plus",this::overlayOptions);
        if(PlusOverlay.active()&&installed!=null){
            add(body,button("افتح Netflix","arrow",WHITE,PANEL,12,16,this::netflix),W,48);
            gap(body,12);
        }
        line();
        rowAction("فحص التشغيل","اعرف دعم Widevine وجودات الفيديو على جهازك.","settings",()->playbackCheck(null));
        line();gap(body,22);
        add(body,text("فتح الأفلام",21,WHITE,true),W,H);gap(body,13);
        int chosen=samePage()?0:(preferTab()?2:1);
        LinearLayout modes=row();
        add(modes,modeButton("داخل Plus",0,chosen),0,48,1);gap(modes,6);
        add(modes,modeButton("تطبيق Netflix",1,chosen),0,48,1);gap(modes,6);
        add(modes,modeButton("تبويب في Plus",2,chosen),0,48,1);
        add(body,modes,W,H);gap(body,10);
        add(body,copy(chosen==0?"الغلاف بيفتح صفحة الفيلم هنا. ملفاتك بتشتغل داخل Plus. المشاهدة من اشتراكك بتفتح Netflix لما تختارها.":chosen==2?"هنفتح موقع Netflix في تبويب لو المتصفح بيدعمه. ممكن Netflix يطلب فتح التطبيق.":"اضغط على الغلاف للتشغيل في Netflix. اضغط مطولًا لفتح صفحة Plus."),W,H);
        gap(body,9);line();
        rowAction("صورة في صورة","شاهد الفيلم في نافذة صغيرة فوق قوائمك.","pip",this::floatingHelp);
        line();gap(body,22);
        add(body,text("نسخة من Netflix",21,WHITE,true),W,H);gap(body,10);
        add(body,copy("احفظ نسخة من ملفات تثبيت Netflix المتاحة على الجهاز، من غير تغيير التطبيق."),W,H);
        gap(body,20);
        LinearLayout card=col();card.setBackground(shape(CARD,19,LINE));pad(card,18,18);
        LinearLayout top=row();FrameLayout box=frame();box.setBackground(shape(0xff462031,15,0));
        put(box,glyph("archive",0xffff6a81),28,28,CENTER);add(top,box,54,54);gap(top,13);
        LinearLayout meta=col();add(meta,brand("NETFLIX",27,WHITE),H,33);
        add(meta,text(installed==null?"مش متثبّت أو غير متاح":"الإصدار "+installed,15,installed==null?MUTED:GREEN,true),W,H);
        add(top,meta,0,H,1);add(card,top,W,H);gap(card,18);
        add(card,button(installed==null?"Netflix على Google Play":writing.get()?"جاري الحفظ…":"احفظ نسخة ZIP",
           installed==null?"arrow":"offline",WHITE,ACCENT,12,16,()->{if(installed==null)openStore();else savePackage();}),W,49);
        String note=prefs.getString("status","");
        if(writing.get())note="الحفظ شغّال. استنى رسالة الاكتمال.";
        if(!note.isEmpty()){gap(card,10);add(card,copy(note),W,H);}
        add(body,card,W,H);gap(body,26);add(body,text("إيه اللي بيتحفظ؟",20,WHITE,true),W,H);gap(body,10);
        add(body,copy("الملف الأساسي وأجزاء التثبيت المقروءة، ومعلومات الإصدار وبصمات الملفات. احتفظ بالنسخة لنفسك. ملف ZIP مش مُثبّت مباشر."),W,H);gap(body,18);line();gap(body,18);
        add(body,text("حسابك وأفلامك",19,WHITE,true),W,H);gap(body,9);
        add(body,copy("النسخة ما فيهاش تسجيل الدخول أو التنزيلات أو قوائم Plus. تنزيل الأفلام ومشاهدتها من تطبيق Netflix."),W,H);
    }
    private void savePackage(){
        if(writing.get())return;
        Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("application/zip").putExtra(Intent.EXTRA_TITLE,"Netflix-APK-"+System.currentTimeMillis()+".zip");
        try{startActivityForResult(i,CREATE_ZIP);}catch(RuntimeException e){toast("تعذّر فتح اختيار مكان الحفظ.");}
    }
    @Override protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);
        if(code==PICK_VIDEO){
            String id=pickingId;pickingId=null;
            if(id==null||result!=RESULT_OK||data==null||data.getData()==null)return;
            if(!VideoImport.begin(this,id,data.getData(),label(id))){toast("تعذّر إضافة الملف. اختار فيديو من ملفاتك وحاول تاني.");return;}
            if(id.equals(detailId))refreshImport();
            return;
        }
        if(code!=CREATE_ZIP||result!=RESULT_OK||data==null||data.getData()==null)return;
        Uri uri=data.getData();
        if(!"content".equals(uri.getScheme())||!writing.compareAndSet(false,true))return;
        Context app=getApplicationContext();
        prefs.edit().putString("status","الحفظ ما اكتملش. تجنّب استخدام أي ملف ناقص.").apply();
        render();
        new Thread(()->{
            String message;
            try{int count=PackageArchive.export(app,uri);message="تم حفظ نسخة ZIP. عدد ملفات التثبيت "+count+".";}
            catch(IOException|RuntimeException e){message="تعذّر الحفظ. تأكد من المساحة وإتاحة ملفات التثبيت، واحذف أي نسخة ناقصة.";}
            final String note=message;
            prefs.edit().putString("status",note).apply();writing.set(false);
            new Handler(Looper.getMainLooper()).post(()->{
                if(!isDestroyed()&&!isFinishing()){toast(note);if(tab==2)render();}
            });
        },"MinaPlusBackup").start();
    }
    private String label(String id){
        String name=lists.label(id);
        return name.isEmpty()?names.getOrDefault(id,"Netflix · "+id):name;
    }
    private void hideKeyboard(){
        View v=getCurrentFocus();
        if(v!=null){getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(v.getWindowToken(),0);v.clearFocus();}
    }
    private EditText field(String prompt){
        EditText t=new EditText(this);t.setSingleLine();t.setHint(prompt);t.setTextColor(WHITE);t.setHintTextColor(MUTED);
        t.setTypeface(medium);t.setTextSize(16);t.setGravity(MID|START);t.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG_RTL);
        t.setBackground(shape(PANEL,12,LINE));pad(t,12,1);return t;
    }
    private void nameList(boolean rename){
        EditText entry=field("مثلاً أفلام الويك إند");
        if(rename){entry.setText(lists.active());entry.selectAll();}
        LinearLayout panel=col();pad(panel,20,14);add(panel,entry,W,54);
        AlertDialog d=new AlertDialog.Builder(this).setTitle(rename?"تعديل اسم القائمة":"قائمة جديدة")
                .setView(panel).setPositiveButton(rename?"حفظ":"إنشاء",null).setNegativeButton("إلغاء",null).show();
        d.getButton(-1).setOnClickListener(v->{
            String s=entry.getText().toString();
            if(rename?lists.rename(s):lists.create(s)){unseenOnly=false;d.dismiss();render();}
            else entry.setError("اختار اسم مختلف من ١ إلى ٣٢ حرف.");
        });
        entry.requestFocus();
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
    }
    private void addToList(String id){
        LinearLayout panel=col();pad(panel,20,12);
        EditText entry=field("اسم الفيلم أو المسلسل");
        entry.setFilters(new InputFilter[]{new InputFilter.LengthFilter(120)});
        entry.setText(label(id));entry.selectAll();
        add(panel,entry,W,51);gap(panel,14);
        add(panel,copy("اختار القائمة اللي هتحفظ فيها العنوان."),W,H);gap(panel,10);
        ArrayList<String> options=lists.lists();
        options.remove(lists.active());options.add(0,lists.active());
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("إضافة لقائمة").setView(scroller(panel)).setNegativeButton("إلغاء",null).create();
        for(String s:options){
            add(panel,button(s,"save",WHITE,s.equals(lists.active())?ACCENT:PANEL,10,15,()->{
                lists.select(s);
                boolean ok=lists.add(id,entry.getText().toString().trim());
                toast(ok?"اتضاف إلى "+s:"موجود في القائمة دي.");
                unseenOnly=false;dialog.dismiss();finishSearch();
            }),W,48);gap(panel,7);
        }
        EditText fresh=field("أو اكتب اسم قائمة جديدة");add(panel,fresh,W,48);gap(panel,7);
        add(panel,button("أنشئ القائمة وأضف العنوان","plus",WHITE,PANEL,10,15,()->{
            if(!lists.create(fresh.getText().toString())){fresh.setError("اكتب اسم جديد من ١ إلى ٣٢ حرف.");return;}
            lists.add(id,entry.getText().toString().trim());unseenOnly=false;dialog.dismiss();finishSearch();
        }),W,48);
        dialog.show();
    }
    private ScrollView scroller(View inner){
        ScrollView sv=new ScrollView(this);
        sv.addView(inner,new ScrollView.LayoutParams(W,H));return sv;
    }
    private LinkedHashSet<String> parseLinks(String source){
        LinkedHashSet<String> good=new LinkedHashSet<>();
        for(String raw:source.split("\n")){
            String line=raw.trim();
            if(!line.contains("://")||line.length()>4096)continue;
            String id=Routes.sharedId(line);
            if(id!=null)good.add(id);
        }
        return good;
    }
    private void importList(String source){
        LinearLayout panel=col();pad(panel,20,12);
        add(panel,copy("الصق رابط Netflix لكل فيلم في سطر لوحده. هنتجاهل الروابط المكررة وأي نص تاني."),W,H);gap(panel,9);
        EditText links=field("https://www.netflix.com/title/…");
        links.setSingleLine(false);links.setMinLines(3);links.setMaxLines(5);
        links.setGravity(Gravity.TOP|Gravity.LEFT);links.setTextDirection(View.TEXT_DIRECTION_LTR);
        links.setFilters(new InputFilter[]{new InputFilter.LengthFilter(64000)});
        pad(links,10,10);add(panel,links,W,126);gap(panel,10);
        TextView result=copy("");add(panel,result,W,H);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("إضافة روابط إلى «"+lists.active()+"»")
            .setView(scroller(panel)).setPositiveButton("إضافة",null).setNegativeButton("إلغاء",null).show();
        Button confirm=dialog.getButton(-1);confirm.setEnabled(false);
        links.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence value,int start,int count,int after){}
            public void onTextChanged(CharSequence value,int start,int before,int count){}
            public void afterTextChanged(Editable edit){
                LinkedHashSet<String> ids=parseLinks(edit.toString());ids.removeAll(new HashSet<>(lists.ids()));
                confirm.setEnabled(!ids.isEmpty());
                result.setText(ids.isEmpty()?"مفيش روابط جديدة.":"عدد العناوين الجديدة "+ids.size());
            }
        });
        links.setText(source);
        confirm.setOnClickListener(v->{
            int count=lists.addMany(parseLinks(links.getText().toString()));unseenOnly=false;
            dialog.dismiss();render();toast("تمت إضافة "+count+" عنوان.");
        });
    }
    private void manage(){
        ArrayList<String> choices=new ArrayList<>();
        choices.add("إضافة روابط دفعة واحدة");
        choices.add("تعديل الاسم");
        if(!lists.ids().isEmpty())choices.add("مشاركة القائمة");
        if(lists.lists().size()>1)choices.add("حذف القائمة");
        new AlertDialog.Builder(this).setTitle(lists.active()).setItems(choices.toArray(new String[0]),(d,k)->{
            String op=choices.get(k);
            if(op.equals("إضافة روابط دفعة واحدة"))importList("");
            else if(op.equals("تعديل الاسم"))nameList(true);
            else if(op.equals("مشاركة القائمة")){
                StringBuilder b=new StringBuilder(lists.active());
                for(String id:lists.ids())b.append("\n\n").append(label(id)).append("\n").append(Routes.title(id));
                if(!send(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,b.toString()),"مشاركة القائمة")))toast("تعذّرت المشاركة.");
            }else{
                String current=lists.active();
                new AlertDialog.Builder(this).setTitle("حذف «"+current+"»؟")
                .setMessage("هيتم مسح القائمة دي من Plus بس. مش هيتغيّر أي شيء في Netflix.")
                .setPositiveButton("حذف",(p,i)->{if(current.equals(lists.active()))lists.delete();unseenOnly=false;render();})
                .setNegativeButton("إلغاء",null).show();
            }
        }).show();
    }
    private boolean preferTab(){return prefs.getBoolean("netflix_web_tab",false);}
    private View modeButton(String label,int choice,int current){
        boolean active=choice==current;
        View button=button(label,active?"check":null,WHITE,active?0xff501627:PANEL,13,14,()->{
            if(active)return;
            prefs.edit().putBoolean("same_page",choice==0).putBoolean("netflix_web_tab",choice==2).apply();
            keepPosition();
        });
        button.setBackground(shape(active?0xff501627:PANEL,13,active?RED:LINE));
        button.setSelected(active);
        return button;
    }
    private void releasePlayer(){
        if(player!=null){LocalPlayer old=player;player=null;old.release();}
    }
    private void closeMovie(){
        if(detail==null)return;
        if(expanded)togglePlayer();
        releasePlayer();stage.removeView(detail);
        detail=null;detailId=null;detailHead=null;media=null;below=null;importBox=null;
        importLabel=null;importProgress=null;
        for(int i=0;i<stage.getChildCount();i++)stage.getChildAt(i).setVisibility(View.VISIBLE);
    }
    private void leaveMovie(){closeMovie();if(tab==SHELF)keepPosition();}
    private int mediaHeight(){
        int h=getResources().getConfiguration().screenHeightDp;
        return Math.max(120,Math.min((Math.min(screen(),546)-32)*9/16,h*36/100));
    }
    private void togglePlayer(){
        if(player==null)return;
        expanded=!expanded;
        int display=expanded?View.GONE:View.VISIBLE;
        bar.setVisibility(display);detailHead.setVisibility(display);below.setVisibility(display);
        wide.getLayoutParams().width=expanded?W:screen()>600?dp(546):W;
        wide.requestLayout();
        pad(detail,expanded?0:16,0);
        media.getLayoutParams().height=expanded?W:dp(mediaHeight());media.requestLayout();
        player.setExpanded(expanded);
    }
    private View artwork(String id){
        if(OpenFilm.ID.equals(id))return new TypeCover(this,id,"MERIDIAN",display);
        if(fresh.contains(id))return new TypeCover(this,id,label(id),heavy);
        return image("img/"+id+".webp",.5f);
    }
    private String subtitle(String id){
        String en=english.getOrDefault(id,"Netflix"),date=year.getOrDefault(id,id);
        return date.isEmpty()?en:en+"   ·   "+date;
    }
    private void showMovie(String id,boolean autoPlay){showMovie(id,autoPlay,false);}
    private void showMovie(String id,boolean autoPlay,boolean online){
        hideKeyboard();closeMovie();
        detailId=id;
        for(int i=0;i<stage.getChildCount();i++)stage.getChildAt(i).setVisibility(View.INVISIBLE);
        detail=col();pad(detail,16,0);detail.setBackgroundColor(BASE);
        put(stage,detail,W,W,Gravity.TOP);
        detailHead=row();
        add(detailHead,iconButton("back","رجوع من الفيلم",WHITE,PANEL,this::leaveMovie),43,43);
        flex(detailHead);add(detailHead,brand("MINAFLIX",26,WHITE),H,43);
        gap(detailHead,4);add(detailHead,glyph("plus",RED),20,20);flex(detailHead);
        add(detailHead,iconButton("more","خيارات الفيلم",WHITE,PANEL,()->options(id)),43,43);
        add(detail,detailHead,W,63);
        boolean saved=OfflineFiles.has(this,id);
        media=frame();clip(media,17);add(detail,media,W,mediaHeight());
        boolean stream=online&&!saved&&OpenFilm.ID.equals(id);
        if(saved||stream){
            final FrameLayout active=media;
            player=new LocalPlayer(this,stream?null:OfflineFiles.file(this,id),id,this::togglePlayer,()->{
                if(active!=media||player==null)return;
                if(expanded)togglePlayer();
                releasePlayer();media.removeAllViews();
                TextView msg=copy(stream?"تعذّر تشغيل النسخة الأصلية. راجع الاتصال أو اختار نسخة أخف من ملفاتك.":"جهازك ما قدرش يشغّل الملف ده. جرّب فيديو MP4 بتنسيق H.264.");
                msg.setGravity(CENTER);pad(msg,16,5);put(media,msg,W,H,CENTER);
            });
            put(media,player,W,W,CENTER);
            if(autoPlay)player.play();
        }else{
            if(OpenFilm.ID.equals(id)||fresh.contains(id)){
                put(media,artwork(id),W,W,CENTER);
            }else if("81307099".equals(id)){
                put(media,image("banners/81307099.webp",.55f),W,W,CENTER);
            }else if(names.containsKey(id)){
                View backdrop=artwork(id);
                backdrop.setAlpha(.37f);put(media,backdrop,W,W,CENTER);
                put(media,gradient(0x88090913,0x59090913,0xde0a0a12),W,W,CENTER);
                View poster=artwork(id);
                clip(poster,11);put(media,poster,(mediaHeight()-16)*2/3,mediaHeight()-16,CENTER);
            }else put(media,glyph("save",MUTED),51,51,CENTER);
        }
        below=new ScrollView(this);below.setVerticalScrollBarEnabled(false);
        LinearLayout info=col();pad(info,0,15,0,26);below.addView(info,new ScrollView.LayoutParams(W,H));
        add(detail,below,W,0,1);
        String label=prefs.getString("video_label_"+id,label(id));
        TextView heading=text(label,23,WHITE,true);
        heading.setMaxLines(2);heading.setEllipsize(TextUtils.TruncateAt.END);
        add(info,heading,W,H);gap(info,5);
        add(info,one(OpenFilm.ID.equals(id)?"Meridian   ·   2016   ·   11:59   ·   English":subtitle(id),15,MUTED,false),W,24);gap(info,13);
        importBox=col();
        if(OpenFilm.ID.equals(id)){
            add(info,importBox,W,H);gap(info,14);
            add(info,copy("فيلم قصير من مكتبة Netflix المفتوحة. الحفظ هنا بيحتاج إنترنت مرة واحدة. تقدر تشغّله بعد كده من «أوفلاين»."),W,H);gap(info,11);
            add(info,button("عن الفيلم والترخيص","info",WHITE,PANEL,12,15,this::credit),W,46);
            inspectTitle(info,id);
            refreshImport();return;
        }
        if(saved){add(info,importBox,W,H);gap(info,16);}
        boolean episodes=series.contains(id);
        add(info,button(episodes?"الحلقات على Netflix":"مشاهدة على Netflix","arrow",WHITE,ACCENT,14,17,
            ()->openNetflix(id,!episodes)),W,51);
        gap(info,9);
        add(info,button("التنزيل من Netflix","offline",WHITE,PANEL,14,16,()->downloadHelp(id)),W,49);
        gap(info,10);
        add(info,copy("تنزيلات الاشتراك بتتفتح من تطبيق Netflix، حسب إتاحة العنوان."),W,H);
        if(!saved){gap(info,16);add(info,importBox,W,H);}
        inspectTitle(info,id);
        gap(info,12);
        add(info,button("صورة في صورة","pip",MUTED,CLEAR,10,15,this::floatingHelp),W,44);
        refreshImport();
    }
    private void credit(){
        new AlertDialog.Builder(this).setTitle("Meridian · Netflix Open Content")
            .setMessage("© Netflix Inc. 2016\nCC BY-NC-ND 4.0\nhttps://creativecommons.org/licenses/by-nc-nd/4.0/\nhttps://opencontent.netflix.com/\n\nالنسخة الأصلية من Netflix Open Content. التطبيق بيتحقق من سلامة الملف قبل حفظه على جهازك.")
            .setPositiveButton("تمام",null).show();
    }
    private void requestFilm(boolean save){
        if(VideoImport.busy()){toast("استنى لحد ما حفظ الفيديو يخلص.");return;}
        new AlertDialog.Builder(this).setTitle(save?"تنزيل Meridian؟":"تشغيل Meridian؟")
            .setMessage("النسخة الأصلية 4K من Netflix Open Content. حجمها حوالي ١٫٣ جيجابايت. استخدم واي فاي لو باقتك محدودة."+
                    (save?" سيب Plus مفتوح لحد ما التنزيل يخلص.":" المشاهدة من الإنترنت مش هتحفظ نسخة على جهازك."))
            .setNegativeButton("إلغاء",null).setPositiveButton(save?"ابدأ التنزيل":"شغّل الآن",(d,w)->{
                if(!OpenFilm.ID.equals(detailId)||VideoImport.busy())return;
                if(save){
                    if(player!=null)showMovie(OpenFilm.ID,false);
                    if(VideoImport.download(this,OpenFilm.ORIGINAL))refreshImport();
                }else showMovie(OpenFilm.ID,true,true);
            }).show();
    }
    private String sourceLabel(String id){
        int h=prefs.getInt("open_height_"+id,0);
        return h==0?"من ملفاتك":"Netflix Open Content  ·  "+h+"p";
    }
    private void downloadHelp(String id){
        new AlertDialog.Builder(this).setTitle("التنزيل من Netflix")
            .setMessage("افتح صفحة العنوان واضغط على سهم التنزيل لو متاح. للمسلسلات، اختار الحلقة الأول. بعد التحميل هتلاقي الفيديو في «التنزيلات» داخل Netflix على نفس الجهاز.")
            .setPositiveButton("افتح صفحة Netflix",(d,w)->openNetflix(id,false))
            .setNegativeButton("رجوع",null).show();
    }
    private String amount(long bytes){return android.text.format.Formatter.formatShortFileSize(this,bytes);}
    private void refreshImport(){
        if(importBox==null||detailId==null)return;
        final String id=detailId;
        importBox.removeAllViews();importLabel=null;importProgress=null;
        importBox.setBackground(shape(CARD,16,LINE));pad(importBox,15,14);
        if(OfflineFiles.has(this,id)){
            add(importBox,text(sourceLabel(id)+"  ·  متاح أوفلاين",16,GREEN,true),W,H);gap(importBox,5);
            LinearLayout row=row();add(row,copy(amount(OfflineFiles.file(this,id).length())),0,H,1);
            add(row,button("حذف النسخة","close",WHITE,0xff30303c,10,14,()->confirmRemoval(id)),131,43);
            add(importBox,row,W,H);
            if(OpenFilm.ID.equals(id)){
                gap(importBox,7);
                add(importBox,copy("تقدر تستبدل النسخة دي بملف من جهازك بعد حذفها من Plus."),W,H);
            }
            return;
        }
        add(importBox,text(OpenFilm.ID.equals(id)?"Netflix Open Content":"أوفلاين داخل Plus",18,WHITE,true),W,H);gap(importBox,7);
        if(VideoImport.importing(id)){
            importLabel=copy("جاري الحفظ…");add(importBox,importLabel,W,H);gap(importBox,8);
            importProgress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
            add(importBox,importProgress,W,11);gap(importBox,10);
            add(importBox,button("إلغاء الحفظ","close",WHITE,PANEL,10,15,()->{
                if(VideoImport.importing(id)){VideoImport.current.cancelled=true;importLabel.setText("جاري الإلغاء…");}
            }),W,44);
            renderProgress(VideoImport.current);return;
        }
        VideoImport last=VideoImport.current;
        if(OpenFilm.ID.equals(id)){
            boolean failed=last!=null&&last.id.equals(id)&&last.finished&&!last.success&&!last.cancelled;
            add(importBox,copy(failed?"التنزيل ما اكتملش. راجع الإنترنت والمساحة وجرّب تاني.":"النسخة الأصلية 4K بحجم ١٫٣ جيجابايت. لو عندك ملف أصغر، اختاره من جهازك."),W,H);gap(importBox,11);
            if(player==null){
                add(importBox,button("مشاهدة داخل Plus","play",WHITE,ACCENT,12,16,()->requestFilm(false)),W,49);gap(importBox,9);
            }
            add(importBox,button("تنزيل 4K  ·  1.3 GB","offline",WHITE,0xff30303c,12,16,()->requestFilm(true)),W,49);gap(importBox,6);
            add(importBox,button("اختيار فيديو من ملفاتي","plus",MUTED,CLEAR,10,14,()->pickVideo(id)),W,44);
            return;
        }
        if(last!=null&&last.id.equals(id)&&last.finished&&!last.success&&!last.cancelled){
            add(importBox,copy("الحفظ ما اكتملش. اتأكد من المساحة واختار ملف فيديو قابل للتشغيل."),W,H);
        }else add(importBox,copy("لو عندك ملف فيديو للعنوان ده، احفظ نسخة هنا وشغّلها من غير إنترنت."),W,H);
        gap(importBox,12);
        add(importBox,button("اختيار فيديو من ملفاتي","plus",BASE,WHITE,12,16,()->pickVideo(id)),W,48);
    }
    private void renderProgress(VideoImport job){
        if(importProgress==null||importLabel==null)return;
        importProgress.setIndeterminate(job.total<=0);
        if(job.total>0)importProgress.setProgress((int)Math.min(100.0,job.done*100.0/job.total));
        importLabel.setText(job.cancelled?"جاري الإلغاء…":job.done==job.total&&job.done>0?"بنتأكد إن الفيديو شغّال…":
            "جاري الحفظ  ·  "+amount(job.done)+(job.total>0?" / "+amount(job.total):""));
    }
    public void update(VideoImport job){
        if(isDestroyed()||isFinishing())return;
        if(job.id.equals(detailId)){
            if(!job.finished)renderProgress(job);
            else if(job.success)showMovie(job.id,job.edition!=null&&hasWindowFocus());
            else refreshImport();
        }else if(job.finished){
            if(tab==SHELF&&detail==null)keepPosition();
            if(!job.cancelled)toast(job.success?"الفيديو جاهز في «أوفلاين».":"تعذّر حفظ الفيديو.");
        }
    }
    private void pickVideo(String id){
        if(VideoImport.busy()){toast("في فيديو بيتحفظ دلوقتي. استنى لحد ما يخلص.");return;}
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("video/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        pickingId=id;
        try{startActivityForResult(intent,PICK_VIDEO);}
        catch(RuntimeException ex){pickingId=null;toast("تعذّر فتح ملفات الجهاز.");}
    }
    private void confirmRemoval(String id){
        new AlertDialog.Builder(this).setTitle("حذف النسخة من Plus؟")
            .setMessage("ملفك الأصلي وقوائمك هيفضلوا زي ما هم.")
            .setPositiveButton("حذف",(d,w)->{
                if(!id.equals(detailId)||VideoImport.importing(id))return;
                releasePlayer();
                if(OfflineFiles.remove(this,id)){
                    prefs.edit().remove("video_label_"+id).remove("open_height_"+id).apply();
                    getSharedPreferences("local_video_resume",MODE_PRIVATE).edit().remove(id).remove(id+".stamp").apply();
                }else toast("تعذّر حذف النسخة.");
                showMovie(id,false);
            }).setNegativeButton("إلغاء",null).show();
    }
    private void offlineShelf(){
        add(body,text("أوفلاين",27,WHITE,true),W,H);gap(body,12);
        List<String> videos=OfflineFiles.ids(this);
        if(VideoImport.busy()){
            String item=VideoImport.current.id;
            rowAction("جاري حفظ "+label(item),"اضغط لمتابعة الحفظ أو إلغائه.","offline",()->showMovie(item,false));line();gap(body,8);
        }
        if(!videos.contains(OpenFilm.ID)&&!VideoImport.importing(OpenFilm.ID)){
            FrameLayout banner=frame();clip(banner,18);
            put(banner,artwork(OpenFilm.ID),W,W,CENTER);
            put(banner,gradient(0x08090a11,0x39060910,0xf3080911),W,W,CENTER);
            LinearLayout bottom=col();pad(bottom,12,10);

            add(bottom,one("فيلم قصير كامل   ·   ١١ د و٥٩ ث",15,WHITE,true),W,25);
            put(banner,bottom,W,H,Gravity.BOTTOM);
            act(banner,"Meridian من Netflix Open Content",()->showMovie(OpenFilm.ID,false));
            add(body,banner,W,178);gap(body,9);
            add(body,button("مشاهدة وتنزيل Meridian","offline",WHITE,ACCENT,13,16,()->showMovie(OpenFilm.ID,false)),W,49);
            gap(body,22);
        }
        if(videos.isEmpty()&&!VideoImport.busy()){
            LinearLayout card=col();pad(card,18,18);card.setBackground(shape(CARD,17,LINE));
            add(card,text("فيديوهاتك على الجهاز",19,WHITE,true),W,H);gap(card,9);
            add(card,copy("افتح أي عنوان واختار «اختيار فيديو من ملفاتي». النسخة اللي بتحفظها في Plus بتظهر هنا."),W,H);gap(card,15);
            add(card,button("اختار عنوان","search",WHITE,ACCENT,13,16,()->{tab=0;search();}),W,50);
            add(body,card,W,H);
        }else if(!videos.isEmpty()){
            long bytes=0;for(String id:videos)bytes+=OfflineFiles.file(this,id).length();
            add(body,copy("فيديوهات محفوظة في Plus   ·   "+amount(bytes)),W,H);gap(body,9);
            for(String id:videos){
                String savedLabel=prefs.getString("video_label_"+id,label(id));
                LinearLayout movie=row();pad(movie,0,9);
                if(names.containsKey(id)){
                    View art=artwork(id);clip(art,10);add(movie,art,61,88);
                }else add(movie,glyph("offline",GREEN),46,50);
                gap(movie,13);LinearLayout meta=col();
                add(meta,one(savedLabel,17,WHITE,true),W,27);gap(meta,7);
                add(meta,one(sourceLabel(id)+"  ·  "+amount(OfflineFiles.file(this,id).length()),14,GREEN,false),W,24);
                add(movie,meta,0,H,1);
                add(movie,iconButton("play","تشغيل أوفلاين "+id,WHITE,ACCENT,()->showMovie(id,true)),44,44);
                act(movie,"فيديو محفوظ "+id+" "+savedLabel,()->showMovie(id,true));
                add(body,movie,W,H);line();
            }
        }
        gap(body,23);
        add(body,text("تنزيلات Netflix",19,WHITE,true),W,H);gap(body,8);
        add(body,copy("لو نزّلت الفيلم باشتراكك، افتح Netflix واختار «التنزيلات» من نفس الجهاز."),W,H);gap(body,14);
        add(body,button(installed==null?"Netflix على Google Play":"افتح Netflix","arrow",WHITE,PANEL,12,16,this::netflix),W,49);
    }

    private void openTitle(String id){
        if(samePage()||OpenFilm.ID.equals(id)){showMovie(id,true);return;}
        boolean direct=!series.contains(id);
        if(preferTab()){
            hideKeyboard();
            if(playback.web(id,direct))return;
        }
        openNetflix(id,direct);
    }
    private void openNetflix(String id,boolean direct){
        hideKeyboard();
        if(playback.open(id,direct)==Routes.Result.UNAVAILABLE)unavailable(id);
    }
    private void unavailable(String id){
        new AlertDialog.Builder(this).setTitle(label(id))
            .setMessage("ما لقيناش تطبيق يفتح الرابط. تقدر تثبّت Netflix أو تنسخ الرابط وتفتحه على جهاز تاني.")
            .setPositiveButton("Google Play",(d,w)->openStore())
            .setNeutralButton("نسخ الرابط",(d,w)->copyLink(id))
            .setNegativeButton("إلغاء",null).show();
    }
    private void copyLink(String id){
        String url=series.contains(id)?Routes.title(id):Routes.watch(id);
        getSystemService(android.content.ClipboardManager.class).setPrimaryClip(ClipData.newPlainText(label(id),url));
        if(Build.VERSION.SDK_INT<33)toast("تم نسخ الرابط.");
    }
    private void options(String id){
        boolean episodes=series.contains(id);
        ArrayList<String> actions=new ArrayList<>();
        actions.add("صفحة الفيلم في Plus");
        if(!episodes)actions.add("تشغيل مباشر على Netflix");
        actions.add(episodes?"اختيار حلقة على Netflix":"فتح صفحة الفيلم");
        actions.add("فتح موقع Netflix في تبويب");
        actions.add("إضافة لقائمة");actions.add("نسخ الرابط");actions.add("صورة في صورة");
        new AlertDialog.Builder(this).setTitle(label(id)).setItems(actions.toArray(new String[0]),(d,i)->{
            switch(actions.get(i)){
                case "صفحة الفيلم في Plus":showMovie(id,false);break;
                case "تشغيل مباشر على Netflix":openNetflix(id,true);break;
                case "فتح صفحة الفيلم":case "اختيار حلقة على Netflix":openNetflix(id,false);break;
                case "فتح موقع Netflix في تبويب":if(!playback.web(id,!episodes))unavailable(id);break;
                case "إضافة لقائمة":addToList(id);break;
                case "نسخ الرابط":copyLink(id);break;
                case "صورة في صورة":floatingHelp();break;
            }
        }).setNegativeButton("إغلاق",null).show();
    }
    private void floatingHelp(){
        AlertDialog.Builder dialog=new AlertDialog.Builder(this).setTitle("صورة في صورة")
            .setMessage("شغّل الفيلم في Netflix. أثناء العرض، روح للشاشة الرئيسية وافتح MinaFlix Plus تاني. على الأجهزة الداعمة هيفضل الفيلم شغّال في نافذة صغيرة فوق قوائمك.\n\nلو النافذة ما ظهرتش، فعّل «صورة في صورة» لتطبيق Netflix من إعدادات أندرويد.")
            .setNegativeButton("إغلاق",null);
        if(installed==null)dialog.setPositiveButton("Netflix على Google Play",(d,w)->openStore());
        else dialog.setPositiveButton("فتح الإعدادات",(d,w)->{
            if(!playback.pictureInPictureSettings())
                new AlertDialog.Builder(this).setMessage("من إعدادات أندرويد، اختار التطبيقات ثم الوصول الخاص للتطبيقات ثم صورة في صورة، واختار Netflix.")
                    .setPositiveButton("تمام",null).show();
        });
        dialog.show();
    }
    private void makePlayable(View v,String id,String hint){
        act(v,hint,()->openTitle(id));
        v.setOnLongClickListener(view->{options(id);return true;});
    }
    private void remove(String id){
        String group=lists.active();
        new AlertDialog.Builder(this).setTitle("إزالة «"+label(id)+"»؟").setMessage("من قائمة "+group+" بس.")
            .setPositiveButton("إزالة",(d,w)->{if(group.equals(lists.active()))lists.remove(id);render();})
            .setNegativeButton("إلغاء",null).show();
    }
    private void library(){
        LinearLayout heading=row();add(heading,text("قوائمي",27,WHITE,true),0,H,1);
        add(heading,iconButton("search","بحث وإضافة",WHITE,CLEAR,this::search),45,44);
        add(heading,iconButton("more","خيارات القائمة",WHITE,PANEL,this::manage),44,44);
        add(body,heading,W,52);gap(body,9);
        HorizontalScrollView strip=strip();LinearLayout filters=row();strip.addView(filters,new HorizontalScrollView.LayoutParams(H,H));
        for(String name:lists.lists()){
            boolean selected=lists.active().equals(name);
            TextView item=one(name,16,selected?WHITE:MUTED,true);item.setGravity(CENTER);pad(item,18,1);item.setMaxWidth(dp(224));
            item.setBackground(shape(selected?0xff501627:PANEL,30,selected?RED:LINE));
            act(item,"قائمة "+name,()->{lists.select(name);unseenOnly=false;render();});item.setSelected(selected);
            add(filters,item,H,42);gap(filters,8);
            if(selected)strip.post(()->strip.scrollTo(item.getLeft()-dp(8),0));
        }
        add(body,strip,W,44);gap(body,16);
        LinearLayout discover=row();
        add(discover,button("أفلام جديدة · ٢٩٩","search",WHITE,PANEL,12,15,()->search(1)),0,46,1);
        gap(discover,9);
        add(discover,button("تقرير المشاهدة","arrow",WHITE,PANEL,12,15,()->startActivity(new Intent(this,MovieReport.class))),0,46,1);
        add(body,discover,W,H);gap(body,12);
        ArrayList<String> ids=lists.ids();
        if(ids.isEmpty()){
            FrameLayout banner=frame();clip(banner,19);
            Art feature=image("banners/81307099.webp",.86f);
            feature.setScaleX(-1f);put(banner,feature,W,W,CENTER);
            View veil=new View(this);veil.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.RIGHT_LEFT,new int[]{0xff151420,0xf0151420,0x4d0d0b14,0x080d0b14}));
            put(banner,veil,W,W,CENTER);
            String featuredId="81307099";
            LinearLayout message=col();pad(message,16,8);
            add(message,text("فيلم  ·  2025",14,0xffe7e5ef,true),W,H);gap(message,8);
            add(message,text(label(featuredId),screen()<345?20:23,WHITE,true),W,H);gap(message,5);
            TextView en=one(english.get(featuredId),15,0xffe7e5ef,false);
            en.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
            add(message,en,W,22);gap(message,16);
            LinearLayout controls=row();
            add(controls,button(samePage()?"افتح الفيلم":"تشغيل","play",WHITE,ACCENT,13,16,()->openTitle(featuredId)),105,48);gap(controls,8);
            add(controls,saveButton(featuredId,false),48,48);
            add(message,controls,W,H);
            put(banner,message,Math.max(202,Math.min(268,screen()*62/100)),H,Gravity.CENTER_VERTICAL|START);
            makePlayable(banner,featuredId,"شاهد "+featuredId+" "+label(featuredId));
            add(body,banner,W,193);gap(body,14);
            LinearLayout title=row();
            add(title,text("اختيارات ليك",19,WHITE,true),0,H,1);
            add(title,button("أضف فيلم","plus",WHITE,PANEL,11,15,this::search),113,44);add(body,title,W,54);gap(body,6);
            ArrayList<String> picks=new ArrayList<>(names.keySet());
            List<String> featured=Arrays.asList("81098494","81231974","81160697");
            picks.remove(featuredId);picks.removeAll(featured);picks.addAll(0,featured);
            for(int n=0;n<6;n+=3){
                LinearLayout line=row();for(int j=0;j<3;j++){
                    if(j>0)gap(line,9);add(line,poster(picks.get(n+j),false),0,H,1);
                }
                add(body,line,W,H);gap(body,9);
            }
        }else{
            int count=0;for(String id:ids)if(lists.seen(id))count++;
            LinearLayout actions=row();add(actions,button("أضف فيلم","plus",WHITE,ACCENT,11,16,this::search),0,48,1);
            gap(actions,10);
            add(actions,button(unseenOnly?"عرض الكل":"لسه ما شفتهاش",unseenOnly?"check":null,WHITE,PANEL,11,15,()->{unseenOnly=!unseenOnly;render();}),0,48,1);
            add(body,actions,W,H);gap(body,14);
            add(body,copy("شفت "+count+" من "+ids.size()+"   ·   ضغطة مطوّلة للمزيد"),W,H);gap(body,8);
            ProgressBar progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(ids.size());progress.setProgress(count);
            add(body,progress,W,7);gap(body,10);
            int shown=0;
            for(String id:ids){
                if(unseenOnly&&lists.seen(id))continue;
                if(++shown>visibleLimit){add(body,button("عرض المزيد","plus",WHITE,PANEL,11,16,()->{visibleLimit+=30;keepPosition();}),W,50);break;}
                addSaved(id);
            }
            if(shown==0){gap(body,20);add(body,copy("شفت كل اللي في القائمة دي."),W,H);}
        }
    }
    private int visibleLimit=30;
    private void keepPosition(){int top=scroll.getScrollY();render();ScrollView target=scroll;target.post(()->target.scrollTo(0,top));}
    private void addSaved(String id){
        LinearLayout r=row();pad(r,0,11);
        if(names.containsKey(id)){
            View img=artwork(id);clip(img,11);add(r,img,80,113);
        }else{
            FrameLayout tile=frame();clip(tile,11);put(tile,glyph("play",RED),30,30,CENTER);add(r,tile,80,113);
        }
        gap(r,13);
        LinearLayout meta=col();TextView name=text(label(id),18,WHITE,true);name.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        name.setMaxLines(2);name.setEllipsize(TextUtils.TruncateAt.END);add(meta,name,W,H);gap(meta,5);
        TextView title=one(subtitle(id),13,MUTED,false);
        title.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);add(meta,title,W,21);gap(meta,7);
        boolean watched=lists.seen(id);
        LinearLayout seen=button(watched?"شُفته":"علّم كمُشاهد",watched?"check":"plus",watched?GREEN:WHITE,PANEL,10,14,()->{lists.setSeen(id,!watched);keepPosition();});
        seen.setContentDescription((watched?"إلغاء المشاهدة ":"تمت المشاهدة ")+id);add(meta,seen,Math.min(142,screen()-184),42);
        add(r,meta,0,H,1);
        LinearLayout actions=col();
        add(actions,iconButton("close","إزالة "+id,MUTED,CLEAR,()->remove(id)),43,46);gap(actions,10);
        add(actions,iconButton("play","افتح "+id+(samePage()?" في Plus":" في Netflix"),WHITE,ACCENT,()->openTitle(id)),43,43);
        add(r,actions,43,H);makePlayable(r,id,"فتح "+label(id));
        add(body,r,W,H);line();
    }
    private void search(){search(0);}
    private void search(int group){inspectPicker=false;category=group;selecting=true;query="";render();}
    private void finishSearch(){hideKeyboard();inspectPicker=false;selecting=false;query="";render();}
    private FrameLayout saveButton(String id,boolean multi){
        FrameLayout host=frame(),mark=frame();
        boolean saved=lists.contains(id);
        mark.setBackground(shape(saved?ACCENT:0xe212131d,25,saved?ACCENT:0x9affffff));
        put(mark,glyph(saved?"check":"plus",WHITE),21,21,CENTER);put(host,mark,34,34,CENTER);
        act(host,(saved?"محفوظ ":"إضافة ")+id+" "+label(id),()->{
            if(lists.contains(id)){toast("موجود في «"+lists.active()+"».");return;}
            lists.add(id,"");unseenOnly=false;
            if(multi){if(adapter!=null)adapter.notifyDataSetChanged();refreshCount();}
            else render();
            toast("اتضاف إلى "+lists.active());
        });
        return host;
    }
    private LinearLayout poster(String id,boolean multi){
        LinearLayout tile=col();FrameLayout wrap=frame();clip(wrap,12);
        put(wrap,artwork(id),W,W,CENTER);
        put(wrap,gradient(0,0x13000000,0x99000000),W,68,Gravity.BOTTOM);
        put(wrap,saveButton(id,multi),48,48,Gravity.BOTTOM|START);
        FrameLayout play=frame();
        put(play,glyph(multi&&inspectPicker?"info":"play",WHITE),20,20,CENTER);
        put(wrap,play,39,48,Gravity.BOTTOM|Gravity.END);
        add(tile,wrap,W,clamp(119,(int)((Math.min(546,screen())-52)*.46f),226));
        TextView t=one(label(id),14,WHITE,true);t.setGravity(CENTER);add(tile,t,W,32);
        if(multi&&inspectPicker)act(tile,"بيانات "+id+" "+label(id),()->{hideKeyboard();playbackCheck(id);});
        else makePlayable(tile,id,"شاهد "+id+" "+label(id));
        return tile;
    }
    private BaseAdapter adapter;
    private TextView pickerCount;
    private void refreshCount(){pickerCount.setText(inspectPicker?"بيانات الفيلم":lists.active()+"  ·  "+lists.ids().size()+" محفوظ");}
    private void picker(){
        stage.removeAllViews();LinearLayout pane=col();pad(pane,16,9,16,0);put(stage,pane,W,W,Gravity.TOP);
        LinearLayout head=row();
        add(head,iconButton("back","رجوع",WHITE,CLEAR,this::finishSearch),44,45);
        pickerCount=one("",18,WHITE,true);refreshCount();add(head,pickerCount,0,47,1);
        add(head,button("تم","check",WHITE,ACCENT,15,16,this::finishSearch),78,42);add(pane,head,W,50);gap(pane,11);
        EditText q=field("اسم فيلم أو رابط Netflix");q.setFilters(new InputFilter[]{new InputFilter.LengthFilter(2048)});
        q.setText(query);q.setSelection(query.length());q.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        q.setOnEditorActionListener((t,action,e)->{hideKeyboard();return true;});add(pane,q,W,52);gap(pane,11);
        gap(pane,9);
        LinearLayout groups=row();add(pane,groups,W,42);
        String[] tags={"الكل","جديد","أفلام","حصريًا"};
        ArrayList<LinearLayout> tabs=new ArrayList<>();
        for(int i=0;i<tags.length;i++){
            if(i>0)gap(groups,6);
            tabs.add(add(groups,button(tags[i],null,WHITE,PANEL,12,15,()->{}),0,42,1));
        }
        TextView result=one("",15,MUTED,true);add(pane,result,W,31);
        LinearLayout link=col();add(pane,link,W,H);
        ArrayList<String> hits=new ArrayList<>();
        GridView grid=new GridView(this);grid.setNumColumns(3);grid.setHorizontalSpacing(dp(8));grid.setVerticalSpacing(dp(9));
        grid.setVerticalScrollBarEnabled(false);
        adapter=new BaseAdapter(){
            public int getCount(){return hits.size();}
            public String getItem(int i){return hits.get(i);}
            public long getItemId(int i){return Long.parseLong(getItem(i));}
            public View getView(int i,View old,ViewGroup group){return poster(getItem(i),true);}
        };
        grid.setAdapter(adapter);add(pane,grid,W,0,1);
        Runnable filter=()->{
            hits.clear();link.removeAllViews();
            String exact=Routes.sharedId(query),needle=Routes.normalize(query);
            if(exact!=null&&!names.containsKey(exact)){
                if(inspectPicker){
                    result.setText("العنوان مش موجود في الفهرس. جرّب اسم تاني.");
                    adapter.notifyDataSetChanged();return;
                }
                result.setText("عنوان على Netflix برقم "+exact);
                add(link,button(samePage()?"افتح في Plus":"تشغيل على Netflix","play",WHITE,ACCENT,13,16,()->openTitle(exact)),W,51);
                gap(link,9);add(link,button("سمّي العنوان واحفظه","plus",WHITE,PANEL,13,16,()->addToList(exact)),W,51);
            }else{
                Set<String> subset=category==1?fresh:category==2?movies:category==3?exclusive:names.keySet();
                if(exact!=null)hits.add(exact);
                else for(String id:subset)if(keywords.get(id).contains(needle))hits.add(id);
                result.setText(hits.isEmpty()?"جرّب اسم تاني أو الصق رابط العنوان.":inspectPicker?"اختار الغلاف لعرض بيانات العنوان":hits.size()+" عنوان  ·  الغلاف للفتح و + للحفظ");
            }
            adapter.notifyDataSetChanged();grid.setSelection(0);
        };
        Runnable highlight=()->{
            for(int i=0;i<tabs.size();i++){
                LinearLayout item=tabs.get(i);item.setSelected(category==i);
                item.setBackground(shape(category==i?0xff501627:PANEL,12,category==i?RED:LINE));
            }
        };
        for(int i=0;i<tabs.size();i++){
            final int k=i;
            tabs.get(i).setOnClickListener(v->{category=k;highlight.run();filter.run();hideKeyboard();});
        }
        highlight.run();
        q.addTextChangedListener(new TextWatcher(){
            public void afterTextChanged(Editable v){}
            public void beforeTextChanged(CharSequence v,int i,int n,int m){}
            public void onTextChanged(CharSequence v,int i,int n,int m){query=v.toString();filter.run();}
        });filter.run();
    }
}
