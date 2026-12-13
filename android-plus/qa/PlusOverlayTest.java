package com.minaflix.updatable;

import android.app.Notification;
import android.content.Intent;
import android.os.Looper;
import android.view.*;
import android.widget.FrameLayout;
import java.lang.reflect.Field;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSettings;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="ar-rEG-w394dp-h844dp-xxhdpi")
public final class PlusOverlayTest {
    private ServiceController<PlusOverlay> controller;
    private PlusOverlay service;

    private void launch(boolean grant){
        ShadowSettings.setCanDrawOverlays(grant);
        controller=Robolectric.buildService(PlusOverlay.class).create();
        service=controller.get();
        service.onStartCommand(new Intent(service,PlusOverlay.class),0,1);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
    @After public void clean(){
        if(controller!=null)controller.destroy();
        ShadowSettings.setCanDrawOverlays(false);
    }
    private Object field(String name)throws Exception{
        Field f=PlusOverlay.class.getDeclaredField(name);
        f.setAccessible(true);return f.get(service);
    }
    private View child()throws Exception{return ((FrameLayout)field("frame")).getChildAt(0);}
    private WindowManager.LayoutParams params()throws Exception{return (WindowManager.LayoutParams)field("layout");}
    private View find(View v,String label){
        if(label.contentEquals(v.getContentDescription()==null?"":v.getContentDescription()))return v;
        if(v instanceof ViewGroup)for(int n=0;n<((ViewGroup)v).getChildCount();n++){
            View item=find(((ViewGroup)v).getChildAt(n),label);if(item!=null)return item;
        }
        return null;
    }
    private void click(String label)throws Exception{
        View v=find(child(),label);assertNotNull(label,v);assertTrue(v.performClick());
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
    private void touch(View v,int action,float x,float y){
        MotionEvent e=MotionEvent.obtain(1,2,action,x,y,0);
        try{assertTrue(v.dispatchTouchEvent(e));}finally{e.recycle();}
    }
    @Test public void permissionRequired()throws Exception{
        launch(false);assertFalse(PlusOverlay.active());assertNull(field("frame"));
        assertTrue(Shadows.shadowOf(service).isStoppedBySelf());
    }
    @Test public void windowIsSmallNonFocusableAndStopsCleanly()throws Exception{
        launch(true);assertTrue(PlusOverlay.active());
        assertTrue(child().isAttachedToWindow());
        WindowManager.LayoutParams lp=params();
        assertEquals(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,lp.type);
        assertNotEquals(0,lp.flags&WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        assertNotEquals(0,lp.flags&WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
        int size=Math.round(54*service.getResources().getDisplayMetrics().density);
        assertEquals(size,lp.width);assertEquals(size,lp.height);
        Notification n=Shadows.shadowOf(service).getLastForegroundNotification();
        assertNotNull(n);assertNotNull(n.contentIntent);assertEquals(1,n.actions.length);
        click("فتح قائمة Plus");assertTrue(params().width>size);
        click("تصغير القائمة");assertEquals(size,params().width);
        click("فتح قائمة Plus");click("إيقاف الزر");
        assertFalse(PlusOverlay.active());assertFalse(child().isAttachedToWindow());
    }
    @Test public void dragClampsAndDoesNotOpenMenuThenTapAndTimeout()throws Exception{
        launch(true);assertTrue(PlusOverlay.active());
        FrameLayout bubble=(FrameLayout)field("frame");
        bubble.layout(0,0,params().width,params().height);
        int homeX=params().x,homeY=params().y;
        touch(bubble,MotionEvent.ACTION_DOWN,24,24);
        touch(bubble,MotionEvent.ACTION_MOVE,24,500);
        touch(bubble,MotionEvent.ACTION_CANCEL,24,500);
        assertEquals(homeX,params().x);assertEquals(homeY,params().y);
        assertEquals(1,bubble.getChildCount());
        touch(bubble,MotionEvent.ACTION_DOWN,24,24);
        touch(bubble,MotionEvent.ACTION_MOVE,-10000,20000);
        touch(bubble,MotionEvent.ACTION_UP,-10000,20000);
        assertTrue(params().x>=0&&params().x<=40);
        assertEquals(false,field("right"));
        assertEquals(1f,(float)field("fraction"),.01f);
        assertEquals(false,field("expanded"));
        touch(bubble,MotionEvent.ACTION_DOWN,20,20);
        touch(bubble,MotionEvent.ACTION_UP,20,20);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1,bubble.getChildCount());
        assertEquals(true,field("expanded"));
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(26,TimeUnit.SECONDS);
        assertEquals(false,field("expanded"));
    }
    @Test public void allRoutesAreExplicitAndCollapse()throws Exception{
        launch(true);assertTrue(PlusOverlay.active());
        String[] labels={"قوائمي","مؤقت النوم","بيانات الفيلم","تنزيلات Netflix","فحص التشغيل"};
        String[] keys={"lists","timer","search","downloads","check"};
        for(int i=0;i<keys.length;i++){
            click("فتح قائمة Plus");click(labels[i]);
            Intent route=Shadows.shadowOf(service).getNextStartedActivity();
            assertNotNull(route);
            assertEquals((i==4?PlaybackCheck.class:MainActivity.class).getName(),route.getComponent().getClassName());
            if(i!=4)assertEquals(PlusOverlay.PREFIX+keys[i],route.getAction());
            assertTrue((route.getFlags()&Intent.FLAG_ACTIVITY_NEW_TASK)!=0);
            assertEquals(false,field("expanded"));
        }
    }
    @Test public void permissionRevokedStopsOnNextTouch()throws Exception{
        launch(true);assertTrue(PlusOverlay.active());
        ShadowSettings.setCanDrawOverlays(false);click("فتح قائمة Plus");
        assertFalse(PlusOverlay.active());assertFalse(child().isAttachedToWindow());
    }
    @Test public void screenOffStopsOverlayButLeavesTimerAlone()throws Exception{
        launch(true);assertTrue(PlusOverlay.active());
        click("فتح قائمة Plus");click("15 دقيقة");assertTrue(SleepTimer.active(service));
        service.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertFalse(PlusOverlay.active());assertTrue(SleepTimer.active(service));
        SleepTimer.cancel(service);
    }
}
