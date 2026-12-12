import android.app.AlertDialog;
import android.content.Intent;
import android.widget.EditText;
import com.minaflix.updatable.MainActivity;
import com.minaflix.updatable.OfflineFiles;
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
public final class OfflineScreenTest {
    @Test public void defaultHeroOpensInPlaceAcrossRotationWithoutLaunchingOtherApps()throws Exception{
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity a=c.get();UiCheck ui=new UiCheck(a);
            ui.click("افتح الفيلم",false);ui.capture("movie-local");
            assertNull(Shadows.shadowOf(a).getNextStartedActivity());
            assertNotNull(ui.find("اختيار فيديو من ملفاتي",false));
            assertNotNull(ui.find("العودة إلى العمل",false));
            c.recreate();a=c.get();ui=new UiCheck(a);
            assertNotNull(ui.find("العودة إلى العمل",false));
            assertNull(Shadows.shadowOf(a).getNextStartedActivity());
            ui.click("رجوع من الفيلم",false);
            assertNotNull(ui.find("أضف فيلم",false));
            assertTrue(new Watchlists(a).ids().isEmpty());
        }
    }
    @Test public void offlineNetflixPathRequiresExplicitConfirmationAndDoesNotPretendToDownload(){
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity a=c.get();UiCheck ui=new UiCheck(a);
            ui.click("افتح الفيلم",false);ui.click("التنزيل من Netflix",false);
            assertNull(Shadows.shadowOf(a).getNextStartedActivity());
            AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();
            assertTrue(dialog.isShowing());dialog.getButton(-2).performClick();ui.tick();
            assertNull(Shadows.shadowOf(a).getNextStartedActivity());
            ui.click("التنزيل من Netflix",false);
            ShadowAlertDialog.getLatestAlertDialog().getButton(-1).performClick();ui.tick();
            Intent i=Shadows.shadowOf(a).getNextStartedActivity();
            assertEquals("com.netflix.mediaclient",i.getPackage());
            assertEquals("https://www.netflix.com/title/81307099",i.getDataString());
            assertTrue(OfflineFiles.ids(a).isEmpty());
        }
    }
    @Test public void onlySelectsVideoDocumentsAndKeepsSearchStateOnReturn()throws Exception{
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity a=c.get();UiCheck ui=new UiCheck(a);
            ui.click("أضف فيلم",false);EditText query=ui.edit();query.setText("The Gray Man");ui.tick();
            ui.click("شاهد 81160697",false);ui.capture("movie-other");
            assertNull(Shadows.shadowOf(a).getNextStartedActivity());
            ui.click("اختيار فيديو من ملفاتي",false);
            Intent pick=Shadows.shadowOf(a).getNextStartedActivity();
            assertEquals(Intent.ACTION_OPEN_DOCUMENT,pick.getAction());
            assertTrue(pick.hasCategory(Intent.CATEGORY_OPENABLE));
            assertEquals("video/*",pick.getType());
            assertTrue((pick.getFlags()&Intent.FLAG_GRANT_WRITE_URI_PERMISSION)==0);
            assertTrue(OfflineFiles.ids(a).isEmpty());
            ui.click("رجوع من الفيلم",false);
            assertEquals("The Gray Man",ui.edit().getText().toString());
            assertTrue(new Watchlists(a).ids().isEmpty());
        }
    }
    @Test public void userCanSwitchBackToInlineAndOpenASeries()throws Exception{
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity a=c.get();UiCheck ui=new UiCheck(a);
            ui.click("التطبيق",true);ui.click("تبويب في Plus",false);ui.click("داخل Plus",false);
            ui.click("قوائمي",true);ui.click("شاهد 81231974",false);
            assertNull(Shadows.shadowOf(a).getNextStartedActivity());
            assertNotNull(ui.find("الحلقات على Netflix",false));
            ui.click("أوفلاين",true);
            ui.capture("offline-empty");
            assertNotNull(ui.find("فيديوهاتك على الجهاز",false));
            assertNull(Shadows.shadowOf(a).getNextStartedActivity());
        }
    }
}
