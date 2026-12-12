import android.app.AlertDialog;
import android.content.Intent;

import android.widget.*;
import android.view.*;
import com.minaflix.updatable.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="ar-rEG-w394dp-h844dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PlusTest{
    private static <T extends View> T first(View v,Class<T> cls,String tag){
        if(cls.isInstance(v)&&(tag==null||tag.equals(v.getContentDescription())))return cls.cast(v);
        if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){
            T result=first(((ViewGroup)v).getChildAt(i),cls,tag);if(result!=null)return result;
        }return null;
    }
    private static AlertDialog dialog(){
        AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(d!=null&&d.isShowing());return d;
    }
    @Test public void addMultiplePersistAndFilter() throws Exception{
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity a=c.get();UiCheck ui=new UiCheck(a);
            ui.capture("empty");ui.click("قائمة جديدة",false);
            AlertDialog d=dialog();
            first(d.getWindow().getDecorView(),EditText.class,null).setText("أفلام الويك إند");
            d.getButton(-1).performClick();ui.tick();
            assertEquals("أفلام الويك إند",new Watchlists(a).active());
            ui.click("أضف فيلم",false);ui.capture("search");
            ui.click("إضافة 81098494",false);
            ui.click("إضافة 81307099",false);
            ui.click("إضافة 81231974",false);
            ui.edit().setText("Gray man");ui.tick();ui.click("إضافة 81160697",false);
            ui.click("تم",false);
            assertEquals(4,new Watchlists(a).ids().size());
            ui.click("تمت المشاهدة 81307099",false);ui.capture("library");
            assertTrue(new Watchlists(a).seen("81307099"));
            ui.click("لسه ما شفتهاش",false);assertNull(ui.find("إزالة 81307099",false));
            ui.click("عرض الكل",false);assertNotNull(ui.find("إزالة 81307099",false));
            ui.click("افتح 81098494 في Plus",false);
            assertNull(Shadows.shadowOf(a).getNextStartedActivity());
            ui.click("مشاهدة على Netflix",false);
            Intent route=Shadows.shadowOf(a).getNextStartedActivity();
            assertEquals("com.netflix.mediaclient",route.getPackage());
            assertEquals("https://www.netflix.com/watch/81098494",route.getDataString());
            ui.click("رجوع من الفيلم",false);
            c.recreate();
            UiCheck again=new UiCheck(c.get());
            assertNotNull(again.find("إلغاء المشاهدة 81307099",false));
            again.click("إزالة 81307099",false);dialog().getButton(-1).performClick();again.tick();
            assertFalse(new Watchlists(c.get()).contains("81307099"));
            again.click("قائمة أفلامي",false);assertTrue(new Watchlists(c.get()).ids().isEmpty());
        }
    }
    @Test public void shareOnlyAddsOnConfirmation()throws Exception{
        Intent i=new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,"https://www.netflix.com/eg-en/title/99999999?utm_source=test");
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class,i).setup()){
            UiCheck ui=new UiCheck(c.get());AlertDialog d=dialog();
            assertTrue(new Watchlists(c.get()).ids().isEmpty());
            first(d.getWindow().getDecorView(),EditText.class,null).setText("تجربة");
            ui.press(first(d.getWindow().getDecorView(),View.class,"أفلامي"));
            assertTrue(new Watchlists(c.get()).contains("99999999"));
            assertEquals("تجربة",new Watchlists(c.get()).label("99999999"));
            assertNull(Shadows.shadowOf(c.get()).getNextStartedActivity());
        }
    }
    @Test public void bulkLinksRequireUserAndDeduplicate()throws Exception{
        String text="عطلة\nhttps://www.netflix.com/title/81307099?a=b\nhttps://www.netflix.com/watch/81307099\nhttps://netflix.com.evil.example/watch/99999999\nhttps://www.netflix.com/eg-en/title/81098494\n123456789";
        Intent i=new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,text);
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class,i).setup()){
            UiCheck ui=new UiCheck(c.get());AlertDialog d=dialog();
            assertTrue(new Watchlists(c.get()).ids().isEmpty());
            d.getButton(-1).performClick();ui.tick();
            Watchlists lists=new Watchlists(c.get());
            assertEquals(java.util.Arrays.asList("81307099","81098494"),lists.ids());
            assertEquals(0,lists.addMany(lists.ids()));
            assertNull(Shadows.shadowOf(c.get()).getNextStartedActivity());
        }
    }
    @Test public void invalidLinkNeverLaunches()throws Exception{
        Intent i=new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,"https://www.netflix.com.fake.example/title/81307099");
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class,i).setup()){
            new UiCheck(c.get());
            assertNull(Shadows.shadowOf(c.get()).getNextStartedActivity());
            assertTrue(new Watchlists(c.get()).ids().isEmpty());
            assertNull(ShadowAlertDialog.getLatestAlertDialog());
        }
    }
    @Test public void timerAndBackup()throws Exception{
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()){
            UiCheck ui=new UiCheck(c.get());ui.click("مؤقت النوم",true);
            ui.capture("night");ui.click("45 دقيقة",false);
            ui.click("ابدأ المؤقت",false);
            assertTrue(SleepTimer.active(c.get()));
            ui.capture("running");ui.click("إلغاء المؤقت",false);
            assertFalse(SleepTimer.active(c.get()));
            ui.click("التطبيق",true);
            assertNotNull(ui.find("Google Play",false));ui.capture("archive");
        }
    }
    @Test @Config(qualifiers="en-rUS-w320dp-h640dp-xhdpi")
    public void compact()throws Exception{
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()){
            UiCheck ui=new UiCheck(c.get());ui.capture("compact");
            ui.click("إضافة 81098494",false);
            ui.capture("saved320");assertTrue(new Watchlists(c.get()).contains("81098494"));
            ui.click("أضف فيلم",false);ui.edit().setText("العودة الي العمل");ui.tick();
            assertNotNull(ui.find("إضافة 81307099",false));
        }
    }
}
