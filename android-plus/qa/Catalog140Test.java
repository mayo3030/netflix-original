import android.app.AlertDialog;
import android.content.Intent;
import android.widget.GridView;
import android.view.View;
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
public final class Catalog140Test {
    static int count(UiCheck ui){
        for(View v:ui.views())if(v instanceof GridView)return ((GridView)v).getCount();
        return -1;
    }
    @Test public void newCardsOpenInPlaceAndFiltersRetainValidLinks()throws Exception{
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity app=c.get();UiCheck ui=new UiCheck(app);
            ui.click("أفلام جديدة",false);assertEquals(299,count(ui));ui.capture("new140");
            ui.edit().setText("Shrek");ui.tick();ui.click("شاهد 60020686",false);
            assertNull(Shadows.shadowOf(app).getNextStartedActivity());
            ui.click("رجوع من الفيلم",false);ui.click("إضافة 60020686",false);
            assertTrue(new Watchlists(app).contains("60020686"));
            ui.edit().setText("");ui.tick();ui.click("حصريًا",false);assertEquals(124,count(ui));
            ui.click("أفلام",true);assertEquals(411,count(ui));ui.click("الكل",false);assertEquals(834,count(ui));
            ui.edit().setText("العودة إلى الميدان");ui.tick();assertNotNull(ui.find("شاهد 81307099",false));
            ui.edit().setText("Meridian");ui.tick();assertNotNull(ui.find("شاهد 80141336",false));
        }
    }
    @Test public void noNetworkOrDownloadOnOpenAndCancel()throws Exception{
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity app=c.get();UiCheck ui=new UiCheck(app);
            ui.click("أوفلاين",true);ui.capture("meridian");
            ui.click("مشاهدة وتنزيل Meridian",false);ui.capture("meridian-page");
            for(String key:new String[]{"مشاهدة داخل Plus","تنزيل 4K"}){
                ui.click(key,false);AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();
                assertTrue(d.isShowing());d.getButton(-2).performClick();ui.tick();
                assertNull(Shadows.shadowOf(app).getNextStartedActivity());
                assertTrue(OfflineFiles.ids(app).isEmpty());
            }
            ui.click("اختيار فيديو من ملفاتي",false);
            assertEquals(Intent.ACTION_OPEN_DOCUMENT,Shadows.shadowOf(app).getNextStartedActivity().getAction());
        }
    }
    @Test public void reportOpensInternalActivity(){
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()){
            UiCheck ui=new UiCheck(c.get());ui.click("تقرير المشاهدة",false);
            assertEquals(MovieReport.class.getName(),Shadows.shadowOf(c.get()).getNextStartedActivity().getComponent().getClassName());
        }
    }
}
