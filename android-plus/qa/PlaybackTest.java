import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ListView;
import com.minaflix.updatable.MainActivity;
import com.minaflix.updatable.Watchlists;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="ar-rEG-w394dp-h844dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class PlaybackTest {
    private static final String APP="com.netflix.mediaclient";
    private static final String WATCH="https://www.netflix.com/watch/";
    private static final String TITLE="https://www.netflix.com/title/";

    private static Intent expectOne(MainActivity a,String url,boolean official){
        Intent i=Shadows.shadowOf(a).getNextStartedActivity();
        assertNotNull(i);
        assertEquals(Intent.ACTION_VIEW,i.getAction());
        assertEquals(url,i.getDataString());
        if(official)assertEquals(APP,i.getPackage());
        else{
            assertNotEquals(APP,i.getPackage());
            assertTrue(i.hasExtra("android.support.customtabs.extra.SESSION"));
            assertTrue(i.hasCategory(Intent.CATEGORY_BROWSABLE));
        }
        assertEquals(0,i.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK);
        assertNull(Shadows.shadowOf(a).getNextStartedActivity());
        return i;
    }

    private static void tap(UiCheck ui,String target){
        View v=ui.find(target,false);
        assertNotNull(target,v);
        Rect rect=new Rect();
        assertTrue(target,v.getGlobalVisibleRect(rect));
        int[] pos=new int[2];
        ui.root.getLocationOnScreen(pos);
        long time=SystemClock.uptimeMillis();
        for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
            MotionEvent event=MotionEvent.obtain(time,time+action*24L,action,rect.centerX()-pos[0],rect.centerY()-pos[1],0);
            assertTrue(target,ui.root.dispatchTouchEvent(event));
            event.recycle();
        }
        ui.tick();
    }

    private static void useDirectMode(MainActivity a){
        a.getSharedPreferences("local_plus",Context.MODE_PRIVATE).edit().putBoolean("same_page",false).apply();
        UiCheck ui=new UiCheck(a);
        ui.click("قوائمي",true);
    }

    @Test public void heroAndGridArePlayableButPlusOnlySaves()throws Exception{
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity a=c.get();useDirectMode(a);
            UiCheck ui=new UiCheck(a);
            tap(ui,"تشغيل");
            expectOne(a,WATCH+"81307099",true);
            tap(ui,"شاهد 81098494");
            expectOne(a,WATCH+"81098494",true);
            assertTrue(new Watchlists(a).ids().isEmpty());
            tap(ui,"إضافة 81098494");
            assertTrue(new Watchlists(a).contains("81098494"));
            assertNull(Shadows.shadowOf(a).getNextStartedActivity());
            ui.click("فتح إكستراكشن 2",false);
            expectOne(a,WATCH+"81098494",true);
            assertFalse(new Watchlists(a).seen("81098494"));
        }
    }
    @Test public void movieAndSeriesSearchHandleTouchesWithoutSavingOrLosingSearch()throws Exception{
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity a=c.get();useDirectMode(a);
            UiCheck ui=new UiCheck(a);
            ui.click("أضف فيلم",false);
            ui.edit().setText("العودة إلى العمل");ui.tick();
            tap(ui,"شاهد 81307099");
            expectOne(a,WATCH+"81307099",true);
            assertTrue(new Watchlists(a).ids().isEmpty());
            c.pause().resume();ui.tick();
            assertEquals("العودة إلى العمل",ui.edit().getText().toString());
            tap(ui,"إضافة 81307099");
            assertTrue(new Watchlists(a).contains("81307099"));
            assertNull(Shadows.shadowOf(a).getNextStartedActivity());
            ui.edit().setText("Wednesday");ui.tick();
            tap(ui,"شاهد 81231974");
            expectOne(a,TITLE+"81231974",true);
            assertFalse(new Watchlists(a).contains("81231974"));
        }
    }
    @Test public void openingPastedEpisodeRequestsOnlyItsNetflixId(){
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity a=c.get();useDirectMode(a);UiCheck ui=new UiCheck(a);
            ui.click("أضف فيلم",false);
            ui.edit().setText("https://www.netflix.com/watch/99999999?trk=x#v");ui.tick();
            assertNull(Shadows.shadowOf(a).getNextStartedActivity());
            ui.click("تشغيل على Netflix",false);
            expectOne(a,WATCH+"99999999",true);
            assertTrue(new Watchlists(a).ids().isEmpty());
        }
    }
    @Test public void defaultBrowserTabChoiceSurvivesRestartAndCanBeRemoved()throws Exception{
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity a=c.get();UiCheck ui=new UiCheck(a);
            ui.click("التطبيق",true);
            ui.click("تبويب في Plus",false);
            assertTrue(a.getSharedPreferences("local_plus",Context.MODE_PRIVATE).getBoolean("netflix_web_tab",false));
            ui.capture("browser-tab");
            c.recreate();a=c.get();ui=new UiCheck(a);
            ui.click("قوائمي",true);ui.click("تشغيل",false);
            expectOne(a,WATCH+"81307099",false);
            ui.click("التطبيق",true);
            ui.click("تطبيق Netflix",false);
            assertFalse(a.getSharedPreferences("local_plus",Context.MODE_PRIVATE).getBoolean("netflix_web_tab",true));
            ui.click("قوائمي",true);ui.click("تشغيل",false);
            expectOne(a,WATCH+"81307099",true);
        }
    }
    @Test public void longPressCanOpenOfficialPageIfWatchDoesNotStart(){
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity a=c.get();UiCheck ui=new UiCheck(a);
            assertTrue(ui.find("شاهد 81098494",false).performLongClick());ui.tick();
            AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();
            assertTrue(d.isShowing());
            ListView list=d.getListView();
            for(int i=0;i<list.getCount();i++){
                if("فتح صفحة الفيلم".equals(list.getItemAtPosition(i))){
                    list.performItemClick(null,i,list.getItemIdAtPosition(i));break;
                }
            }
            expectOne(a,TITLE+"81098494",true);
        }
    }
}
