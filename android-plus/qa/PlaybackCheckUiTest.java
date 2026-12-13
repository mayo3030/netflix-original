import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Intent;
import com.minaflix.updatable.MainActivity;
import com.minaflix.updatable.PlaybackCheck;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="ar-rEG-w394dp-h844dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class PlaybackCheckUiTest {
    private static JSONObject report(boolean movie)throws Exception{
        Intent intent;
        try(ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity app=c.get();UiCheck ui=new UiCheck(app);
            ui.click(movie?"افتح الفيلم":"التطبيق",!movie);
            ui.click(movie?"بيانات العنوان وفحص التشغيل":"فحص التشغيل",false);
            intent=Shadows.shadowOf(app).getNextStartedActivity();
            assertNotNull(intent);
            assertEquals(new ComponentName(app,PlaybackCheck.class),intent.getComponent());
            assertNull(intent.getData());
            assertEquals(movie?1:0,intent.getExtras()==null?0:intent.getExtras().size());
            if(movie)assertEquals("81307099",intent.getStringExtra("titleId"));
            assertNull(Shadows.shadowOf(app).getNextStartedActivity());
        }
        try(ActivityController<PlaybackCheck> c=Robolectric.buildActivity(PlaybackCheck.class,intent).setup()){
            PlaybackCheck page=c.get();UiCheck ui=new UiCheck(page);
            for(int i=0;i<60&&ui.find("نسخ التقرير",false)==null;i++)ui.tick();
            assertNotNull(ui.find("Widevine",false));
            assertNotNull(ui.find("H.264",false));
            if(movie)ui.capture("playback-check");
            ClipboardManager clipboard=page.getSystemService(ClipboardManager.class);
            assertFalse(clipboard.hasPrimaryClip());
            ui.click("نسخ التقرير",false);
            assertNull(Shadows.shadowOf(page).getNextStartedActivity());
            assertTrue(clipboard.hasPrimaryClip());
            String text=clipboard.getPrimaryClip().getItemAt(0).getText().toString();
            assertFalse(text.matches("(?is).*(cookie|session|bearer|token|authorization|password|netflixid|device.?id).*"));
            JSONObject data=new JSONObject(text);
            assertNotNull(data.getJSONObject("widevine"));
            assertFalse(data.isNull("decoders"));
            return data;
        }
    }
    @Test public void settingsCopiesOnlyDeviceCapabilities()throws Exception{
        assertFalse(report(false).has("title"));
    }
    @Test public void movieCopiesPublicTitleMetadata()throws Exception{
        JSONObject title=report(true).getJSONObject("title");
        assertEquals("81307099",title.getString("id"));
        assertEquals("Back in Action",title.getString("name"));
        assertEquals("2025",title.getString("year"));
    }
}
