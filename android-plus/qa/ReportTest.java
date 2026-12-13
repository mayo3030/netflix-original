import android.app.AlertDialog;
import android.content.ClipboardManager;
import android.content.Intent;
import android.view.View;
import android.widget.ListView;
import com.minaflix.updatable.MovieReport;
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
public final class ReportTest {
    private static ListView results(UiCheck ui,int expected){
        ListView list=null;
        for(View v:ui.views())if(v instanceof ListView)list=(ListView)v;
        assertNotNull(list);
        // Asset reading and filtering both happen on a worker. Pump the main queue until it binds.
        for(int i=0;i<100;i++){
            ui.tick();
            if(list.isEnabled()&&list.getCount()==expected&&(expected==0||list.getChildCount()>0))break;
        }
        assertTrue(list.isEnabled());assertEquals(expected,list.getCount());
        if(expected>0)assertNotNull(list.getChildAt(0));
        return list;
    }
    private static AlertDialog first(UiCheck ui,ListView list){
        assertTrue(list.performItemClick(list.getChildAt(0),0,list.getItemIdAtPosition(0)));
        ui.tick();
        AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(d);assertTrue(d.isShowing());
        return d;
    }
    @Test public void reportSearchKeepsSeparateYearsAndOpensOnlyAfterConfirmation()throws Exception{
        try(ActivityController<MovieReport> c=Robolectric.buildActivity(MovieReport.class).setup()){
            MovieReport a=c.get();UiCheck ui=new UiCheck(a);
            results(ui,9177);ui.capture("report");
            ui.edit().setText("WAR MACHINE");
            ListView list=results(ui,2);
            assertNotNull(ui.find("2026",false));assertNotNull(ui.find("2017",false));
            AlertDialog d=first(ui,list);
            assertNull(Shadows.shadowOf(a).getNextStartedActivity());
            d.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();ui.tick();
            assertNull(Shadows.shadowOf(a).getNextStartedActivity());
            first(ui,list).getButton(AlertDialog.BUTTON_POSITIVE).performClick();ui.tick();
            Intent intent=Shadows.shadowOf(a).getNextStartedActivity();
            assertNotNull(intent);assertEquals(Intent.ACTION_VIEW,intent.getAction());
            assertEquals("https://www.netflix.com/search?q=War%20Machine",intent.getDataString());
        }
    }
    @Test public void arabicQueryCanBeCopiedOfflineAndStaleResultsAreDropped(){
        try(ActivityController<MovieReport> c=Robolectric.buildActivity(MovieReport.class).setup()){
            MovieReport a=c.get();UiCheck ui=new UiCheck(a);
            results(ui,9177);
            ui.edit().setText("zzzNonexistentTitle119");results(ui,0);
            assertNotNull(ui.find("مفيش نتائج",false));
            ui.edit().setText("machine");ui.edit().setText("حظّك اليوم");
            ListView list=results(ui,1);
            first(ui,list).getButton(AlertDialog.BUTTON_NEUTRAL).performClick();ui.tick();
            ClipboardManager clipboard=a.getSystemService(ClipboardManager.class);
            assertEquals("حظك اليوم",clipboard.getPrimaryClip().getItemAt(0).getText().toString());
            assertNull(Shadows.shadowOf(a).getNextStartedActivity());
        }
    }
}
