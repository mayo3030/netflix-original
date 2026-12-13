package com.minaflix.updatable;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowAlarmManager;
import static org.junit.Assert.*;

/** Exercise the real panel in an isolated window without overlay permission or other apps. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="ar-rEG-w394dp-h844dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class PlusPanelTest {
    private final List<String> actions=new ArrayList<>();
    private ActivityController<Activity> controller;
    private Activity host;
    private FrameLayout frame;
    private PlusPanel panel;

    @Before public void open(){
        controller=Robolectric.buildActivity(Activity.class).setup();
        host=controller.get();
        frame=new FrameLayout(host);
        frame.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        host.setContentView(frame);
        ShadowAlarmManager.setAutoSchedule(false);
        ShadowAlarmManager.setCanScheduleExactAlarms(false);
        panel=new PlusPanel(host,actions::add);
    }
    @After public void close(){
        if(host!=null)SleepTimer.cancel(host);
        if(controller!=null)controller.close();
    }
    private int dp(int value){
        return Math.round(value*host.getResources().getDisplayMetrics().density);
    }
    private View mount(View view,boolean bubble){
        frame.removeAllViews();
        int width=dp(bubble?54:264);
        int maxHeight=bubble?width:host.getResources().getDisplayMetrics().heightPixels;
        frame.addView(view,width,bubble?width:ViewGroup.LayoutParams.WRAP_CONTENT);
        view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(maxHeight,bubble?View.MeasureSpec.EXACTLY:View.MeasureSpec.AT_MOST));
        view.layout(0,0,view.getMeasuredWidth(),view.getMeasuredHeight());
        assertEquals(width,view.getWidth());
        assertTrue(view.getHeight()>0&&view.getHeight()<=maxHeight);
        assertTrue(view.isAttachedToWindow());
        return view;
    }
    private static View find(View v,String name){
        if(v.getVisibility()!=View.VISIBLE)return null;
        if(name.equals(String.valueOf(v.getContentDescription()))||
                (v instanceof TextView&&name.contentEquals(((TextView)v).getText())))return v;
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++){
                View child=find(group.getChildAt(i),name);
                if(child!=null)return child;
            }
        }
        return null;
    }
    private void tap(View root,String label,String action){
        View v=find(root,label);
        assertNotNull(label,v);
        while(v!=root&&!v.isClickable())v=(View)v.getParent();
        assertTrue(label,v.isClickable()&&v.isEnabled()&&v.getWidth()>0&&v.getHeight()>0);
        actions.clear();
        assertTrue(label,v.performClick());
        assertEquals(label,Collections.singletonList(action),actions);
    }
    private static void capture(View view,String name)throws Exception{
        Bitmap bitmap=Bitmap.createBitmap(view.getWidth(),view.getHeight(),Bitmap.Config.ARGB_8888);
        try(FileOutputStream out=new FileOutputStream("screens/"+name+".png")){
            view.draw(new Canvas(bitmap));
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,out));
        }finally{bitmap.recycle();}
    }
    @Test public void bubbleAndMenuActions()throws Exception{
        View bubble=mount(panel.bubble(),true);
        assertNotNull(find(bubble,"فتح قائمة Plus"));
        capture(bubble,"floating-bubble");
        View menu=mount(panel.menu(),false);
        capture(menu,"floating-menu");
        tap(menu,"تصغير القائمة","collapse");
        tap(menu,"قوائمي","lists");
        tap(menu,"بيانات الفيلم","search");
        tap(menu,"فحص التشغيل","check");
        tap(menu,"تنزيلات Netflix","downloads");
        tap(menu,"مؤقت النوم","timer");
        tap(menu,"إيقاف الزر","stop");
        assertNull(Shadows.shadowOf(host).getNextStartedActivity());
    }
    @Test public void everyPresetStartsAndCancelsTheSharedTimer(){
        for(int minutes:new int[]{15,30,45,60}){
            View inactive=mount(panel.menu(),false);
            assertNull(find(inactive,"إلغاء المؤقت"));
            tap(inactive,minutes+" دقيقة","refresh");
            assertTrue(SleepTimer.active(host));
            assertEquals(minutes,SleepTimer.preset(host));
            assertEquals(minutes*60000L,SleepTimer.remaining(host));
            View active=mount(panel.menu(),false);
            assertNull(find(active,minutes+" دقيقة"));
            tap(active,"إلغاء المؤقت","refresh");
            assertFalse(SleepTimer.active(host));
            assertEquals(0,SleepTimer.remaining(host));
        }
    }
}
