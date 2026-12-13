import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.provider.Settings;
import com.minaflix.updatable.MainActivity;
import com.minaflix.updatable.SleepTimer;
import com.minaflix.updatable.Watchlists;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowSettings;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="ar-rEG-w394dp-h844dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class FloatingUiTest {
    private static final String PREFIX="com.minaflix.updatable.plus.";
    private static final String FLOAT="زر Plus العائم";
    private static Intent shortcut(String action){
        return new Intent(RuntimeEnvironment.getApplication(),MainActivity.class).setAction(PREFIX+action);
    }
    private static AlertDialog dialog(){
        AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(d);assertTrue(d.isShowing());return d;
    }
    private static void idle(MainActivity a){
        assertNull(Shadows.shadowOf(a).getNextStartedActivity());
        assertNull(Shadows.shadowOf(a).getNextStartedService());
    }
    private static void confirm(UiCheck ui){
        ui.press(dialog().getButton(AlertDialog.BUTTON_POSITIVE));
    }

    @Test public void missingPermissionOnlyOpensOurSettingsAfterConfirmation()throws Exception{
        ShadowSettings.setCanDrawOverlays(false);
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity app=c.get();UiCheck ui=new UiCheck(app);
            ui.click("التطبيق",true);ui.capture("floating-settings");
            ui.click(FLOAT,false);idle(app);
            dialog().cancel();ui.tick();idle(app);
            ui.click(FLOAT,false);confirm(ui);
            Intent settings=Shadows.shadowOf(app).getNextStartedActivity();
            assertNotNull(settings);
            assertEquals(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,settings.getAction());
            assertEquals("package:"+app.getPackageName(),settings.getDataString());
            idle(app);
            c.pause().resume();ui.tick();idle(app);
        }
    }

    @Test public void returningWithPermissionStartsOnceAfterConsent(){
        ShadowSettings.setCanDrawOverlays(false);
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity app=c.get();UiCheck ui=new UiCheck(app);
            ui.click("التطبيق",true);ui.click(FLOAT,false);confirm(ui);
            assertNotNull(Shadows.shadowOf(app).getNextStartedActivity());idle(app);
            c.pause();ShadowSettings.setCanDrawOverlays(true);c.resume();ui.tick();
            Intent service=Shadows.shadowOf(app).getNextStartedService();
            assertNotNull(service);
            assertEquals("com.minaflix.updatable.PlusOverlay",service.getComponent().getClassName());
            c.pause().resume();ui.tick();idle(app);
        }finally{ShadowSettings.setCanDrawOverlays(false);}
    }

    @Test public void grantStillRequiresAnExplicitChoiceToStartOurService(){
        ShadowSettings.setCanDrawOverlays(true);
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity app=c.get();UiCheck ui=new UiCheck(app);
            ui.click("التطبيق",true);ui.click(FLOAT,false);idle(app);
            dialog().cancel();ui.tick();idle(app);
            ui.click(FLOAT,false);confirm(ui);
            Intent start=Shadows.shadowOf(app).getNextStartedService();
            assertNotNull(start);
            assertEquals(new ComponentName(app,"com.minaflix.updatable.PlusOverlay"),start.getComponent());
            idle(app);
        }finally{ShadowSettings.setCanDrawOverlays(false);}
    }

    @Test public void listsAndTimerAreNavigationOnlyEvenOnAnExistingActivity(){
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class,shortcut("timer")).setup()){
            MainActivity app=c.get();UiCheck ui=new UiCheck(app);
            assertNotNull(ui.find("ابدأ المؤقت",false));
            assertFalse(SleepTimer.active(app));idle(app);
            c.newIntent(shortcut("lists"));ui.tick();
            assertNotNull(ui.find("خيارات القائمة",false));
            assertNull(ui.find("ابدأ المؤقت",false));idle(app);
        }
    }

    @Test public void searchCanAddAnItemWithoutStartingNetflix(){
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class,shortcut("search")).setup()){
            MainActivity app=c.get();UiCheck ui=new UiCheck(app);
            ui.edit().setText("Back in Action");ui.tick();
            assertTrue(new Watchlists(app).ids().isEmpty());idle(app);
            ui.click("إضافة 81307099",false);
            assertTrue(new Watchlists(app).contains("81307099"));idle(app);
            ui.click("بيانات 81307099",false);
            Intent report=Shadows.shadowOf(app).getNextStartedActivity();
            assertNotNull(report);assertEquals("com.minaflix.updatable.PlaybackCheck",report.getComponent().getClassName());
            assertEquals("81307099",report.getStringExtra("titleId"));idle(app);
        }
    }

    @Test public void downloadsGuideRequiresConfirmationAndOnlyOpensTheOfficialDestination(){
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class,shortcut("downloads")).setup()){
            MainActivity app=c.get();UiCheck ui=new UiCheck(app);
            AlertDialog guide=dialog();idle(app);
            assertEquals("تنزيلات Netflix",Shadows.shadowOf(guide).getTitle().toString());
            ui.press(guide.getButton(AlertDialog.BUTTON_NEGATIVE));
            assertFalse(guide.isShowing());idle(app);
            c.newIntent(shortcut("downloads"));ui.tick();idle(app);confirm(ui);
            Intent route=Shadows.shadowOf(app).getNextStartedActivity();
            assertNotNull(route);
            String netflix="com.netflix.mediaclient";
            if(Intent.ACTION_VIEW.equals(route.getAction())){
                assertEquals("https://play.google.com/store/apps/details?id="+netflix,route.getDataString());
                assertTrue(route.getPackage()==null||"com.android.vending".equals(route.getPackage()));
            }else{
                assertNotNull(route.getComponent());
                assertEquals(netflix,route.getComponent().getPackageName());
            }
            idle(app);
        }
    }

    @Test public void unknownActionCannotOptIntoAnOverlayOrLaunchAnything(){
        ShadowSettings.setCanDrawOverlays(true);
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class,shortcut("lists")).setup()){
            MainActivity app=c.get();UiCheck ui=new UiCheck(app);
            assertNotNull(ui.find("خيارات القائمة",false));idle(app);
            c.newIntent(shortcut("start").putExtra("start",true));ui.tick();
            assertNull(ShadowAlertDialog.getLatestAlertDialog());idle(app);
        }finally{ShadowSettings.setCanDrawOverlays(false);}
    }
}
