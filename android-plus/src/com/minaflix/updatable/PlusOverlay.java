package com.minaflix.updatable;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.lang.ref.WeakReference;

/** A user-started, movable shortcut. Never reads other windows or tracks foreground apps. */
public final class PlusOverlay extends Service {
    static final String PREFIX="com.minaflix.updatable.plus.";
    private static final String END=PREFIX+"stop", CHANNEL="plus.shortcuts";
    private static final int NOTICE=1501, TYPE=WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
    private static WeakReference<Runnable> observer=new WeakReference<>(null);
    private static boolean active;
    private WindowManager wm;
    private WindowManager.LayoutParams layout;
    private FrameLayout frame;
    private PlusPanel panel;
    private int maxX,maxY,slop;
    private boolean right,expanded,attached,registered,ending;
    private float fraction,rawX,rawY;
    private boolean dragging;
    private int originX,originY;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Runnable fold=()->{if(!ending&&expanded)show(false);};
    private final BroadcastReceiver screenOff=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){
            if(Intent.ACTION_SCREEN_OFF.equals(i.getAction()))finishOverlay();
        }
    };
    static boolean allowed(Context context){
        try{return Settings.canDrawOverlays(context);}catch(RuntimeException ex){return false;}
    }
    static boolean active(){return active;}
    static void observe(Runnable r){observer=new WeakReference<>(r);}
    static void forget(Runnable r){if(observer.get()==r)observer.clear();}
    private static void state(boolean value){
        if(active==value)return;
        active=value;
        Runnable r=observer.get();
        if(r!=null)r.run();
    }

    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i==null||END.equals(i.getAction())||ending){finishOverlay();return START_NOT_STICKY;}
        try{
            foreground();
            if(!allowed(this)){finishOverlay();return START_NOT_STICKY;}
            if(!registered){
                IntentFilter filter=new IntentFilter(Intent.ACTION_SCREEN_OFF);
                if(Build.VERSION.SDK_INT>=33)registerReceiver(screenOff,filter,RECEIVER_NOT_EXPORTED);
                else registerReceiver(screenOff,filter);
                registered=true;
            }
            if(frame==null)prepare();
            show(false);
        }catch(RuntimeException unavailable){failed();}
        return START_NOT_STICKY;
    }
    private void foreground(){
        NotificationManager manager=getSystemService(NotificationManager.class);
        NotificationChannel channel=new NotificationChannel(CHANNEL,"زر Plus العائم",NotificationManager.IMPORTANCE_LOW);
        channel.setShowBadge(false);manager.createNotificationChannel(channel);
        int flags=PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent open=PendingIntent.getActivity(this,11,route("controls"),flags);
        PendingIntent stop=PendingIntent.getService(this,12,new Intent(this,PlusOverlay.class).setAction(END),flags);
        Notification notice=new Notification.Builder(this,CHANNEL)
            .setSmallIcon(R.drawable.monogram).setContentTitle("زر Plus العائم شغّال")
            .setContentText("اضغط لإدارة الزر أو اختار إيقاف.").setOngoing(true)
            .setContentIntent(open).setOnlyAlertOnce(true).setCategory(Notification.CATEGORY_SERVICE)
            .addAction(new Notification.Action.Builder((android.graphics.drawable.Icon)null,"إيقاف الزر",stop).build())
            .build();
        if(Build.VERSION.SDK_INT>=34)startForeground(NOTICE,notice,ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(NOTICE,notice);
    }
    private SharedPreferences placement(){return getSharedPreferences("floating_placement",MODE_PRIVATE);}
    private void prepare(){
        Context visual=this;
        if(Build.VERSION.SDK_INT>=30){
            Display screen=getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
            if(screen!=null)visual=createDisplayContext(screen).createWindowContext(TYPE,null);
        }
        Context themed=new ContextThemeWrapper(visual,R.style.AppTheme);
        wm=themed.getSystemService(WindowManager.class);
        frame=new FrameLayout(themed){
            @Override public boolean dispatchTouchEvent(MotionEvent e){
                if(expanded&&e.getActionMasked()==MotionEvent.ACTION_DOWN)main.removeCallbacks(fold);
                boolean result=super.dispatchTouchEvent(e);
                if(expanded&&!ending&&(e.getActionMasked()==MotionEvent.ACTION_CANCEL||e.getActionMasked()==MotionEvent.ACTION_UP))scheduleFold();
                return result;
            }
        };
        slop=ViewConfiguration.get(themed).getScaledTouchSlop();
        panel=new PlusPanel(themed,this::dispatch);
        layout=new WindowManager.LayoutParams(TYPE,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                |WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT);
        layout.gravity=Gravity.LEFT|Gravity.TOP;
        layout.setTitle("MinaFlix Plus");
        right=placement().getBoolean("right",true);
        fraction=Math.max(0f,Math.min(1f,placement().getFloat("height",.37f)));
    }
    private int dp(int n){return Math.round(n*frame.getResources().getDisplayMetrics().density);}
    @SuppressWarnings("deprecation")
    private Rect bounds(){
        if(Build.VERSION.SDK_INT>=30){
            WindowMetrics metrics=wm.getCurrentWindowMetrics();
            Rect area=new Rect(metrics.getBounds());
            area.inset(metrics.getWindowInsets().getInsetsIgnoringVisibility(
                    WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()));
            if(area.width()>0&&area.height()>0)return area;
        }
        android.graphics.Point p=new android.graphics.Point();
        wm.getDefaultDisplay().getSize(p);
        return new Rect(0,0,p.x,p.y);
    }
    private void scheduleFold(){main.removeCallbacks(fold);main.postDelayed(fold,25000);}
    private void show(boolean open){
        main.removeCallbacks(fold);
        if(ending||!allowed(this)){finishOverlay();return;}
        try{
            expanded=open;
            View child=open?panel.menu():panel.bubble();
            if(!open){
                child.setOnClickListener(v->show(true));
                child.setOnTouchListener(this::drag);
            }
            Rect area=bounds();
            int space=dp(8);
            int width=Math.min(dp(open?264:54),Math.max(1,area.width()-2*space));
            int limit=Math.max(1,area.height()-2*space);
            child.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(limit,View.MeasureSpec.AT_MOST));
            layout.width=width;layout.height=Math.min(child.getMeasuredHeight(),limit);
            maxX=Math.max(0,area.width()-width-2*space);
            maxY=Math.max(0,area.height()-layout.height-2*space);
            layout.x=space+(right?maxX:0);layout.y=space+Math.round(fraction*maxY);
            frame.removeAllViews();
            frame.addView(child,new FrameLayout.LayoutParams(-1,-1));
            if(attached)wm.updateViewLayout(frame,layout);
            else{wm.addView(frame,layout);attached=true;}
            state(true);
            if(open)scheduleFold();
        }catch(RuntimeException ex){failed();}
    }
    private void move(int x,int y){
        layout.x=x;layout.y=y;
        try{wm.updateViewLayout(frame,layout);}catch(RuntimeException lost){failed();}
    }
    private boolean drag(View view,MotionEvent e){
        float dx=e.getRawX()-rawX,dy=e.getRawY()-rawY;
        switch(e.getActionMasked()){
            case MotionEvent.ACTION_DOWN:
                rawX=e.getRawX();rawY=e.getRawY();originX=layout.x;originY=layout.y;
                dragging=false;view.setPressed(true);break;
            case MotionEvent.ACTION_MOVE:
                if(!dragging&&Math.hypot(dx,dy)<=slop)break;
                dragging=true;view.setPressed(false);
                int margin=dp(8);
                move(clamp(originX+Math.round(dx),margin,margin+maxX),
                    clamp(originY+Math.round(dy),margin,margin+maxY));
                break;
            case MotionEvent.ACTION_CANCEL:
                view.setPressed(false);
                if(!ending&&attached)move(originX,originY);
                break;
            case MotionEvent.ACTION_UP:
                view.setPressed(false);
                if(!dragging){
                    // Finish this gesture before replacing the child in its parent.
                    main.post(()->{if(!ending&&frame.getChildAt(0)==view)view.performClick();});
                    break;
                }
                right=layout.x>=dp(8)+maxX/2;
                if(maxY>0)fraction=(layout.y-dp(8))/(float)maxY;
                placement().edit().putBoolean("right",right).putFloat("height",fraction).apply();
                move(dp(8)+(right?maxX:0),layout.y);break;
        }
        return true;
    }
    private static int clamp(int n,int low,int high){return Math.min(high,Math.max(low,n));}
    private Intent route(String action){
        return new Intent(this,MainActivity.class).setAction(PREFIX+action)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }
    private void dispatch(String item){
        if(ending)return;
        switch(item){
            case "stop":finishOverlay();return;
            case "collapse":show(false);return;
            case "refresh":show(true);return;
            case "check":case "lists":case "timer":case "search":case "downloads":break;
            default:return;
        }
        show(false);
        if(ending)return;
        Intent screen=item.equals("check")?new Intent(this,PlaybackCheck.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP):route(item);
        try{startActivity(screen);}
        catch(RuntimeException unavailable){Toast.makeText(this,"افتح MinaFlix Plus من قائمة التطبيقات.",Toast.LENGTH_SHORT).show();}
    }

    @Override public void onConfigurationChanged(Configuration config){
        super.onConfigurationChanged(config);
        if(attached&&!ending)show(expanded);
    }
    private void failed(){
        if(!ending)Toast.makeText(this,"تعذّر إظهار الزر. راجع إذن الظهور فوق التطبيقات.",Toast.LENGTH_SHORT).show();
        finishOverlay();
    }
    private void finishOverlay(){cleanup();stopSelf();}
    private void cleanup(){
        ending=true;main.removeCallbacks(fold);
        if(attached){
            attached=false;
            try{wm.removeViewImmediate(frame);}catch(RuntimeException ignored){}
        }
        if(registered){unregisterReceiver(screenOff);registered=false;}
        state(false);stopForeground(STOP_FOREGROUND_REMOVE);
    }
    @Override public void onDestroy(){cleanup();super.onDestroy();}
}
